//UnifiedPlaybackUI.kt
package com.radikkoplayer.ui

import androidx.compose.runtime.*
import com.radikkoplayer.playback.PlaybackManager
import kotlinx.coroutines.delay
import java.time.LocalTime
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.material3.Text
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.radikkoplayer.settings.SettingsData
//import com.radikkoplayer.playback.PlaybackManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.foundation.background
import androidx.compose.foundation.basicMarquee
import java.util.Calendar
import java.util.Locale
import java.text.SimpleDateFormat
import androidx.compose.runtime.saveable.rememberSaveable

//import androidx.compose.runtime.*
//import androidx.compose.foundation.background
//import androidx.compose.foundation.clickable
//import androidx.compose.foundation.layout.*
//import androidx.compose.material3.Text
//import androidx.compose.ui.Alignment
//import androidx.compose.ui.Modifier
//import androidx.compose.ui.graphics.Color
//import androidx.compose.ui.unit.dp
//import androidx.compose.ui.unit.sp
//import kotlinx.coroutines.delay
//import java.text.SimpleDateFormat
import java.util.*
import android.app.Activity
import android.view.WindowInsets
import android.view.WindowInsetsController
import com.radikkoplayer.settings.ConfigManager

// Immersive モード切替拡張関数（API 30以降対応）
//import android.app.Activity
import android.os.Build
//import android.view.WindowInsets
//import android.view.WindowInsetsController
import android.view.View
import com.radikkoplayer.ui.TimedPlaybackPane
import com.radikkoplayer.ui.RadioPane
import androidx.compose.material3.Button
import androidx.compose.material3.Text
import androidx.compose.material3.Slider
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import android.util.Log
import retrofit2.http.GET
import retrofit2.http.Query
import retrofit2.Retrofit
import retrofit2.converter.gson.GsonConverterFactory
import com.example.weather.WeatherApiClient  // ← 適宜書き換えてください
//import com.example.weather.WeatherInfo
import com.radikkoplayer.data.weather.WeatherInfo

import androidx.compose.runtime.*
import com.google.android.gms.location.LocationServices
//import com.google.android.gms.maps.model.LatLng
//import android.util.Log
import kotlinx.coroutines.tasks.await
import android.Manifest
import android.content.pm.PackageManager
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import coil.compose.AsyncImage
import androidx.compose.ui.layout.ContentScale

// --- 数学関数関連 ---
import kotlin.math.ln
import kotlin.math.tan
import kotlin.math.cos
import kotlin.math.PI
import kotlin.math.*

// --- ネットワーク & JSON 関連 ---
import java.net.URL
import java.net.HttpURLConnection
import java.io.BufferedReader
import java.io.InputStreamReader
import org.json.JSONObject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
//import android.util.Log

// Coroutine関連
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlin.coroutines.resume
import kotlinx.coroutines.CancellableContinuation

import androidx.compose.material3.CircularProgressIndicator
//import androidx.compose.material.CircularProgressIndicator
//import androidx.compose.ui.graphics.graphicsLayer
//import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import android.content.Context
import androidx.compose.ui.graphics.graphicsLayer

// 🧭 画面サイズ取得用
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity

// 📏 dp → px 変換用
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp

// 🖼️ 描画用 Canvas
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.geometry.Offset
//import androidx.compose.ui.graphics.Color
//import androidx.compose.ui.graphics.drawscope.drawCircle

// ⚙️ グラフィックス変換
import androidx.compose.ui.graphics.graphicsLayer
import kotlin.div
import kotlin.times
import androidx.compose.ui.zIndex

import java.io.File
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
//import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.graphics.toArgb
//import androidx.compose.ui.graphics.drawscope.drawLine
//import androidx.compose.ui.graphics.toAndroidBitmap
//import androidx.compose.ui.graphics.asImageBitmap

//import android.graphics.BitmapFactory
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
//import androidx.compose.ui.graphics.ImageBitmap
//import androidx.compose.ui.graphics.asImageBitmap
//import androidx.compose.ui.graphics.toAndroidBitmap
//import java.io.File
//import java.net.URL
//import android.graphics.Bitmap
import android.graphics.Bitmap.CompressFormat
//import java.io.File
import java.io.OutputStream
//import java.time.Duration
import androidx.compose.foundation.Image
//import androidx.compose.ui.graphics.ImageBitmap
//import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
//import org.json.JSONObject
//import java.net.URL
import java.time.Instant
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
//import androidx.compose.ui.unit.Density
//import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.toSize
import kotlin.math.ceil

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
//import androidx.compose.ui.Modifier
//import androidx.compose.ui.graphics.Color
//import androidx.compose.ui.graphics.ImageBitmap
//import androidx.compose.ui.graphics.drawscope.drawLine
//import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
//import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.time.Duration

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.*
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.*
//import androidx.compose.ui.Alignment
//import androidx.compose.ui.Modifier
//import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.draw.alpha
//import androidx.compose.ui.unit.Dp
//import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import android.media.AudioManager
import android.widget.Toast
//import android.os.Build
import com.radikkoplayer.data.weather.WeatherRepository
import com.radikkoplayer.data.weather.reversePrefAndMunicipality
import com.radikkoplayer.data.weather.fetchJmaForecast
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.foundation.layout.Column
//import androidx.compose.ui.Alignment
//import com.radikkoplayer.playback.OutputMode
import kotlin.Int

//import android.content.Context
//import android.graphics.Bitmap
//import android.graphics.BitmapFactory
import android.util.Base64
//import android.util.Log
//import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
//import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
//import java.io.File
import java.io.FileOutputStream
import java.io.IOException
//import java.net.URL

//import android.content.Context
//import android.graphics.BitmapFactory
//import android.util.Base64
//import android.util.Log
//import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.TextUnit
import kotlinx.coroutines.CoroutineScope
//import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
//import java.io.File
//import java.io.FileOutputStream
//import java.io.IOException
//import java.net.URL

//import kotlinx.coroutines.CoroutineScope
//import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
//import java.io.File
//import java.io.FileOutputStream
//import java.io.IOException
//import java.net.URL
import com.radikkoplayer.sensor.AutoBrightnessController

//import android.Manifest
//import android.content.Context
//import android.content.pm.PackageManager
import android.location.Location
//import android.util.Log
//import androidx.core.app.ActivityCompat
//import androidx.core.content.ContextCompat
//import com.google.android.gms.location.LocationServices
//import kotlinx.coroutines.tasks.await
import kotlin.math.*
import com.radikkoplayer.data.weather.prepareStationData
import com.radikkoplayer.data.weather.updateWeatherIfNeeded
//import androidx.lifecycle.lifecycleScope
//import kotlinx.coroutines.launch
import com.radikkoplayer.data.weather.fetchWeatherInfoFromJma
import java.util.concurrent.ConcurrentHashMap
import android.graphics.Color.TRANSPARENT
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.ui.input.pointer.pointerInput
import java.net.URLConnection
import androidx.compose.ui.text.style.TextAlign
import com.radikkoplayer.Callmanager.ui.CallManagerScreen
import com.radikkoplayer.Callmanager.ui.SipPhoneScreen
import com.radikkoplayer.PluginManager
import com.radikkoplayer.phone.PhoneUi
import kotlin.system.exitProcess


data class SimpleLatLng(
    val latitude: Double,
    val longitude: Double
)


object LcarsColors {

    // ---- LCARS ベースカラー ----
    val orange = Color(0xFFFF9966)
    val lightOrange = Color(0xFFFFCC99)
    val brown = Color(0xFF3B2A1A)
    val beige = Color(0xFFECC8A8)

    val blue = Color(0xFF88CCFF)
    val teal = Color(0xFF66FFCC)
    val purple = Color(0xFF554477)
    val darkPurple = Color(0xFF332244)

    // ---- 緑系（要望分をすべて追加） ----
    val YOUNG_GRASS = Color(0xFFC3D825)   // 若草色（明るい・鮮やか）
    val YOUNG_LEAF = Color(0xFFCDEB8B)    // 若葉色（柔らかい緑）
    val LIGHT_GREEN = Color(0xFF90EE90)   // ライトグリーン
    val MINT_GREEN = Color(0xFF98FB98)    // ミントグリーン
    val YELLOW_GREEN = Color(0xFF9ACD32)  // 黄緑（少し深い）
    val PALE_GREEN = Color(0xFF77DD77)    // パステルグリーン

    // ---- ダークトーン（背景に使いやすい） ----
    val DARK_YOUNG_GRASS = Color(0xFF8EA30E) // 若草色の暗め（UI背景向き）
    val DARK_YELLOW_GREEN = Color(0xFF6C8C1A) // 黄緑の暗め（落ち着く）

    val LCARS_BAR_ORANGE = Color(0xFFFFAA66)
    val LCARS_BAR_BLUE = Color(0xFF77AADD)
    val LCARS_BAR_PURPLE = Color(0xFF554477)

    val black = Color(0xFF000000)
    val Dark_Gray = Color(0xFF6E6E72)
    val Aluminum_Gray = Color(0xFF908F94)
    val Material_Gray = Color(0xFF757575)

//    val frameColor =  LcarsColors.DARK_YOUNG_GRASS
    val frameColor =  LcarsColors.Material_Gray
    val panelBg =  LcarsColors.Aluminum_Gray
    val titleYellow = LcarsColors.orange

//        // ■ フレーム共通色（SIP最上段と同じ）
//        val frameColor = Color(0xFF6E6E72)

        // ■ 非再生時グレー（背景より明るい）
        val buttonOffGray = Color(0xFF8A8A8F)
        val buttonOrange = LcarsColors.orange

        // ■ STOPボタン（再生中）
        val stopRed = Color(0xFFCC3333)

        // ■ 局ボタン：通常（紫）
        val channelPurple = Color(0xFF8A6FD1)

        // ■ 局ボタン：再生中のハイライト（明るい紫）
        val channelHighlight = Color(0xFFBFA6FF)

}


