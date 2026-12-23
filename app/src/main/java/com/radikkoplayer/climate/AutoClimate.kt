package com.radikkoplayer.climate

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.util.Log
import com.radikkoplayer.MainActivity
import com.radikkoplayer.data.weather.HomeAssistant
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * 室温を見て自動でエアコンを入れる（部屋ごと・冷房／暖房それぞれ 2 段階）
 * - 1段階目: 温度が越えた時に 1 回だけ入れる。自分で消したら、温度が戻って（ヒステリシス）また越えるまで入れない
 * - 2段階目（危険温度）: その間は、消されても resendMinutes ごとに入れ直す（犬・PC のため）
 * - 入れてから checkMinutes 後に温度が effectDegrees 以上近づいていなければ 1 回送り直し、それでもだめなら知らせる
 * 赤外線は送るだけでエアコンの状態は分からないので、効いたかは温度の変化で判断する
 */
object AutoClimate {
    private const val TAG = "AutoClimate"
    private const val POLL_MS = 60_000L
    private const val CHANNEL = "auto_climate"
    private const val CHANNEL_ALERT = "auto_climate_alert"
    private const val NOTIFY_BASE = 400

    /** 画面表示用の部屋の状態 */
    data class RoomStatus(
        val temp: Double? = null,
        val light: Double? = null,
        val text: String = "",
        val updatedAt: Long = 0L
    )

    data class LogEntry(val time: Long, val room: String, val text: String)

    private val _status = MutableStateFlow<Map<Int, RoomStatus>>(emptyMap())
    val status = _status.asStateFlow()
    private val _log = MutableStateFlow<List<LogEntry>>(emptyList())
    val log = _log.asStateFlow()

    /** 送った指示と、効いたかの確認の途中経過 */
    private class Sent(val action: AcAction, val stage: Int, var at: Long, val tempAtSend: Double, var retried: Boolean = false, var done: Boolean = false)

    /** 部屋ごとの動作中の状態（保存しない。アプリ再起動後は今の温度から決め直す） */
    private class Runtime {
        var coolArmed: Boolean? = null   // null = まだ温度を読んでいない
        var heatArmed: Boolean? = null
        val lastSendAt = mutableMapOf<AcAction, Long>()
        var sent: Sent? = null
    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private var job: Job? = null
    private val runtimes = mutableMapOf<Int, Runtime>()
    private var appContext: Context? = null

    /** 設定に合わせて開始／停止（常駐サービス起動時・設定変更時に呼ぶ） */
    fun apply(context: Context) {
        appContext = context.applicationContext
        val s = AutoClimateSettings.load(context)
        if (s.enabled && job?.isActive != true) {
            job = scope.launch {
                Log.i(TAG, "started")
                while (isActive) {
                    runCatching { tick() }.onFailure { Log.w(TAG, "tick failed: ${it.message}") }
                    delay(POLL_MS)
                }
            }
        } else if (!s.enabled && job != null) {
            job?.cancel(); job = null
            runtimes.clear()
            Log.i(TAG, "stopped")
        }
    }

    /** 今すぐ 1 回判断する（設定画面を開いた時など） */
    fun refreshNow() {
        if (job?.isActive == true) scope.launch { runCatching { tick() } }
        else scope.launch { runCatching { readOnly() } }
    }

    /** 設定画面のテスト・手動操作 */
    fun sendManual(index: Int, action: AcAction) {
        val ctx = appContext ?: return
        val s = AutoClimateSettings.load(ctx)
        val room = s.rooms.getOrNull(index) ?: return
        scope.launch {
            val ok = ClimateBackend.of(s.backend).send(ctx, room, action)
            addLog(room.name, "手動で${action.label}を送信" + if (ok) "" else "（送れませんでした）")
        }
    }

