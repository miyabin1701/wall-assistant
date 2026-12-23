package com.radikkoplayer.remote

import android.content.Context
import android.net.ConnectivityManager
import android.os.Handler
import android.os.Looper
import android.util.Log
import com.radikkoplayer.NetworkMonitor
import com.radikkoplayer.sip.CallHistoryStore
import com.radikkoplayer.sip.IncomingCallInspector
import com.radikkoplayer.sip.SipManager
import fi.iki.elonen.NanoHTTPD
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray
import org.json.JSONObject
import java.net.Inet4Address
import java.net.InetAddress
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/**
 * PC のブラウザから電話機能を操作する窓口（LAN 内だけ・http）
 * - 操作画面（assets/remote/index.html）もここから配信する
 * - API は合言葉（トークン）必須。X-Token ヘッダーか ?token= で渡す
 * - 合言葉を続けて間違えたら一定時間すべて断る
 */
object RemoteControl {
    private const val TAG = "RemoteControl"
    const val PORT = 8765
    private const val PREFS = "remote_control"
    private const val UPLOAD_LIST_MAX = 2L * 1024 * 1024        // リストの CSV（着信管理の取り込みと同じ上限）
    private const val UPLOAD_MUSIC_MAX = 300L * 1024 * 1024     // 曲 1 つ

    private var server: Server? = null
    private val _running = MutableStateFlow(false)
    val running = _running.asStateFlow()

    fun isEnabled(context: Context) =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getBoolean("enabled", false)

