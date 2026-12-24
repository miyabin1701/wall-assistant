// MainActivity.kt
// MainActivity.kt
package com.radikkoplayer

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.media.AudioManager
import android.media.ToneGenerator
import android.net.Uri
import android.os.Bundle
import android.widget.Toast
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.fragment.app.FragmentActivity
import com.radikkoplayer.settings.ConfigManager
import com.radikkoplayer.settings.SettingsData
import com.radikkoplayer.ui.UnifiedPlaybackUI
// Android 標準パーミッション管理
import android.Manifest
import android.content.pm.PackageManager
import android.util.Log
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import androidx.compose.runtime.LaunchedEffect
import android.os.Debug
//import android.util.Log
import kotlinx.coroutines.*


// AndroidX のユーティリティ（ContextCompat）
import androidx.core.content.ContextCompat
import com.radikkoplayer.ui.RadarScreenSimple
import com.radikkoplayer.sip.SipManager
import com.radikkoplayer.PluginManager
import com.radikkoplayer.playback.PlaybackManager
import android.view.MotionEvent


class MainActivity : FragmentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        android.util.Log.d("MainActivity", "🟢 onCreate(): START") // 1. 起動開始

        super.onCreate(savedInstanceState)
        // マイク（通話）と通知（裏にいる時の着信・待ち受け表示）
        val needed = buildList {
            add(android.Manifest.permission.RECORD_AUDIO)
            if (android.os.Build.VERSION.SDK_INT >= 33) add(android.Manifest.permission.POST_NOTIFICATIONS)
        }.filter { checkSelfPermission(it) != android.content.pm.PackageManager.PERMISSION_GRANTED }
        if (needed.isNotEmpty()) requestPermissions(needed.toTypedArray(), 1001)
        // ネットワークの切断／復帰の見張り（SIP より先に）。復帰したら天気・HA・レーダーもすぐ取り直す
        NetworkMonitor.start(this)
        NetworkMonitor.addListener { online ->
            if (online) {
                com.radikkoplayer.data.weather.OutdoorWeather.invalidate()
                com.radikkoplayer.data.weather.HomeAssistant.invalidate()
                com.radikkoplayer.ui.RadarCache.lastDataUpdatedAt = 0L
            }
        }
        // SIP 初期化ここで一度だけ
        SipManager.initialize(applicationContext)
        // 裏に回っても凍結されず着信を受けられるよう常駐させる
        com.radikkoplayer.sip.SipForegroundService.start(this)
        // 時刻再生（timed/HH_MM の音声をその時刻に鳴らす）を常駐させる
        com.radikkoplayer.ui.TimedPlayback.start(this)
        handleCallIntent(intent)

        android.util.Log.d("MainActivity", "🟡 super.onCreate() 完了") // 2. super 処理終了

        setContent {
            android.util.Log.d("MainActivity", "🔵 setContent{} に入った") // 3. Compose 初期化
            // 時計画面から戻った後などにステータスバーが画面の上に重なって左上のボタンが押しにくいので、
            // 見えているシステムバーの分だけ内側に寄せる（隠している時は 0）
            // バーの裏は黒にして、バーの白いアイコンが見えるようにする
            androidx.compose.foundation.layout.Box(
                Modifier.fillMaxSize()
                    .background(androidx.compose.ui.graphics.Color.Black)
                    .windowInsetsPadding(WindowInsets.systemBars)
            ) {
                MainApp()
                // Wi-Fi 切断のお知らせ（時計表示の上にも出す）
                NetworkStatusPopup()
                // 着信表示はどの画面の上にも出す
                com.radikkoplayer.sip.IncomingCallOverlay()
                // 防犯: 見張り中・警報中の黒い画面を一番上に
                com.radikkoplayer.security.SecurityAlarmOverlay()
                // 出力が Bluetooth なのにつながっていない時のお知らせ
                com.radikkoplayer.playback.PlaybackOutputNoticePopup()
            }
        }

        android.util.Log.d("MainActivity", "🟣 onCreate(): END") // ← ここは実行されない（setContent はサスペンドブロック）
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleCallIntent(intent)
    }

    override fun onResume() {
        super.onResume()
        com.radikkoplayer.sip.IncomingCallNotifier.activityVisible = true
        // 前に出たら着信はアプリ内の表示に任せる
        com.radikkoplayer.sip.IncomingCallNotifier.cancelAll()
        AutoStart.clearNotification(this)
    }

    /** 画面に触れたら、防犯で暗くした画面を一時的に戻す */
    override fun onUserInteraction() {
        super.onUserInteraction()
        com.radikkoplayer.security.SecurityWatch.userTouched()
    }

    /** 使う人の操作でほかの画面へ移る時（アプリ一覧・最近使ったアプリ・ほかのアプリを開く）。着信や警報で呼ばれた画面切り替えでは来ない */
    override fun onUserLeaveHint() {
        super.onUserLeaveHint()
        AutoStart.markLeftForOtherApp(this)
    }

    override fun onPause() {
        super.onPause()
        com.radikkoplayer.sip.IncomingCallNotifier.activityVisible = false
        // 鳴っている最中に別の画面へ移ったら通知で応答できるようにする
        com.radikkoplayer.sip.IncomingCallNotifier.showRinging()
    }

    /** 着信通知から開かれた時: ロック画面の上にも出し、「応答」なら応答する */
    private fun handleCallIntent(intent: Intent?) {
        val ringing = SipManager.channels.value.any { it.status == "INCOMING" }
        val answer = intent?.action == com.radikkoplayer.sip.IncomingCallNotifier.ACTION_ANSWER
        if (ringing || answer) {
            setShowWhenLocked(true)
            setTurnScreenOn(true)
        }
        if (answer) {
            val ch = intent!!.getIntExtra(com.radikkoplayer.sip.IncomingCallNotifier.EXTRA_CHANNEL, -1)
            Log.i("MainActivity", "answer ch$ch from notification")
            if (ch >= 0) SipManager.answerChannel(ch)
            intent.action = null   // 画面の作り直しで二度応答しない
        }
    }

    override fun onDestroy() {
        super.onDestroy()

        // 1) プラグイン（ラジオ / Timer / SIP）のスレッド停止
        PluginManager.unloadAll()

        // 2) プレイヤー停止（PlaybackManager）
        PlaybackManager.unload()
    }

    // 既存の onCreate などはそのまま
    override fun dispatchTouchEvent(ev: MotionEvent): Boolean {
        ScreenSaverManager.resetTimer()   // ← スクリーンセーバー抑止
        return super.dispatchTouchEvent(ev)
    }


    /** かるた練習中のリモコン（シャッターリモコンの音量キーなど）を、音量操作の前に受け取る */
    override fun dispatchKeyEvent(event: android.view.KeyEvent): Boolean {
        if (com.radikkoplayer.practice.KarutaRemote.dispatch(event)) return true
        return super.dispatchKeyEvent(event)
    }

    override fun dispatchGenericMotionEvent(ev: MotionEvent): Boolean {
        ScreenSaverManager.resetTimer()   // ← ジョグ/マウス/スクロールも抑止

        // ホバー系のイベントは Compose に流さず無視する
        if (ev.action == MotionEvent.ACTION_HOVER_ENTER ||
            ev.action == MotionEvent.ACTION_HOVER_MOVE  ||
            ev.action == MotionEvent.ACTION_HOVER_EXIT) {
            // false を返すと、このイベントを子 View に配らない
            return false
        }

        return super.dispatchGenericMotionEvent(ev)
    }

}