    /** 機能が OFF の時も、設定画面では温度を表示する */
    private suspend fun readOnly() {
        val ctx = appContext ?: return
        val s = AutoClimateSettings.load(ctx)
        val backend = ClimateBackend.of(s.backend)
        s.rooms.forEachIndexed { i, room ->
            val t = backend.temperature(ctx, room)
            val l = backend.light(ctx, room)
            setStatus(i, RoomStatus(t, l, if (t == null) "温度が読めません" else "", System.currentTimeMillis()))
        }
    }

    private suspend fun tick() {
        val ctx = appContext ?: return
        val s = AutoClimateSettings.load(ctx)
        if (!s.enabled) return
        val backend = ClimateBackend.of(s.backend)
        val now = System.currentTimeMillis()
        s.rooms.forEachIndexed { i, room ->
            val rt = runtimes.getOrPut(i) { Runtime() }
            if (!room.configured) {
                setStatus(i, RoomStatus(text = "未設定（温度センサーとスクリプトを選んでください）", updatedAt = now))
                return@forEachIndexed
            }
            val t = backend.temperature(ctx, room)
            val light = backend.light(ctx, room)
            if (t == null) {
                setStatus(i, RoomStatus(null, light, "温度が読めません（判断を見送り）", now))
                return@forEachIndexed
            }

            var text = "見張り中"
            // ---- 冷房 ----
            if (room.coolEnabled && room.coolScript.isNotBlank()) {
                // 起動直後はすでに暑くても 1段階目は入れない（自分で消していた場合に勝手に入れないため）
                if (rt.coolArmed == null) rt.coolArmed = t < room.cool1
                if (t < room.cool1 - s.hysteresis) rt.coolArmed = true
                when {
                    t >= room.cool2 && room.dangerActive(now) -> {
                        text = "危険温度（冷房）"
                        if (now - (rt.lastSendAt[AcAction.COOL] ?: 0L) >= s.resendMinutes * 60_000L) {
                            send(ctx, backend, i, room, rt, AcAction.COOL, 2, t,
                                "危険温度 %.1f℃（%.0f℃以上）。冷房を入れました".format(t, room.cool2))
                        }
                    }
                    t >= room.cool1 && rt.coolArmed == true && room.auto1 -> {
                        rt.coolArmed = false
                        send(ctx, backend, i, room, rt, AcAction.COOL, 1, t,
                            "%.1f℃（%.0f℃以上）になったので冷房を入れました".format(t, room.cool1))
                    }
                    t >= room.cool1 -> text = "暑い（1段階目は入れ済み・または自動OFF）"
                }
            }
            // ---- 暖房 ----
            if (room.heatEnabled && room.heatScript.isNotBlank()) {
                if (rt.heatArmed == null) rt.heatArmed = t > room.heat1
                if (t > room.heat1 + s.hysteresis) rt.heatArmed = true
                when {
                    t <= room.heat2 && room.dangerActive(now) -> {
                        text = "危険温度（暖房）"
                        if (now - (rt.lastSendAt[AcAction.HEAT] ?: 0L) >= s.resendMinutes * 60_000L) {
                            send(ctx, backend, i, room, rt, AcAction.HEAT, 2, t,
                                "危険温度 %.1f℃（%.0f℃以下）。暖房を入れました".format(t, room.heat2))
                        }
                    }
                    t <= room.heat1 && rt.heatArmed == true && room.auto1 -> {
                        rt.heatArmed = false
                        send(ctx, backend, i, room, rt, AcAction.HEAT, 1, t,
                            "%.1f℃（%.0f℃以下）になったので暖房を入れました".format(t, room.heat1))
                    }
                    t <= room.heat1 -> text = "寒い（1段階目は入れ済み・または自動OFF）"
                }
            }
            // ---- 効いたかの確認 ----
            rt.sent?.let { sent -> text = verify(ctx, backend, s, i, room, rt, sent, t, now) ?: text }
            setStatus(i, RoomStatus(t, light, text, now))
        }
    }

