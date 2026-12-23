package com.radikkoplayer.sip

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Person
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import android.util.Log
import com.radikkoplayer.App
import com.radikkoplayer.MainActivity
import com.radikkoplayer.NetworkMonitor
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch

/**
 * SIP の待ち受けを常駐させるフォアグラウンドサービス
 * - アプリが裏に回ってもプロセスが凍結されず、登録の維持・着信の受け付けを続ける
 * - 通知に登録状態を表示する
 * - 通話中に裏へ回ってもマイクが使えるよう、可能なら microphone 種別も付ける
 */
class SipForegroundService : Service() {

    companion object {
        private const val TAG = "SipFgService"
        private const val CHANNEL_STANDBY = "sip_standby"
        private const val NOTIFY_ID = 1

        fun start(context: Context) {
            val intent = Intent(context, SipForegroundService::class.java)
            runCatching { context.startForegroundService(intent) }
                .onFailure { Log.w(TAG, "start failed: ${it.message}") }
        }
    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private var watchJob: Job? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        val nm = getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(
            NotificationChannel(CHANNEL_STANDBY, "電話の待ち受け", NotificationManager.IMPORTANCE_MIN).apply {
                setShowBadge(false)
            }
        )
        IncomingCallNotifier.createChannel(this)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        goForeground(SipManager.status.value)
        // intent が null = アプリが止められた後に Android が START_STICKY で立ち上げ直した。
        // 画面は戻らない（12-12 WebView の自動更新で止められ、裏の設定画面が出たままになった）ので前に出す
        if (intent == null) com.radikkoplayer.AutoStart.reopenScreen(applicationContext, "待ち受けの再開")
        // アプリ画面を経由せずに起動された場合（将来の起動時自動起動など）も SIP を立ち上げる
        NetworkMonitor.start(applicationContext)
        SipManager.initialize(applicationContext)
        // PC から操作する窓口（設定で ON の時だけ）
        com.radikkoplayer.remote.RemoteControl.apply(applicationContext)
        // 防犯の見張り（設定で ON の時だけ）
        com.radikkoplayer.security.SecurityWatch.apply(applicationContext)
        // 室温を見て自動でエアコン（設定で ON の時だけ）
        com.radikkoplayer.climate.AutoClimate.apply(applicationContext)

        if (watchJob == null) {
            watchJob = scope.launch {
                combine(SipManager.status, SipManager.channels) { s, ch ->
                    val inCall = ch.any { it.status != "IDLE" }
                    if (inCall) "通話中" else s
                }.distinctUntilChanged().collect { text ->
                    getSystemService(NotificationManager::class.java).notify(NOTIFY_ID, buildNotification(text))
                }
            }
        }
        return START_STICKY
    }

