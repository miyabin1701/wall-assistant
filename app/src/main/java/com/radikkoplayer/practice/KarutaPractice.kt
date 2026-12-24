package com.radikkoplayer.practice

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import android.util.Log
import android.view.KeyEvent
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * 通常再生の「かるた練習」設定（百人一首の練習用）
 * - 払いで一時停止: 畳を払う音で一時停止（マイク）
 * - 再開: リモコン（Bluetooth リモートシャッター）・手拍子 2 回・決めた秒数で自動
 * - 曲間の待ち: 1 首読み終えてから次を読むまでの秒数
 * - 出だしを欠けさせない: 練習中は曲間・一時停止中も聞こえない音を流し、音の出口（アンプ・Bluetooth）を起こしておく
 */
data class KarutaSettings(
    val slapPause: Boolean = false,
    val sensitivityDb: Int = 25,
    val remote: Boolean = false,
    val clap: Boolean = false,
    val autoResume: Boolean = false,
    val autoResumeSec: Int = 15,
    val gapSec: Int = 0,
    val keepAlive: Boolean = false,
) {
    /** マイクを使う設定か */
    val usesMic: Boolean get() = slapPause || clap

    companion object {
        private const val PREFS = "karuta_practice"

        fun load(context: Context): KarutaSettings {
            val p = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            return KarutaSettings(
                slapPause = p.getBoolean("slap_pause", false),
                sensitivityDb = p.getInt("sensitivity_db", 25),
                remote = p.getBoolean("remote", false),
                clap = p.getBoolean("clap", false),
                autoResume = p.getBoolean("auto_resume", false),
                autoResumeSec = p.getInt("auto_resume_sec", 15),
                gapSec = p.getInt("gap_sec", 0),
                keepAlive = p.getBoolean("keep_alive", false),
            )
        }

        fun save(context: Context, s: KarutaSettings) {
            context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
                .putBoolean("slap_pause", s.slapPause)
                .putInt("sensitivity_db", s.sensitivityDb)
                .putBoolean("remote", s.remote)
                .putBoolean("clap", s.clap)
                .putBoolean("auto_resume", s.autoResume)
                .putInt("auto_resume_sec", s.autoResumeSec)
                .putInt("gap_sec", s.gapSec)
                .putBoolean("keep_alive", s.keepAlive)
                .apply()
        }
    }
}

/**
 * マイクで払い・手拍子を聞く（使う時だけ開く）。
 * 見つけたら taps に時刻（System.currentTimeMillis 基準）を流す
 */
object KarutaListener {
    private const val TAG = "KarutaListener"
    private const val RATE = 16_000

    private val _taps = MutableSharedFlow<Long>(extraBufferCapacity = 8)
    val taps: SharedFlow<Long> = _taps.asSharedFlow()

    /** 今の音の大きさ（dB）と背景（設定画面の表示用） */
    private val _level = MutableStateFlow<TapDetector.Frame?>(null)
    val level: StateFlow<TapDetector.Frame?> = _level.asStateFlow()

    @Volatile var sensitivityDb: Double = 25.0
    @Volatile private var running = false
    private var thread: Thread? = null
    private val users = mutableSetOf<String>()

    /** user ごとに聞き始める（全員が stop するまで聞き続ける） */
    @Synchronized
    fun start(context: Context, user: String) {
        users += user
        if (running) return
        if (context.checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            Log.w(TAG, "no RECORD_AUDIO permission")
            return
        }
        running = true
        thread = Thread({ listen() }, "KarutaListen").apply { start() }
    }

    @Synchronized
    fun stop(user: String) {
        users -= user
        if (users.isEmpty()) { running = false; thread = null; _level.value = null }
    }

