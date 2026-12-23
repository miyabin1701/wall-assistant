// TimedPlaybackPane.kt
package com.radikkoplayer.ui

import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import kotlinx.coroutines.withContext
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.documentfile.provider.DocumentFile
import com.radikkoplayer.playback.PlaybackManager
import com.radikkoplayer.playback.PlaybackOutputSelector
import com.radikkoplayer.settings.ConfigManager
import com.radikkoplayer.settings.SettingsData
import kotlinx.coroutines.delay
import java.util.*
import android.content.Context
import com.radikkoplayer.SimplePlugin
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.util.Calendar


class TimerPlaybackScreen : SimplePlugin {

    override val id = "時刻再生"

    override fun onUnload() {
        // スレッド停止など
    }
}


/** timed フォルダーの中の 1 つの時刻（timed/HH_MM） */
internal data class TimedSlot(val key: String, val folder: DocumentFile, val files: List<DocumentFile>) {
    val label get() = key.replace('_', ':')
}

@Composable
fun TimedPlaybackPane(
    playbackManager: PlaybackManager,
    onUserInteraction: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val settings = remember { ConfigManager.load(context) ?: SettingsData() }
    val root = remember { settings.documentFolderUri.takeIf { it.isNotEmpty() }?.let { DocumentFile.fromTreeUri(context, Uri.parse(it)) } }

    var slots by remember { mutableStateOf<List<TimedSlot>>(emptyList()) }
    var selected by remember { mutableStateOf<String?>(null) }
    var message by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var pendingKey by remember { mutableStateOf<String?>(null) }      // 曲を選んだら入れる先の時刻
    var confirmDelete by remember { mutableStateOf<Pair<String, DocumentFile?>?>(null) }  // (時刻, ファイル。null なら時刻ごと)
    var reload by remember { mutableIntStateOf(0) }

    LaunchedEffect(reload) {
        slots = withContext(Dispatchers.IO) { TimedPlayback.slots(context) }
        if (selected == null || slots.none { it.key == selected }) selected = TimedPlayback.nextKey(slots.map { it.key })
    }

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
        val key = pendingKey ?: return@rememberLauncherForActivityResult
        pendingKey = null
        if (uris.isEmpty() || root == null) return@rememberLauncherForActivityResult
        busy = true
        message = "${key.replace('_', ':')} に ${uris.size} 曲をコピーしています…"
        scope.launch {
            val (ok, ng) = withContext(Dispatchers.IO) { TimedPlayback.copyInto(context, root, key, uris) }
            message = "${key.replace('_', ':')} に $ok 曲をコピーしました" + if (ng > 0) "（$ng 曲は失敗）" else ""
            busy = false
            selected = key
            reload++
        }
    }

    fun addTime() {
        onUserInteraction()
        val now = Calendar.getInstance()
        android.app.TimePickerDialog(context, { _, h, m ->
            pendingKey = String.format("%02d_%02d", h, m)
            picker.launch(arrayOf("audio/*"))
        }, now.get(Calendar.HOUR_OF_DAY), now.get(Calendar.MINUTE), true).show()
    }

    val orange = Color(0xFFFF9966); val lav = Color(0xFFCC99CC); val panel = Color(0xFF221E28)
    val nextKey = TimedPlayback.nextKey(slots.map { it.key })

    Column(Modifier.fillMaxSize().padding(16.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            Text("⏰ 時刻再生", fontSize = 22.sp, color = orange)
            PlaybackOutputSelector(TimedPlayback.SOURCE)
            Spacer(Modifier.weight(1f))
            if (playbackManager.isPlaying(TimedPlayback.SOURCE)) {
                Button(onClick = { onUserInteraction(); playbackManager.stop(TimedPlayback.SOURCE) },
                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFCC4455))) { Text("■ 止める", color = Color.White) }
            }
            Button(onClick = { addTime() }, enabled = root != null && !busy,
                colors = ButtonDefaults.buttonColors(containerColor = orange)) { Text("＋ 時刻と曲を追加", color = Color.Black, fontSize = 18.sp) }
        }
        Text(
            if (root == null) "ドキュメントのフォルダーが選ばれていないので使えません。"
            else "決めた時刻に、入れた曲を名前順に鳴らします（通話中は鳴らしません）。曲はタブレットの中の play/timed/時_分 フォルダーにコピーされます。",
            color = Color.Gray, fontSize = 14.sp, modifier = Modifier.padding(vertical = 8.dp)
        )
        if (message.isNotEmpty()) Text(message, color = lav, fontSize = 15.sp, modifier = Modifier.padding(bottom = 6.dp))

        Row(Modifier.fillMaxSize(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            // 左: 時刻の一覧
            LazyColumn(Modifier.width(260.dp).fillMaxHeight().background(panel, RoundedCornerShape(16.dp)).padding(8.dp)) {
                if (slots.isEmpty()) item { Text("まだ時刻がありません。\n「＋ 時刻と曲を追加」から入れてください。", color = Color.Gray, modifier = Modifier.padding(8.dp)) }
                items(slots, key = { it.key }) { sl ->
                    val sel = sl.key == selected
                    Row(
                        Modifier.fillMaxWidth().padding(vertical = 3.dp)
                            .background(if (sel) lav else Color.Transparent, RoundedCornerShape(12.dp))
                            .clickable { onUserInteraction(); selected = sl.key }
                            .padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(sl.label, fontSize = 26.sp, color = if (sel) Color.Black else Color.White)
                        Spacer(Modifier.width(10.dp))
                        Text("${sl.files.size} 曲", fontSize = 15.sp, color = if (sel) Color.Black else Color.Gray)
                        Spacer(Modifier.weight(1f))
                        if (sl.key == nextKey) Text("次", fontSize = 15.sp, color = Color.Black,
                            modifier = Modifier.background(orange, RoundedCornerShape(8.dp)).padding(horizontal = 8.dp, vertical = 2.dp))
                    }
                }
            }
            // 右: 選んだ時刻の曲
            val cur = slots.firstOrNull { it.key == selected }
            Column(Modifier.weight(1f).fillMaxHeight().background(panel, RoundedCornerShape(16.dp)).padding(12.dp)) {
                if (cur == null) { Text("左で時刻を選んでください。", color = Color.Gray); return@Column }
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(cur.label, fontSize = 30.sp, color = orange)
                    Spacer(Modifier.weight(1f))
                    OutlinedButton(onClick = { onUserInteraction(); TimedPlayback.playNow(context, cur.files.map { it.uri }) }, enabled = cur.files.isNotEmpty()) { Text("▶ 試しに鳴らす") }
                    OutlinedButton(onClick = { onUserInteraction(); pendingKey = cur.key; picker.launch(arrayOf("audio/*")) }, enabled = !busy) { Text("＋ 曲を足す") }
                    OutlinedButton(onClick = { onUserInteraction(); confirmDelete = cur.key to null }) { Text("この時刻を消す", color = Color(0xFFFF6666)) }
                }
                Spacer(Modifier.height(8.dp))
                if (cur.files.isEmpty()) Text("曲が入っていません。", color = Color.Gray)
                LazyColumn(Modifier.fillMaxSize()) {
                    items(cur.files, key = { it.uri.toString() }) { f ->
                        Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                            Text("♪ ${f.name}", fontSize = 17.sp, color = Color.White, modifier = Modifier.weight(1f))
                            TextButton(onClick = { onUserInteraction(); TimedPlayback.playNow(context, listOf(f.uri)) }) { Text("▶") }
                            TextButton(onClick = { onUserInteraction(); confirmDelete = cur.key to f }) { Text("🗑") }
                        }
                    }
                }
            }
        }
    }

    confirmDelete?.let { (key, file) ->
        val label = key.replace('_', ':')
        AlertDialog(
            onDismissRequest = { confirmDelete = null },
            title = { Text(if (file == null) "$label を消しますか？" else "曲を消しますか？") },
            text = { Text(if (file == null) "$label のフォルダーと、中の曲を全部消します。元の曲は残ります。" else "$label から「${file.name}」を消します。元の曲は残ります。") },
            confirmButton = { TextButton(onClick = {
                confirmDelete = null
                scope.launch {
                    val ok = withContext(Dispatchers.IO) {
                        runCatching { (file ?: slots.firstOrNull { it.key == key }?.folder)?.delete() == true }.getOrDefault(false)
                    }
                    message = if (ok) "消しました" else "消せませんでした"
                    reload++
                }
            }) { Text("消す") } },
            dismissButton = { TextButton(onClick = { confirmDelete = null }) { Text("やめる") } }
        )
    }
}