    fun setEnabled(context: Context, enabled: Boolean) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putBoolean("enabled", enabled).apply()
        apply(context)
    }

    fun token(context: Context): String {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        prefs.getString("token", null)?.let { return it }
        return regenerateToken(context)
    }

    /** 合言葉を作り直す（前の合言葉で開いている画面は使えなくなる） */
    fun regenerateToken(context: Context): String {
        // 読み間違えやすい 0/O/1/l/I は使わない
        val chars = "23456789abcdefghjkmnpqrstuvwxyz"
        val rnd = SecureRandom()
        val token = (1..10).map { chars[rnd.nextInt(chars.length)] }.joinToString("")
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString("token", token).apply()
        return token
    }

    /**
     * 設定に合わせて窓口を開ける／閉める
     * PC 操作が OFF でも、防犯の警報を Google Home で鳴らす設定なら警報音の配信のためだけに開ける（API は使えない）
     */
    fun apply(context: Context) {
        val app = context.applicationContext
        val sec = com.radikkoplayer.security.SecuritySettings.load(app)
        if (isEnabled(app) || (sec.enabled && sec.haPlayers.isNotEmpty())) {
            if (server != null) return
            runCatching {
                server = Server(app).also { it.start(NanoHTTPD.SOCKET_READ_TIMEOUT, true) }
                _running.value = true
                Log.i(TAG, "listening on :$PORT")
            }.onFailure { Log.w(TAG, "start failed: ${it.message}"); server = null; _running.value = false }
        } else {
            stop()
        }
    }

    fun stop() {
        server?.stop()
        server = null
        _running.value = false
    }

    /** PC から開くアドレス（例 http://192.168.0.20:8765/） */
    fun url(context: Context): String {
        val cm = context.getSystemService(ConnectivityManager::class.java)
        val ip = cm.activeNetwork?.let { cm.getLinkProperties(it) }?.linkAddresses
            ?.map { it.address }?.firstOrNull { it is Inet4Address && !it.isLoopbackAddress }?.hostAddress
        return if (ip == null) "（ネット未接続）" else "http://$ip:$PORT/"
    }

    private class Server(private val context: Context) : NanoHTTPD(PORT) {
        private val main = Handler(Looper.getMainLooper())
        private var failures = 0
        private var lockedUntil = 0L

        override fun serve(session: IHTTPSession): Response {
            // 家の LAN からだけ受ける（ルーターのポート転送で外へ出ても操作されないように）
            if (!isLanAddress(session.remoteIpAddress.orEmpty())) {
                Log.w(TAG, "rejected non-LAN client")
                return json(Response.Status.FORBIDDEN, error("LAN only"))
            }
            val path = session.uri
            if (session.method == Method.GET && (path == "/" || path == "/index.html")) {
                val html = context.assets.open("remote/index.html").bufferedReader().use { it.readText() }
                return newFixedLengthResponse(Response.Status.OK, "text/html; charset=utf-8", html)
            }
            // 防犯の警報音（Google Home が取りに来る）。警報中だけ、その回の合言葉で出す
            if (path == "/alarm.wav") {
                val key = com.radikkoplayer.security.AlarmPlayer.castKey
                return if (key != null && session.parameters["k"]?.firstOrNull() == key)
                    newFixedLengthResponse(Response.Status.OK, "audio/wav",
                        java.io.ByteArrayInputStream(com.radikkoplayer.security.AlarmPlayer.sirenWav),
                        com.radikkoplayer.security.AlarmPlayer.sirenWav.size.toLong())
                else json(Response.Status.NOT_FOUND, error("not found"))
            }
            val isRec = path.startsWith("/rec/")
            if (!path.startsWith("/api/") && !isRec) return json(Response.Status.NOT_FOUND, error("not found"))
            if (!isEnabled(context)) return json(Response.Status.FORBIDDEN, error("remote control is off"))

            val now = System.currentTimeMillis()
            if (now < lockedUntil) return json(Response.Status.TOO_MANY_REQUESTS, error("locked"))
            val given = session.headers["x-token"] ?: session.parameters["token"]?.firstOrNull().orEmpty()
            if (!sameToken(given, token(context))) {
                failures++
                if (failures >= 5) { lockedUntil = now + 60_000; failures = 0; Log.w(TAG, "too many wrong tokens, locked 60s") }
                return json(Response.Status.UNAUTHORIZED, error("wrong token"))
            }
            failures = 0

            if (isRec) return recording(session, path.removePrefix("/rec/"))

            return when (session.method to path) {
                Method.GET to "/api/security" -> json(Response.Status.OK, security())
                Method.POST to "/api/security/stop" -> {
                    main.post { com.radikkoplayer.security.SecurityWatch.stopAlarm() }
                    json(Response.Status.OK, security())
                }
                Method.GET to "/api/status" -> json(Response.Status.OK, status())
                Method.GET to "/api/history" -> json(Response.Status.OK, history())
                Method.GET to "/api/contacts" -> json(Response.Status.OK, contacts())
                Method.POST to "/api/call" -> {
                    val req = body(session)
                    val number = req.optString("number").filter { it.isDigit() || it in "*#+" }
                    // account: 発信番号（省略時はタブレットで選ばれている番号）
                    val account = req.optInt("account", SipManager.selectedAccount.value)
                    if (number.isEmpty()) json(Response.Status.BAD_REQUEST, error("number required"))
                    else okAfter { SipManager.makeCall(SipManager.defaultLineId(), number, account) }
                }
                Method.POST to "/api/hangup" -> okAfter { SipManager.hangup() }
                Method.POST to "/api/answer" -> okAfter {
                    SipManager.channels.value.firstOrNull { it.status == "INCOMING" }?.let { SipManager.answerChannel(it.channel) }
                }
                Method.POST to "/api/reject" -> okAfter {
                    SipManager.channels.value.firstOrNull { it.status == "INCOMING" }?.let { SipManager.rejectChannel(it.channel) }
                }
                Method.POST to "/api/upload" -> upload(session)
                Method.POST to "/api/dtmf" -> {
                    val digits = body(session).optString("digits").filter { it.isDigit() || it in "*#" }
                    okAfter { digits.forEach { SipManager.sendDtmf(0, it.toString()) } }
                }
                else -> json(Response.Status.NOT_FOUND, error("not found"))
            }
        }

        private fun status() = JSONObject().apply {
            put("sip", SipManager.status.value)
            put("line", SipManager.defaultLineId())
            put("online", NetworkMonitor.online.value)
            put("channels", JSONArray().apply {
                SipManager.channels.value.forEach {
                    put(JSONObject().put("channel", it.channel).put("status", it.status).put("remote", it.remote)
                        .put("line", SipManager.accountLabel(it.account)))
                }
            })
            put("accounts", JSONArray().apply {
                SipManager.accounts.value.forEach {
                    put(JSONObject().put("slot", it.slot).put("label", it.label).put("status", it.status))
                }
            })
            put("selectedAccount", SipManager.selectedAccount.value)
            IncomingCallInspector.result.value?.let { r ->
                put("incoming", JSONObject()
                    .put("channel", r.channel).put("number", r.number).put("risk", r.risk)
                    .put("headline", r.headline).put("details", JSONArray(r.details.distinct())))
            }
        }

        /** 発着信履歴（新しい順・最大50件）。電話帳に載っている番号には名前を付ける */
        private fun history(): JSONObject {
            val names = PhoneBook.nameMap(context)
            return JSONObject().put("history", JSONArray().apply {
                CallHistoryStore.recent.value.forEach { e ->
                    put(JSONObject()
                        .put("number", e.number).put("direction", e.direction).put("time", e.time).put("line", e.line)
                        .put("name", names[PhoneBook.key(e.number)].orEmpty())
                        .put("kind", CallHistoryStore.kindOf(e.number).orEmpty())
                        .put("risk", e.risk).put("note", e.note))
                }
            })
        }

        /** 防犯の状態と録画の一覧 */
        private fun security(): JSONObject {
            val w = com.radikkoplayer.security.SecurityWatch
            val s = com.radikkoplayer.security.SecuritySettings.load(context)
            return JSONObject()
                .put("enabled", s.enabled).put("armed", w.armed.value).put("alarm", w.alarm.value)
                .put("lux", w.lux.value.toDouble())
                .put("lastEvent", w.lastEvent.value?.time ?: 0L)
                .put("recordings", JSONArray().apply {
                    com.radikkoplayer.security.SecurityRecorder.list(context).forEach {
                        put(JSONObject().put("name", it.name).put("size", it.length()).put("time", it.lastModified()))
                    }
                })
        }

        /** 録画ファイルを配信（ブラウザの <video> がシークできるよう Range に対応） */
        private fun recording(session: IHTTPSession, name: String): Response {
            if (!name.matches(Regex("[0-9_]+\\.mp4"))) return json(Response.Status.NOT_FOUND, error("not found"))
            val file = java.io.File(com.radikkoplayer.security.SecurityRecorder.dir(context), name)
            if (!file.isFile) return json(Response.Status.NOT_FOUND, error("not found"))
            val size = file.length()
            val range = session.headers["range"]?.let { Regex("bytes=(\\d*)-(\\d*)").find(it) }
            if (range == null) {
                return newFixedLengthResponse(Response.Status.OK, "video/mp4", file.inputStream(), size).apply {
                    addHeader("Accept-Ranges", "bytes")
                }
            }
            val start = range.groupValues[1].toLongOrNull() ?: 0L
            val end = (range.groupValues[2].toLongOrNull() ?: (size - 1)).coerceAtMost(size - 1)
            if (start > end) return newFixedLengthResponse(Response.Status.RANGE_NOT_SATISFIABLE, "text/plain", "")
            val input = file.inputStream().apply { skip(start) }
            return newFixedLengthResponse(Response.Status.PARTIAL_CONTENT, "video/mp4", input, end - start + 1).apply {
                addHeader("Accept-Ranges", "bytes")
                addHeader("Content-Range", "bytes $start-$end/$size")
            }
        }

        private fun contacts() = JSONObject()
            .put("permitted", PhoneBook.permitted(context))
            .put("contacts", JSONArray().apply {
                PhoneBook.all(context).forEach {
                    put(JSONObject().put("name", it.name).put("number", it.number).put("label", it.label))
                }
            })

        /**
         * PC から送られたファイルを受け取る（本文はファイルそのもの。?kind=music|white|black&name=ファイル名）
         * music: 通常再生の参照フォルダーへ保存（同じ名前は上書き）
         * white / black: 保存せずにそのまま着信管理のリストへ取り込む
         */
        private fun upload(session: IHTTPSession): Response {
            val kind = session.parameters["kind"]?.firstOrNull().orEmpty()
            // フォルダーの区切りなどは取り除いてファイル名だけにする
            val name = session.parameters["name"]?.firstOrNull().orEmpty()
                .substringAfterLast('/').substringAfterLast('\\').filter { it >= ' ' && it !in "<>:\"|?*" }.trim()
            val length = session.headers["content-length"]?.toLongOrNull()
                ?: return json(Response.Status.BAD_REQUEST, error("size unknown"))
            return when (kind) {
                "white", "black" -> {
                    if (length > UPLOAD_LIST_MAX) return json(Response.Status.BAD_REQUEST, error("too large"))
                    val bytes = readBody(session.inputStream, length.toInt())
                    val parsed = com.radikkoplayer.sip.ListImport.parse(com.radikkoplayer.sip.ListImport.decode(bytes))
                    val r = CallHistoryStore.importRows(parsed.rows, kind)
                    Log.i(TAG, "list upload $kind: ${parsed.rows.size} rows")
                    json(Response.Status.OK, JSONObject().put("rows", parsed.rows.size).put("skipped", parsed.skipped)
                        .put("added", r.added).put("updated", r.updated).put("conflicts", r.conflicts))
                }
                "music" -> {
                    val ext = name.substringAfterLast('.', "").lowercase()
                    if (name.isBlank() || ext !in listOf("mp3", "aac"))
                        return json(Response.Status.BAD_REQUEST, error("mp3 / aac only"))
                    if (length > UPLOAD_MUSIC_MAX) return json(Response.Status.BAD_REQUEST, error("too large"))
                    // 通常再生の画面で選んだ参照フォルダー（NormalPlaybackPane が normal_playback に保存）
                    val folder = context.getSharedPreferences("normal_playback", Context.MODE_PRIVATE)
                        .getString("folder", null)?.takeIf { it.isNotBlank() }
                        ?.let { androidx.documentfile.provider.DocumentFile.fromTreeUri(context, android.net.Uri.parse(it)) }
                        ?: return json(Response.Status.CONFLICT, error("no music folder"))
                    val file = folder.findFile(name)?.takeIf { it.isFile }
                        ?: folder.createFile(if (ext == "mp3") "audio/mpeg" else "audio/aac", name)
                        ?: return json(Response.Status.INTERNAL_ERROR, error("cannot create"))
                    context.contentResolver.openOutputStream(file.uri, "wt")?.use { out ->
                        copyBody(session.inputStream, out, length)
                    } ?: return json(Response.Status.INTERNAL_ERROR, error("cannot write"))
                    Log.i(TAG, "music upload ${length / 1024} KB")
                    json(Response.Status.OK, JSONObject().put("saved", file.name ?: name))
                }
                else -> json(Response.Status.BAD_REQUEST, error("unknown kind"))
            }
        }

        private fun readBody(input: java.io.InputStream, length: Int): ByteArray {
            val out = java.io.ByteArrayOutputStream(length)
            copyBody(input, out, length.toLong())
            return out.toByteArray()
        }

        private fun copyBody(input: java.io.InputStream, out: java.io.OutputStream, length: Long) {
            val buf = ByteArray(64 * 1024)
            var left = length
            while (left > 0) {
                val n = input.read(buf, 0, minOf(buf.size.toLong(), left).toInt())
                if (n < 0) break
                out.write(buf, 0, n)
                left -= n
            }
        }

        /** 操作は画面からの操作と同じくメインスレッドで行い、終わってから返事する */
        private fun okAfter(action: () -> Unit): Response {
            val done = CountDownLatch(1)
            var failure: Throwable? = null
            main.post { runCatching(action).onFailure { failure = it }; done.countDown() }
            if (!done.await(5, TimeUnit.SECONDS)) return json(Response.Status.INTERNAL_ERROR, error("timeout"))
            failure?.let { Log.w(TAG, "action failed", it); return json(Response.Status.INTERNAL_ERROR, error(it.message ?: "failed")) }
            return json(Response.Status.OK, status())
        }

        private fun body(session: IHTTPSession): JSONObject {
            val files = HashMap<String, String>()
            runCatching { session.parseBody(files) }
            val text = files["postData"].orEmpty()
            return runCatching { JSONObject(text) }.getOrDefault(JSONObject())
        }

        private fun sameToken(a: String, b: String) =
            MessageDigest.isEqual(a.toByteArray(), b.toByteArray())

        private fun error(message: String) = JSONObject().put("error", message)

        private fun json(status: Response.Status, body: JSONObject) =
            newFixedLengthResponse(status, "application/json; charset=utf-8", body.toString()).apply {
                addHeader("Cache-Control", "no-store")
            }
    }
}

/** 接続元が家の LAN か（プライベート IPv4、リンクローカル、ループバック、IPv6 の ULA）。読めない時は外扱い */
internal fun isLanAddress(ip: String): Boolean {
    if (ip.isBlank() || ip.any { it.isLetter() && it.lowercaseChar() !in 'a'..'f' }) return false
    val address = runCatching { InetAddress.getByName(ip) }.getOrNull() ?: return false
    val ula = address.address.size == 16 && (address.address[0].toInt() and 0xfe) == 0xfc
    return address.isSiteLocalAddress || address.isLinkLocalAddress || address.isLoopbackAddress || ula
}
