package com.radikkoplayer

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.PowerManager
import android.provider.Settings
import android.util.Log
import com.radikkoplayer.sip.SipForegroundService

/**
 * 端末の起動時（OTA 再起動を含む）とアプリ更新後に、待ち受けと画面を自動で立ち上げる
 * - 壁掛けで使うので、夜中のアップデート再起動の後に止まったままにならないように
 * - 裏から画面を開くには「他のアプリの上に重ねて表示」の許可が要る（Android 10 以降の制限）。
 *   許可が無い時は全画面通知で開く（画面が消えている時はそのまま開き、点いている時は通知をタップ）
 * - 画面ロックにパスワード等があると、起動後に一度ロック解除するまで保存データが読めないので、
 *   壁掛けでは画面ロック「なし」で使う前提
 */
object AutoStart {
    private const val TAG = "AutoStart"
    private const val PREFS = "auto_start"
    private const val KEY_ENABLED = "enabled"
    private const val CHANNEL = "auto_start"
    private const val NOTIFY_ID = 7
    private const val KEY_LEFT_AT = "left_for_other_app_at"
    /** 待ち受けが立ち上げ直された時、画面を前に出すまで待つ時間 */
    private const val REOPEN_DELAY_MS = 60_000L
    /** 自分でほかのアプリへ移った後、画面を前に戻さない時間 */
    private const val LEFT_GRACE_MS = 3 * 60_000L

    fun isEnabled(context: Context): Boolean =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getBoolean(KEY_ENABLED, true)