/**
 * 時刻再生の常駐（アプリが動いている間ずっと。MainActivity から1回だけ start）
 *
 * Documents（設定で選んだフォルダー）の timed/HH_MM/ に入っている音声を、その時刻になったら名前順に鳴らす。
 * 通常再生より優先（割り込み）し、鳴り終わったら止めて下の再生に戻す。通話中は鳴らさない
 */
object TimedPlayback {
    const val SOURCE = "interrupt"
    private const val TAG = "TimedPlayback"
    private val AUDIO_EXT = setOf("mp3", "m4a", "aac", "wav", "flac", "ogg", "opus")
    private var started = false
    private var list: List<Uri> = emptyList()
    private var index = 0

    /** 今すぐ鳴らす（画面の「試しに鳴らす」）。時刻になった時と同じく名前順に続けて鳴らす */
    fun playNow(context: Context, files: List<Uri>) {
        if (files.isEmpty()) return
        val pm = PlaybackManager.getInstance(context.applicationContext)
        list = files; index = 0
        pm.play(SOURCE, files[0].toString())
    }

    /** timed の中の時刻フォルダー（HH_MM）を時刻順に。中の音声ファイルは名前順 */
    internal fun slots(context: Context): List<TimedSlot> = runCatching {
        val root = ConfigManager.load(context).documentFolderUri.takeIf { it.isNotEmpty() } ?: return emptyList()
        val timed = DocumentFile.fromTreeUri(context, Uri.parse(root))?.findFile("timed") ?: return emptyList()
        timed.listFiles()
            .filter { it.isDirectory && it.name?.matches(Regex("""([01]\d|2[0-3])_[0-5]\d""")) == true }
            .sortedBy { it.name }
            .map { d -> TimedSlot(d.name!!, d, d.listFiles().filter { isAudio(it) }.sortedBy { it.name }) }
    }.getOrElse { android.util.Log.w(TAG, "slots: ${it.message}"); emptyList() }