    private fun goForeground(status: String) {
        val notification = buildNotification(status)
        val micGranted = checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
        val camGranted = checkSelfPermission(Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED
        // microphone・camera 種別は画面が前にある時しか付けられない。だめなら付けられる分だけで続ける
        // （camera は防犯の録画用。裏に回っていても録画できるように）
        var types = ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE
        if (micGranted) types = types or ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE
        if (camGranted) types = types or ServiceInfo.FOREGROUND_SERVICE_TYPE_CAMERA
        for (t in listOf(types, types and ServiceInfo.FOREGROUND_SERVICE_TYPE_CAMERA.inv(), ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE).distinct()) {
            try {
                startForeground(NOTIFY_ID, notification, t)
                return
            } catch (e: Exception) {
                Log.w(TAG, "startForeground types=$t failed: ${e.message}")
            }
        }
    }

    private fun buildNotification(status: String): Notification {
        val open = PendingIntent.getActivity(
            this, 0,
            Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        return Notification.Builder(this, CHANNEL_STANDBY)
            .setSmallIcon(android.R.drawable.sym_action_call)
            .setContentTitle("ウォールアシスタント 電話待ち受け")
            .setContentText("SIP: $status")
            .setContentIntent(open)
            .setOngoing(true)
            .setShowWhen(false)
            .build()
    }

    override fun onDestroy() {
        com.radikkoplayer.remote.RemoteControl.stop()
        scope.cancel()
        super.onDestroy()
    }
}

/**
 * 画面が裏にある時の着信のお知らせ（応答／拒否ボタン付き）
 * 画面が前にある時はアプリ内の着信表示（IncomingCallOverlay）を使うので出さない。
 * 着信音はアプリ（CallRinger）が鳴らすので通知自体は無音
 */
object IncomingCallNotifier {
    private const val CHANNEL_INCOMING = "sip_incoming"
    private const val ID_BASE = 100
    const val ACTION_ANSWER = "com.radikkoplayer.sip.ANSWER"
    const val ACTION_DECLINE = "com.radikkoplayer.sip.DECLINE"
    const val EXTRA_CHANNEL = "com.radikkoplayer.sip.NOTIFY_CHANNEL"

    /** MainActivity が前に出ているか（onResume / onPause で更新） */
    @Volatile var activityVisible = false

    fun createChannel(context: Context) {
        context.getSystemService(NotificationManager::class.java).createNotificationChannel(
            NotificationChannel(CHANNEL_INCOMING, "着信", NotificationManager.IMPORTANCE_HIGH).apply {
                setSound(null, null)
                enableVibration(false)
                lockscreenVisibility = Notification.VISIBILITY_PUBLIC
            }
        )
    }

    fun show(channel: Int, remote: String) {
        if (activityVisible) return
        val ctx = App.context
        createChannel(ctx)
        val number = CallHistoryStore.numberOf(remote).ifBlank { "非通知" }

        // 応答: アプリを前に出してから応答（通話画面を操作できるように）
        val answer = PendingIntent.getActivity(
            ctx, ID_BASE + channel * 2,
            Intent(ctx, MainActivity::class.java)
                .setAction(ACTION_ANSWER)
                .putExtra(EXTRA_CHANNEL, channel)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        // 拒否: 画面は出さずに切る
        val decline = PendingIntent.getBroadcast(
            ctx, ID_BASE + channel * 2 + 1,
            Intent(ctx, IncomingCallActionReceiver::class.java)
                .setAction(ACTION_DECLINE)
                .putExtra(EXTRA_CHANNEL, channel),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        // 本体: 画面ロック中・画面オフならアプリの着信表示を全画面で出す
        val fullScreen = PendingIntent.getActivity(
            ctx, ID_BASE + 50 + channel,
            Intent(ctx, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )

        val builder = Notification.Builder(ctx, CHANNEL_INCOMING)
            .setSmallIcon(android.R.drawable.sym_action_call)
            .setContentTitle("着信 $number")
            .setContentText(
                if (SipManager.accounts.value.size > 1)
                    "宛先 " + SipManager.accountLabel(SipManager.channels.value.firstOrNull { it.channel == channel }?.account ?: 0)
                else "L${channel + 1}"
            )
            .setCategory(Notification.CATEGORY_CALL)
            .setContentIntent(fullScreen)
            .setFullScreenIntent(fullScreen, true)
            .setOngoing(true)
            .setVisibility(Notification.VISIBILITY_PUBLIC)

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            val caller = Person.Builder().setName(number).setImportant(true).build()
            builder.setStyle(Notification.CallStyle.forIncomingCall(caller, decline, answer))
        } else {
            builder.addAction(Notification.Action.Builder(null, "拒否", decline).build())
            builder.addAction(Notification.Action.Builder(null, "応答", answer).build())
        }
        runCatching {
            ctx.getSystemService(NotificationManager::class.java).notify(ID_BASE + channel, builder.build())
        }.onFailure { Log.w("IncomingCallNotifier", "notify failed: ${it.message}") }
    }

    /** 画面が裏に回った時、鳴っている着信があればお知らせに切り替える */
    fun showRinging() {
        SipManager.channels.value.filter { it.status == "INCOMING" }.forEach { show(it.channel, it.remote) }
    }

    fun cancel(channel: Int) {
        App.context.getSystemService(NotificationManager::class.java).cancel(ID_BASE + channel)
    }

    /** アプリが前に来たら裏用の着信通知は消す（アプリ内の着信表示に任せる） */
    fun cancelAll() {
        val nm = App.context.getSystemService(NotificationManager::class.java)
        repeat(2) { nm.cancel(ID_BASE + it) }
    }
}

class IncomingCallActionReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val channel = intent.getIntExtra(IncomingCallNotifier.EXTRA_CHANNEL, -1)
        if (channel < 0) return
        if (intent.action == IncomingCallNotifier.ACTION_DECLINE) {
            Log.i("IncomingCallNotifier", "decline ch$channel from notification")
            SipManager.rejectChannel(channel)
            IncomingCallNotifier.cancel(channel)
        }
    }
}