/** ラジオを画面の切り替えメニューに出すか（入っていて、出す設定の時だけ） */
private val showRadio = com.radikkoplayer.BuildConfig.HAS_RADIO && com.radikkoplayer.BuildConfig.SHOW_RADIO

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun UnifiedPlaybackUI(settings: SettingsData) {
    val context = LocalContext.current
    val playbackManager = remember { PlaybackManager.getInstance(context) }
    // 前回ラジオ画面のまま終わっていても、メニューに出さない時は通常再生から始める
    var mode by rememberSaveable { mutableStateOf(settings.mode.takeIf { it != "radio" || showRadio } ?: "normal") }
    var mutableSettings by remember { mutableStateOf(settings) }
    var volume by remember { mutableStateOf((settings.volume / 100f).coerceIn(0f, 0.95f)) }
    var expanded by remember { mutableStateOf(false) }

    // 通話になったら（着信通知から応答した時など）電話画面へ切り替え、全回線が空いたら元の画面に戻す。
    // 着信中は着信表示が上に出るので切り替えない。設定には保存しない
    val sipChannels by com.radikkoplayer.sip.SipManager.channels.collectAsState()
    val inCall = sipChannels.any { it.status != "IDLE" && it.status != "INCOMING" }
    val idle = sipChannels.all { it.status == "IDLE" }
    var modeBeforeCall by rememberSaveable { mutableStateOf<String?>(null) }
    LaunchedEffect(inCall, idle) {
        if (inCall && mode != "callmanager") {
            modeBeforeCall = mode
            mode = "callmanager"
        } else if (idle) {
            modeBeforeCall?.let { mode = it }
            modeBeforeCall = null
        }
    }

    val modeOptions = listOf(
        "normal" to "通常再生",
        "timer" to "時刻再生",
        "radio" to RADIO_LABEL,
        "callmanager" to "SIP電話",
        "hapanel" to "HAパネル",
        "homeassistant" to "時計・HA設定",
        "security" to "防犯",
        "climate" to "エアコン自動"
    ).filter { it.first != "radio" || showRadio }
        .filter { it.first != "hapanel" || com.radikkoplayer.data.weather.HomeAssistant.panelShown(context) }

// LCARS 色
    val lcarsOrange = Color(0xFFFF9966)
    val lcarsDark = Color(0xFF221E28)
    val lcarsMid = Color(0xFF443B4F)
    val lcarsHighlight = Color(0xFFE6C888)

    @Composable
    fun UnifiedPlaybackUI(context: Context) {

        LaunchedEffect(Unit) {
            PluginManager.register(NormalPlaybackScreen())
            PluginManager.register(TimerPlaybackScreen())
            PluginManager.register(RadioScreen())
            PluginManager.register(SipPhoneScreen())
        }

        // UI切替は今のままでOK
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black)
    ) {

        // --------------------------------------------------------
        // 🔶 LCARS 風 上部 Cフレーム（ドロップダウン＋ボリューム）
        // --------------------------------------------------------
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(72.dp)
//                .background(lcarsDark)
                .background(LcarsColors.frameColor)    // ← LCARSフレーム色に変更
                .padding(horizontal = 0.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {

            // ■ 左の縦 LCARS パネル
/*            Box(
                modifier = Modifier
                    .width(36.dp)
                    .fillMaxHeight()
                    .background(LcarsColors.PALE_GREEN, RoundedCornerShape(topEnd = 24.dp))
            )
*/
            Spacer(Modifier.width(12.dp))

            // ▼ドロップダウン（LCARS 風）
            Box(
                modifier = Modifier
                    .background(LcarsColors.purple, RoundedCornerShape(12.dp))
                    .padding(horizontal = 12.dp, vertical = 8.dp)
            ) {
                Button(
                    onClick = { expanded = !expanded },
                    modifier = Modifier.pointerInput(Unit) {
                        detectTapGestures(
                            onLongPress = {
                                // ★ 長押ししたらアプリ安全終了
                                safeExitApp(context, playbackManager)
                            }
                        )
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = Color.Transparent,
                        contentColor = lcarsHighlight
                    ),
                    shape = RoundedCornerShape(6.dp),
                    elevation = ButtonDefaults.buttonElevation(0.dp)
                ) {
                    Text(
                        text = "画面: ${
                            modeOptions.firstOrNull { it.first == mode }?.second ?: "?"
                        }",
                        fontSize = 16.sp
                    )
                }

                // 「ほかのアプリ…」: 端末のアプリ一覧から選んで開く（MIUI のホームは標準でないと開いてすぐ閉じるため）
                val appPicker = androidx.activity.compose.rememberLauncherForActivityResult(
                    androidx.activity.result.contract.ActivityResultContracts.StartActivityForResult()
                ) { r -> r.data?.let { com.radikkoplayer.AutoStart.launchPicked(context, it) } }

                DropdownMenu(
                    expanded = expanded,
                    onDismissRequest = { expanded = false },
                    modifier = Modifier.background(lcarsMid)
                ) {
                    modeOptions.forEach { (value, label) ->
                        DropdownMenuItem(
                            text = { Text(label, color = lcarsHighlight) },
                            onClick = {
                                mode = value
                                mutableSettings = mutableSettings.copy(mode = value)
                                ConfigManager.save(context, mutableSettings)
                                expanded = false
                            }
                        )
                    }
                    // ホームアプリにした時は端末のホーム画面に戻れないので、ここから開いてほかのアプリを探す
                    androidx.compose.material3.HorizontalDivider(color = lcarsHighlight.copy(alpha = 0.4f))
                    DropdownMenuItem(
                        text = { Text("ほかのアプリ…", color = lcarsHighlight) },
                        onClick = {
                            expanded = false
                            runCatching { appPicker.launch(com.radikkoplayer.AutoStart.appPickerIntent()) }
                                .onFailure { com.radikkoplayer.AutoStart.openOtherLauncher(context) }
                        }
                    )
                }
            }

            // ネットワーク切断中の表示
            val netOnline by com.radikkoplayer.NetworkMonitor.online.collectAsState()
            if (!netOnline) {
                Spacer(Modifier.width(12.dp))
                Text("⚠ ネット切断中", color = Color(0xFFFF6655), fontSize = 18.sp)
            }

            // まだ見ていない不在着信（押すと電話画面で履歴を開く）
            val unseenMissed by com.radikkoplayer.sip.CallHistoryStore.unseenMissed.collectAsState()
            if (unseenMissed > 0) {
                Spacer(Modifier.width(56.dp))  // ★ 左肩パーツ（VOL と同じく）を避ける
                Text(
                    "📞 不在着信 ${unseenMissed}件",
                    color = Color.Black, fontSize = 18.sp,
                    modifier = Modifier
                        .background(Color(0xFFFF7766), RoundedCornerShape(12.dp))
                        .clickable {
                            mode = "callmanager"
                            com.radikkoplayer.sip.CallHistoryStore.requestShowHistory()
                        }
                        .padding(horizontal = 12.dp, vertical = 6.dp)
                )
            }
            Spacer(Modifier.width(24.dp))

            // 🎚️ LCARS スライダー
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
//                Text("VOL", color = lcarsHighlight, fontSize = 14.sp)
                // VOL ラベル
                Text(
                    "VOL",
                    color = lcarsHighlight,
                    fontSize = 14.sp,
                    modifier = Modifier.padding(start = 76.dp)  // ★ 左肩パーツを避ける
                )

                Slider(
                    value = volume,
                    onValueChange = { newVolume ->
                        volume = newVolume.coerceIn(0f, 0.99f)
                        try { playbackManager.setVolume(volume) } catch (_: Exception) {}
                    },
                    modifier = Modifier.padding(horizontal = 12.dp),
                    valueRange = 0f..0.99f,
                    colors = SliderDefaults.colors(
                        thumbColor = lcarsOrange,
                        activeTrackColor = lcarsOrange,
                        inactiveTrackColor = lcarsMid
                    )
                )
            }
        }

        // =====================================================
        // ここから下はページ本体
        // =====================================================
        ClockOverlayController(idleMillis = 60_000L) { onUserInteraction ->  // 設定(clockIdleSeconds)の既定値に合わせる
            when (mode) {
                "normal" -> NormalPlaybackPane(playbackManager) {}
                "timer" -> TimedPlaybackPane(playbackManager) {}
                "radio" -> RadioPane(playbackManager) {}
                "callmanager" -> PhoneUi(playbackManager) {}
                "hapanel" -> HaPanelPane(onUserInteraction)
                "homeassistant" -> HomeAssistantSettingsPane(onUserInteraction)
                "security" -> com.radikkoplayer.security.SecuritySettingsPane(onUserInteraction)
                "climate" -> com.radikkoplayer.climate.AutoClimatePane(onUserInteraction)
                else -> Text("不明なモードです: $mode", color = Color.Gray)
            }
        }
    }

    /*
    Column(modifier = Modifier.fillMaxSize().background(Color.Black)) {

        // 🔶 スタトレ風上部バー
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(64.dp)
                .background(Color(0xFF222244))
                .padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            // 左端のLCARS風バー
            Box(
                modifier = Modifier
                    .width(16.dp)
                    .height(48.dp)
                    .background(Color(0xFFFF9966), RoundedCornerShape(4.dp))
            )

            Spacer(Modifier.width(12.dp))

            // ▼ 画面選択ドロップダウン
            Box {
                Button(
                    onClick = { expanded = !expanded },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = Color(0xFF444477),
                        contentColor = Color.White
                    ),
                    shape = RoundedCornerShape(8.dp)
                ) {
                    Text(
                        text = "画面: ${modeOptions.firstOrNull { it.first == mode }?.second ?: "?"}",
                        fontSize = 16.sp
                    )
                }
                DropdownMenu(
                    expanded = expanded,
                    onDismissRequest = { expanded = false },
                    modifier = Modifier.background(Color(0xFF222244))
                ) {
                    modeOptions.forEach { (value, label) ->
                        DropdownMenuItem(
                            text = { Text(label, color = Color.White) },
                            onClick = {
                                mode = value
                                mutableSettings = mutableSettings.copy(mode = value)
                                ConfigManager.save(context, mutableSettings)
                                expanded = false
                            }
                        )
                    }
                }
            }

            Spacer(Modifier.width(24.dp))

            // 🎚️ ボリュームスライダー
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("🔉", color = Color.Cyan)
                Slider(
                    value = volume,
                    onValueChange = { newVolume ->
                        volume = newVolume.coerceIn(0f, 0.99f)
                        try {
                            playbackManager.setVolume(volume)
                        } catch (e: Exception) {
                            Log.e("PlaybackManager", "set volume failed", e)
                        }
                    },
                    valueRange = 0f..0.99f,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 8.dp)
                )
            }
        }

        ClockOverlayController(idleMillis = 60_000L) { onUserInteraction ->  // 設定(clockIdleSeconds)の既定値に合わせる
            // 🎬 画面本体
            when (mode) {
                "normal" -> NormalPlaybackPane(playbackManager) {}
                "timer" -> TimedPlaybackPane(playbackManager) {}
                "radio" -> RadioPane(playbackManager) {}
//            "callmanager" -> CallManagerScreen {}
                "callmanager" -> PhoneUi(playbackManager) {}
                else -> Text("不明なモードです: $mode", color = Color.Gray)
            }
        }

        // ✅ Box内で後に呼ぶと上に重なる
//        ClockOverlayController(idleMillis = 30_000L, onUserInteraction = onUserInteraction)
//        RadarScreen()
    }

     */
}


/*
@Composable
fun UnifiedPlaybackUI(settings: SettingsData) {
    val context = LocalContext.current
//    android.util.Log.d("UnifiedPlaybackUI", "ここまで来たよ")
    val playbackManager = remember { PlaybackManager(context, OutputMode.INTERNAL) }
    var mode by rememberSaveable { mutableStateOf(settings.mode) }
    var mutableSettings by remember { mutableStateOf(settings) }

    var volume by remember { mutableStateOf((settings.volume / 100f).coerceIn(0f, 0.95f)) }
//    val player = playbackManager.player  // ExoPlayerを外部公開してる前提
//    TileCacheManager.clear(context)

    // 🌩️ テスト表示中：RadarScreen を直接呼び出す
//    RadarScreenSimple(
//        onExit = {
            // 戻る動作：何もせず再表示でもOK
//        }
//    )

//    val loc = getSmartLocation( context )
    LaunchedEffect(Unit) {
        prepareStationData(context)
        clearTmpRainTiles(context)
    }
//    prepareStationData(context, loc.latitude, loc.longitude )
    AutoBrightnessController(context)

    ClockOverlayController(idleMillis = settings.clockIdleSeconds * 1000L) { onUserInteraction ->

        Column(modifier = Modifier.fillMaxSize()) {
            checkSystemVolumeAndWarnIfMuted(context)

            // 🌟 モード切り替えボタン（上部）＋ 🎚️ 音量スライダー
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(8.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row {
                    Button(onClick = {
                        mode = "normal"
                        mutableSettings = mutableSettings.copy(mode = "normal")
                        ConfigManager.save(context, mutableSettings)
                        onUserInteraction()
                    }) {
                        Text("通常再生")
                    }

                    Spacer(modifier = Modifier.width(8.dp))

                    Button(onClick = {
                        mode = "timer"
                        mutableSettings = mutableSettings.copy(mode = "timer")
                        ConfigManager.save(context, mutableSettings)
                        onUserInteraction()
                    }) {
                        Text("時刻再生")
                    }

                    Spacer(modifier = Modifier.width(8.dp))

                    Button(onClick = {
                        mode = "radio"
                        mutableSettings = mutableSettings.copy(mode = "radio")
                        ConfigManager.save(context, mutableSettings)
                        onUserInteraction()
                    }) {
                        Text(RADIO_LABEL)
                    }

                    Spacer(modifier = Modifier.width(8.dp))

                    // 🎧 管理画面（着信管理）ボタン追加
                    Button(onClick = {
                        mode = "callmanager"
                        mutableSettings = mutableSettings.copy(mode = "callmanager")
                        ConfigManager.save(context, mutableSettings)
                        onUserInteraction()
                    }) {
                        Text("着信管理")
                    }
                }

// 🎚️ ボリュームスライダー
                Row(
                    modifier = Modifier
                        .fillMaxWidth()  // 👈 これに変更
//                        .width(200.dp)
                        .padding(start = 12.dp)
                        .height(48.dp), // 👈 高さをしっかり確保（指で操作しやすい）
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("🔉", modifier = Modifier.padding(end = 4.dp))

                    Slider(
                        value = volume,
                        onValueChange = { newVolume ->
                            volume = newVolume.coerceIn(0f, 0.99f)
                       try {
                                playbackManager.setVolume(volume)
                            } catch (e: Exception) {
                                Log.e("PlaybackManager", "set volume failed", e)
                            }
                        },
                        valueRange = 0f..0.99f,
                        // steps = 9, ← 完全に削除！！
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp)
                    )
                }
            }
            Spacer(modifier = Modifier.height(16.dp))

            // 🎬 再生画面の切り替え
            when (mode) {
                "normal" -> NormalPlaybackPane(
                    playbackManager = playbackManager,
                    onUserInteraction = onUserInteraction
                )
                "timer" -> TimedPlaybackPane(
                    playbackManager = playbackManager,
                    onUserInteraction = onUserInteraction
                )
                "radio" -> RadioPane(
                    playbackManager = playbackManager,
                    onUserInteraction = onUserInteraction
                )
                "callmanager" -> CallManagerScreen(
                    onUserInteraction = onUserInteraction // ← これを追加
                )
                else -> {
                    Text("不明なモードです: $mode")
                }
            }
        }
    }
 }
*/

// どこか共通ファイルに定義
//data class SimpleLatLng(val latitude: Double, val longitude: Double)

// State
//val latLngState = remember { mutableStateOf<SimpleLatLng?>(null) }

// 代入
//latLngState.value = SimpleLatLng(it.latitude, it.longitude)

//data class SimpleLatLng(val lat: Double, val lon: Double)

object LocationCache {
    var last: SimpleLatLng? = null
    var lastUpdated: Long = 0L
}

/**
 * 現在地を一度だけ取得し、キャッシュする。
 * - 前回取得から [expireMinutes] 分以上経過していれば再取得
 * - 位置の変化が [minDistanceMeters] m 未満なら前回値を再利用
 */
suspend fun getSmartLocation(
    context: Context,
    expireMinutes: Int = 30,
    minDistanceMeters: Float = 50f
): SimpleLatLng? {
    FixedLocation.fixed(context)?.let { (lat, lon) -> return SimpleLatLng(lat, lon) }

    // キャッシュが有効なら返す
    val now = System.currentTimeMillis()
    val cached = LocationCache.last
    val expired = (now - LocationCache.lastUpdated) > expireMinutes * 60 * 1000

    if (cached != null && !expired) {
        Log.d("GPS", "✅ キャッシュ利用 lat=${cached.latitude}, lon=${cached.longitude}")
        return cached
    }

    // 権限チェック
    val granted = ContextCompat.checkSelfPermission(
        context, Manifest.permission.ACCESS_FINE_LOCATION
    ) == PackageManager.PERMISSION_GRANTED
    if (!granted) {
        Log.e("GPS", "❌ パーミッション未許可")
        return cached // 古い値を返す
    }

    // 現在地取得
    val fused = LocationServices.getFusedLocationProviderClient(context)
    val location: Location? = try {
        fused.lastLocation.await()
    } catch (e: Exception) {
        Log.e("GPS", "位置取得失敗: ${e.message}")
        null
    }

    if (location == null) {
        Log.w("GPS", "⚠️ lastLocation == null")
        return cached
    }

    val newLatLng = SimpleLatLng(location.latitude, location.longitude)

    // 変化が小さい場合はキャッシュ維持
    if (cached != null) {
        val dist = distanceMeters(cached, newLatLng)
        if (dist < minDistanceMeters) {
            Log.d("GPS", "変化 $dist m 未満 → キャッシュ維持")
            return cached
        }
    }

    // キャッシュ更新
    LocationCache.last = newLatLng
    LocationCache.lastUpdated = now

    Log.d("GPS", "📡 新しい位置取得 lat=${newLatLng.latitude}, lon=${newLatLng.longitude}")
    return newLatLng
}


