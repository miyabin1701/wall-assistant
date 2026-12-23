package com.radikkoplayer.sip

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioDeviceInfo
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioRecord
import android.media.AudioTrack
import android.media.MediaRecorder
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.util.Log
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import java.io.ByteArrayOutputStream
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.abs

/**
 * Bluetooth ヘッドセットの通話テスト（電話をかけずに確かめる）
 * 通話と同じ HFP（SCO）でヘッドセットにつなぎ、音楽を流しながらマイクを録音する。
 * 音楽(A2DP)で途切れなくても通話(SCO)は電波や混雑の影響をそのまま受けるので、通話の方式で試す。
 * 終わったら録音をタブレットのスピーカーで聞き返して、相手にどう聞こえるかを確かめる。
 * 途切れの目安として、音楽の書き込み遅れ(アンダーラン)・マイクの読み取りの止まり・ヘッドセットとの接続切れを数える。
 */
object HeadsetCallTest {
    private const val TAG = "HeadsetCallTest"
    private const val RATE = 16000
    private const val FRAME = RATE / 50          // 20ms
    private const val MAX_SECONDS = 300           // 5分で自動で止める

    data class State(
        val running: Boolean = false,
        val device: String = "",
        val elapsedSec: Int = 0,
        val micLevel: Float = 0f,                 // 0〜1
        val musicGaps: Int = 0,                   // 音楽が途切れた回数（アンダーラン）
        val micGaps: Int = 0,                     // マイクの音が止まった回数
        val linkLost: Int = 0,                    // ヘッドセットとの通話接続が切れた回数
        val clipped: Boolean = false,             // 送話音量を上げすぎて音が割れた（直近）
        val musicOn: Boolean = true,              // 音楽を流しているか（話す時は止める）
        val replaying: Boolean = false,           // 録音を通話と同じ方式でヘッドセットに流している
        val hasRecording: Boolean = false,
        val playingBack: Boolean = false,
        val message: String = ""
    )

    private val _state = MutableStateFlow(State())
    val state = _state.asStateFlow()

    @Volatile private var running = false
    // 音楽が鳴っている間はヘッドセットや Android のエコーキャンセルがマイクを絞るので、声の大きさは音楽を止めて確かめる
    @Volatile private var musicOn = true
    // 録音を聞き返す時も通話と同じ方式・音量でヘッドセットに流す（相手に届く声をこちらの耳で確かめる）
    @Volatile private var replay = false
    private var playThread: Thread? = null
    private var recThread: Thread? = null
    private var deviceListener: AudioManager.OnCommunicationDeviceChangedListener? = null
    private var playback: android.media.MediaPlayer? = null
    private val main = Handler(Looper.getMainLooper())

    private fun dir(context: Context) = File(context.filesDir, "headset_test").apply { mkdirs() }
    private fun songFile(context: Context) = File(dir(context), "song.wav")
    fun micFile(context: Context) = File(dir(context), "mic.wav")

    /** テストで流す曲の名前（空なら保留音） */
    fun songName(context: Context): String =
        if (songFile(context).exists())
            context.getSharedPreferences("sip_connection", Context.MODE_PRIVATE).getString("headset_test_song", "").orEmpty().ifBlank { "選んだ曲" }
        else ""

    /** テスト用の曲を取り込む（重いので IO スレッドで呼ぶ） */
    fun importSong(context: Context, uri: Uri, name: String): Boolean {
        val pcm = runCatching { HoldMusic.decodeToMono16k(context, uri) }
            .onFailure { Log.e(TAG, "decode failed $uri", it) }.getOrNull()
        if (pcm == null || pcm.isEmpty()) return false
        val tmp = File(dir(context), "song.tmp")
        HoldMusic.writeWav(tmp, pcm)
        songFile(context).delete()
        if (!tmp.renameTo(songFile(context))) return false
        context.getSharedPreferences("sip_connection", Context.MODE_PRIVATE).edit().putString("headset_test_song", name).apply()
        return true
    }

    private fun loadSong(context: Context): ShortArray =
        loadWav(songFile(context).takeIf { it.exists() } ?: HoldMusic.wavFile(context, 0))

