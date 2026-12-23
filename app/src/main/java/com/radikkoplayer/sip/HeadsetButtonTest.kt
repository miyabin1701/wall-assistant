package com.radikkoplayer.sip

import android.content.Context
import android.content.Intent
import android.media.AudioAttributes
import android.media.AudioDeviceInfo
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioTrack
import android.media.session.MediaSession
import android.media.session.PlaybackState
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.telecom.DisconnectCause
import android.util.Log
import android.view.KeyEvent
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
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

// 擬似着信のチャンネル番号（PJSIP の回線番号と重ならない値）
internal const val BUTTON_TEST_CHANNEL = -2

/**
 * ヘッドセットのボタンテスト（電話をかけずに確かめる）
 * - 擬似着信: 本物の着信と同じ Telecom の経路で鳴らし、受話・切断の信号が届くかを見る。
 *   受話ボタンの信号は着信中にしか来ないので、ボタンの確認はこちらが本命。
 * - 待機中のボタンを見る: 再生・曲送り・音量のように、通話外でも届く信号を時刻つきで並べる。
 *   ヘッドセットの中で処理されるボタン（ミュートなど）は届かない。
 */
object HeadsetButtonTest {
    private const val TAG = "HeadsetButtonTest"
    private const val STEP_SECONDS = 30           // 受話・切断それぞれの待ち時間
    private const val MONITOR_SECONDS = 120       // 待機中の表示は2分で自動で止める
    private const val RATE = 16000
    private const val MAX_LOG = 12

    enum class Phase { IDLE, WAIT_ANSWER, WAIT_HANGUP, MONITOR }

    data class State(
        val phase: Phase = Phase.IDLE,
        val device: String = "",
        val hfp: Boolean = false,                 // 通話用の接続（HFP）があるか
        val a2dp: Boolean = false,                // 音楽用の接続（A2DP）があるか
        val remaining: Int = 0,
        val answer: String = "",                  // 受話の結果
        val hangup: String = "",                  // 切断の結果
        val log: List<String> = emptyList(),
        val message: String = ""
    )

    private val _state = MutableStateFlow(State())
    val state = _state.asStateFlow()

    val busy: Boolean get() = _state.value.phase != Phase.IDLE

    private val main = Handler(Looper.getMainLooper())
    private var appContext: Context? = null
    private var connection: ButtonTestConnection? = null
    private var stepEndsAt = 0L
    private var ringAsked = false

    // 待機中の表示
    private var session: MediaSession? = null
    @Volatile private var monitoring = false

    private fun update(f: (State) -> State) { _state.value = f(_state.value) }

    private fun time() = SimpleDateFormat("HH:mm:ss", Locale.JAPAN).format(Date())

    private fun log(line: String) {
        Log.i(TAG, line)
        update { it.copy(log = (listOf("${time()}  $line") + it.log).take(MAX_LOG)) }
    }

    /** 接続の状態を読み直す */
    fun refresh(context: Context) {
        val am = context.getSystemService(AudioManager::class.java)
        val sco = am.availableCommunicationDevices.firstOrNull { it.type == AudioDeviceInfo.TYPE_BLUETOOTH_SCO }
        val a2dp = am.getDevices(AudioManager.GET_DEVICES_OUTPUTS).firstOrNull { it.type == AudioDeviceInfo.TYPE_BLUETOOTH_A2DP }
        update { it.copy(device = (sco ?: a2dp)?.productName?.toString().orEmpty(), hfp = sco != null, a2dp = a2dp != null) }
    }

    private fun canStart(context: Context): Boolean {
        val message = when {
            busy -> return false
            SipManager.channels.value.any { it.status != "IDLE" } -> "通話中はテストできません"
            HeadsetCallTest.state.value.running -> "通話テストを止めてから試してください"
            else -> ""
        }
        update { it.copy(message = message) }
        return message.isEmpty()
    }

    private fun pausePlayback(context: Context) {
        runCatching { com.radikkoplayer.playback.PlaybackManager.getInstance(context).pauseForCall() }
    }

    private fun resumePlayback(context: Context) {
        main.post { runCatching { com.radikkoplayer.playback.PlaybackManager.getInstance(context).resumeAfterCall() } }
    }

    // ---- 擬似着信 ----