/** 2点間の距離を計算（メートル単位） */
private fun distanceMeters(a: SimpleLatLng, b: SimpleLatLng): Float {
    val R = 6371000.0 // 地球半径[m]
    val dLat = Math.toRadians(b.latitude - a.latitude)
    val dLon = Math.toRadians(b.longitude - a.longitude)
    val lat1 = Math.toRadians(a.latitude)
    val lat2 = Math.toRadians(b.latitude)
    val aHarv = sin(dLat / 2).pow(2.0) + cos(lat1) * cos(lat2) * sin(dLon / 2).pow(2.0)
    val c = 2 * atan2(sqrt(aHarv), sqrt(1 - aHarv))
    return (R * c).toFloat()
}


@Composable
fun rememberLocationState(): State<SimpleLatLng?> {
    val context = LocalContext.current
    val locationState = remember { mutableStateOf<SimpleLatLng?>(null) }

    LaunchedEffect(Unit) {
        val granted = ContextCompat.checkSelfPermission(
            context, Manifest.permission.ACCESS_FINE_LOCATION
        ) == PackageManager.PERMISSION_GRANTED

        Log.d("GPS", "現在の位置情報パーミッション状態: ${if (granted) "許可" else "未許可"}")
    }

    LaunchedEffect(Unit) {
        FixedLocation.fixed(context)?.let { (lat, lon) ->
            locationState.value = SimpleLatLng(lat, lon)
            return@LaunchedEffect
        }
        try {
            val fused = LocationServices.getFusedLocationProviderClient(context)

            val location = try {
                if (ActivityCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION)
                    != PackageManager.PERMISSION_GRANTED
                ) {
                    Log.e("GPS", "位置情報パーミッション未許可")
                    null
                } else {
                    fused.lastLocation.await()
                }
            } catch (e: Exception) {
                Log.e("GPS", "await() failed", e)
                null
            }

            if (location != null) {
                locationState.value = SimpleLatLng(location.latitude, location.longitude)
                Log.d("GPS", "取得成功: ${location.latitude}, ${location.longitude}")
            } else {
                Log.w("GPS", "location == null")
            }
        } catch (e: SecurityException) {
            Log.e("GPS", "パーミッション例外", e)
        } catch (e: Exception) {
            Log.e("GPS", "位置取得時例外", e)
        }
    }

    return locationState
}


/**
 * 任意のUIの上に、無操作状態が続いたらデカ文字時計をオーバーレイ表示するコンポーザブル
 *
 * @param idleMillis 無操作で時計を表示するまでの時間（ミリ秒）
 * @param content 通常の画面（onUserInteraction を必ず各操作で呼び出す）
 */@Composable
fun ClockOverlayController(
    idleMillis: Long = 60_000,
    content: @Composable (onUserInteraction: () -> Unit) -> Unit
) {
    val context = LocalContext.current
    android.util.Log.d("ClockOverlayController", "ここまで来たよ")
    val fusedLocationClient = remember {
        LocationServices.getFusedLocationProviderClient(context)
    }
//    var latLngState: State<SimpleLatLng?> = rememberLocationState()
//    val latLngState = rememberLocationState()  // ← 呼び出すだけ
    val latLngState: MutableState<SimpleLatLng?> = remember { mutableStateOf(null) }

    var lastInteractionTime by rememberSaveable { mutableStateOf(System.currentTimeMillis()) }
    var showClock by remember { mutableStateOf(false) }
    // 🌤 天気情報を保持する状態を remember で定義
    val weatherState = remember { mutableStateOf<WeatherInfo?>(null) }

// 型を明示して null 初期化
//    val latLngState = remember { mutableStateOf<SimpleLatLng?>(null) }
//    val latLngState = remember { mutableStateOf<SimpleLatLng?>(null) }

    // 📍 位置情報取得：初回のみ
    LaunchedEffect(Unit) {
        // デバッグ用：東京駅
//        latLngState.value = SimpleLatLng(35.6812, 139.7671)

//        try {
//            fusedLocationClient.lastLocation.addOnSuccessListener { location ->
//                location?.let {
//                    latLngState.value = SimpleLatLng(it.latitude, it.longitude)
///                    latLngState.value = LatLng(it.latitude, it.longitude)
//                }
//            }
//        } catch (e: SecurityException) {
//            Log.e("ClockOverlay", "Location permission denied", e)
//        }
    }

    // 通話中・着信中は時計／レーダーを出さない
    val sipChannels by com.radikkoplayer.sip.SipManager.channels.collectAsState()
    val inCall = sipChannels.any { it.status != "IDLE" }

    // ⏱️ 無操作監視タイマー
    LaunchedEffect(lastInteractionTime, inCall) {
        showClock = false
        if (inCall) return@LaunchedEffect
        delay(idleMillis)
        showClock = true
    }

    // 画面のどこを触っても操作ありとみなす（各ボタンが onUserInteraction を呼ばなくてもタイマーをリセット）
    Box(modifier = Modifier.fillMaxSize().pointerInput(Unit) {
        awaitPointerEventScope {
            while (true) {
                awaitPointerEvent(androidx.compose.ui.input.pointer.PointerEventPass.Initial)
                lastInteractionTime = System.currentTimeMillis()
            }
        }
    }) {
        // 🎮 通常画面
        content {
            lastInteractionTime = System.currentTimeMillis()
        }
        // 時計を出すたびに位置を取り直す（設定で固定の位置を変えた時・GPS で動いた時に天気の場所を追う）
        LaunchedEffect(showClock) {
            if (!showClock) return@LaunchedEffect
            val (lat, lon) = getCurrentLocation(context) ?: return@LaunchedEffect
            if (latLngState.value?.let { it.latitude == lat && it.longitude == lon } != true)
                latLngState.value = SimpleLatLng(lat, lon)
        }
        if (showClock) {
            if (latLngState.value != null) {
                val latLng = latLngState.value!!

                WeatherAwareClockScreen(
                    latitude = latLng.latitude,
                    longitude = latLng.longitude,
                    apiKey = "c5c808c6d7b255765166faaa1678e2a6",  // ← 必要に応じて外部定義
                    onExit = {
                        lastInteractionTime = System.currentTimeMillis()
                        showClock = false
                    }
                )
            } else {
                // 緯度経度が未取得時の暫定表示（シンプルな時計など）
                ClockScreen(
                    onExit = {
                        lastInteractionTime = System.currentTimeMillis()
                        showClock = false
                    },
                    weather = null,
                    weatherError = false
                )
            }
        }
    }
}

@Composable
fun ClockScreen(
    onExit: () -> Unit,
    weather: WeatherInfo?,             // null: 未取得
    weatherError: Boolean,             // true: 取得失敗
    modifier: Modifier = Modifier.fillMaxSize(),
    indoor: List<com.radikkoplayer.data.weather.IndoorReading>? = null,   // null なら自分で Home Assistant から取る
    manageImmersive: Boolean = true   // false: 呼び出し側が全画面を管理(レーダーと交互の時、出入りのたびに画面がずれないように)
) {
    val time = remember { mutableStateOf(currentTimeAsString()) }
    val ownIndoor = remember { mutableStateOf<List<com.radikkoplayer.data.weather.IndoorReading>>(emptyList()) }
    val date = remember { mutableStateOf(currentDateString()) }
    val context = LocalContext.current
    val activity = context as? Activity

    DisposableEffect(Unit) {
        if (manageImmersive) activity?.setImmersiveMode(true)
        onDispose { if (manageImmersive) activity?.setImmersiveMode(false) }
    }

    LaunchedEffect(Unit) {
        while (true) {
            time.value = currentTimeAsString()
            date.value = currentDateString()
            delay(1000)
        }
    }
    val context2 = LocalContext.current
    val online2 by com.radikkoplayer.NetworkMonitor.online.collectAsState()
    if (indoor == null) {
        LaunchedEffect(online2) {
            while (true) {
                ownIndoor.value = com.radikkoplayer.data.weather.HomeAssistant.indoor(context2)
                delay(60_000)
            }
        }
    }
    val indoorRows = indoor ?: ownIndoor.value

    Box(
        modifier = modifier
            .background(Color.Black)
            .clickable { onExit() }
            // 横向きタブレットだと高さが足りず最下段が見切れるので上下の余白は小さめ
            .padding(horizontal = 32.dp, vertical = 8.dp),
        contentAlignment = Alignment.Center
    ) {
        // 時計の形（設定の「時計画面」で選ぶ）。アナログは左に丸い時計、右に日付と天気を縦に並べる
        val analog = remember { ClockStyleSetting.analog(context) }
        if (analog) {
            AnalogClockLayout(date.value, weather, indoorRows)
        } else
        Column(horizontalAlignment = Alignment.CenterHorizontally) {

            // 🕒 時刻
            FixedDigitsText(
                text = time.value,
                fontSize = 220.sp,
                color = Color(0xFFDDDDDD)
            )

            Spacer(Modifier.height(16.dp))

            // 📅 日付
            FixedDigitsText(
                text = date.value,
                fontSize = 64.sp,
                color = Color(0xFFAAAAAA)
            )

            Spacer(Modifier.height(24.dp))

            // 🟦 天気情報（常にセクションは出す。未取得は "--" 表示）
            // 予報文（気象庁は「晴れ　昼前　から　昼過ぎ　くもり」と全角空白で区切るので半角にして少しでも短くする）
            val forecastText = "🌤 ${weather?.condition?.replace('　', ' ')?.replace(Regex(" +"), " ")?.trim() ?: "--"}"
            // 室内（Home Assistant の場所1）があれば、湿度と気温の欄をその値に差し替える（場所2は表示しない）
            val place1 = indoorRows.getOrNull(0)
            val humidityText = place1?.let { "💧 湿度: ${it.humidity?.let { h -> "%.0f".format(h) } ?: "--"}%" }
                ?: "💧 湿度: ${weather?.humidity ?: "--"}%"
            val tempNowText = place1?.let { "🌡️ ${it.label}: ${it.temp?.let { t -> "%.1f".format(t) } ?: "--"}°C" }
                ?: "🌡️ 屋外: ${weather?.tempNow?.let { "%.1f".format(it) } ?: "--"}°C"

            // 予報文は1行まるごと使う（他の値と横に並べると長い予報で字がかなり小さくなるため）
            // その下は 3列×2行。データ提供元も右下のマスに入れて、全体の行数は前と同じにする
            val cell: @Composable RowScope.(String) -> Unit = { text ->
                Text(
                    text = text,
                    fontSize = 36.sp,
                    fontFamily = FontFamily.Monospace,
                    color = Color(0xFFAAAAAA),
                    maxLines = 1,
                    modifier = Modifier.weight(1f)
                )
            }
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 32.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                // 予報文は大きめの字のまま、入りきらない時だけ横に流す（短い時は止まって表示）
                @OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
                Text(
                    text = forecastText,
                    fontSize = 44.sp,
                    color = Color.White,
                    maxLines = 1,
                    modifier = Modifier
                        .fillMaxWidth()
                        .basicMarquee(
                            iterations = Int.MAX_VALUE,
                            initialDelayMillis = 2_000,
                            repeatDelayMillis = 3_000,
                            spacing = androidx.compose.foundation.MarqueeSpacing(120.dp),
                            velocity = 60.dp
                        )
                )

                Spacer(modifier = Modifier.height(8.dp))

                Row(modifier = Modifier.fillMaxWidth()) {
                    cell("🌞 最⾼: ${weather?.tempMax ?: "--"}°C")
                    cell("❄️ 最低: ${weather?.tempMin ?: "--"}°C")
                    cell("☔ 降水: ${weather?.pop ?: "--"}%")
                }

                Spacer(modifier = Modifier.height(8.dp))

                Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.Bottom) {
                    cell(humidityText)
                    cell(tempNowText)
                    Text(
                        text = "データ提供: ${weather?.provider?.name ?: "--"}",
                        fontSize = 22.sp,
                        color = Color(0xFF666666),
                        maxLines = 1,
                        modifier = Modifier.weight(1f)
                    )
                }
            }
                }
        // 鍵の状態（Home Assistant で選んだ鍵がある時だけ）
        LockBadges(Modifier.align(Alignment.TopEnd))
    }
}

/**
 * 時計画面の右上に鍵の状態を出す。開いている時は押すと確認してから閉める（開ける操作は置かない）。
 * SESAME など、閉めてから HA の状態が変わるまで1分ほどかかる鍵があるので、その間は「閉めています」と出す
 */
@Composable
private fun LockBadges(modifier: Modifier) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val ha = com.radikkoplayer.data.weather.HomeAssistant
    if (ha.lockEntities(context).isEmpty()) return
    var locks by remember { mutableStateOf<List<com.radikkoplayer.data.weather.HomeAssistant.LockState>>(emptyList()) }
    // 閉める指示を出した鍵と、その時刻
    val locking = remember { mutableStateMapOf<String, Long>() }
    var confirm by remember { mutableStateOf<com.radikkoplayer.data.weather.HomeAssistant.LockState?>(null) }
    LaunchedEffect(Unit) {
        while (true) {
            locks = ha.locks(context)
            val now = System.currentTimeMillis()
            locks.forEach { l -> if (l.state == "locked" || now - (locking[l.entity] ?: now) > 120_000) locking.remove(l.entity) }
            // 閉めている途中は早めに見直す
            delay(if (locking.isEmpty()) 15_000 else 3_000)
        }
    }
    Column(modifier, horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(6.dp)) {
        locks.forEach { l ->
            val (text, color) = when {
                l.state == "locked" -> "🔒 施錠" to Color(0xFF66DD99)
                l.entity in locking || l.state == "locking" -> "⏳ 閉めています…" to Color(0xFF99CCFF)
                l.state == "unlocked" || l.state == "open" -> "🔓 開いています" to Color(0xFFFF9966)
                l.state == "jammed" -> "⚠ 途中で止まりました" to Color(0xFFFF4444)
                else -> "⚠ 鍵と通信できません" to Color(0xFF888888)
            }
            val canLock = l.state != "locked" && l.entity !in locking && l.state != "unavailable"
            Text(
                text = if (locks.size > 1) "${l.name} $text" else text,
                fontSize = 30.sp, color = color, maxLines = 1,
                modifier = Modifier
                    .background(Color(0xFF1A1A22), RoundedCornerShape(12.dp))
                    .clickable(enabled = canLock) { confirm = l }
                    .padding(horizontal = 16.dp, vertical = 6.dp)
            )
        }
    }
    confirm?.let { l ->
        androidx.compose.material3.AlertDialog(
            onDismissRequest = { confirm = null },
            title = { Text("鍵を閉めますか？") },
            text = { Text("${l.name} を閉めます。") },
            confirmButton = {
                androidx.compose.material3.TextButton(onClick = {
                    confirm = null
                    locking[l.entity] = System.currentTimeMillis()
                    scope.launch(kotlinx.coroutines.Dispatchers.IO) {
                        if (!ha.lock(context, l.entity)) locking.remove(l.entity)
                    }
                }) { Text("閉める") }
            },
            dismissButton = { androidx.compose.material3.TextButton(onClick = { confirm = null }) { Text("やめる") } }
        )
    }
}


