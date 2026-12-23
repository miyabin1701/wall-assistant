package com.radikkoplayer.security

import android.Manifest
import android.annotation.SuppressLint
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import android.util.Log
import com.radikkoplayer.App
import com.radikkoplayer.MainActivity
import com.radikkoplayer.data.weather.HomeAssistant
import com.radikkoplayer.remote.RemoteControl
import com.radikkoplayer.sip.SipManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * 防犯の見張り
 * - 照度センサーで暗い状態が続いたら見張り開始（明るくなったら止める）
 * - 見張り中はマイクを聞き、ガラスの割れる音などを検知したら
 *   録画・外部スピーカーで警報（小さく始めて止めなければ大きく）・HA への通知
 * - タブレットの場所を悟られないよう、見張り中・警報中も暗い時計を出しているだけにする（解除は秘密の操作か PC から）
 * - 通話中は見張らない（マイクを通話に譲る）
 */
object SecurityWatch {
    private const val TAG = "SecurityWatch"
    private const val RATE = 16_000
    private const val FRAME = 320            // 20ms
    private const val DARK_HOLD_MS = 30_000L // この時間暗いままなら見張り開始
    private const val COOLDOWN_MS = 30_000L
    private const val NOTIFY_ID = 300
    private const val CHANNEL = "security_quiet"

    data class Event(val time: Long, val db: Double, val file: String? = null)

    private val _lux = MutableStateFlow(-1f)
    val lux = _lux.asStateFlow()
    private val _armed = MutableStateFlow(false)       // 暗くて見張っている
    val armed = _armed.asStateFlow()
    private val _level = MutableStateFlow(GlassBreakDetector.Frame(-90.0, 0.0, -70.0))
    val level = _level.asStateFlow()                   // 設定画面のレベル表示用
    private val _alarm = MutableStateFlow(false)       // 警報中（解除待ち）
    val alarm = _alarm.asStateFlow()
    private val _lastEvent = MutableStateFlow<Event?>(null)
    val lastEvent = _lastEvent.asStateFlow()
    private val _settings = MutableStateFlow(SecuritySettings())
    val currentSettings = _settings.asStateFlow()       // 画面を暗くする表示用

    private val _lastTouch = MutableStateFlow(0L)
    val lastTouch = _lastTouch.asStateFlow()           // 最後に画面に触れた時刻（暗くした画面を一時的に戻す用）
    fun userTouched() { _lastTouch.value = System.currentTimeMillis() }

    private val _preview = MutableStateFlow(false)
    val preview = _preview.asStateFlow()               // 設定画面から暗い時計を試しに出す
    fun previewNightClock() {
        scope.launch { _preview.value = true; kotlinx.coroutines.delay(20_000); _preview.value = false }
    }

    /** 設定画面を開いている間は明るくても聞く（感度調整用） */
    @Volatile var monitorForSettings = false

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var appContext: Context? = null
    private var settings = SecuritySettings()
    private var sensorRegistered = false
    private var darkSince = 0L
    private var listenThread: Thread? = null
    @Volatile private var listening = false
    private var lastTrigger = 0L

    private val lightListener = object : SensorEventListener {
        override fun onSensorChanged(event: SensorEvent) {
            val v = event.values[0]
            _lux.value = v
            val now = System.currentTimeMillis()
            if (v <= settings.darkLux) {
                if (darkSince == 0L) darkSince = now
                if (!_armed.value && now - darkSince >= DARK_HOLD_MS) setArmed(true)
            } else {
                darkSince = 0L
                // ちらつきで切り替わらないよう、明るさが閾値の2倍を超えたら解除
                if (_armed.value && v > settings.darkLux * 2 + 1) setArmed(false)
            }
        }
        override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit
    }

    /** 設定に合わせて見張りを開始／停止（設定変更時・常駐サービス起動時に呼ぶ） */
    fun apply(context: Context) {
        val app = context.applicationContext
        appContext = app
        settings = SecuritySettings.load(app)
        _settings.value = settings
        val sm = app.getSystemService(SensorManager::class.java)
        if (settings.enabled && !sensorRegistered) {
            sm.getDefaultSensor(Sensor.TYPE_LIGHT)?.let {
                sm.registerListener(lightListener, it, SensorManager.SENSOR_DELAY_NORMAL)
                sensorRegistered = true
            } ?: Log.w(TAG, "no light sensor")
        } else if (!settings.enabled && sensorRegistered) {
            sm.unregisterListener(lightListener)
            sensorRegistered = false
            darkSince = 0L
            _armed.value = false
        }
        updateListening()
    }

    private fun setArmed(value: Boolean) {
        _armed.value = value
        Log.i(TAG, if (value) "dark -> armed" else "bright -> disarmed")
        updateListening()
    }

    /** マイクを聞くかどうかを決め直す */
    fun updateListening() {
        val ctx = appContext ?: return
        val inCall = SipManager.channels.value.any { it.status != "IDLE" }
        val want = !inCall && (monitorForSettings || (settings.enabled && _armed.value))
        if (want && !listening) startListening(ctx) else if (!want && listening) stopListening()
    }