    fun startCallTest(context: Context) {
        if (!canStart(context)) return
        val app = context.applicationContext
        refresh(app)
        if (!_state.value.hfp) {
            update { it.copy(message = "ヘッドセットに通話用の接続がありません（先にタブレットとペアリングして接続してください）") }
            return
        }
        appContext = app
        ringAsked = false
        pausePlayback(app)
        stepEndsAt = SystemClock.elapsedRealtime() + STEP_SECONDS * 1000L
        update { it.copy(phase = Phase.WAIT_ANSWER, remaining = STEP_SECONDS, answer = "", hangup = "", log = emptyList(),
            message = "着信音が聞こえたら、受話ボタンを押してください") }
        log("擬似着信を開始")
        SipTelecomBridge.reportButtonTest(app)
        main.post(tick)
    }

    private val tick = object : Runnable {
        override fun run() {
            val s = _state.value
            if (s.phase != Phase.WAIT_ANSWER && s.phase != Phase.WAIT_HANGUP) return
            // 本物の着信を優先する
            if (SipManager.channels.value.any { it.status != "IDLE" }) {
                endCall("本物の着信があったので中止しました", DisconnectCause.LOCAL); return
            }
            val left = ((stepEndsAt - SystemClock.elapsedRealtime() + 999) / 1000).toInt()
            if (left <= 0) {
                if (s.phase == Phase.WAIT_ANSWER) {
                    val text = if (connection == null) "着信を作れませんでした" else "受話の信号が届きませんでした"
                    update { it.copy(answer = "届かず") }
                    log(text)
                    endCall("$text。別のボタンや押し方を試してください", DisconnectCause.MISSED)
                } else {
                    update { it.copy(hangup = "届かず") }
                    log("切断の信号が届きませんでした")
                    endCall("受話は確認できました。切断の信号は届きませんでした", DisconnectCause.LOCAL)
                }
                return
            }
            update { it.copy(remaining = left) }
            main.postDelayed(this, 500)
        }
    }

    internal fun attach(c: ButtonTestConnection) {
        connection = c
        log("着信を受け付けました")
    }

    internal fun onRingUi() {
        val app = appContext ?: return
        if (ringAsked) return
        ringAsked = true
        CallRinger.startTest(app, BUTTON_TEST_CHANNEL)
        log("ヘッドセットで着信音を鳴らしています")
    }

    internal fun onAnswerSignal() {
        if (_state.value.phase != Phase.WAIT_ANSWER) return
        CallRinger.stop(BUTTON_TEST_CHANNEL)
        stepEndsAt = SystemClock.elapsedRealtime() + STEP_SECONDS * 1000L
        val at = time()
        update { it.copy(phase = Phase.WAIT_HANGUP, remaining = STEP_SECONDS, answer = "OK（$at）",
            message = "受話の信号が届きました。次に切断ボタンを押してください") }
        log("受話の信号を受信")
    }

    internal fun onRejectSignal() {
        update { it.copy(answer = "拒否の信号") }
        log("拒否の信号を受信")
        endCall("受話ではなく拒否の信号が届きました（長押しになったかもしれません）", null)
    }

    internal fun onHangupSignal() {
        val at = time()
        val phase = _state.value.phase
        if (phase == Phase.WAIT_ANSWER) {
            update { it.copy(answer = "切断の信号") }
            log("着信中に切断の信号を受信")
            endCall("受話ではなく切断の信号が届きました", null)
            return
        }
        if (phase != Phase.WAIT_HANGUP) return
        update { it.copy(hangup = "OK（$at）") }
        log("切断の信号を受信")
        endCall("受話・切断とも確認できました", null)
    }

    internal fun onOtherSignal(name: String) = log("${name}の信号を受信")

    /** @param cause null なら Telecom 側の操作で終わる時（Connection は LOCAL で閉じる） */
    private fun endCall(message: String, cause: Int?) {
        main.removeCallbacks(tick)
        CallRinger.stop(BUTTON_TEST_CHANNEL)
        connection?.let {
            it.setDisconnected(DisconnectCause(cause ?: DisconnectCause.LOCAL))
            it.destroy()
        }
        connection = null
        update { it.copy(phase = Phase.IDLE, remaining = 0, message = message) }
        appContext?.let(::resumePlayback)
        appContext = null
    }

    // ---- 待機中のボタン ----