/**
 * 数字だけ同じ幅の枠に入れて並べる（時計・日付が秒ごとに横へブレないように）。
 * 端末のフォントは数字の幅がそろっていないことがあるので、0〜9 で一番広い幅に合わせる
 */
@Composable
private fun FixedDigitsText(text: String, fontSize: TextUnit, color: Color) {
    val measurer = androidx.compose.ui.text.rememberTextMeasurer()
    val density = LocalDensity.current
    BoxWithConstraints {
        // 数字の幅を一番広いものにそろえると全体が広がるので、画面幅に収まらなければ字を小さくする
        val maxPx = constraints.maxWidth.toFloat()
        val baseStyle = androidx.compose.ui.text.TextStyle(fontSize = fontSize)
        val baseDigitPx = remember(fontSize, density) {
            ('0'..'9').maxOf { measurer.measure(it.toString(), baseStyle).size.width }
        }
        val totalPx = text.sumOf { c ->
            if (c.isDigit()) baseDigitPx else measurer.measure(c.toString(), baseStyle).size.width
        }
        val scale = if (constraints.hasBoundedWidth && totalPx > maxPx * 0.95f) maxPx * 0.95f / totalPx else 1f
        val size = fontSize * scale
        val digitWidth = with(density) { (baseDigitPx * scale).toDp() }
        Row(verticalAlignment = Alignment.CenterVertically) {
            text.forEach { c ->
                if (c.isDigit()) {
                    Box(Modifier.width(digitWidth), contentAlignment = Alignment.Center) {
                        Text(c.toString(), fontSize = size, color = color, maxLines = 1, softWrap = false)
                    }
                } else {
                    Text(c.toString(), fontSize = size, color = color, maxLines = 1, softWrap = false)
                }
            }
        }
    }
}

private fun currentTimeAsString(): String {
    val calendar = Calendar.getInstance()
    val formatter = SimpleDateFormat("HH:mm:ss", Locale.getDefault())
    return formatter.format(calendar.time)
}

private fun currentDateString(): String {
    val calendar = Calendar.getInstance()
    val formatter = SimpleDateFormat("yyyy/MM/dd (EEE)", Locale.getDefault())
    return formatter.format(calendar.time)
}


fun Activity.setImmersiveMode(enable: Boolean) {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
        window.setDecorFitsSystemWindows(false)  // ← 追加
        val controller = window.insetsController ?: return
        if (enable) {
            controller.hide(WindowInsets.Type.statusBars() or WindowInsets.Type.navigationBars())
            controller.systemBarsBehavior =
                WindowInsetsController.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        } else {
            controller.show(WindowInsets.Type.statusBars() or WindowInsets.Type.navigationBars())
            window.setDecorFitsSystemWindows(true) // ← 戻す
        }
    } else {
        @Suppress("DEPRECATION")
        if (enable) {
            window.decorView.systemUiVisibility =
                View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY or
                        View.SYSTEM_UI_FLAG_FULLSCREEN or
                        View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
        } else {
            window.decorView.systemUiVisibility = View.SYSTEM_UI_FLAG_VISIBLE
        }
    }
}


fun weatherIcon(condition: String): String = when (condition.lowercase()) {
    "晴れ", "clear" -> "☀️"
    "曇り", "clouds" -> "☁️"
    "雨", "rain" -> "🌧️"
    "雪", "snow" -> "❄️"
    "雷", "thunderstorm" -> "⛈️"
    "霧", "mist", "fog", "haze" -> "🌫️"
    else -> "🌈"
}
// データクラス（API側 JSON に合わせて）
data class WeatherApiResponse(
    val weather: List<WeatherCondition>,
    val main: MainInfo
)
data class WeatherCondition(
    val main: String,
    val icon: String
)
data class MainInfo(
    val temp: Float,
    val temp_min: Float,
    val temp_max: Float,
    val humidity: Int
)

// Retrofit インターフェース
interface WeatherApi {
    @GET("weather")
    suspend fun getCurrent(
        @Query("lat") lat: Double,
        @Query("lon") lon: Double,
        @Query("units") units: String = "metric",
        @Query("appid") apiKey: String
    ): WeatherApiResponse
}
@Composable
fun WeatherAwareClockScreen(
    latitude: Double,
    longitude: Double,
    apiKey: String,
    onExit: () -> Unit
) {
    var showRadar by remember { mutableStateOf(false) }
    // 全画面はここで持つ。時計とレーダーの切り替えで外すと、上のバーが出入りして画面が上下にずれる
    val immersiveActivity = LocalContext.current as? Activity
    DisposableEffect(Unit) {
        immersiveActivity?.setImmersiveMode(true)
        onDispose { immersiveActivity?.setImmersiveMode(false) }
    }
    // 今回出すのが詳細か。この画面は作り直されることがあるので、交互の状態は RadarCache 側で持つ
    var radarDetail by remember { mutableStateOf(false) }

    /*
    // 毎分0秒 ±5秒は時計優先
    val nowTime by produceState(initialValue = LocalTime.now()) {
        while (true) {
            value = LocalTime.now()
            delay(1000)
        }
    }
    val sec = nowTime.second
    val isTimingImportant = sec in 55..59 || sec in 0..4
*/
    // 10秒おきにレーダー表示（ただし0秒付近を除く）。設定が「雨雲がある時だけ」なら、画面に映る範囲に雨雲が無い時は時計だけ
    val radarContext = LocalContext.current
    LaunchedEffect(Unit) {
        while (true) {
            // レーダーを出していない間も雨雲の有無を最新にしておく（更新時刻でなければ何もしない）
            refreshRadarInBackground(radarContext)
            val now = LocalTime.now()
            val millis = ( now.nano / 1_000_000 + 5_000 ) % 10_000
            // 次の10秒境界までの残り時間をミリ秒で計算
//            val delayMs = ((10_000L - ((sec * 1000L) + millis) % 10_000L))
//            val sec = (( now.second + 5 ) % 10 ) * 10000
//            val isTimingImportant = sec in 55..59 || sec in 0..4
            val isTimingImportant = (( now.second + 5 ) / 10 ) % 2

            delay(millis.toLong())
//            if (!isTimingImportant) {
            if (isTimingImportant == 0 && RadarDisplaySetting.shouldShow(radarContext)) {
                // 時計 → 広域 → 時計 → 詳細（県内程度）→ … と交互に出す
                radarDetail = RadarCache.nextIsDetail()
                showRadar = true
                delay(10_000)
                showRadar = false
            }
        }
    }
//    val weatherState = remember { mutableStateOf<WeatherInfo?>(null) }

    val weatherState = remember { mutableStateOf<WeatherInfo?>(null) }
    val context = LocalContext.current

    // （旧: WeatherRepository 経由の取得。下の OutdoorWeather と結果を取り合うので無効化）
    // 屋外の天気（気象庁の予報＋アメダス）。OutdoorWeather 側で10分キャッシュするので、ここは1分毎に聞くだけ
    val indoorState = remember { mutableStateOf<List<com.radikkoplayer.data.weather.IndoorReading>>(emptyList()) }
    // ネットワークが戻ったら待たずに取り直す（online が変わると LaunchedEffect がやり直しになる）
    val online by com.radikkoplayer.NetworkMonitor.online.collectAsState()
    LaunchedEffect(latitude, longitude, online) {
        while (true) {
            weatherState.value = com.radikkoplayer.data.weather.OutdoorWeather.get(latitude, longitude)
            indoorState.value = com.radikkoplayer.data.weather.HomeAssistant.indoor(context)
            delay(60_000)
        }
    }
//    weatherState.value = updateWeatherIfNeeded( context, station: StationInfo )
    Box(
        modifier = Modifier
            .fillMaxSize()
//            .background(Color.Black)
            .then(
                if (!showRadar /*|| isTimingImportant*/)
                    Modifier.background(Color.Black) // 時計時だけクリア
                else
                    Modifier // レーダー時は背景を塗らない
            )
            .clickable { onExit() }
    ) {
        if (showRadar /*&& !isTimingImportant*/) {
            // 🌧️ 雨雲レーダー表示
//            CenteredTileMap(zoom = 9)
//            RadarMapRenderer(private val screenWidth: Int, private val screenHeight: Int) {}

                RadarMapRenderer(detail = radarDetail) // ✅ OK

/*            RadarScreenSimple(
                onExit = {
                // 戻る動作：何もせず再表示でもOK
                }
            )
*/
        } else {
            // ⏰ 時計表示（天気付き）
            ClockScreen(
                onExit = onExit,
//                weather = null, // ← まだ未取得なら null
//                weatherError = false
                weather = weatherState.value,
                weatherError = (weatherState.value == null),
                indoor = indoorState.value,
                manageImmersive = false
            )
        }
    }
}


@Composable
fun RadarScreenSimple(onExit: () -> Unit) {
    val context = LocalContext.current
    val fusedLocationClient = remember {
        LocationServices.getFusedLocationProviderClient(context)
    }
//    RadarMapScreen()

    val zoom = 9
    CenteredTileMap(zoom)

    var imageUrl by remember { mutableStateOf<String?>(null) }

    // 位置情報を保持するステート
    var location by remember { mutableStateOf<Pair<Double, Double>?>(null) }

    // 位置情報の取得
    LaunchedEffect(Unit) {
        try {
            val loc = withContext(Dispatchers.IO) {
                val granted = ContextCompat.checkSelfPermission(
                    context, Manifest.permission.ACCESS_FINE_LOCATION
                ) == PackageManager.PERMISSION_GRANTED

                if (!granted) {
                    Log.e("Location", "❌ パーミッションなし")
                    return@withContext null
                }

                suspendCancellableCoroutine<Pair<Double, Double>?> { cont ->
                    try {
                        fusedLocationClient.lastLocation
                            .addOnSuccessListener { location ->
                                if (location != null) {
                                    cont.resume(Pair(location.latitude, location.longitude))
                                } else {
                                    cont.resume(null)
                                }
                            }
                            .addOnFailureListener {
                                cont.resume(null)
                            }
                    } catch (e: SecurityException) {
                        Log.e("Location", "❌ SecurityException: ${e.message}")
                        cont.resume(null)
                    }
                }
            }
            location = loc
        } catch (e: Exception) {
            Log.e("Radar", "位置取得失敗: ${e.message}")
        }
    }

//    var imageUrl by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(location) {
        if (location == null) return@LaunchedEffect
        while (true) {
            try {
                val frameId = fetchLatestRainViewerFrameId()
                if (frameId != null) {
                    // 近畿を基準にした経験値補正
                    val baseLatOffset = 0f
                    val baseLonOffset = 0f
                    val adjustedZoom = zoom  // RainViewerは512pxタイルなので+1補正

                    // ズーム9を基準としてスケール
                    val scale = 1.0     //2.0.pow(9 - adjustedZoom)
                    val loc = location ?: return@LaunchedEffect

        //            val (xRaw, yRaw) = latLonToTileXY(loc.second + baseLonOffset, loc.first + baseLatOffset, zoom)

                    val (xRaw, yRaw) = latLonToTileXY(loc.first + baseLatOffset * scale, loc.second + baseLonOffset * scale, adjustedZoom)
                    val rvScale = 1.0 //256.0 / 512.0
                    val x = xRaw * rvScale
                    val y = yRaw * rvScale

        //            val (x, y) = latLonToTileXY(loc.first + baseLatOffset * scale, loc.second + baseLonOffset * scale, adjustedZoom)

                    val url = buildRainViewerUrl(frameId, x.roundToInt(), y.roundToInt(), adjustedZoom)
                    Log.d("Radar", "imageUrl = $url")
                    imageUrl = url
                } else {
                    Log.e("Radar", "フレームID取得に失敗")
                }
            } catch (e: Exception) {
                Log.e("Radar", "❌ 更新エラー: ${e.message}")
            }
            // RainViewerは5〜10分間隔で更新（300秒）
            delay(5 * 60 * 1000)
        }
    }

    Box(modifier = Modifier.fillMaxSize()) {
        if (imageUrl != null) {
            AsyncImage(
                model = imageUrl,
                contentDescription = "雨雲レーダー",
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
                onError = {
                    Log.e("Radar", "画像読み込み失敗: $it")
                }
            )

            // デバッグ表示：URL
            Box(
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .background(Color(0xAA000000))
                    .padding(8.dp)
            ) {
                Text(
                    text = imageUrl ?: "",
                    color = Color.White,
                    fontSize = 12.sp
                )
            }
        }

        // 戻るボタン
        Box(modifier = Modifier.align(Alignment.TopEnd).padding(16.dp)) {
            Button(onClick = onExit) {
                Text("戻る")
            }
        }
    }
}


/*
fun latLonToTileXY(lat: Double, lon: Double, zoom: Int): Pair<Double, Double> {
    val n = 2.0.pow(zoom)
    val x = (lon + 180.0) / 360.0 * n
    val y = (1 - ln(tan(Math.toRadians(lat)) + 1 / cos(Math.toRadians(lat))) / PI) / 2.0 * n
    return x to y
}
*/