    private suspend fun send(
        ctx: Context, backend: ClimateBackend, index: Int, room: RoomClimate, rt: Runtime,
        action: AcAction, stage: Int, temp: Double, message: String
    ) {
        val ok = backend.send(ctx, room, action)
        val now = System.currentTimeMillis()
        rt.lastSendAt[action] = now
        if (ok) {
            // 確認中の指示があっても、新しい指示の確認に切り替える（元の温度は最初のものを引き継ぐ）
            val base = rt.sent?.takeIf { !it.done && it.action == action }?.tempAtSend ?: temp
            rt.sent = Sent(action, stage, now, base)
        }
        val msg = if (ok) message else "$message（送信に失敗しました）"
        Log.i(TAG, "${room.name}: $msg")
        addLog(room.name, msg)
        notify(ctx, index, room.name, msg, alert = stage == 2 || !ok)
    }

    /** 入れてから checkMinutes 経ったら、温度が目標の方向へ動いたか確かめる。表示用の文言を返す */
    private suspend fun verify(
        ctx: Context, backend: ClimateBackend, s: AutoClimateSettings, index: Int, room: RoomClimate,
        rt: Runtime, sent: Sent, t: Double, now: Long
    ): String? {
        if (sent.done) return null
        if (now - sent.at < s.checkMinutes * 60_000L) return "${sent.action.label}を入れて確認待ち"
        val change = if (sent.action == AcAction.HEAT) t - sent.tempAtSend else sent.tempAtSend - t
        if (change >= s.effectDegrees) {
            sent.done = true
            addLog(room.name, "${sent.action.label}が効いています（%.1f℃ → %.1f℃）".format(sent.tempAtSend, t))
            return null
        }
        if (!sent.retried) {
            sent.retried = true
            sent.at = now
            val ok = backend.send(ctx, room, sent.action)
            rt.lastSendAt[sent.action] = now
            addLog(room.name, "${sent.action.label}が効いていないようなので送り直しました（%.1f℃ → %.1f℃）".format(sent.tempAtSend, t) +
                if (ok) "" else "（送信に失敗）")
            return "${sent.action.label}を送り直して確認待ち"
        }
        sent.done = true
        val msg = "${sent.action.label}を入れても温度が変わりません（%.1f℃ → %.1f℃）。エアコンが動いていない可能性があります".format(sent.tempAtSend, t)
        addLog(room.name, msg)
        notify(ctx, index, room.name, msg, alert = true)
        return "効いていない可能性"
    }

    private fun setStatus(index: Int, st: RoomStatus) {
        _status.value = _status.value + (index to st)
    }

    private fun addLog(room: String, text: String) {
        _log.value = (listOf(LogEntry(System.currentTimeMillis(), room, text)) + _log.value).take(30)
    }

    /** タブレットの通知と HA の通知。危険温度・効いていない時は目立つ方の通知にする */
    private suspend fun notify(ctx: Context, index: Int, room: String, message: String, alert: Boolean) {
        val nm = ctx.getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(NotificationChannel(CHANNEL, "自動エアコン", NotificationManager.IMPORTANCE_DEFAULT).apply { setSound(null, null) })
        nm.createNotificationChannel(NotificationChannel(CHANNEL_ALERT, "自動エアコン（危険温度）", NotificationManager.IMPORTANCE_HIGH))
        val open = PendingIntent.getActivity(ctx, NOTIFY_BASE + index,
            Intent(ctx, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        val n = Notification.Builder(ctx, if (alert) CHANNEL_ALERT else CHANNEL)
            .setSmallIcon(android.R.drawable.ic_dialog_info)
            .setContentTitle("自動エアコン $room")
            .setContentText(message)
            .setStyle(Notification.BigTextStyle().bigText(message))
            .setContentIntent(open)
            .setAutoCancel(true)
            .build()
        runCatching { nm.notify(NOTIFY_BASE + index, n) }
        withContext(Dispatchers.IO) {
            val time = SimpleDateFormat("HH:mm", Locale.JAPAN).format(Date())
            HomeAssistant.callService(ctx, "persistent_notification", "create", JSONObject()
                .put("title", "ウォールアシスタント: 自動エアコン $room")
                .put("message", "$time $message")
                .put("notification_id", "wall_assistant_climate_$index"))
        }
    }
}