    fun startMonitor(context: Context) {
        if (!canStart(context)) return
        val app = context.applicationContext
        refresh(app)
        if (_state.value.device.isBlank()) {
            update { it.copy(message = "Bluetooth ヘッドセットがつながっていません") }
            return
        }
        appContext = app
        pausePlayback(app)
        monitoring = true
        update { it.copy(phase = Phase.MONITOR, remaining = MONITOR_SECONDS, answer = "", hangup = "", log = emptyList(),
            message = "ヘッドセットのボタンを1つずつ押してください") }
        session = MediaSession(app, TAG).apply {
            setCallback(object : MediaSession.Callback() {
                override fun onMediaButtonEvent(intent: Intent): Boolean {
                    keyEvent(intent)?.let { if (it.action == KeyEvent.ACTION_DOWN && it.repeatCount == 0) log(keyName(it.keyCode)) }
                    return true
                }
            }, main)
            setPlaybackState(PlaybackState.Builder()
                .setActions(PlaybackState.ACTION_PLAY_PAUSE or PlaybackState.ACTION_PLAY or PlaybackState.ACTION_PAUSE or
                    PlaybackState.ACTION_SKIP_TO_NEXT or PlaybackState.ACTION_SKIP_TO_PREVIOUS or PlaybackState.ACTION_STOP)
                .setState(PlaybackState.STATE_PLAYING, 0, 1f)
                .build())
            isActive = true
        }
        Thread({ monitorLoop(app) }, "HeadsetButtonTest").start()
    }

    @Suppress("DEPRECATION")   // 新しい書き方は API 33 から
    private fun keyEvent(intent: Intent): KeyEvent? = intent.getParcelableExtra(Intent.EXTRA_KEY_EVENT)

    private fun keyName(code: Int) = when (code) {
        KeyEvent.KEYCODE_HEADSETHOOK -> "フックボタン（受話ボタン）"
        KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE -> "再生／一時停止"
        KeyEvent.KEYCODE_MEDIA_PLAY -> "再生"
        KeyEvent.KEYCODE_MEDIA_PAUSE -> "一時停止"
        KeyEvent.KEYCODE_MEDIA_NEXT -> "次の曲"
        KeyEvent.KEYCODE_MEDIA_PREVIOUS -> "前の曲"
        KeyEvent.KEYCODE_MEDIA_STOP -> "停止"
        else -> KeyEvent.keyCodeToString(code)
    }

    // Android はいま音を出しているアプリへボタンを送るので、無音を流し続ける
    private fun monitorLoop(context: Context) {
        val am = context.getSystemService(AudioManager::class.java)
        val min = AudioTrack.getMinBufferSize(RATE, AudioFormat.CHANNEL_OUT_MONO, AudioFormat.ENCODING_PCM_16BIT)
        val track = AudioTrack.Builder()
            .setAudioAttributes(AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_MEDIA)
                .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC).build())
            .setAudioFormat(AudioFormat.Builder().setSampleRate(RATE)
                .setChannelMask(AudioFormat.CHANNEL_OUT_MONO).setEncoding(AudioFormat.ENCODING_PCM_16BIT).build())
            .setBufferSizeInBytes(min)
            .setTransferMode(AudioTrack.MODE_STREAM)
            .build()
        val silence = ShortArray(RATE / 50)
        val endsAt = SystemClock.elapsedRealtime() + MONITOR_SECONDS * 1000L
        var volume = am.getStreamVolume(AudioManager.STREAM_MUSIC)
        var lastLeft = MONITOR_SECONDS
        try {
            track.play()
            while (monitoring) {
                track.write(silence, 0, silence.size)
                val v = am.getStreamVolume(AudioManager.STREAM_MUSIC)
                if (v != volume) {
                    log(if (v > volume) "音量を上げた（$volume → $v）" else "音量を下げた（$volume → $v）")
                    volume = v
                }
                val left = ((endsAt - SystemClock.elapsedRealtime()) / 1000).toInt()
                if (left != lastLeft) { lastLeft = left; update { it.copy(remaining = left.coerceAtLeast(0)) } }
                if (left < 0) monitoring = false
            }
        } catch (e: Exception) {
            Log.e(TAG, "monitor failed", e)
        } finally {
            runCatching { track.stop() }
            track.release()
        }
        main.post {
            session?.let { it.isActive = false; it.release() }
            session = null
            update { it.copy(phase = Phase.IDLE, remaining = 0,
                message = if (it.log.isEmpty()) "ボタンの信号は届きませんでした（通話中だけ働くボタンは、擬似着信で確かめてください）"
                          else "待機中のボタンの表示を終えました") }
            appContext?.let(::resumePlayback)
            appContext = null
        }
    }

    /** 動いているテストを止める */
    fun stop() {
        monitoring = false
        val s = _state.value
        if (s.phase == Phase.WAIT_ANSWER || s.phase == Phase.WAIT_HANGUP) endCall("テストを止めました", DisconnectCause.LOCAL)
    }
}