fun buildRainViewerUrl(frameId: String, x: Int, y: Int, zoom: Int): String {
    return "https://tilecache.rainviewer.com/v2/radar/$frameId/512/$zoom/$x/$y/2/1_1.png"
}

/*
suspend fun fetchLatestRainViewerFrameId(): Int? {
    return try {
        val url = URL("https://api.rainviewer.com/public/weather-maps.json")
        val connection = url.openConnection() as HttpURLConnection
        connection.connect()
        val reader = BufferedReader(InputStreamReader(connection.inputStream))
        val json = JSONObject(reader.readText())
        val frames = json.getJSONObject("radar").getJSONArray("past")
        val latest = frames.getJSONObject(frames.length() - 1)
        latest.getInt("time")
    } catch (e: Exception) {
        Log.e("RainViewer", "frame ID fetch failed", e)
        null
    }
}
*/

suspend fun fetchLatestRainViewerFrameId(): String? {
    return withContext(Dispatchers.IO) {
        try {
            val url = URL("https://api.rainviewer.com/public/weather-maps.json")
            val connection = url.openConnection() as HttpURLConnection
            connection.connect()
            val reader = BufferedReader(InputStreamReader(connection.inputStream))
            val json = JSONObject(reader.readText())
            val frames = json.getJSONObject("radar").getJSONArray("past")
            val latest = frames.getJSONObject(frames.length() - 1)
            latest.getString("path").removePrefix("/v2/radar/")   // ← ✅ "time" ではなく "path"
//            unixStringToJstString(latest.getString("path").removePrefix("/v2/radar/") )
        } catch (e: Exception) {
            Log.e("RainViewer", "frame ID fetch failed", e)
            null
        }
    }
}


fun unixStringToJstString(unixTimeStr: String): String {
    return try {
        val unixTime = unixTimeStr.toLong()
        val date = Date(unixTime * 1000) // 秒→ミリ秒
        val format = SimpleDateFormat("yyyy/MM/dd HH:mm:ss", Locale.JAPAN)
        format.timeZone = TimeZone.getTimeZone("Asia/Tokyo")
        format.format(date)
    } catch (e: Exception) {
        "不明"
    }
}


/*
@Composable
fun RadarMapScreen() {
    val context = LocalContext.current
    val zoom = 11
    val configuration = LocalConfiguration.current
    val density = LocalDensity.current

    val tileMapLayout by produceState<TileMapLayout?>(null, Unit) {
        value = withContext(Dispatchers.IO) {
            calculateTileMapLayout(
                zoom = zoom,
                density = density,
                screenWidthDp = configuration.screenWidthDp,
                screenHeightDp = configuration.screenHeightDp,
                getCurrentLocation = { getCurrentLocation(context) }
            )
        }
    }

    Box(Modifier.fillMaxSize()) {
        if (tileMapLayout == null) {
            CircularProgressIndicator(Modifier.align(Alignment.Center))
        } else {
            val layout = tileMapLayout!!

            Box(Modifier.fillMaxSize()) {
                for (dy in 0 until layout.tileCountY) {
                    Row {
                        for (dx in 0 until layout.tileCountX) {
                            val x = layout.offsetStartX + dx
                            val y = layout.offsetStartY + dy
                            val offsetX = (dx * layout.tileSizeDp.value).dp
                            val offsetY = (dy * layout.tileSizeDp.value).dp

                            val rainBitmap by produceState<ImageBitmap?>(null, zoom, x, y) {
                                value = RainTileProvider.getRainTile(context, zoom, x, y)
                            }

                            if (rainBitmap != null) {
                                Image(
                                    bitmap = rainBitmap!!,
                                    contentDescription = null,
                                    modifier = Modifier
                                        .size(layout.tileSizeDp)
                                        .offset(offsetX, offsetY)
                                        .alpha(0.6f)
                                )
                            }
                        }
                    }
                }

                // 出典表記（画面右下）
                Text(
                    "地図出典：国土地理院",
                    fontSize = 10.sp,
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(4.dp)
                )
            }
//            DrawTileMap(tileMapLayout!!)
        }
    }
}
*/


@Composable
fun RadarMapSimple3x3() {
    val context = LocalContext.current
    val zoom = 11 // 市内レベルに最適
    var tileCenter by remember { mutableStateOf<Pair<Int, Int>?>(null) }
    var offsetXY by remember { mutableStateOf<Pair<Float, Float>>(0f to 0f) }

    LaunchedEffect(Unit) {
        val loc = getCurrentLocation(context) ?: return@LaunchedEffect
        val (tileX, tileY) = latLonToTileXY(loc.first, loc.second, zoom) // 小数

        val xInt = floor(tileX).toInt()
        val yInt = floor(tileY).toInt()
        tileCenter = xInt to yInt // ← Pair<Int,Int> で代入OK

        val offsetX = ((tileX - xInt) * 256).toFloat()
//        val offsetY = ((tileY - yInt) * 256).toFloat()
        val offsetY = ((tileY - yInt) * 256).toFloat()  // タイル内のYオフセット（例: 0.75 * 256 = 192）
        offsetXY = offsetX to offsetY
    }

    Box(
        modifier = Modifier
            .size(768.dp) // 256 * 3
            .graphicsLayer {
                // GPS位置を中央にするためのオフセット（画面中央 = 384px）
                translationX = 384f - offsetXY.first
                translationY = 384f - offsetXY.second
                clip = false // ← これが重要
            }
    ) {
        tileCenter?.let { (centerX, centerY) ->
            Column {
                for (dy in -1..1) {
                    Row {
                        for (dx in -1..1) {
                            val x = centerX + dx
                            val y = centerY + dy
                            val tileUrl = "https://cyberjapandata.gsi.go.jp/xyz/blank/$zoom/$x/$y.png"

                            AsyncImage(
                                model = tileUrl,
                                contentDescription = "GSI tile $x,$y",
                                modifier = Modifier.size(256.dp)
                            )
                        }
                    }
                }
            }
        } ?: run {
            CircularProgressIndicator(Modifier.align(Alignment.Center))
        }
    }
}

@Composable
fun CenteredTileMap(zoom: Int = 11) {
    val context = LocalContext.current
    val configuration = LocalConfiguration.current
    val density = LocalDensity.current
    val cacheManager = remember { TileCacheManager(context) }

    val tileMapLayout by produceState<TileMapLayout?>(null, zoom) {
        value = calculateTileMapLayout(
            zoom = zoom,
            density = density,
            screenWidthDp = configuration.screenWidthDp,
            screenHeightDp = configuration.screenHeightDp,
            getCurrentLocation = { getCurrentLocation(context) }
        )
    }

    tileMapLayout?.let { layout ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer {
                    translationX = 0f
                    translationY = 0f
                    clip = false
                }
        ) {
            // 地図のタイルを描画
            Column {
                for (dy in 0 until layout.tileCountY) {
                    Row {
                        for (dx in 0 .. layout.tileCountX) {
                            val x = layout.offsetStartX + dx
                            val y = layout.offsetStartY + dy
                            val url = "https://cyberjapandata.gsi.go.jp/xyz/blank/$zoom/$x/$y.png"

                            val tileBitmap by produceState<ImageBitmap?>(null, url) {
                                value = withContext(Dispatchers.IO) {
                                    cacheManager.get(url, Duration.ofMinutes(10).toMillis())
                                }
                            }

                            if (tileBitmap != null) {
                                Image(
                                    bitmap = tileBitmap!!,
                                    contentDescription = "Tile $x,$y",
                                    modifier = Modifier.size(layout.tileSizeDp),
                                    contentScale = ContentScale.FillBounds
                                )
                            } else {
                                Box(
                                    modifier = Modifier
                                        .size(layout.tileSizeDp)
                                        .background(Color.LightGray)
                                )
                            }
                        }
                    }
                }
            }

            // ← ここが追加部分：画面全体に十字線オーバーレイ
            Canvas(modifier = Modifier.fillMaxSize()) {
                val w = size.width
                val h = size.height

                // 描画位置を計算
                val tileSizePx = layout.tileSizeDp.toPx()
                val (tileX, tileY) = latLonToTileXY(layout.centerTileX, layout.centerTileY, zoom)

                val dxFromStart = tileX - layout.offsetStartX
                val dyFromStart = tileY - layout.offsetStartY

                val gpsX: Float  = dxFromStart.toFloat() * tileSizePx
                val gpsY: Float  = dyFromStart.toFloat() * tileSizePx

                // 縦線
                drawLine(
                    color = Color.Red,
                    start = Offset(gpsX, 0f),
                    end = Offset(gpsX, h),
                    strokeWidth = 2.dp.toPx()
                )

                // 横線
                drawLine(
                    color = Color.Red,
                    start = Offset(0f, gpsY),
                    end = Offset(w, gpsY),
                    strokeWidth = 2.dp.toPx()
                )
            }
        }
    }
}


/*
@Composable
fun CenteredTileMap(zoom: Int = 11) {
    val context = LocalContext.current
    val configuration = LocalConfiguration.current
    val density = LocalDensity.current

    val screenWidthPx: Float
    val screenHeightPx: Float
    with(density) {
        screenWidthPx = configuration.screenWidthDp.dp.toPx()
        screenHeightPx = configuration.screenHeightDp.dp.toPx()
    }

    val tileSizePx = 256f
    val tileSizeDp = with(density) { tileSizePx.toDp() }

    var tileCenter by remember { mutableStateOf<Pair<Int, Int>?>(null) }
    var offsetXY by remember { mutableStateOf(0f to 0f) }

    LaunchedEffect(Unit) {
        val loc = getCurrentLocation(context) ?: return@LaunchedEffect
        val (tileX, tileY) = latLonToTileXY(loc.first, loc.second, zoom)
        val centerX = floor(tileX).toInt()
        val centerY = floor(tileY).toInt()
        tileCenter = centerX to centerY

        val offsetX = ((tileX - centerX) * tileSizePx).toFloat()
        val offsetY = ((tileY - centerY) * tileSizePx).toFloat()
        offsetXY = offsetX to offsetY
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .graphicsLayer {
                val halfTilesX = ceil(screenWidthPx / tileSizePx / 2f).toInt()
                val halfTilesY = ceil(screenHeightPx / tileSizePx / 2f).toInt()
//                translationX = screenWidthPx / 2f - offsetXY.first - halfTilesX * tileSizePx
//                translationY = screenHeightPx / 2f - offsetXY.second - halfTilesY * tileSizePx
//                translationX = screenWidthPx / 2f - (halfTilesX * tileSizePx) - offsetXY.first
//                translationY = screenHeightPx / 2f - (halfTilesY * tileSizePx) - offsetXY.second
//                translationX = 0f
//                translationY = 0f
                translationX = screenWidthPx / 2f - offsetXY.first - tileSizePx * halfTilesX
                translationY = screenHeightPx / 2f - offsetXY.second - tileSizePx * halfTilesY
            }
    ) {
        tileCenter?.let { (centerX, centerY) ->
            val halfTileCountX = ceil(screenWidthPx / tileSizePx / 2f).toInt() + 1
            val halfTileCountY = ceil(screenHeightPx / tileSizePx / 2f).toInt() + 1

            Column {
                for (dy in -halfTileCountY..halfTileCountY) {
                    Row {
                        for (dx in -halfTileCountX..halfTileCountX) {
                            val x = centerX + dx
                            val y = centerY + dy
                            val url = "https://cyberjapandata.gsi.go.jp/xyz/blank/$zoom/$x/$y.png"
                            AsyncImage(
                                model = url,
                                contentDescription = "Tile $x,$y",
                                modifier = Modifier.size(tileSizeDp),
                                contentScale = ContentScale.FillBounds
                            )
                        }
                    }
                }
            }

            // 中心の赤十字線（デバッグ用）
            Canvas(
                modifier = Modifier.fillMaxSize()
            ) {
                val w = size.width
                val h = size.height
                val crossSize = 20.dp.toPx()
                drawLine(
                    color = Color.Red,
                    start = Offset(w / 2f - crossSize, h / 2f),
                    end = Offset(w / 2f + crossSize, h / 2f),
                    strokeWidth = 2.dp.toPx()
                )
                drawLine(
                    color = Color.Red,
                    start = Offset(w / 2f, h / 2f - crossSize),
                    end = Offset(w / 2f, h / 2f + crossSize),
                    strokeWidth = 2.dp.toPx()
                )
                val centerX = size.width / 2
                val centerY = size.height / 2
                drawLine(color = Color.Red, start = Offset(centerX, 0f), end = Offset(centerX, size.height), strokeWidth = 2f)
                drawLine(color = Color.Red, start = Offset(0f, centerY), end = Offset(size.width, centerY), strokeWidth = 2f)

            }
        }
    }
}
*/

fun latLonToTileXY(lat: Double, lon: Double, zoom: Int): Pair<Double, Double> {
    val n = 2.0.pow(zoom)
    val x = (lon + 180.0) / 360.0 * n
    val y = (1.0 - ln(tan(Math.toRadians(lat)) + 1 / cos(Math.toRadians(lat))) / Math.PI) / 2.0 * n
    return x to y
}

suspend fun getCurrentLocation(context: Context): Pair<Double, Double>? {
    FixedLocation.fixed(context)?.let { return it }   // 設定で固定の位置を使う時は GPS を見ない
    val fusedLocationClient = LocationServices.getFusedLocationProviderClient(context)
    return withContext(Dispatchers.IO) {
        suspendCancellableCoroutine { cont ->
            try {
                fusedLocationClient.lastLocation
                    .addOnSuccessListener { location ->
                        if (location != null) {
                            cont.resume(Pair(location.latitude, location.longitude))
                        } else {
                            cont.resume(null)
                        }
                    }
                    .addOnFailureListener {
                        cont.resume(null)
                    }
            } catch (e: SecurityException) {
                cont.resume(null)
            }
        }
    }
}