    @SuppressLint("MissingPermission")
    private fun listen() {
        val detector = TapDetector(sensitivityDb, RATE)
        val frame = detector.frameSize
        val minBuf = AudioRecord.getMinBufferSize(RATE, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT)
        // VOICE_RECOGNITION は自動音量調整が掛からない端末が多く、叩いた音の形が崩れにくい
        val rec = runCatching {
            AudioRecord(MediaRecorder.AudioSource.VOICE_RECOGNITION, RATE, AudioFormat.CHANNEL_IN_MONO,
                AudioFormat.ENCODING_PCM_16BIT, maxOf(minBuf, frame * 16))
        }.getOrNull()
        if (rec == null || rec.state != AudioRecord.STATE_INITIALIZED) {
            Log.w(TAG, "AudioRecord init failed"); running = false; return
        }
        val buf = ShortArray(frame)
        var n = 0
        rec.startRecording()
        Log.i(TAG, "listening")
        try {
            while (running) {
                val got = rec.read(buf, 0, frame)
                if (got <= 0) continue
                detector.sensitivityDb = sensitivityDb
                val (f, hit) = detector.process(buf, got)
                if (++n % 10 == 0) _level.value = f
                if (hit != null) {
                    val wall = System.currentTimeMillis() - (detector.elapsedMs - hit)
                    Log.i(TAG, "tap db=%.1f bg=%.1f".format(f.db, f.background))
                    _taps.tryEmit(wall)
                }
            }
        } finally {
            runCatching { rec.stop() }
            rec.release()
            Log.i(TAG, "stopped listening")
        }
    }
}

/**
 * リモコン（Bluetooth リモートシャッター）のボタン。
 * シャッターリモコンは「音量を上げる」（iOS 用ボタンは Enter）を送ってくる。
 * handler が入っている間だけ MainActivity から渡し、音量は変えない
 */
object KarutaRemote {
    @Volatile var handler: (() -> Unit)? = null

    private val KEYS = setOf(
        KeyEvent.KEYCODE_VOLUME_UP, KeyEvent.KEYCODE_VOLUME_DOWN, KeyEvent.KEYCODE_ENTER,
        KeyEvent.KEYCODE_CAMERA, KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE, KeyEvent.KEYCODE_HEADSETHOOK,
    )

    /** 受け取ったら true（押した時に 1 回だけ動かし、離した時も握りつぶす） */
    fun dispatch(event: KeyEvent): Boolean {
        val h = handler ?: return false
        if (event.keyCode !in KEYS) return false
        if (event.action == KeyEvent.ACTION_DOWN && event.repeatCount == 0) h()
        return true
    }
}

/**
 * 聞こえない音（±2 の小さな揺れ、約 -84dB）を流し続けて、音の出口を起こしておく。
 * 無音が続くと Android の出力やタブレットのアンプ、Bluetooth スピーカーが休み、
 * 次に鳴らし始めた時に出だし（息の音・最初の子音）が欠けることがあるため。
 */
object SilenceKeeper {
    private const val TAG = "SilenceKeeper"
    private const val RATE = 48_000
    @Volatile private var running = false
    private var thread: Thread? = null

    @Synchronized
    fun start(device: android.media.AudioDeviceInfo?) {
        if (running) return
        running = true
        thread = Thread({
            val frame = RATE / 50   // 20ms
            val minBuf = android.media.AudioTrack.getMinBufferSize(RATE, AudioFormat.CHANNEL_OUT_MONO, AudioFormat.ENCODING_PCM_16BIT)
            val track = runCatching {
                android.media.AudioTrack.Builder()
                    .setAudioAttributes(
                        android.media.AudioAttributes.Builder()
                            .setUsage(android.media.AudioAttributes.USAGE_MEDIA)
                            .setContentType(android.media.AudioAttributes.CONTENT_TYPE_MUSIC)
                            .build()
                    )
                    .setAudioFormat(
                        AudioFormat.Builder().setSampleRate(RATE)
                            .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                            .setChannelMask(AudioFormat.CHANNEL_OUT_MONO).build()
                    )
                    .setBufferSizeInBytes(maxOf(minBuf, frame * 2 * 4))
                    .setTransferMode(android.media.AudioTrack.MODE_STREAM)
                    .build()
            }.getOrNull()
            if (track == null || track.state != android.media.AudioTrack.STATE_INITIALIZED) {
                Log.w(TAG, "AudioTrack init failed"); running = false; return@Thread
            }
            device?.let { track.preferredDevice = it }
            val buf = ShortArray(frame)
            val rnd = java.util.Random()
            track.play()
            Log.i(TAG, "keeping output awake (${device?.productName})")
            try {
                while (running) {
                    for (i in buf.indices) buf[i] = (rnd.nextInt(5) - 2).toShort()
                    track.write(buf, 0, buf.size)
                }
            } finally {
                runCatching { track.stop() }
                track.release()
                Log.i(TAG, "stopped")
            }
        }, "SilenceKeeper").apply { start() }
    }

    @Synchronized
    fun stop() { running = false; thread = null }
}