    private fun loadWav(f: File): ShortArray {
        val bytes = runCatching { f.readBytes() }.getOrNull()
        if (bytes == null || bytes.size <= 44) return ShortArray(RATE)   // 無ければ1秒の無音
        val sb = ByteBuffer.wrap(bytes, 44, bytes.size - 44).order(ByteOrder.LITTLE_ENDIAN).asShortBuffer()
        return ShortArray(sb.remaining()).also { sb.get(it) }
    }

    private fun scoDevice(am: AudioManager): AudioDeviceInfo? =
        am.availableCommunicationDevices.firstOrNull { it.type == AudioDeviceInfo.TYPE_BLUETOOTH_SCO }

    private fun update(f: (State) -> State) { _state.value = f(_state.value) }

    /**
     * @param withMusic false ならマイクだけのテスト（音楽を流さず声を録音する）
     * @param replayRecording true なら録音せず、前の録音を1回ヘッドセットに流す
     */
    fun start(context: Context, withMusic: Boolean = true, replayRecording: Boolean = false) {
        if (running || HeadsetButtonTest.busy) return
        stopPlayback()
        val app = context.applicationContext
        if (SipManager.channels.value.any { it.status != "IDLE" }) {
            update { it.copy(message = "通話中はテストできません") }; return
        }
        val am = app.getSystemService(AudioManager::class.java)
        val dev = scoDevice(am)
        if (dev == null) {
            update { it.copy(message = "Bluetooth ヘッドセットがつながっていません（先にタブレットとペアリングして接続してください）") }
            return
        }
        if (replayRecording && !micFile(app).exists()) return
        running = true
        replay = replayRecording
        if (!replay) lastVoiceDb = null
        musicOn = withMusic || replay
        _state.value = _state.value.copy(running = true, musicOn = musicOn, replaying = replay,
            device = dev.productName?.toString().orEmpty(), hasRecording = micFile(app).exists(),
            message = "ヘッドセットにつないでいます…").let {
                if (replay) it else State(running = true, musicOn = musicOn, device = it.device,
                    hasRecording = it.hasRecording, message = it.message)
            }
        runCatching { com.radikkoplayer.playback.PlaybackManager.getInstance(app).pauseForCall() }

        Thread({ run(app, am, dev) }, "HeadsetTest").start()
    }

    private fun run(context: Context, am: AudioManager, dev: AudioDeviceInfo) {
        am.mode = AudioManager.MODE_IN_COMMUNICATION
        am.setCommunicationDevice(dev)
        // 通話用の接続（SCO）ができるまで待つ
        val until = SystemClock.elapsedRealtime() + 5000
        while (running && am.communicationDevice?.id != dev.id && SystemClock.elapsedRealtime() < until) Thread.sleep(100)
        if (!running) { cleanup(context, am); return }
        if (am.communicationDevice?.id != dev.id) {
            update { it.copy(message = "ヘッドセットに通話用の接続ができませんでした") }
            running = false
            cleanup(context, am)
            return
        }
        val listener = AudioManager.OnCommunicationDeviceChangedListener { d ->
            if (running && d?.id != dev.id) {
                update { it.copy(linkLost = it.linkLost + 1) }
                Log.w(TAG, "communication device changed: ${d?.productName} type=${d?.type}")
                // つなぎ直しを試みる
                runCatching { am.setCommunicationDevice(dev) }
            }
        }
        am.addOnCommunicationDeviceChangedListener(context.mainExecutor, listener)
        deviceListener = listener
        update { it.copy(message =
            if (replay) "録音をヘッドセットに流しています（通話の相手にはこのように聞こえます）"
            else if (musicOn) "音楽を流しています。途切れや割れがないか聞いてください。声の大きさを確かめる時は「音楽を止めて話す」を押してください"
            else "マイクだけのテストです。ふだんの声で話してください（相手に届く声の大きさに近い録音になります）") }

        val song = if (replay) loadWav(micFile(context)) else loadSong(context)
        val startAt = SystemClock.elapsedRealtime()
        playThread = Thread({ playLoop(song) }, "HeadsetTestPlay").apply { start() }
        recThread = if (replay) null else Thread({ recordLoop(context, startAt) }, "HeadsetTestRec").apply { start() }
        playThread?.join()
        recThread?.join()
        cleanup(context, am)
    }