    /** 今より後で一番近い時刻（無ければ翌日の一番早い時刻） */
    fun nextKey(keys: List<String>): String? {
        if (keys.isEmpty()) return null
        val now = Calendar.getInstance()
        val cur = String.format("%02d_%02d", now.get(Calendar.HOUR_OF_DAY), now.get(Calendar.MINUTE))
        return keys.sorted().firstOrNull { it > cur } ?: keys.minOrNull()
    }

    /** 選んだ曲を timed/HH_MM にコピー（フォルダーが無ければ作る）。戻り値は (成功, 失敗) の数 */
    fun copyInto(context: Context, root: DocumentFile, key: String, uris: List<Uri>): Pair<Int, Int> {
        val timed = root.findFile("timed") ?: root.createDirectory("timed") ?: return 0 to uris.size
        val dir = timed.findFile(key) ?: timed.createDirectory(key) ?: return 0 to uris.size
        val cr = context.contentResolver
        var ok = 0; var ng = 0
        for (u in uris) {
            runCatching {
                val name = DocumentFile.fromSingleUri(context, u)?.name ?: "audio_${System.currentTimeMillis()}.mp3"
                val mime = cr.getType(u) ?: "audio/mpeg"
                dir.findFile(name)?.delete()   // 同じ名前は上書き
                val dst = dir.createFile(mime, name) ?: error("createFile")
                cr.openInputStream(u).use { inp -> cr.openOutputStream(dst.uri).use { out -> inp!!.copyTo(out!!) } }
                ok++
            }.onFailure { android.util.Log.w(TAG, "copy $u: ${it.message}"); ng++ }
        }
        return ok to ng
    }

    private fun isAudio(f: DocumentFile) = f.isFile && f.name?.substringAfterLast('.', "")?.lowercase() in AUDIO_EXT

    fun start(context: Context) {
        if (started) return
        started = true
        val app = context.applicationContext
        val pm = PlaybackManager.getInstance(app)
        pm.registerSource(SOURCE, 2) { event ->
            if (event != "ended") return@registerSource
            index++
            if (index < list.size) pm.play(SOURCE, list[index].toString())
            else pm.stop(SOURCE)   // 全部鳴ったら止めて、割り込まれていた再生に戻す
        }
        // プレーヤーはメインスレッドで扱う（フォルダーの中を見る所だけ IO）
        CoroutineScope(Dispatchers.Main).launch {
            var lastKey: String? = null
            while (true) {
                val now = Calendar.getInstance()
                val key = String.format("%02d_%02d", now.get(Calendar.HOUR_OF_DAY), now.get(Calendar.MINUTE))
                if (key != lastKey) {
                    lastKey = key
                    val files = kotlinx.coroutines.withContext(Dispatchers.IO) { filesFor(app, key) }
                    val busy = com.radikkoplayer.sip.SipManager.channels.value.any { it.status != "IDLE" }
                    when {
                        files.isEmpty() -> {}
                        busy -> android.util.Log.i(TAG, "$key: 通話中なので鳴らさない (${files.size}件)")
                        else -> {
                            android.util.Log.i(TAG, "$key: ${files.size}件を再生")
                            list = files
                            index = 0
                            pm.play(SOURCE, files[0].toString())
                        }
                    }
                }
                // 次の分の頭まで待つ（ずれても1秒ごとに見直す）
                delay((60_000L - System.currentTimeMillis() % 60_000L).coerceIn(200L, 1_000L))
            }
        }
    }

    /** timed/HH_MM の中の音声ファイル（名前順）。フォルダーが無い・許可が無い時は空 */
    private fun filesFor(context: Context, key: String): List<Uri> = runCatching {
        val root = ConfigManager.load(context).documentFolderUri.takeIf { it.isNotEmpty() } ?: return emptyList()
        val folder = DocumentFile.fromTreeUri(context, Uri.parse(root))
            ?.findFile("timed")?.findFile(key)?.takeIf { it.isDirectory } ?: return emptyList()
        folder.listFiles()
            .filter { isAudio(it) }
            .sortedBy { it.name }
            .map { it.uri }
    }.getOrElse { android.util.Log.w(TAG, "filesFor($key): ${it.message}"); emptyList() }
}