/*
suspend fun getCurrentLocation(context: Context): Pair<Double, Double>? {
    return withContext(Dispatchers.IO) {
        try {
            val granted = ContextCompat.checkSelfPermission(
                context, Manifest.permission.ACCESS_FINE_LOCATION
            ) == PackageManager.PERMISSION_GRANTED

            if (!granted) {
                Log.e("Location", "❌ パーミッションなし")
                return@withContext null
            }

            val fusedLocationClient = LocationServices.getFusedLocationProviderClient(context)

            suspendCancellableCoroutine { cont: CancellableContinuation<Pair<Double, Double>?> ->
                fusedLocationClient.lastLocation
                    .addOnSuccessListener { loc ->
                        if (loc != null) {
                            cont.resume(Pair(loc.latitude, loc.longitude))
                        } else {
                            cont.resume(null)
                        }
                    }
                    .addOnFailureListener {
                        Log.e("Location", "❌ 取得失敗: ${it.message}")
                        cont.resume(null)
                    }
            }
        } catch (e: SecurityException) {
            Log.e("Location", "❌ SecurityException: ${e.message}")
            null
        }
    }
}
*/


fun clearTmpRainTiles(context: Context) {
    val rainCacheDir = File(context.cacheDir, "ram_tile_cache")
    if (!rainCacheDir.exists()) return

    val tmpFiles = rainCacheDir.listFiles { f -> f.name.startsWith("tmp_") } ?: return
    var deletedCount = 0

    tmpFiles.forEach { f ->
        if (f.isFile && f.delete()) deletedCount++
    }

    Log.i("TileCacheManager", "🧹 Cleared $deletedCount tmp_ rain tiles at startup (${rainCacheDir.path})")
}


enum class CacheMode {
    DISK_CACHE,   // 通常の地図タイル（長期）
    RAM_CACHE     // 雨雲レーダータイルなど短期キャッシュ
}


class TileCacheManager(
    private val context: Context,
    private val cacheMode: CacheMode = CacheMode.DISK_CACHE) {

    internal  val cacheDir: File = when (cacheMode) {
        CacheMode.RAM_CACHE ->
//            File(context.codeCacheDir, "ram_tile_cache")   // RAM相当（短期）
          File(context.cacheDir, "ram_tile_cache")   // RAM相当（短期）
        CacheMode.DISK_CACHE ->
            File(context.cacheDir, "tile_cache")           // 永続ディスクキャッシュ
    }

    private val cleanupMark = File(cacheDir, ".last_cleanup")   // ← 宣言を明示

    init {
        if (!cacheDir.exists()) {
            cacheDir.mkdirs()
            Log.d("TileCacheManager", "📁 Cache directory created: ${cacheDir.path}")
        } else {
            Log.d("TileCacheManager", "📁 Cache directory exists: ${cacheDir.path}")
        }
    }


    object TileDownloadRegistry {
        private val active = mutableSetOf<String>()

        fun isDownloading(url: String): Boolean = synchronized(active) { url in active }

        fun markStart(url: String) = synchronized(active) {
            active.add(url)
            Log.d("TileRegistry", "▶ start (${active.size}) $url")
        }
        fun markEnd(url: String) = synchronized(active) {
            active.remove(url)
            Log.d("TileRegistry", "■ end   (${active.size}) $url")
        }
    }

    private fun makeBlankTile(): ImageBitmap {
        // 透過の1ピクセル画像（例：透明タイル）
        val bmp = Bitmap.createBitmap(1, 1, Bitmap.Config.ARGB_8888)
        bmp.eraseColor(android.graphics.Color.TRANSPARENT)
        return bmp.asImageBitmap()
    }

    fun safeTileFileName(tileUrl: String): String {
        // スラッシュを区切りに分割
        val parts = tileUrl.split("/")
        val size = parts.size

        // 末尾3つが x, y, filename (例: 448, 202, "1_1.png")
        val name = parts.getOrNull(size - 1)?.replace("/", "_") ?: "unknown"
        val y = parts.getOrNull(size - 2)?.replace("/", "_") ?: "y"
        val x = parts.getOrNull(size - 3)?.replace("/", "_") ?: "x"
        val zoom = parts.getOrNull(size - 4)?.replace("/", "_") ?: "z"

        // データ種別（rain/map）を先頭に
        val type = when {
            tileUrl.contains("rainviewer", ignoreCase = true) -> "rain"
            tileUrl.contains("gsi.go.jp", ignoreCase = true) -> "map"
            else -> "tile"
        }

        // 例: rain_z9_x448_y202_1_1.png
        return "${type}_z${zoom}_x${x}_y${y}_$name"
    }

    /**
     * URLのタイル画像をキャッシュから取得またはダウンロード
     * @param tileUrl タイル画像のURL
     * @param intervalMillis キャッシュ有効期間（ミリ秒）
     */

    suspend fun get(tileUrl: String, intervalMillis: Long): ImageBitmap = withContext(Dispatchers.IO) {
        maybeLaunchDailyCleanup()

//        override val baseUrl = "https://cyberjapandata.gsi.go.jp/xyz/pale"
        val cacheKey = tileUrl
            // フレーム指定（timestamp または path のハッシュ）は "latest" にまとめ、新フレーム取得中は前のフレームを表示する
            .replace(Regex("""/v2/radar/[0-9a-f]+/"""), "/v2/radar/latest/") // 先にこれ
            .replace("https://tilecache.rainviewer.com/v2/radar/", "")
            .replace("https://cyberjapandata.gsi.go.jp/xyz/pale/", "")
            .replace("/", "_")
            .replace(":", "_")
        val cacheFile = File(cacheDir, "$cacheKey.png")
        val tmpFile = File(cacheDir, "tmp_$cacheKey.png")  // ✅ 一時キャッシュ
        val timediff = System.currentTimeMillis() - cacheFile.lastModified()
        val lastModified = cacheFile.lastModified()
        val now = System.currentTimeMillis()
        val need = timediff >= intervalMillis
        Log.d("TileCacheManager", "cacheKey=$cacheKey now=$now lastModified=$lastModified need=$need")

        val expired = cacheFile.exists() &&
                (System.currentTimeMillis() - cacheFile.lastModified() >= intervalMillis)

        // まずキャッシュを読み込む（同期）
        // 雨雲は "latest" 名で保存しているので、古すぎるキャッシュ（30分超）は最新として出さない
        val tooOld = tileUrl.contains("rainviewer") && cacheFile.exists() &&
                System.currentTimeMillis() - cacheFile.lastModified() > 30 * 60 * 1000L
        val bmp = if (tooOld) null else runCatching { loadBitmapFromFile(cacheFile) }.getOrNull()
        if (bmp != null) {
            Log.d("TileCacheManager", "♻️ Using cached tile: ${cacheFile.name} expired=$expired")
            if (!expired) {
                return@withContext bmp
            }
        }
        // 一度も取ったことが無いタイル（新しいズームなど）は、その場で取って返す
        // （裏で取ると tmp_ のまま正式化されるまで空白のタイルが出続ける）
        if (bmp == null && !cacheFile.exists()) {
            runCatching { downloadAndCache(tileUrl, cacheFile) }
                .onSuccess { return@withContext it }
                .onFailure { Log.w("TileCacheManager", "⚠️ First download failed: ${it.message}") }
        }
        // 有効期限切れなら非同期で再DL
        CoroutineScope(Dispatchers.IO).launch {
//            TileDownloadRegistry.markStart(tileUrl)
            try {
                downloadAndCache(tileUrl, tmpFile)
                Log.d("TileCacheManager", "⬇️ Async refreshed: ${cacheFile.name}")
            } catch (e: Exception) {
                Log.w("TileCacheManager", "⚠️ Async refresh failed: ${e.message}")
//            } finally {
//                TileDownloadRegistry.markEnd(tileUrl)
            }
        }
        if (bmp != null) {
            return@withContext bmp
        }
        else {
            Log.d("TileCacheManager", "makeBlankTile()")
            makeBlankTile() // フォールバック
        }
/*
        // キャッシュがない or 壊れている場合のみ同期DL
        Log.w("TileCacheManager", "⏳ No cache. Downloading: $tileUrl")
        return@withContext try {
            val newBmp = downloadAndCache(tileUrl, tmpFile)
            Log.d("TileCacheManager", "✅ Download complete: ${cacheFile.name}")
            newBmp
        } catch (e: Exception) {
            Log.e("TileCacheManager", "❌ Download failed: ${e.message}")
            makeBlankTile() // フォールバック
        }
        */
    }


    /*
    suspend fun get(tileUrl: String, intervalMillis: Long): ImageBitmap = withContext(Dispatchers.IO) {
        maybeLaunchDailyCleanup() // ✅ 週1回の自動清掃チェック
        val encodedName = Base64.encodeToString(tileUrl.toByteArray(), Base64.URL_SAFE or Base64.NO_WRAP)
        val cacheFile = File(cacheDir, "$encodedName.png")

        // 既存キャッシュの有効期限チェック
        if (cacheFile.exists() && System.currentTimeMillis() - cacheFile.lastModified() < intervalMillis) {
            try {
                Log.d("TileCacheManager", "✅ Loaded from cache: ${cacheFile.name}")
                return@withContext loadBitmapFromFile(cacheFile)
            } catch (e: Exception) {
                Log.e("TileCacheManager", "⚠️ Failed to load cached file: ${e.message}")
                cacheFile.delete()
            }
        }

        // ネットからダウンロードしてキャッシュ
        return@withContext downloadAndCache(tileUrl, cacheFile)
    }
*/
    /** ネットからダウンロードしてキャッシュに保存（tmp→rename安全化版） */
    private suspend fun downloadAndCache(tileUrl: String, cacheFile: File): ImageBitmap = withContext(Dispatchers.IO) {
        val tmpFile = File(cacheFile.parentFile, "tmp_${cacheFile.name}")
   //     var maxRetries = 1
   //     var currentUrl = tileUrl

        if (TileDownloadRegistry.isDownloading(tileUrl)) {
            Log.w("TileCacheManager", "⏳ Already downloading: $tileUrl")
            return@withContext loadBitmapFromFile(cacheFile) // 古いキャッシュを使う
        }
        TileDownloadRegistry.markStart(tileUrl)
//        while ( true ) {
            try {
//            val connection = URL(tileUrl).openConnection()
                val connection = URL(tileUrl).openConnection() as HttpURLConnection
                connection.connect()
                val code = connection.responseCode
                if (code == 404) {
                    Log.w("TileCacheManager", "⚠️ 404 Not Found: $tileUrl")
                    throw IOException("HTTP_404") // ← あとでcatch内で判別できる
                }
                if (code != 200) {
                    throw IOException("HTTP_${code}") // 他のHTTPエラーも明示
                }
                val bmp = BitmapFactory.decodeStream(connection.getInputStream())
                    ?: throw IOException("Failed to decode image from $tileUrl")

                // tmp_ に一時保存
                FileOutputStream(tmpFile).use { out ->
                    bmp.compress(Bitmap.CompressFormat.PNG, 100, out)
                }

                // 既存ファイルを安全に置き換え
//            if (cacheFile.exists()) cacheFile.delete()
//            tmpFile.renameTo(cacheFile)

                Log.d("TileCacheManager", "⬇️ Downloaded and swapped: ${cacheFile.name}")
                return@withContext  bmp.asImageBitmap()
            } catch (e: Exception) {
/*
                if (e.message?.contains("HTTP_404") == true) {
                    Log.w("TileCacheManager", "🌀 Frame expired, switching to next timecode")
                    if ( maxRetries > 0) {
                        maxRetries--

                        // 🔁 ここで +300秒してリトライ処理へ
                        continue
                    }
                    break
            } else {
                    Log.e("TileCacheManager", "❌ Network/IO error: ${e.message}")
                    tmpFile.delete() // 途中ファイルは破棄
                    break
                }
        */
                throw e
           } finally {
                TileDownloadRegistry.markEnd(tileUrl)
           }
//        }
//        makeBlankTile()
    }

    /** キャッシュからロード */
    private fun loadBitmapFromFile(file: File): ImageBitmap {
        val bmp = BitmapFactory.decodeFile(file.absolutePath)
        return bmp.asImageBitmap()
    }

    /** キャッシュクリア */
    fun clear() {
        val deleted = cacheDir.listFiles()?.count { it.delete() } ?: 0
        Log.d("TileCacheManager", "🧹 Cleared cache: $deleted files deleted")
    }


    /** 古いファイルを削除（地図:30日、雨雲:5分） */
    fun cleanup(now: Long = System.currentTimeMillis()) {
        /*
        cacheDir.listFiles()?.forEach { file ->
            if (!file.isFile || file.name.startsWith(".")) return@forEach
            val expireMs =
                if (file.name.contains("rain", ignoreCase = true)) 3 * 5L * 60 * 1000L else 31L * 24 * 60 * 60 * 1000L
            if (now - file.lastModified() > expireMs) {
                file.delete()
                Log.d("TileCacheManager", "🗑️ Deleted expired: ${file.name}")
            }
        }
        // writeText() ではなく outputStream で記録
        runCatching {
            cacheDir.mkdirs()
            cleanupMark.outputStream().use { os ->
                os.write(now.toString().toByteArray(Charsets.UTF_8))
            }
        }
        */
    }


    /** 週1回チェックして古いキャッシュ削除を非同期実行 */
    private fun maybeLaunchDailyCleanup() {
        try {
            val now = System.currentTimeMillis()

            // readText() を使わずに 1行読み
            val last: Long = if (cleanupMark.exists()) {
                runCatching {
                    cleanupMark.inputStream().bufferedReader(Charsets.UTF_8).use { br ->
                        br.readLine()?.toLongOrNull() ?: 0L
                    }
                }.getOrDefault(0L)
            } else 0L

            val day = 24L * 60 * 60 * 1000L
            if (now - last > day) {
                Log.d("TileCacheManager", "🧭 Daily cleanup triggered (last=$last)")
                CoroutineScope(Dispatchers.IO).launch {
                    cleanup(now)
                }
            }
        } catch (e: Exception) {
            Log.w("TileCacheManager", "⚠️ Cleanup check failed: ${e.message}")
        }
    }
}