    @SuppressLint("MissingPermission")
    private fun startListening(ctx: Context) {
        if (ctx.checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) return
        listening = true
        listenThread = Thread({
            val minBuf = AudioRecord.getMinBufferSize(RATE, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT)
            val rec = runCatching {
                AudioRecord(MediaRecorder.AudioSource.MIC, RATE, AudioFormat.CHANNEL_IN_MONO,
                    AudioFormat.ENCODING_PCM_16BIT, maxOf(minBuf, FRAME * 8))
            }.getOrNull()
            if (rec == null || rec.state != AudioRecord.STATE_INITIALIZED) { Log.w(TAG, "AudioRecord init failed"); listening = false; return@Thread }
            val detector = GlassBreakDetector(settings.sensitivityDb.toDouble())
            val buf = ShortArray(FRAME)
            var frames = 0
            rec.startRecording()
            Log.i(TAG, "listening")
            try {
                while (listening) {
                    val n = rec.read(buf, 0, FRAME)
                    if (n <= 0) continue
                    detector.sensitivityDb = settings.sensitivityDb.toDouble()
                    val (frame, hit) = detector.process(buf, n)
                    if (++frames % 10 == 0) _level.value = frame       // 0.2 秒ごとに表示へ
                    if (hit) {
                        Log.i(TAG, "impact detected db=%.1f hf=%.2f bg=%.1f".format(frame.db, frame.hf, frame.background))
                        if (settings.enabled && _armed.value) onDetected(frame.db)
                        else _lastEvent.value = Event(System.currentTimeMillis(), frame.db)   // 設定画面での試し
                    }
                }
            } finally {
                runCatching { rec.stop() }
                rec.release()
                Log.i(TAG, "stopped listening")
            }
        }, "SecurityListen").apply { start() }
    }

    private fun stopListening() {
        listening = false
        listenThread = null
    }

    /** 異常音を検知した */
    private fun onDetected(db: Double) {
        val now = System.currentTimeMillis()
        if (now - lastTrigger < COOLDOWN_MS) return
        lastTrigger = now
        trigger(db)
    }

    /** 検知時の動作（設定画面の「テスト」からも呼ぶ） */
    fun trigger(db: Double = 0.0) {
        val ctx = appContext ?: App.context
        val s = SecuritySettings.load(ctx)
        val event = Event(System.currentTimeMillis(), db)
        _lastEvent.value = event
        // 録画はマイクも使うので、その間は聞くのをやめる
        stopListening()
        SecurityRecorder.start(ctx, s.recordSeconds) { file ->
            _lastEvent.value = event.copy(file = file?.name)
            updateListening()
        }
        if (s.alarmEnabled) {
            _alarm.value = true
            AlarmPlayer.start(ctx, s, castUrl(ctx))
        }
        notify(ctx, s.alarmEnabled)
        scope.launch {
            val time = SimpleDateFormat("HH:mm:ss", Locale.JAPAN).format(Date(event.time))
            HomeAssistant.callService(ctx, "persistent_notification", "create", JSONObject()
                .put("title", "ウォールアシスタント: 異常音を検知")
                .put("message", "$time に異常音を検知しました。録画を開始しました。")
                .put("notification_id", "wall_assistant_security"))
        }
    }

    /** 警報を止める（タブレットの暗い時計での解除操作・PC から） */
    fun stopAlarm() {
        val ctx = appContext ?: App.context
        if (!_alarm.value) return
        _alarm.value = false
        AlarmPlayer.stop(ctx)
        ctx.getSystemService(NotificationManager::class.java).cancel(NOTIFY_ID)
        Log.i(TAG, "alarm stopped")
    }

    /** Google Home に渡す警報音の URL（PC 操作の窓口が配信する） */
    private fun castUrl(ctx: Context): String? {
        val base = RemoteControl.url(ctx)
        return if (base.startsWith("http")) base + "alarm.wav" else null
    }

    /**
     * 通知欄に記録だけ残す。画面を点けたり前に出したりはしない（光ると場所がばれる）。
     * 以前の全画面表示用チャンネル "security" は消して、目立たないチャンネルに置き換える
     */
    private fun notify(ctx: Context, alarm: Boolean) {
        val nm = ctx.getSystemService(NotificationManager::class.java)
        runCatching { nm.deleteNotificationChannel("security") }
        nm.createNotificationChannel(NotificationChannel(CHANNEL, "防犯の記録", NotificationManager.IMPORTANCE_MIN).apply {
            setSound(null, null)
            enableVibration(false)
            enableLights(false)
            setShowBadge(false)
        })
        val open = PendingIntent.getActivity(ctx, NOTIFY_ID,
            Intent(ctx, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        val n = Notification.Builder(ctx, CHANNEL)
            .setSmallIcon(android.R.drawable.ic_dialog_alert)
            .setContentTitle("異常音を検知しました")
            .setContentText(if (alarm) "録画中・警報中" else "録画しました")
            .setContentIntent(open)
            .setAutoCancel(!alarm)
            .build()
        runCatching { nm.notify(NOTIFY_ID, n) }
    }
}