@Composable
fun MainApp() {
    val context = LocalContext.current
    val activity = context as? Activity
    android.util.Log.d("MainApp", "ここまで来たよ")
    val permissionState = remember { mutableStateOf(false) }
//    RadarScreenSimple(onExit = {})
    HeapWatchdog.start()

    val locationPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission(),
        onResult = { granted ->
            permissionState.value = granted
            if (!granted) {
                Toast.makeText(context, "❌ 位置情報パーミッションが必要です", Toast.LENGTH_LONG).show()
            }
        }
    )

    LaunchedEffect(Unit) {
        val granted = ContextCompat.checkSelfPermission(
            context, Manifest.permission.ACCESS_FINE_LOCATION
        ) == PackageManager.PERMISSION_GRANTED

        if (!granted) {
            locationPermissionLauncher.launch(Manifest.permission.ACCESS_FINE_LOCATION)
        } else {
            permissionState.value = true
        }
    }

//    var settings by remember {
//        mutableStateOf(ConfigManager.load(context) ?: SettingsData())
//    }

    // 設定データを非同期で読み込む状態
    var settings by remember { mutableStateOf<SettingsData?>(null) }

    // 非同期で load() を呼ぶ（UIスレッドをブロックしない）
    LaunchedEffect(Unit) {
        val result = withContext(Dispatchers.IO) {
            ConfigManager.load(context)
        }
        // フォルダーの許可が無くなっていたら（入れ直し等）、未選択として選び直してもらう
        settings = if (result.documentFolderUri.isNotEmpty() && !com.radikkoplayer.util.hasTreeAccess(context, result.documentFolderUri))
            result.copy(documentFolderUri = "") else result
    }

    // 設定読み込み中はローディング表示
    val s = settings
    if (s == null) {
        Box(
            modifier = Modifier.fillMaxSize(),
            contentAlignment = Alignment.Center
        ) {
            CircularProgressIndicator()
        }
        return
    }
    var showFolderGuide by remember { mutableStateOf(false) }

    val folderPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocumentTree(),
        onResult = { uri ->
            if (uri != null) {
                if (!isValidDocumentFolder(uri)) {
                    playWarningSound()
                    Toast.makeText(
                        context,
                        "❌ ドキュメントまたはSDカード直下のフォルダーを選んでください",
                        Toast.LENGTH_LONG
                    ).show()
                    showFolderGuide = true
                } else {
                    context.contentResolver.takePersistableUriPermission(
                        uri,
                        Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
                    )
                    val updated = settings!!.copy(documentFolderUri = uri.toString())
                    settings = updated
                    ConfigManager.save(context, updated)
                }
            } else {
                Toast.makeText(context, "📂 フォルダー選択は必須です", Toast.LENGTH_SHORT).show()
                showFolderGuide = true
            }
        }
    )

    LaunchedEffect(Unit) {
        if (settings!!.documentFolderUri.isNullOrEmpty()) {
            showFolderGuide = true
        }
    }

    if (showFolderGuide) {
        AlertDialog(
            onDismissRequest = { /* 自動で閉じない */ },
            title = { Text("📂 フォルダー選択について") },
            text = {
                Text("このアプリでは「ドキュメント」または「SDカード」直下のフォルダーのみ使用できます。\n\n他のフォルダーを選ぶと再選択になります。")
            },
            confirmButton = {
                TextButton(onClick = {
                    showFolderGuide = false
                    folderPickerLauncher.launch(com.radikkoplayer.util.initialTreeUri("Documents"))
                }) {
                    Text("OK")
                }
            },
            dismissButton = {
                TextButton(onClick = {
                    showFolderGuide = false
                    (context as? Activity)?.finish()
                }) {
                    Text("終了")
                }
            }
        )
    }

    if (!settings!!.documentFolderUri.isNullOrEmpty()) {
        UnifiedPlaybackUI(settings!!)
    } else {
        Box(
            modifier = Modifier.fillMaxSize(),
            contentAlignment = Alignment.Center
        ) {
            Text("📂 初回設定中です... フォルダーを選択してください")
        }
    }
}