    private fun playLoop(song: ShortArray) {
        val min = AudioTrack.getMinBufferSize(RATE, AudioFormat.CHANNEL_OUT_MONO, AudioFormat.ENCODING_PCM_16BIT)
        val track = AudioTrack.Builder()
            .setAudioAttributes(AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_VOICE_COMMUNICATION)
                .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build())
            .setAudioFormat(AudioFormat.Builder().setSampleRate(RATE)
                .setChannelMask(AudioFormat.CHANNEL_OUT_MONO).setEncoding(AudioFormat.ENCODING_PCM_16BIT).build())
            .setBufferSizeInBytes(maxOf(min, FRAME * 2 * 4))
            .setTransferMode(AudioTrack.MODE_STREAM)
            .build()
        try {
            track.play()
            var pos = 0
            var lastUnderrun = 0
            val buf = ShortArray(FRAME)
            while (running) {
                // 止めている間も無音を書き続けて、通話用の接続（SCO）は保つ
                if (replay) {
                    // 聞き返しは1回だけ流して終わる
                    if (pos >= song.size) { Thread.sleep(300); running = false; break }
                    for (i in 0 until FRAME) buf[i] = if (pos < song.size) song[pos++] else 0
                } else if (musicOn) for (i in 0 until FRAME) { buf[i] = song[pos]; pos = (pos + 1) % song.size }
                else buf.fill(0)
                track.write(buf, 0, FRAME)
                val u = track.underrunCount
                if (u > lastUnderrun) {
                    // 始まった直後の数回は準備中なので数えない
                    if (lastUnderrun > 0 || u > 2) update { it.copy(musicGaps = it.musicGaps + (u - lastUnderrun)) }
                    lastUnderrun = u
                }
            }
        } catch (e: Exception) {
            Log.e(TAG, "play failed", e)
        } finally {
            runCatching { track.stop() }
            track.release()
        }
    }

    @android.annotation.SuppressLint("MissingPermission")   // マイクの許可は SIP の待ち受けで取得済み
    private fun recordLoop(context: Context, startAt: Long) {
        val min = AudioRecord.getMinBufferSize(RATE, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT)
        val rec = runCatching {
            AudioRecord(MediaRecorder.AudioSource.VOICE_COMMUNICATION, RATE,
                AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT, maxOf(min, FRAME * 2 * 4))
        }.getOrNull()
        if (rec == null || rec.state != AudioRecord.STATE_INITIALIZED) {
            update { it.copy(message = "マイクを開けませんでした（マイクの許可を確認してください）") }
            rec?.release()
            running = false
            return
        }
        val out = ByteArrayOutputStream()
        val buf = ShortArray(FRAME)
        val bytes = ByteBuffer.allocate(FRAME * 2).order(ByteOrder.LITTLE_ENDIAN)
        var lastRead = SystemClock.elapsedRealtime()
        var zeroFrames = 0
        var lastUi = 0L
        var peak = 0
        var clipCount = 0
        try {
            rec.startRecording()
            while (running) {
                val n = rec.read(buf, 0, FRAME)
                if (n <= 0) continue
                val now = SystemClock.elapsedRealtime()
                // 20ms ずつ届くはずが 200ms 以上止まった、または完全な無音が 0.2 秒続いた（接続が切れると 0 が来る）
                var allZero = true
                val gain = MicGain.factor          // スライダーを動かすとすぐ効く
                for (i in 0 until n) {
                    if (buf[i].toInt() != 0) allZero = false
                    var v = (buf[i] * gain).toInt()
                    if (v > 32767 || v < -32768) { clipCount++; v = v.coerceIn(-32768, 32767) }
                    buf[i] = v.toShort()
                    val a = abs(v); if (a > peak) peak = a
                }
                val stalled = now - lastRead > 200 && now - startAt > 1000
                zeroFrames = if (allZero) zeroFrames + 1 else 0
                if (stalled || zeroFrames == 10) update { it.copy(micGaps = it.micGaps + 1) }
                lastRead = now
                bytes.clear(); for (i in 0 until n) bytes.putShort(buf[i])
                out.write(bytes.array(), 0, n * 2)
                if (now - lastUi >= 200) {
                    val sec = ((now - startAt) / 1000).toInt()
                    val clip = clipCount > 0
                    update { it.copy(elapsedSec = sec, micLevel = (peak / 32767f).coerceIn(0f, 1f), clipped = clip) }
                    peak = 0
                    clipCount = 0
                    lastUi = now
                    if (sec >= MAX_SECONDS) running = false
                }
            }
        } catch (e: Exception) {
            Log.e(TAG, "record failed", e)
        } finally {
            runCatching { rec.stop() }
            rec.release()
        }
        val data = out.toByteArray()
        if (data.isNotEmpty()) {
            val pcm = ShortArray(data.size / 2)
            ByteBuffer.wrap(data).order(ByteOrder.LITTLE_ENDIAN).asShortBuffer().get(pcm)
            HoldMusic.writeWav(micFile(context), pcm)
            lastVoiceDb = voiceLevelDb(pcm)
        }
    }

    private fun cleanup(context: Context, am: AudioManager) {
        deviceListener?.let { runCatching { am.removeOnCommunicationDeviceChangedListener(it) } }
        deviceListener = null
        runCatching { am.clearCommunicationDevice() }
        am.mode = AudioManager.MODE_NORMAL
        main.post { runCatching { com.radikkoplayer.playback.PlaybackManager.getInstance(context).resumeAfterCall() } }
        val s = _state.value
        if (replay) {
            replay = false
            update { it.copy(running = false, replaying = false, micLevel = 0f) }
            return
        }
        val verdict = if (!s.musicOn) voiceVerdict(lastVoiceDb).let { if (it.isNotBlank()) System.lineSeparator() + it else "" } else ""
        val result = if (s.elapsedSec == 0) s.message
            else if (s.musicGaps + s.micGaps + s.linkLost == 0) "テスト終了（${s.elapsedSec}秒）: 途切れは見つかりませんでした。録音を聞いて声の聞こえ方も確かめてください"
            else "テスト終了（${s.elapsedSec}秒）: 途切れがありました。録音を聞いて確かめてください"
        val resultWithLevel = result + verdict
        update { it.copy(running = false, micLevel = 0f, hasRecording = micFile(context).exists(), message = resultWithLevel) }
        Log.i(TAG, "finished: ${_state.value}")
    }

    fun stop() { running = false }

    /** 画面を開いた時: 前に録音したものがあれば聞き返せるようにする */
    fun refresh(context: Context) {
        if (!running) update { it.copy(hasRecording = micFile(context).exists()) }
    }

    // 録音した声の大きさ（話している部分の平均, dBFS）。メーターは一瞬の最大値なので、聞いた感じの大きさはこちらで判断する
    @Volatile private var lastVoiceDb: Double? = null

    private fun voiceLevelDb(pcm: ShortArray): Double? {
        val f = RATE / 20                      // 50ms ごとの音の強さ
        val rms = (0 until pcm.size / f).map { k ->
            var sum = 0.0
            for (i in k * f until (k + 1) * f) { val v = pcm[i] / 32768.0; sum += v * v }
            kotlin.math.sqrt(sum / f)
        }
        if (rms.size < 20) return null
        // 大きい方から3割を「話している所」とみなす
        val voiced = rms.sortedDescending().take(rms.size * 3 / 10).filter { it > 1e-4 }
        if (voiced.isEmpty()) return null
        val mean = kotlin.math.sqrt(voiced.sumOf { it * it } / voiced.size)
        return 20 * kotlin.math.log10(mean)
    }

    private fun voiceVerdict(db: Double?): String = when {
        db == null -> ""
        db < -30 -> "声の大きさ %.0fdB: 小さめです。送話音量を上げてください".format(db)
        db < -24 -> "声の大きさ %.0fdB: やや小さめ（+3〜6dB 上げると聞きやすくなります）".format(db)
        db <= -14 -> "声の大きさ %.0fdB: ちょうどいい大きさです".format(db)
        else -> "声の大きさ %.0fdB: 大きめです。割れやすいので少し下げてください".format(db)
    }

    /** テスト中に音楽を止める／流す */
    fun setMusic(on: Boolean) {
        musicOn = on
        update { it.copy(musicOn = on, message =
            if (on) "音楽を流しています。途切れや割れがないか聞いてください"
            else "音楽を止めました。ふだんの声で話してください（相手に届く声の大きさに近い録音になります）") }
    }

    /** 録音をタブレットのスピーカーで聞く（もう一度押すと止める） */
    fun togglePlayback(context: Context) {
        if (stopPlayback()) return
        val f = micFile(context)
        if (!f.exists()) return
        val am = context.getSystemService(AudioManager::class.java)
        playback = android.media.MediaPlayer().apply {
            setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).build())
            // ヘッドセットがつながっていると普通は Bluetooth へ流れてしまうので、タブレットのスピーカーに出す
            am.getDevices(AudioManager.GET_DEVICES_OUTPUTS)
                .firstOrNull { it.type == AudioDeviceInfo.TYPE_BUILTIN_SPEAKER }
                ?.let { setPreferredDevice(it) }
            setDataSource(f.absolutePath)
            setOnCompletionListener { stopPlayback() }
            prepare()
            start()
        }
        update { it.copy(playingBack = true) }
    }

    fun stopPlayback(): Boolean {
        val p = playback ?: return false
        runCatching { p.stop() }
        p.release()
        playback = null
        update { it.copy(playingBack = false) }
        return true
    }
}