    fun setEnabled(context: Context, enabled: Boolean) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putBoolean(KEY_ENABLED, enabled).apply()
    }

    /** 裏から画面を直接開けるか（他のアプリの上に重ねて表示） */
    fun canOpenScreen(context: Context): Boolean = Settings.canDrawOverlays(context)

    fun overlaySettingsIntent(context: Context): Intent =
        Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:${context.packageName}"))

    /** 電池の最適化の対象外か（対象だと夜間に通信が止められ、登録が切れることがある） */
    fun isBatteryExempt(context: Context): Boolean =
        context.getSystemService(PowerManager::class.java).isIgnoringBatteryOptimizations(context.packageName)

    @android.annotation.SuppressLint("BatteryLife")
    fun batteryExemptIntent(context: Context): Intent =
        Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:${context.packageName}"))

    fun launch(context: Context, reason: String) {
        if (!isEnabled(context)) {
            Log.i(TAG, "$reason: 自動起動は OFF")
            return
        }
        Log.i(TAG, "$reason: 待ち受けと画面を起動")
        // 待ち受け（SIP 登録・PC 操作・防犯など）は画面が開けなくても先に始める
        SipForegroundService.start(context)
        openScreen(context)
    }

    /**
     * 待ち受けだけが再開された時（WebView の更新やメモリー不足でアプリが止められると、
     * Android は常駐サービスだけを立ち上げ直し、画面は戻さない）に画面も前に出す
     */
    fun reopenScreen(context: Context, reason: String) {
        if (!isEnabled(context)) {
            Log.i(TAG, "$reason: 自動起動は OFF なので画面は出さない")
            return
        }
        // すぐには出さない。「応答していません」で閉じた直後などに、設定などを触る間を与える
        Log.i(TAG, "$reason: ${REOPEN_DELAY_MS / 1000} 秒後に画面を前に出す")
        reopenLater(context.applicationContext, reason, REOPEN_DELAY_MS)
    }

    private val handler = android.os.Handler(android.os.Looper.getMainLooper())

    private fun reopenLater(context: Context, reason: String, delayMs: Long) {
        handler.postDelayed({
            if (com.radikkoplayer.sip.IncomingCallNotifier.activityVisible) {
                Log.i(TAG, "$reason: もう画面が出ているので何もしない")
                return@postDelayed
            }
            // 自分でほかのアプリへ移った直後なら、その間は待つ
            val left = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getLong(KEY_LEFT_AT, 0L)
            val rest = left + LEFT_GRACE_MS - System.currentTimeMillis()
            if (rest > 0) {
                Log.i(TAG, "$reason: ほかのアプリを使っているので ${rest / 1000} 秒後にもう一度見る")
                reopenLater(context, reason, rest)
                return@postDelayed
            }
            Log.i(TAG, "$reason: 画面を前に出す")
            openScreen(context)
        }, delayMs)
    }

    /** 使う人が自分でほかのアプリ（設定など）へ移った時刻を残す。その後しばらくは画面を前に戻さない */
    fun markLeftForOtherApp(context: Context) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putLong(KEY_LEFT_AT, System.currentTimeMillis()).apply()
    }

    private fun openScreen(context: Context) {
        val open = Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        if (canOpenScreen(context)) {
            runCatching { context.startActivity(open); return }
                .onFailure { Log.w(TAG, "startActivity failed: ${it.message}") }
        }
        showOpenNotification(context, open)
    }

    private fun showOpenNotification(context: Context, open: Intent) {
        val nm = context.getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(NotificationChannel(CHANNEL, "起動時の自動表示", NotificationManager.IMPORTANCE_HIGH))
        val pi = PendingIntent.getActivity(context, NOTIFY_ID, open,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        val n = Notification.Builder(context, CHANNEL)
            .setSmallIcon(android.R.drawable.sym_action_call)
            .setContentTitle("ウォールアシスタント")
            .setContentText("タップして画面を開きます")
            .setContentIntent(pi)
            .setFullScreenIntent(pi, true)
            .setAutoCancel(true)
            .build()
        runCatching { nm.notify(NOTIFY_ID, n) }.onFailure { Log.w(TAG, "notify failed: ${it.message}") }
    }

    /** このアプリが標準のホームアプリか（ホームボタンでこの画面に戻る） */
    fun isHomeApp(context: Context): Boolean {
        val home = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME)
        val r = context.packageManager.resolveActivity(home, android.content.pm.PackageManager.MATCH_DEFAULT_ONLY)
        return r?.activityInfo?.packageName == context.packageName
    }

    fun homeSettingsIntent(): Intent = Intent(Settings.ACTION_HOME_SETTINGS)

    /**
     * 端末にもともとあるホーム画面（Lenovo のホームなど）を開く。ホームアプリにした後に
     * ほかのアプリを探すため。見つからない時は設定のアプリ一覧を開く
     */
    fun openOtherLauncher(context: Context) {
        val home = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME)
        val other = context.packageManager.queryIntentActivities(home, 0)
            .map { it.activityInfo }
            .firstOrNull { it.packageName != context.packageName && it.packageName != "com.android.settings" }
        val intent = if (other != null) {
            Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME)
                .setClassName(other.packageName, other.name)
        } else {
            Intent(Settings.ACTION_APPLICATION_SETTINGS)
        }
        runCatching { context.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
            .onFailure { Log.w(TAG, "open launcher failed: ${it.message}") }
    }

    /** 端末のアプリ一覧（設定の ActivityPicker）。選んだアプリの起動 Intent が結果で返る */
    fun appPickerIntent(): Intent =
        Intent(Intent.ACTION_PICK_ACTIVITY)
            .putExtra(Intent.EXTRA_INTENT, Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER))
            .putExtra(Intent.EXTRA_TITLE, "開くアプリ")

    /** アプリ一覧で選ばれたアプリを開く */
    fun launchPicked(context: Context, picked: Intent) {
        runCatching { context.startActivity(Intent(picked).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
            .onFailure { Log.w(TAG, "open picked app failed: ${it.message}") }
    }

    /** 画面が開いたら起動時の通知は消す */
    fun clearNotification(context: Context) {
        context.getSystemService(NotificationManager::class.java).cancel(NOTIFY_ID)
    }
}

class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        when (intent.action) {
            Intent.ACTION_BOOT_COMPLETED,
            "android.intent.action.QUICKBOOT_POWERON",
            Intent.ACTION_MY_PACKAGE_REPLACED -> AutoStart.launch(context.applicationContext, intent.action ?: "")
        }
    }
}