/** 擬似着信の Connection: 音声の出力先は本物の着信と同じ処理を使い、ボタンの信号はテストへ渡す */
internal class ButtonTestConnection : SipTelecomConnection(BUTTON_TEST_CHANNEL) {
    override fun onShowIncomingCallUi() = HeadsetButtonTest.onRingUi()

    override fun onAnswer() {
        setActive()
        HeadsetButtonTest.onAnswerSignal()
    }

    override fun onReject() = HeadsetButtonTest.onRejectSignal()
    override fun onDisconnect() = HeadsetButtonTest.onHangupSignal()
    override fun onHold() = HeadsetButtonTest.onOtherSignal("保留")
    override fun onUnhold() = HeadsetButtonTest.onOtherSignal("保留解除")
}

/** SIP 設定画面の「ヘッドセットのボタンテスト」欄 */
@Composable
internal fun HeadsetButtonTestSettings() {
    val context = LocalContext.current
    val s by HeadsetButtonTest.state.collectAsState()
    val callTest by HeadsetCallTest.state.collectAsState()
    DisposableEffect(Unit) {
        HeadsetButtonTest.refresh(context)
        onDispose { HeadsetButtonTest.stop() }
    }
    val running = s.phase != HeadsetButtonTest.Phase.IDLE
    val okColor = { ok: Boolean -> if (ok) Color(0xFF99FF99) else Color(0xFFFF7766) }

    Column(
        Modifier.fillMaxWidth().background(Color(0xFF16131C), RoundedCornerShape(16.dp)).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Text("ヘッドセットのボタンテスト", color = Color(0xFFFFCC99), fontSize = 20.sp)
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            if (running) {
                Button(onClick = { HeadsetButtonTest.stop() },
                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFCC6666))) { Text("■ テストを止める") }
            } else {
                Button(onClick = { HeadsetButtonTest.startCallTest(context) }, enabled = !callTest.running,
                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF6699CC))) { Text("📞 擬似着信で確かめる") }
                Button(onClick = { HeadsetButtonTest.startMonitor(context) }, enabled = !callTest.running,
                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF443B4F))) { Text("🎚 待機中のボタンを見る") }
                Button(onClick = { HeadsetButtonTest.refresh(context) },
                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF443B4F))) { Text("接続を読み直す") }
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(24.dp)) {
            Text("ヘッドセット: ${s.device.ifBlank { "なし" }}", color = Color.White, fontSize = 18.sp)
            Text("通話用: " + if (s.hfp) "接続" else "なし", color = okColor(s.hfp), fontSize = 18.sp)
            Text("音楽用: " + if (s.a2dp) "接続" else "なし", color = okColor(s.a2dp), fontSize = 18.sp)
        }
        if (s.answer.isNotBlank() || s.phase == HeadsetButtonTest.Phase.WAIT_ANSWER || s.phase == HeadsetButtonTest.Phase.WAIT_HANGUP) {
            Row(horizontalArrangement = Arrangement.spacedBy(24.dp)) {
                Text("受話: " + s.answer.ifBlank { "待っています" },
                    color = if (s.answer.isBlank()) Color.White else okColor(s.answer.startsWith("OK")), fontSize = 18.sp)
                Text("切断: " + s.hangup.ifBlank { if (s.phase == HeadsetButtonTest.Phase.WAIT_HANGUP) "待っています" else "-" },
                    color = if (s.hangup.isBlank()) Color.White else okColor(s.hangup.startsWith("OK")), fontSize = 18.sp)
            }
        }
        if (running) Text("残り ${s.remaining}秒", color = Color(0xFF99CCFF), fontSize = 18.sp)
        if (s.phase == HeadsetButtonTest.Phase.WAIT_ANSWER) RingVolumeSlider(Color(0xFFFFCC66))
        if (s.message.isNotBlank()) Text(s.message, color = Color(0xFFFFCC99), fontSize = 16.sp)
        s.log.forEach { Text(it, color = Color.White, fontSize = 14.sp) }
        Text("擬似着信は回線を使わず、本物の着信と同じ経路でヘッドセットを鳴らします。着信履歴には残りません。" +
            "ヘッドセットの着信音は、鳴っている間にヘッドセットの音量で調整します。本体の着信音は「着信音量」で変えられます。" +
            "受話ボタンの信号は着信中にしか届かないので、受話と切断はこちらで確かめてください。" +
            "「待機中のボタンを見る」は再生・曲送り・音量など、通話外でも届く信号だけを表示します（最長2分）。" +
            "ミュートのようにヘッドセットの中で処理されるボタンは表示されません。",
            color = Color.Gray, fontSize = 13.sp)
    }
}