/** SIP 設定画面の「ヘッドセットの通話テスト」欄 */
@Composable
internal fun HeadsetCallTestSettings() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val s by HeadsetCallTest.state.collectAsState()
    var songName by remember { mutableStateOf(HeadsetCallTest.songName(context)) }
    var importing by remember { mutableStateOf(false) }
    var gainDb by remember { mutableStateOf(MicGain.load(context)) }
    val picker = androidx.activity.compose.rememberLauncherForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        val name = context.contentResolver.query(uri, arrayOf(android.provider.OpenableColumns.DISPLAY_NAME), null, null, null)
            ?.use { c -> if (c.moveToFirst()) c.getString(0) else null } ?: "選んだ曲"
        importing = true
        scope.launch {
            val ok = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { HeadsetCallTest.importSong(context, uri, name) }
            importing = false
            songName = HeadsetCallTest.songName(context)
            if (!ok) android.widget.Toast.makeText(context, "この曲は読み込めませんでした", android.widget.Toast.LENGTH_LONG).show()
        }
    }
    DisposableEffect(Unit) {
        HeadsetCallTest.refresh(context)
        onDispose { HeadsetCallTest.stop(); HeadsetCallTest.stopPlayback() }
    }

    Column(
        Modifier.fillMaxWidth().background(Color(0xFF16131C), RoundedCornerShape(16.dp)).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Text("ヘッドセットの通話テスト", color = Color(0xFFFFCC99), fontSize = 20.sp)
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            if (s.replaying) {
                // 聞き返し中はテストのボタンを出さない
            } else if (s.running) {
                Button(onClick = { HeadsetCallTest.stop() },
                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFCC6666))) { Text("■ テストを止める") }
            } else {
                Button(onClick = { HeadsetCallTest.start(context, withMusic = true) },
                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF6699CC))) { Text("▶ 聞くテスト（音楽あり）") }
                Button(onClick = { HeadsetCallTest.start(context, withMusic = false) },
                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF6699CC))) { Text("🎤 マイクだけのテスト") }
            }
            if (s.running && !s.replaying) Button(onClick = { HeadsetCallTest.setMusic(!s.musicOn) },
                colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF443B4F))) {
                Text(if (s.musicOn) "🎤 音楽を止めて話す" else "🎵 音楽を流す")
            }
            if (s.replaying) Button(onClick = { HeadsetCallTest.stop() },
                colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFCC6666))) { Text("■ 聞くのを止める") }
            Button(onClick = { HeadsetCallTest.start(context, replayRecording = true) }, enabled = !s.running && s.hasRecording,
                colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF443B4F))) {
                Text("🎧 録音をヘッドセットで聞く")
            }
            Button(onClick = { HeadsetCallTest.togglePlayback(context) }, enabled = !s.running && s.hasRecording,
                colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF443B4F))) {
                Text(if (s.playingBack) "■ 止める" else "🔊 スピーカーで聞く")
            }
        }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Text("流す曲: " + when { importing -> "読み込み中…"; songName.isBlank() -> "1つ目の回線の保留音"; else -> songName },
                color = Color(0xFF99CCFF), modifier = Modifier.widthIn(max = 420.dp), maxLines = 1)
            Button(onClick = { picker.launch(arrayOf("audio/*")) }, enabled = !importing && !s.running,
                colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF443B4F))) { Text("曲を選ぶ") }
        }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Text("送話音量（マイク）", color = Color.White, fontSize = 18.sp)
            Slider(
                value = gainDb.toFloat(),
                onValueChange = { v -> val d = v.toInt(); if (d != gainDb) { gainDb = d; MicGain.set(context, d) } },
                valueRange = MicGain.MIN_DB.toFloat()..MicGain.MAX_DB.toFloat(),
                steps = MicGain.MAX_DB - MicGain.MIN_DB - 1,
                modifier = Modifier.width(360.dp)
            )
            Text((if (gainDb > 0) "+" else "") + "${gainDb}dB", color = Color(0xFF99CCFF), fontSize = 18.sp,
                modifier = Modifier.width(70.dp))
            if (gainDb != 0) TextButton(onClick = { gainDb = 0; MicGain.set(context, 0) }) { Text("元に戻す") }
        }
        if (s.running || s.elapsedSec > 0) {
            val m = s.elapsedSec / 60; val sec = s.elapsedSec % 60
            Text("ヘッドセット: ${s.device.ifBlank { "?" }}　経過 %d:%02d".format(m, sec), color = Color.White, fontSize = 18.sp)
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Text("マイク", color = Color.White)
                LinearProgressIndicator(progress = { s.micLevel }, modifier = Modifier.width(300.dp).height(12.dp),
                    color = if (s.clipped) Color(0xFFFF7766) else Color(0xFF99FF99), trackColor = Color(0xFF443B4F))
                if (s.running && s.clipped) Text("音が割れています（送話音量を下げてください）", color = Color(0xFFFF7766))
            }
            val gapColor = { n: Int -> if (n == 0) Color(0xFF99FF99) else Color(0xFFFF7766) }
            Row(horizontalArrangement = Arrangement.spacedBy(24.dp)) {
                Text("音楽の途切れ: ${s.musicGaps}回", color = gapColor(s.musicGaps), fontSize = 18.sp)
                Text("マイクの途切れ: ${s.micGaps}回", color = gapColor(s.micGaps), fontSize = 18.sp)
                Text("接続切れ: ${s.linkLost}回", color = gapColor(s.linkLost), fontSize = 18.sp)
            }
        }
        if (s.message.isNotBlank()) Text(s.message, color = Color(0xFFFFCC99), fontSize = 16.sp)
        Text("電話をかけずに、通話と同じ方式でヘッドセットにつないで試します（最長5分、その間の声を録音します）。" +
            "音楽が鳴っている間はヘッドセットのエコーキャンセルでマイクが小さくなるので、声の大きさは「音楽を止めて話す」で確かめてください。" +
            "タブレットから離れたり別の部屋へ移ったりして、途切れないか確かめてください。" +
            "音楽(MP3)の再生で途切れなくても、通話は電波の影響を受けやすいので、こちらで確かめてください。" +
            "録音は相手に聞こえる声に近い音です。" +
            "声が小さい時は送話音量を上げます（テスト中に動かすとすぐ効き、通話にも同じだけかかります）。" +
            "上げすぎると周りの雑音も大きくなり、大声で割れます。メーターが赤くなったら下げてください。",
            color = Color.Gray, fontSize = 13.sp)
    }
}