abstract class TileProviderBase(
    protected val context: Context,
    protected val cacheMode: CacheMode,
    protected val validDurationMs: Long
) {
    protected val cacheManager = TileCacheManager(context, cacheMode)
    protected abstract val baseUrl: String
    private var promotePending = false  // ← メタステーブル対策フラグ

    companion object {
        private var promotePendingGlobal = false // 全TileProviderで共有
    }

    /** 描画後に呼ばれる：tmp_付きタイルを正式化 */
    open fun promoteTmpTilesIfComplete(expectedTilesCount: Int) {
        val dir = cacheManager.cacheDir
        val tmpFiles = dir.listFiles { f -> f.name.startsWith("tmp_") } ?: return
        if (tmpFiles.isEmpty()) return

        // ---- 1st pass: 枚数チェックのみ ----
        if (!promotePendingGlobal) {
            if (tmpFiles.size >= expectedTilesCount) {
                promotePendingGlobal = true
                Log.d("TileProviderBase", "⏳ Tiles complete (${tmpFiles.size}/$expectedTilesCount), deferring rename")
            }
            return
        }

        // ---- 2nd pass: rename実行 ----
        tmpFiles.forEach { tmp ->
            if (tmp.length() <= 0) return@forEach  // 書き込み途中はスキップ
            val dst = File(dir, tmp.name.removePrefix("tmp_"))
            if (dst.exists()) dst.delete()
            tmp.renameTo(dst)
        }

        promotePendingGlobal = false
        Log.i("TileProviderBase", "✅ ${tmpFiles.size} tmp_ tiles promoted (${dir.name})")
    }

    /** 指定位置のタイルを取得 */
    open suspend fun getTile(zoom: Int, x: Int, y: Int): ImageBitmap? {
        val tileUrl = "$baseUrl/$zoom/$x/$y.png"
        return try {
            cacheManager.get(tileUrl, validDurationMs)
        } catch (e: Exception) {
            Log.e("TileProviderBase", "Tile load failed ($x,$y): ${e.message}")
            null
        }
    }
}


class MapTileProvider(context: Context)
    : TileProviderBase(context, CacheMode.DISK_CACHE, 30L * 24 * 60 * 60 * 1000L) {
//    override val baseUrl = "https://cyberjapandata.gsi.go.jp/xyz/std"
    override val baseUrl = "https://cyberjapandata.gsi.go.jp/xyz/pale"
}


class RainTileProvider(context: Context)
    : TileProviderBase(context, CacheMode.RAM_CACHE, 5L * 60 * 1000L) {

    override val baseUrl: String
        get() = "https://tilecache.rainviewer.com/v2/radar/$lastRadarTimestamp/512"

    private var lastRadarTimestamp: Long = 0L
    private var lastFetchTime: Long = 0L

    /** 表示中の雨雲フレームの観測時刻（Unix 秒、未取得は 0） */
    val frameEpochSec: Long get() = lastRadarTimestamp

    suspend fun getRainTile(
        context: Context,
        zoom: Int,
        x: Int,
        y: Int,
        validDurationMs: Long = 5 * 60 * 1000L
    ): ImageBitmap? = withContext(Dispatchers.IO) {
        val cacheManager = TileCacheManager(context, CacheMode.RAM_CACHE)

        val now = System.currentTimeMillis() / 1000
        // timestamp 更新が必要なら取得
        if ((now - lastFetchTime) >= validDurationMs || lastRadarTimestamp == 0L) {
            val ts = fetchLatestTimestamp()
            if (ts != null) {
                lastRadarTimestamp = ts
                lastFetchTime = now
                Log.d("RainTileProvider", "Updated radar timestamp=$ts")
            } else {
                Log.e("RainTileProvider", "timestamp fetch failed")
                return@withContext null
            }
        }
        // URL生成（RainViewer は timestamp 指定の URL を 410 Gone で返すようになったので、
        // weather-maps.json の path を使う）
        val framePath = rainPath.ifEmpty { "/v2/radar/$lastRadarTimestamp" }
        val tileUrl =
            "https://tilecache.rainviewer.com$framePath/512/$zoom/$x/$y/2/1_1.png"

        // キャッシュ経由で取得
        val image = cacheManager.get(tileUrl, 5 * 60 * 1000L)
        if (image == null) {
            Log.w("RainTileProvider", "Failed to get tile: $tileUrl")
        }
        image
    }

    suspend fun updateTimestampIfNeeded() {
        val now = System.currentTimeMillis()
        if ((now - lastFetchTime) >= 6 * 60 * 1000L || lastRadarTimestamp == 0L) {
            fetchLatestTimestamp()?.let {
                lastRadarTimestamp = it
                lastFetchTime = now
                Log.d("RainTileProvider", "Updated radar timestamp=$it")
            }
        }
    }


    private var rainTimestamp: Long = 0L
    private var rainLastFetchTime: Long = 0L
    private var rainPath: String = ""   // 例: "/v2/radar/9f43796136d1"


    private suspend fun fetchLatestTimestamp(): Long = withContext(Dispatchers.IO) {
        val now = System.currentTimeMillis() / 1000
        val calendar = Calendar.getInstance()
        calendar.timeInMillis = now
        val minute = calendar.get(Calendar.MINUTE)

        // RainViewerの更新タイミング安定化: 分%5が1〜2の時だけ更新を許可
        val shouldUpdate = ((minute % 5) in 1..2)

        if (!shouldUpdate && rainTimestamp != 0L) {
            Log.d("RainTileProvider", "🕒 Skipping timestamp update (minute=$minute)")
            return@withContext rainTimestamp
        }

        // 5分経過 or 強制更新時のみ実際の取得
        if ((now - rainLastFetchTime) < 5 * 60 * 1000L && rainTimestamp != 0L) {
            Log.d("RainTileProvider", "⏳ Using cached timestamp=$rainTimestamp")
            return@withContext rainTimestamp
        }

        try {
            val json = URL("https://api.rainviewer.com/public/weather-maps.json").readText()
            val radar = JSONObject(json).getJSONObject("radar")

            val pastArray = radar.optJSONArray("past")
            val newTimestamp = if (pastArray != null && pastArray.length() > 0) {
                // 最新の観測済みタイル（末尾）
                val latest = pastArray.getJSONObject(pastArray.length() - 1)
                rainPath = latest.optString("path", "")
                latest.getLong("time")
            } else {
                // フォールバック：nowcast の最初（めったに使わない）
                radar.optJSONArray("nowcast")?.optJSONObject(0)?.optLong("time") ?: 0L
            }

            Log.i("RainViewer", "🟢 Using past timestamp: $newTimestamp")

            if (newTimestamp != rainTimestamp) {
                Log.i("RainTileProvider", "✅ Radar timestamp updated ${rainTimestamp} → ${newTimestamp}")
                rainTimestamp = newTimestamp
            }

            rainLastFetchTime = now
            return@withContext rainTimestamp

        } catch (e: Exception) {
            Log.e("RainTileProvider", "⚠️ fetchLatestTimestamp failed: ${e.message}")
            return@withContext rainTimestamp
        }
    }

/*
    private suspend fun fetchLatestTimestamp(): Long? = withContext(Dispatchers.IO) {
        val now = System.currentTimeMillis()

        // ✅ 5分以内ならキャッシュ再利用
        if ((now - rainLastFetchTime) < 5 * 60 * 1000L && rainTimestamp != 0L) {
            Log.d("RainTileProvider", "⏳ Using cached timestamp=$rainTimestamp")
            return@withContext rainTimestamp
        }

        try {
            val json = URL("https://api.rainviewer.com/public/weather-maps.json").readText()
            val radar = JSONObject(json).getJSONObject("radar")

            // RainViewerの "nowcast" or "past" から取得
            val newTimestamp = radar.optJSONArray("nowcast")?.let { arr ->
                (0 until arr.length())
                    .map { arr.getJSONObject(it).getLong("time") }
                    .firstOrNull()
            } ?: radar.getJSONArray("past").getJSONObject(0).getLong("time")

            // 更新時のみログ出力
            if (newTimestamp != rainTimestamp) {
                Log.i("RainTileProvider", "🕒 Radar timestamp updated ${rainTimestamp} → ${newTimestamp}")
                rainTimestamp = newTimestamp
            }

            rainLastFetchTime = now
            return@withContext rainTimestamp

        } catch (e: Exception) {
            Log.e("RainTileProvider", "⚠️ fetchLatestTimestamp failed: ${e.message}")
            // API取得失敗時は前回値を返す（完全フォールバック）
            return@withContext rainTimestamp
        }
    }
*/

    /*
    private suspend fun fetchLatestTimestamp(): Long? = withContext(Dispatchers.IO) {
        try {
            val json = URL("https://api.rainviewer.com/public/weather-maps.json").readText()
            val root = JSONObject(json)
            val radar = root.getJSONObject("radar")

            var latestTs: Long? = null
            val nowSec = System.currentTimeMillis() / 1000L

            // ✅ まず nowcast から「未来ではなく過去 or 現在に近いもの」を探す
            if (radar.has("nowcast")) {
                val nowcast = radar.getJSONArray("nowcast")
                for (i in nowcast.length() - 1 downTo 0) {
                    val ts = nowcast.getJSONObject(i).getLong("time")
                    // 未来の予測でなく、現在時刻以前または5分未来以内
                    if (ts <= nowSec + 300) {
                        latestTs = ts
                        break
                    }
                }
            }

            // ✅ それでも見つからなければ過去フレームを使う
            if (latestTs == null && radar.has("past")) {
                val past = radar.getJSONArray("past")
                if (past.length() > 0) {
                    latestTs = past.getJSONObject(past.length() - 1).getLong("time")
                }
            }

            Log.d("RainTileProvider", "latestTs=$latestTs (now=$nowSec)")
            latestTs
        } catch (e: Exception) {
            Log.e("RainTileProvider", "fetchLatestTimestamp failed", e)
            null
        }
    }
*/
}

/*
class TileCacheManager(
    private val context: Context,
    private val cacheMode: CacheMode = CacheMode.DISK_CACHE) {

    private val cacheDir: File = when (cacheMode) {
        CacheMode.RAM_CACHE ->
            File(context.codeCacheDir, "ram_tile_cache")   // RAM相当（短期）
        CacheMode.DISK_CACHE ->
            File(context.cacheDir, "tile_cache")           // 永続ディスクキャッシュ
    }

    private val cleanupMark = File(cacheDir, ".last_cleanup")   // ← 宣言を明示

    init {
        if (!cacheDir.exists()) {
            cacheDir.mkdirs()
            Log.d("TileCacheManager", "📁 Cache directory created: ${cacheDir.path}")
        } else {
            Log.d("TileCacheManager", "📁 Cache directory exists: ${cacheDir.path}")
        }
    }

    /**
     * URLのタイル画像をキャッシュから取得またはダウンロード
     * @param tileUrl タイル画像のURL
     * @param intervalMillis キャッシュ有効期間（ミリ秒）
     */
    suspend fun get(tileUrl: String, intervalMillis: Long): ImageBitmap = withContext(Dispatchers.IO) {
        maybeLaunchDailyCleanup() // ✅ 週1回の自動清掃チェック
        val encodedName = Base64.encodeToString(tileUrl.toByteArray(), Base64.URL_SAFE or Base64.NO_WRAP)
        val cacheFile = File(cacheDir, "$encodedName.png")

        // 既存キャッシュの有効期限チェック
        if (cacheFile.exists() && System.currentTimeMillis() - cacheFile.lastModified() < intervalMillis) {
            try {
                Log.d("TileCacheManager", "✅ Loaded from cache: ${cacheFile.name}")
                return@withContext loadBitmapFromFile(cacheFile)
            } catch (e: Exception) {
                Log.e("TileCacheManager", "⚠️ Failed to load cached file: ${e.message}")
                cacheFile.delete()
            }
        }

        // ネットからダウンロードしてキャッシュ
        return@withContext downloadAndCache(tileUrl, cacheFile)
    }

    /** ネットからダウンロードしてキャッシュに保存 */
    private suspend fun downloadAndCache(tileUrl: String, cacheFile: File): ImageBitmap = withContext(Dispatchers.IO) {
        try {
            val connection = URL(tileUrl).openConnection()
            connection.connect()
            val bmp = BitmapFactory.decodeStream(connection.getInputStream())
                ?: throw IOException("Failed to decode image from $tileUrl")

            FileOutputStream(cacheFile).use { out ->
                bmp.compress(Bitmap.CompressFormat.PNG, 100, out)
            }

            Log.d("TileCacheManager", "⬇️ Downloaded and cached: ${cacheFile.name}")
            bmp.asImageBitmap()

        } catch (e: Exception) {
            Log.e("TileCacheManager", "❌ Download failed: ${e.message}")
            throw e
        }
    }

    /** キャッシュからロード */
    private fun loadBitmapFromFile(file: File): ImageBitmap {
        val bmp = BitmapFactory.decodeFile(file.absolutePath)
        return bmp.asImageBitmap()
    }

    /** キャッシュクリア */
    fun clear() {
        val deleted = cacheDir.listFiles()?.count { it.delete() } ?: 0
        Log.d("TileCacheManager", "🧹 Cleared cache: $deleted files deleted")
    }


    /** 古いファイルを削除（地図:30日、雨雲:5分） */
    fun cleanup(now: Long = System.currentTimeMillis()) {
        cacheDir.listFiles()?.forEach { file ->
            if (!file.isFile || file.name.startsWith(".")) return@forEach
            val expireMs =
                if (file.name.contains("rain", ignoreCase = true)) 5L * 60 * 1000L else 30L * 24 * 60 * 60 * 1000L
            if (now - file.lastModified() > expireMs) {
                file.delete()
                Log.d("TileCacheManager", "🗑️ Deleted expired: ${file.name}")
            }
        }
        // writeText() ではなく outputStream で記録
        runCatching {
            cacheDir.mkdirs()
            cleanupMark.outputStream().use { os ->
                os.write(now.toString().toByteArray(Charsets.UTF_8))
            }
        }
    }


    /** 週1回チェックして古いキャッシュ削除を非同期実行 */
    private fun maybeLaunchDailyCleanup() {
        try {
            val now = System.currentTimeMillis()

            // readText() を使わずに 1行読み
            val last: Long = if (cleanupMark.exists()) {
                runCatching {
                    cleanupMark.inputStream().bufferedReader(Charsets.UTF_8).use { br ->
                        br.readLine()?.toLongOrNull() ?: 0L
                    }
                }.getOrDefault(0L)
            } else 0L

            val day = 24L * 60 * 60 * 1000L
            if (now - last > day) {
                Log.d("TileCacheManager", "🧭 Daily cleanup triggered (last=$last)")
                CoroutineScope(Dispatchers.IO).launch {
                    cleanup(now)
                }
            }
        } catch (e: Exception) {
            Log.w("TileCacheManager", "⚠️ Cleanup check failed: ${e.message}")
        }
    }
}