fun isValidDocumentFolder(uri: Uri): Boolean {
    val path = uri.toString()
    return path.contains("primary%3ADocuments") ||
            path.contains("tree/primary%3ADocuments") ||
            path.contains("primary%3ASD") ||
            path.contains("tree/primary%3ASD")
}

fun playWarningSound() {
    val tone = ToneGenerator(AudioManager.STREAM_NOTIFICATION, 100)
    tone.startTone(ToneGenerator.TONE_PROP_NACK, 300)
}


object HeapWatchdog {

    private var initialHeap: Long = 0L
    private var started = false

    fun start() {
        if (started) return
        started = true

        // 起動時のヒープ（最大ヒープサイズ）
        val rt = Runtime.getRuntime()
        initialHeap = rt.maxMemory()  // アプリが使える上限
        Log.d("HeapWatchdog", "initial max heap = $initialHeap")

        GlobalScope.launch(Dispatchers.Default) {
            while (true) {
                delay(120_000)  // 2分ごと

                val used = rt.totalMemory() - rt.freeMemory()
                val free = rt.freeMemory()
                val max = rt.maxMemory()

                // 使用可能な残りヒープ
                val remaining = max - used

                val ratio = remaining.toFloat() / initialHeap.toFloat()

                // ログ出力条件
                when {
                    ratio < 0.33f -> Log.w("HeapWatchdog",
                        "⚠️ HEAP WARNING: remaining < 1/3 (${remaining} / ${max})"
                    )
                    ratio < 0.5f -> Log.w("HeapWatchdog",
                        "⚠️ HEAP NOTICE: remaining < 1/2 (${remaining} / ${max})"
                    )
                }
            }
        }
    }
}


object ScreenSaverManager {

    private var job: Job? = null

    fun startMonitoring(scope: CoroutineScope, onTimeout: () -> Unit) {
        job?.cancel()
        job = scope.launch {
            while (isActive) {
                delay(30_000)      // 無操作30秒など
                onTimeout()         // スクリーンセーバー起動
            }
        }
    }

    fun resetTimer() {
        job?.cancel()               // ← "無操作" をリセット
        // 再起動は Activity 側が startMonitoring() を呼ぶ
    }
}