object RainTileProvider {
    private var lastFetchTime: Long = 0L        // Unix millis
    private var lastRadarTimestamp: Long = 0L   // Unix seconds
    private var lastRequestTime: Long = 0L

    suspend fun getRainTile(
        context: Context,
        zoom: Int,
        x: Int,
        y: Int,
        validDurationMs: Long = 5 * 60 * 1000L
    ): ImageBitmap? = withContext(Dispatchers.IO) {
        val cacheManager = TileCacheManager(context, CacheMode.RAM_CACHE)

        val now = System.currentTimeMillis()
        /*

        // リクエスト間隔制御（5秒以内はスキップ）
        if (now - lastRequestTime < 5000L) {
            Log.d("RainTileProvider", "skip duplicate request")
            return@withContext null
        }
        lastRequestTime = now

*/
        // timestamp 更新が必要なら取得
        if ((now - lastFetchTime) >= 6 * 60 * 1000L || lastRadarTimestamp == 0L) {
            val ts = fetchLatestTimestamp()
            if (ts != null) {
                lastRadarTimestamp = ts
                lastFetchTime = now
                Log.d("RainTileProvider", "Updated radar timestamp=$ts")
            } else {
                Log.e("RainTileProvider", "timestamp fetch failed")
                return@withContext null
            }
        }
        // URL生成
        val tileUrl =
            "https://tilecache.rainviewer.com/v2/radar/$lastRadarTimestamp/512/$zoom/$x/$y/2/1_1.png"

        // キャッシュ経由で取得
        val image = cacheManager.get(tileUrl, 5 * 60 * 1000L)
        if (image == null) {
            Log.w("RainTileProvider", "Failed to get tile: $tileUrl")
        }
        image
    }

    // RainViewerの最新フレームtimestamp（秒）を返す
    private suspend fun fetchLatestTimestamp(): Long? = withContext(Dispatchers.IO) {
        try {
            val json = URL("https://api.rainviewer.com/public/weather-maps.json").readText()
            val root = JSONObject(json)
            val radar = root.getJSONObject("radar")

            var latestTs: Long? = null
            val nowSec = System.currentTimeMillis() / 1000L

            // nowcast優先
            if (radar.has("nowcast")) {
                val nowcast = radar.getJSONArray("nowcast")
                for (i in 0 until nowcast.length()) {
                    val obj = nowcast.getJSONObject(i)
                    val ts = obj.getLong("time")
                    if (ts - nowSec in 0..300) { // 5分以内
                        latestTs = ts
                        break
                    }
                }
            }

            // fallback: 最新の過去フレーム
            if (latestTs == null && radar.has("past")) {
                val past = radar.getJSONArray("past")
                if (past.length() > 0) {
                    latestTs = past.getJSONObject(past.length() - 1).getLong("time")
                }
            }

            Log.d("RainTileProvider", "latestTs=$latestTs")
            latestTs
        } catch (e: Exception) {
            Log.e("RainTileProvider", "fetchLatestTimestamp failed", e)
            null
        }
    }
}
*/


// タイルマップの中心・範囲・ピクセル情報を計算して返すデータクラス
data class TileMapLayout(
    val tileSizeDp: Dp,
    val tileCountX: Int,
    val tileCountY: Int,
    val centerTileX: Double,
    val centerTileY: Double,
    val offsetStartX: Int,
    val offsetStartY: Int
)

suspend fun calculateTileMapLayout(
    zoom: Int,
    density: Density,
    screenWidthDp: Int,
    screenHeightDp: Int,
    getCurrentLocation: suspend () -> Pair<Double, Double>?
): TileMapLayout? {
    val tileSizePx = 256f
    val tileSizeDp = with(density) { tileSizePx.toDp() }

    val screenWidthPx = with(density) { screenWidthDp.dp.toPx() }
    val screenHeightPx = with(density) { screenHeightDp.dp.toPx() }

//    val tilesX = ceil(screenWidthPx / tileSizePx).toInt()
//    val tilesY = ceil(screenHeightPx / tileSizePx).toInt()
    val tilesX = round(screenWidthPx / tileSizePx).toInt().let { if (it % 2 == 0) it + 1 else it }
    val tilesY = round(screenHeightPx / tileSizePx).toInt().let { if (it % 2 == 0) it + 1 else it }

    val location = getCurrentLocation() ?: return null
    val (tileX, tileY) = latLonToTileXY(location.first, location.second, zoom)

    val startX = tileX - tilesX / 2
    val startY = tileY - tilesY / 2

    return TileMapLayout(
        tileSizeDp = tileSizeDp,
        tileCountX = tilesX,
        tileCountY = tilesY,
        centerTileX = location.first,
        centerTileY = location.second,
        offsetStartX = startX.toInt(),
        offsetStartY = startY.toInt()
    )
}

/*
// 緯度経度 → タイル番号変換
fun latLonToTileXY(lat: Double, lon: Double, zoom: Int): Pair<Int, Int> {
    val n = 1 shl zoom
    val x = ((lon + 180.0) / 360.0 * n).toInt()
    val latRad = Math.toRadians(lat)
    val y = ((1.0 - Math.log(Math.tan(latRad) + 1 / Math.cos(latRad)) / Math.PI) / 2.0 * n).toInt()
    return x to y
}
 */


//private val URLConnection.responseCode: Any

//private val Color.Companion.TRANSPARENT: Int
private var lastWarningTime: Long = 0

fun checkSystemVolumeAndWarnIfMuted(context: Context, intervalMs: Long = 30_000) {
    val audioManager = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
    val currentTime = System.currentTimeMillis()

    val volume = audioManager.getStreamVolume(AudioManager.STREAM_MUSIC)
    val isMuted = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
        audioManager.isStreamMute(AudioManager.STREAM_MUSIC)
    } else {
        volume == 0
    }

    if ((volume == 0 || isMuted) && (currentTime - lastWarningTime > intervalMs)) {
        lastWarningTime = currentTime
        Toast.makeText(
            context,
            "⚠ システム音量が0またはミュートです。音が出ない可能性があります。",
            Toast.LENGTH_LONG
        ).show()
    }
}


@Composable
fun AutoSizedWeatherText(
    text: String,
    defaultFontSize: TextUnit = 32.sp,
    minFontSize: TextUnit = 12.sp,
    modifier: Modifier = Modifier,
    maxLines: Int = 2
) {
    var fontSize by remember(text) { mutableStateOf(defaultFontSize) }
    var overflowHandled by remember(text) { mutableStateOf(false) }
    val density = LocalDensity.current

    Box(modifier = modifier, contentAlignment = Alignment.CenterStart) {
        Text(
            text = text,
            color = Color.White,
            fontSize = fontSize,
            lineHeight = fontSize * 1.2f, // 行間少し広げると見やすい
            textAlign = TextAlign.Start,
            maxLines = maxLines,          // 既定は2行まで
            softWrap = true,              // ← 自動改行を許可
            overflow = TextOverflow.Ellipsis,
            onTextLayout = { result ->
                if (result.hasVisualOverflow && fontSize > minFontSize) {
                    fontSize *= 0.9f
                }
            },
            modifier = modifier
        )

        /*
                    Text(
                    text = if (overflowHandled) text.take(12) + "…" else text,
                    fontSize = fontSize,
                    maxLines = 1,
                    overflow = TextOverflow.Clip,
                    color = Color(0xFFAAAAAA),
                    fontFamily = FontFamily.Monospace,
                    onTextLayout = { layout ->
                        if (layout.hasVisualOverflow && !overflowHandled) {
                            if (fontSize > minFontSize) {
                                fontSize = with(density) { (fontSize.value - 2).sp }
                            } else {
                                overflowHandled = true
                            }
                        }
                    }
                )
        */
    }
}


fun safeExitApp(context: Context, playbackManager: PlaybackManager) {
    try {
        playbackManager.stopAll()   // 全ソース停止（ラジオ, MP3, etc）
    } catch (_: Exception) {}

    // Activity を閉じる
    val act = context as? Activity
    act?.finishAffinity()

    exitProcess(0)
}

/** 時計画面の形の設定（"digital" / "analog"）。雨雲レーダーの設定と同じ保存先 */
object ClockStyleSetting {
    private const val PREFS = "clock_display"
    private const val KEY = "clock_style"
    fun analog(context: Context): Boolean =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY, "digital") == "analog"
    fun setAnalog(context: Context, value: Boolean) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putString(KEY, if (value) "analog" else "digital").apply()
    }
}

/** アナログ時計の画面：左に丸い時計、右に日付と天気（横長の画面向け） */
@Composable
private fun AnalogClockLayout(
    date: String,
    weather: WeatherInfo?,
    indoorRows: List<com.radikkoplayer.data.weather.IndoorReading>
) {
    Row(
        modifier = Modifier.fillMaxSize(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(32.dp)
    ) {
        AnalogClockFace(Modifier.fillMaxHeight().aspectRatio(1f))
        val place1 = indoorRows.getOrNull(0)
        val line: @Composable (String, Float, Color) -> Unit = { text, size, color ->
            Text(text, fontSize = size.sp, color = color, maxLines = 1)
        }
        Column(
            modifier = Modifier.weight(1f).padding(top = 56.dp),   // 上は鍵の表示と重ならないよう空ける
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            line(date, 44f, Color(0xFFAAAAAA))
            Spacer(Modifier.height(8.dp))
            @OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
            Text(
                text = "🌤 ${weather?.condition?.replace('　', ' ')?.replace(Regex(" +"), " ")?.trim() ?: "--"}",
                fontSize = 36.sp, color = Color.White, maxLines = 1,
                modifier = Modifier.fillMaxWidth().basicMarquee(
                    iterations = Int.MAX_VALUE, initialDelayMillis = 2_000, repeatDelayMillis = 3_000,
                    spacing = androidx.compose.foundation.MarqueeSpacing(120.dp), velocity = 60.dp
                )
            )
            val gray = Color(0xFFAAAAAA)
            line("🌞 ${weather?.tempMax ?: "--"}°C  ❄️ ${weather?.tempMin ?: "--"}°C", 32f, gray)
            line("☔ 降水: ${weather?.pop ?: "--"}%", 32f, gray)
            line(place1?.let { "🌡️ ${it.label}: ${it.temp?.let { t -> "%.1f".format(t) } ?: "--"}°C" }
                ?: "🌡️ 屋外: ${weather?.tempNow?.let { "%.1f".format(it) } ?: "--"}°C", 32f, gray)
            line(place1?.let { "💧 湿度: ${it.humidity?.let { h -> "%.0f".format(h) } ?: "--"}%" }
                ?: "💧 湿度: ${weather?.humidity ?: "--"}%", 32f, gray)
            line("データ提供: ${weather?.provider?.name ?: "--"}", 18f, Color(0xFF666666))
        }
    }
}

/** 丸いアナログ時計。秒針は1秒ずつ動かす（なめらかに回すより電池を使わない） */
@Composable
private fun AnalogClockFace(modifier: Modifier) {
    var now by remember { mutableStateOf(LocalTime.now()) }
    LaunchedEffect(Unit) {
        while (true) {
            now = LocalTime.now()
            delay(1000L - now.nano / 1_000_000)
        }
    }
    val face = Color(0xFFDDDDDD)
    val accent = Color(0xFFFF9966)   // 秒針（LCARS のオレンジ）
    Canvas(modifier.padding(8.dp)) {
        val r = size.minDimension / 2f
        val c = center
        fun at(angleDeg: Float, len: Float) = Offset(
            c.x + len * kotlin.math.sin(Math.toRadians(angleDeg.toDouble())).toFloat(),
            c.y - len * kotlin.math.cos(Math.toRadians(angleDeg.toDouble())).toFloat()
        )
        drawCircle(Color(0xFF888888), radius = r * 0.98f, center = c, style = androidx.compose.ui.graphics.drawscope.Stroke(width = r * 0.04f))
        // 目盛り（5分ごとは太く長く）
        for (i in 0 until 60) {
            val big = i % 5 == 0
            drawLine(
                if (big) face else Color(0xFFAAAAAA),
                start = at(i * 6f, r * (if (big) 0.86f else 0.92f)), end = at(i * 6f, r * 0.97f),
                strokeWidth = r * (if (big) 0.045f else 0.02f),
                cap = androidx.compose.ui.graphics.StrokeCap.Round
            )
        }
        // 数字
        val paint = android.graphics.Paint().apply {
            isAntiAlias = true; color = android.graphics.Color.rgb(0xEE, 0xEE, 0xEE); isFakeBoldText = true
            textSize = r * 0.17f; textAlign = android.graphics.Paint.Align.CENTER
        }
        for (h in 1..12) {
            val p = at(h * 30f, r * 0.72f)
            drawContext.canvas.nativeCanvas.drawText(h.toString(), p.x, p.y + paint.textSize * 0.36f, paint)
        }
        val sec = now.second
        val min = now.minute + sec / 60f
        val hour = (now.hour % 12) + min / 60f
        val round = androidx.compose.ui.graphics.StrokeCap.Round
        drawLine(face, at(hour * 30f + 180f, r * 0.1f), at(hour * 30f, r * 0.5f), strokeWidth = r * 0.085f, cap = round)
        drawLine(face, at(min * 6f + 180f, r * 0.1f), at(min * 6f, r * 0.78f), strokeWidth = r * 0.06f, cap = round)
        drawLine(accent, at(sec * 6f + 180f, r * 0.15f), at(sec * 6f, r * 0.88f), strokeWidth = r * 0.022f, cap = round)
        drawCircle(accent, radius = r * 0.05f, center = c)
    }
}
