//RadarMapRenderer.kt

//package com.radikkoplayer.map
//package com.example.map
package com.radikkoplayer.ui

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.*
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.net.URL
//import android.util.Log


//package com.radikkoplayer.ui

import android.graphics.*
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.*
//import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
//import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
//import android.util.Log
//import com.radikkoplayer.cache.TileCacheManager
//import com.radikkoplayer.cache.RainTileProvider


import android.graphics.*
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.*
//import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
//import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import android.util.Log
import com.radikkoplayer.ui.TileCacheManager
import com.radikkoplayer.ui.RainTileProvider

import android.graphics.Bitmap
import android.graphics.Canvas
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
//import androidx.compose.ui.graphics.asFrameworkPaint

//import android.graphics.Bitmap
import android.graphics.Canvas as AndroidCanvas
//import androidx.compose.ui.graphics.Canvas
//import androidx.compose.ui.geometry.Offset
//import androidx.compose.ui.graphics.ImageBitmap

//import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asAndroidBitmap
//import android.graphics.Bitmap

import kotlinx.coroutines.CoroutineScope
//import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import androidx.compose.ui.platform.LocalContext
import com.google.android.gms.location.LocationServices
import kotlinx.coroutines.delay
import androidx.compose.ui.graphics.asAndroidBitmap
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.ln
import kotlin.math.tan
import android.graphics.Rect
import android.graphics.RectF
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.core.graphics.createBitmap
//import android.graphics.Bitmap
//import android.graphics.Canvas
//import androidx.compose.ui.graphics.ImageBitmap
//import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas

/** detail = true で県内程度の詳細（RadarCache.DETAIL_ZOOM）、false で広域（RadarCache.zoomLevel） */
@Composable
fun RadarMapRenderer(detail: Boolean = false) {
    val night by com.radikkoplayer.security.SecurityWatch.dimmed.collectAsState()   // 部屋が暗い間は地図を暗い色にする
    DisposableEffect(Unit) {
        com.radikkoplayer.security.SecurityWatch.radarShown.value = true
        onDispose { com.radikkoplayer.security.SecurityWatch.radarShown.value = false }
    }
    val context = LocalContext.current  // ← これを追加！
    var screenWidthPx = 0
    var screenHeightPx = 0
    if ( RadarCache.screenWidth == 0) {
        val config = LocalConfiguration.current
        val density = LocalDensity.current
        screenWidthPx = with(density) { config.screenWidthDp.dp.roundToPx() }
        screenHeightPx = with(density) { config.screenHeightDp.dp.roundToPx() }
        // RadarCache から座標・サイズを取得
        RadarCache.screenWidth = screenWidthPx
        RadarCache.screenHeight = screenHeightPx
    }
    else
    {
        screenWidthPx = RadarCache.screenWidth
        screenHeightPx = RadarCache.screenHeight
    }
    // ✅ GPSが未設定のときだけ、一度だけ suspend関数を呼ぶ
//    if (RadarCache.gpsLat == 0.0 && RadarCache.gpsLon == 0.0) {
        LaunchedEffect(Unit) {
            val loc = getCurrentLocation(context)
            loc?.let { (lat, lon) ->
                RadarCache.gpsLat = lat
                RadarCache.gpsLon = lon
            }
        }
//    }
    if (RadarCache.gpsLat == 0.0 && RadarCache.gpsLon == 0.0) {
        // 仮の位置（東京駅）
        return
//        RadarCache.gpsLat = 35.6812
//        RadarCache.gpsLon = 139.7671
    }

    val tileSize = 512
    val left = tileSize
    val top = tileSize
    val right = left + screenWidthPx
    val bottom = top + screenHeightPx

    /*
// ここで中心座標を計算
    val (cx, cy) = computeTileOffset(
        RadarCache.gpsLat,
        RadarCache.gpsLon,
        RadarCache.zoomLevel,
        tileSize,                   // タイルサイズ
        screenWidthPx,
        screenHeightPx
    )
//    RadarCache.gpsCenterX = cx + screenWidthPx / 2f
//    RadarCache.gpsCenterY = cy + screenHeightPx / 2f
    Log.d("Radar", "center=($cx, $cy) GPS=(${RadarCache.gpsLat}, ${RadarCache.gpsLon})")
*/
    // 遠景は、表示されるたびに過去1時間の雨雲を1回だけ動画のように流してから、最新の画像に戻る
    var anim by remember { mutableStateOf<Pair<Bitmap, String>?>(null) }
    if (!detail) LaunchedEffect(night) { playRainHistory(night) { anim = it } }

    androidx.compose.foundation.layout.Box(modifier = Modifier.fillMaxSize()) {
    // 更新されたら描き直す。詳細がまだ出来ていなければ広域を出す
    val current = (if (detail) RadarCache.detailBitmapState.value else null) ?: RadarCache.bitmapState.value
    val attribution = anim?.let { "${it.second} の雨雲　${JmaNowcastTiles.ATTRIBUTION}" }
        ?: if (detail && RadarCache.detailBitmapState.value != null) RadarCache.detailAttribution else RadarCache.attribution
    val nightBitmap = if (!night) null
        else if (detail && RadarCache.detailBitmapState.value != null) RadarCache.nightDetailBitmapState.value
        else RadarCache.nightBitmapState.value
    Canvas(modifier = Modifier.fillMaxSize()) {
        // 動画のコマか、暗い部屋用の画像（どちらも画面の大きさ）
        (anim?.first ?: nightBitmap)?.let { frame ->
            drawIntoCanvas { canvas ->
                canvas.nativeCanvas.drawBitmap(frame, null, Rect(0, 0, screenWidthPx, screenHeightPx), null)
            }
            return@Canvas
        }
        current?.let { bmp ->
            val bmpWidth = bmp.width
            val bmpHeight = bmp.height

            // GPS位置を中心にするためのオフセット
            val centerX = RadarCache.gpsCenterX
            val centerY = RadarCache.gpsCenterY

            // 実画面に貼り付ける範囲（bitmap上の矩形）
            val left = (centerX - screenWidthPx / 2).toInt()
            val top = (centerY - screenHeightPx / 2).toInt()
            val right = left + screenWidthPx
            val bottom = top + screenHeightPx

            drawIntoCanvas { canvas ->
                canvas.nativeCanvas.drawBitmap(
                    bmp,
                    Rect(left, top, right, bottom),
                    Rect(0, 0, screenWidthPx, screenHeightPx),
                    null
                )
            }
        }
    }
        // 雨雲データと地図の出典（見えている範囲の右下）
        if (current != null || anim != null) {
            androidx.compose.material3.Text(
                listOf(attribution, MAP_ATTRIBUTION).filter { it.isNotEmpty() }.joinToString("\n"),
                textAlign = androidx.compose.ui.text.style.TextAlign.End,
                color = androidx.compose.ui.graphics.Color(if (night) 0xFFAAAAAA else 0xFF333333),
                fontSize = androidx.compose.ui.unit.TextUnit(13f, androidx.compose.ui.unit.TextUnitType.Sp),
                modifier = Modifier
                    .align(androidx.compose.ui.Alignment.BottomEnd)
                    .background(androidx.compose.ui.graphics.Color(if (night) 0x99000000 else 0xB3FFFFFF))
                    .padding(horizontal = 6.dp, vertical = 2.dp)
            )
        }
    }
    // 画像が“貼られた後”に更新要否をチェックして、必要なときだけ裏で更新キック
        onRadarDisplayed(context) // ← ここで即判定。更新時刻前なら即return
}


/*
@Composable
fun RadarMapRenderer() {

/*
vrBitmap by remember { mutableStateOf<ImageBitmap?>(null) }
var tilesDrawn by remember { mutableStateOf(false) }

val config = LocalConfiguration.current
val density = LocalDensity.current
val screenWidthPx = with(density) { config.screenWidthDp.dp.roundToPx() }
val screenHeightPx = with(density) { config.screenHeightDp.dp.roundToPx() }
val memWidth = screenWidthPx + 512
val memHeight = screenHeightPx + 512

// Composeに依存しない専用Coroutineスコープ
val ioScope = remember { CoroutineScope(Dispatchers.IO + SupervisorJob()) }
val context = LocalContext.current

// 一度だけ非同期でタイルを読み込み
LaunchedEffect(Unit) {
    ioScope.launch {
        try {
            val bitmap = Bitmap.createBitmap(memWidth, memHeight, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(bitmap)
            canvas.drawColor(Color.LTGRAY)

            // suspend関数も安全に呼べる
            drawBaseMapTiles(context, canvas, memWidth, memHeight)
//                drawRainTiles(context, canvas, memWidth, memHeight)
            Log.d("RadarMap", "RainTile start")
            drawRainTiles(context, canvas, memWidth, memHeight)
            Log.d("RadarMap", "RainTile end")

            drawCrossLines(canvas, memWidth, memHeight)

            withContext(Dispatchers.Main) {
                radarBitmap = bitmap.asImageBitmap()
                tilesDrawn = true
            }
        } catch (e: Exception) {
            Log.e("RadarMapRenderer", "❌ 地図描画失敗: ${e.message}", e)
        }
    }
}

if (tilesDrawn && radarBitmap != null) {
    Image(
        bitmap = radarBitmap!!,
        contentDescription = "Radar Map",
        modifier = Modifier.fillMaxSize()
    )
} else {
    /*
    Canvas(modifier = Modifier.fillMaxSize()) {
        drawLine(
            color = androidx.compose.ui.graphics.Color.Red,
            start = androidx.compose.ui.geometry.Offset(0f, size.height / 2),
            end = androidx.compose.ui.geometry.Offset(size.width, size.height / 2),
            strokeWidth = 2f
        )
        drawLine(
            color = androidx.compose.ui.graphics.Color.Red,
            start = androidx.compose.ui.geometry.Offset(size.width / 2, 0f),
            end = androidx.compose.ui.geometry.Offset(size.width / 2, size.height),
            strokeWidth = 2f
        )
    }
    */
}
}
*/


 */
/** 遠景の動画を流す時間（雨雲レーダーは10秒出すので、残りは最新の画像で止める） */
private const val RAIN_ANIM_TOTAL_MS = 7_000L

/**
 * 残っている過去のコマ（直近1時間）を古い順に1回流す。2コマ未満、または画面に雨雲が無い時は何もしない
 * 地図は雨雲を重ねる前のもの（RadarCache.farBase）を使い、2枚の画像を交互に描き換える
 */
private suspend fun playRainHistory(night: Boolean, show: (Pair<Bitmap, String>?) -> Unit) {
    if (!RadarCache.hasRain) return
    val base = RadarCache.farBase ?: return
    val tiles = RadarCache.farRainTiles
    val zoom = RadarCache.farJmaZoom
    val frames = withContext(Dispatchers.IO) { JmaNowcastTiles.historyFrames() }
    if (frames.size < 2 || tiles.isEmpty()) return
    val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply { alpha = if (night) 255 else (255 * 0.6f).toInt() }   // 合成時と同じ濃さ
    val basePaint = if (night) nightMapPaint() else null
    val buffers = Array(2) { Bitmap.createBitmap(base.width, base.height, Bitmap.Config.ARGB_8888) }
    val stepMs = (RAIN_ANIM_TOTAL_MS / frames.size).coerceIn(300L, 800L)
    try {
        frames.forEachIndexed { i, validtime ->
            val start = System.currentTimeMillis()
            val bmp = buffers[i % 2]
            withContext(Dispatchers.Default) {
                val c = Canvas(bmp)
                c.drawBitmap(base, 0f, 0f, basePaint)
                for ((xy, rect) in tiles) {
                    val tile = JmaNowcastTiles.historyTile(validtime, zoom, xy.first, xy.second) ?: continue
                    c.drawBitmap(tile, null, rect, paint)
                    tile.recycle()
                }
                drawCrossLines(c, bmp.width, bmp.height)
            }
            show(bmp to (JmaNowcastTiles.timeText(validtime) ?: ""))
            delay((stepMs - (System.currentTimeMillis() - start)).coerceAtLeast(0L))
        }
    } finally {
        show(null)
    }
}

/** 暗い部屋での地図の濃さ（元の明るさに掛ける） */
private const val NIGHT_MAP_LEVEL = 0.4f

/** 暗い部屋用に、地図を暗い灰色にする（雨雲の色だけが目立つように） */
private fun nightMapPaint() = Paint().apply {
    val m = android.graphics.ColorMatrix().apply { setSaturation(0f) }
    m.postConcat(android.graphics.ColorMatrix().apply { setScale(NIGHT_MAP_LEVEL, NIGHT_MAP_LEVEL, NIGHT_MAP_LEVEL, 1f) })
    colorFilter = android.graphics.ColorMatrixColorFilter(m)
}

/**
 * 暗い部屋用の1画素。雨雲を 60% で重ねる前（before）と後（after）から、雨雲の元の色を戻す。
 * 雨雲の無い所（before と同じ）は 0（透明）
 */
internal fun rainColor(before: Int, after: Int): Int {
    if (before == after) return 0
    var out = 0xFF shl 24
    for (shift in intArrayOf(16, 8, 0)) {
        val b = (before shr shift) and 0xFF
        val a = (after shr shift) and 0xFF
        out = out or (((a - 0.4f * b) / 0.6f + 0.5f).toInt().coerceIn(0, 255) shl shift)
    }
    return out
}

/** 十字線（全画面貫通） */
private fun drawCrossLines(canvas: Canvas, width: Int, height: Int) {
    val paint = Paint().apply {
        color = Color.RED
        strokeWidth = 2f
        isAntiAlias = true
    }
    canvas.drawLine(0f, height / 2f, width.toFloat(), height / 2f, paint)
    canvas.drawLine(width / 2f, 0f, width / 2f, height.toFloat(), paint)
}

/** 下に敷く地図の出典（地理院タイルは出典の表示が要る） */
private const val MAP_ATTRIBUTION = "地図：国土地理院（地理院タイル）"

/** 国土地理院タイルを描画 */
private suspend fun drawBaseMapTiles(
    context: Context,
    canvas: Canvas,
    memWidth: Int,
    memHeight: Int,
    zoom: Int
): Int {   // 返り値: まだキャッシュに無く描けなかった地図タイルの枚数（裏でダウンロードされる）
    val tileSize = 256
    var missing = 0
    val baseUrl = "https://cyberjapandata.gsi.go.jp/xyz/std"
    val paint = Paint(Paint.ANTI_ALIAS_FLAG)

//    val cacheManager = TileCacheManager(context, CacheMode.DISK_CACHE)
    val cacheManager = MapTileProvider(context)

    // GPS → タイル座標変換
    val (centerTileX, centerTileY) = latLonToTileXY(
        RadarCache.gpsLat,
        RadarCache.gpsLon,
        zoom
    )

    // 描画中心位置
    val mapCenterX = memWidth / 2
    val mapCenterY = memHeight / 2

// 実際の表示領域サイズを使用（例: SurfaceViewやViewの実幅/実高）
    val viewWidth = RadarCache.screenWidth  // 実画面ピクセル幅
    val viewHeight = RadarCache.screenHeight
//    val tilesX = ceil(viewWidth / tileSize.toFloat()).toInt() + 1
//    val tilesY = ceil(viewHeight / tileSize.toFloat()).toInt() + 1
    val tilesX = ceil((viewWidth - tileSize) / 2f / tileSize.toFloat()).toInt() * 2 + 1
    val tilesY = ceil((viewHeight - tileSize) / 2f / tileSize.toFloat()).toInt() * 2 + 1
    val startTileX = floor(centerTileX - tilesX / 2)
    val startTileY = floor(centerTileY - tilesY / 2)
//    val drawOriginX = mapCenterX - offsetX
//    val drawOriginY = mapCenterY - offsetY

// 小数部のみ取り出す
    val fracX = centerTileX - floor(centerTileX)
    val fracY = centerTileY - floor(centerTileY)
    val offsetX = fracX * tileSize
    val offsetY = fracY * tileSize
// 描画開始位置（＝左上タイルのスクリーン座標）
    val drawOriginX = (memWidth / 2f) - (floor((tilesX - 1 ) / 2f) * tileSize) - offsetX
    val drawOriginY = (memHeight / 2f) - (floor((tilesY - 1 ) / 2f) * tileSize) - offsetY

    Log.d(
        "MapDebug",
        "centerTile=($centerTileX,$centerTileY) startTile=($startTileX,$startTileY) " +
                "offset=($offsetX,$offsetY) drawOrigin=($drawOriginX,$drawOriginY)"
    )

    for (ty in 0 until tilesY) {
        for (tx in 0 until tilesX) {
            val x = (startTileX + tx).toInt()
            val y = (startTileY + ty).toInt()
            val tileUrl = "$baseUrl/$zoom/$x/$y.png"

            try {
//                val image = cacheManager.get(tileUrl, 30 * 60 * 1000L)
                val image = cacheManager.getTile(zoom, x, y)
                val bmp = image?.asAndroidBitmap()
                if (bmp == null) missing++
                val left = drawOriginX + tx * tileSize
                val top = drawOriginY + ty * tileSize
                bmp?.let {
                    canvas.drawBitmap(it, left.toFloat(), top.toFloat(), paint)
                }
            } catch (e: Exception) {
                missing++
                Log.w("BaseMap", "Failed tile: $tileUrl (${e.message})")
            }
        }
    }
    val expectedTiles = tilesX * tilesY
    cacheManager.promoteTmpTilesIfComplete(expectedTiles)
    return missing
}


// RainViewer の無料タイルはズーム7まで（それ以上は "Zoom Level Not Supported" 画像が返る）
private const val RAIN_MAX_ZOOM = 7

// タイル枠・ラベル・中心Xマークのデバッグ表示
private const val RADAR_DEBUG_OVERLAY = false

/** 雨雲レーダータイルを重ね描き */
/** 雨雲レーダータイルを重ね描き（改良版） */
private suspend fun drawRainTiles(
    context: Context,
    canvas: Canvas,
    memWidth: Int,
    memHeight: Int,
    zoom: Int,
    placements: MutableList<Pair<Pair<Int, Int>, RectF>>? = null   // 気象庁タイルを貼った位置（遠景の動画用）
): String {
    val tileSize = 512 // 雨雲タイルは固定サイズ
//    val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply {
        alpha = (255 * 0.6f).toInt() // ← 透明度 0.0～1.0 の割合で調整（ここは50％透過）
    }

    // 地図のズームが雨雲の上限を超える分は、上限ズームのタイルの一部を切り出して拡大する
    val rainZoom = minOf(zoom, RAIN_MAX_ZOOM)
    val zoomShift = zoom - rainZoom
    val subDiv = 1 shl zoomShift   // 雨雲タイル1枚 = 地図タイル subDiv×subDiv 枚分

    // RAMキャッシュ優先（高頻度更新のため）
    val cacheManager = RainTileProvider(context)
// DPIスケーリングを無効化
/*
    val dm = context.resources.displayMetrics
    val scale = 1f / dm.scaledDensity
    canvas.save()
    canvas.scale(scale, scale)
    Log.d("CanvasScale", "apply scale=${scale} (density=${dm.density}, scaled=${dm.scaledDensity})")
*/
    // GPS→タイル座標（RadarCache内に計算済みでもOK）
    val (centerTileX, centerTileY) = latLonToTileXY(
        RadarCache.gpsLat,
        RadarCache.gpsLon,
        zoom
    )

    // 描画中心（画面中心）
    val mapCenterX = memWidth / 2
    val mapCenterY = memHeight / 2

// 実際の表示領域サイズを使用（例: SurfaceViewやViewの実幅/実高）
    val viewWidth = RadarCache.screenWidth  // 実画面ピクセル幅
    val viewHeight = RadarCache.screenHeight

// 中央タイル＋左右・上下対称の枚数
//    val tilesX = ceil(viewWidth / tileSize.toFloat()).toInt() + 2  // +2で余白
//    val tilesY = ceil(viewHeight / tileSize.toFloat()).toInt() + 2
//    val tilesX = ceil((viewWidth - tileSize) / 2f / tileSize.toFloat()).toInt() * 2 + 3
//    val tilesY = ceil((viewHeight - tileSize) / 2f / tileSize.toFloat()).toInt() * 2 + 3
    val tilesX = ceil((viewWidth ) / 2f / tileSize.toFloat()).toInt() * 2 + 1
    val tilesY = ceil((viewHeight ) / 2f / tileSize.toFloat()).toInt() * 2 + 1
    val startTileX = floor(centerTileX - tilesX / 2)
    val startTileY = floor(centerTileY - tilesY / 2)

    // 小数部オフセット
    val fracX = centerTileX - floor(centerTileX)
    val fracY = centerTileY - floor(centerTileY)
    val offsetX = fracX * tileSize
    val offsetY = fracY * tileSize

    // 左上描画原点
    val drawOriginX = (memWidth / 2f) - (floor((tilesX - 1) / 2f) * tileSize) - offsetX
    val drawOriginY = (memHeight / 2f) - (floor((tilesY - 1 ) / 2f) * tileSize) - offsetY

//    val rainTimestamp = RainViewerApi.getLatestTimestamp()
//    val baseUrl = "https://tilecache.rainviewer.com/v2/radar/$rainTimestamp/512"  // ← 実際の雨雲タイルURLに置換

    Log.d(
        "RainTile",
        "center=($centerTileX,$centerTileY) start=($startTileX,$startTileY) " +
                "offset=($offsetX,$offsetY) origin=($drawOriginX,$drawOriginY) frac=($fracX,$fracY)"
    )
    val t0 = System.currentTimeMillis()

    // ---- 気象庁ナウキャストを優先（取れなければ下の RainViewer へ） ----
    val jmaZoom = JmaNowcastTiles.zoomFor(zoom)
    val jmaShift = jmaZoom - zoom
    fun jmaCoordsOf(x: Int, y: Int): List<Pair<Int, Int>> =
        if (jmaShift >= 0) {
            val n = 1 shl jmaShift   // 地図タイル1枚 = 気象庁タイル n×n 枚
            (0 until n).flatMap { j -> (0 until n).map { i -> (x * n + i) to (y * n + j) } }
        } else listOf((x shr -jmaShift) to (y shr -jmaShift))
    val mapTiles = (0 until tilesY).flatMap { ty -> (0 until tilesX).map { tx -> tx to ty } }
    val jma = JmaNowcastTiles.fetch(
        jmaZoom,
        mapTiles.flatMap { (tx, ty) -> jmaCoordsOf((startTileX + tx).toInt(), (startTileY + ty).toInt()) }
    )
    if (jma != null) {
        for ((tx, ty) in mapTiles) {
            val x = (startTileX + tx).toInt()
            val y = (startTileY + ty).toInt()
            val left = (drawOriginX + tx * tileSize).toFloat()
            val top = (drawOriginY + ty * tileSize).toFloat()
            if (jmaShift >= 0) {
                val n = 1 shl jmaShift
                val sub = tileSize.toFloat() / n
                for ((jx, jy) in jmaCoordsOf(x, y)) {
                    val l = left + (jx - x * n) * sub
                    val t = top + (jy - y * n) * sub
                    placements?.add((jx to jy) to RectF(l, t, l + sub, t + sub))
                    val bmp = jma[jx to jy] ?: continue
                    canvas.drawBitmap(bmp, null, RectF(l, t, l + sub, t + sub), paint)
                }
            } else {
                val m = 1 shl -jmaShift
                val bmp = jma[jmaCoordsOf(x, y)[0]] ?: continue
                val srcSize = bmp.width / m
                val src = android.graphics.Rect(
                    (x % m) * srcSize, (y % m) * srcSize, (x % m + 1) * srcSize, (y % m + 1) * srcSize
                )
                canvas.drawBitmap(bmp, src, RectF(left, top, left + tileSize, top + tileSize), paint)
            }
        }
        Log.d("RainTileDebug", "JMA nowcast z=$jmaZoom tiles=${jma.size} took ${System.currentTimeMillis() - t0}ms")
        return JmaNowcastTiles.frameTimeText()?.let { "$it の雨雲　${JmaNowcastTiles.ATTRIBUTION}" }
            ?: JmaNowcastTiles.ATTRIBUTION
    }
    Log.w("RainTile", "JMA nowcast unavailable, falling back to RainViewer")

    val rainTiles = mutableSetOf<Pair<Int, Int>>()   // 実際に使う雨雲タイル（ズーム差があると複数の地図タイルで共有）

    // 周囲タイルを描画
    for (ty in 0 until tilesY) {
        for (tx in 0 until tilesX) {
            val x = (startTileX + tx).toInt()
            val y = (startTileY + ty).toInt()
//            val tileUrl = "$baseUrl/$zoom/$x/$y/2/1_1.png"

            try {
                rainTiles += (x shr zoomShift) to (y shr zoomShift)
                val image = cacheManager.getRainTile(
                    context, rainZoom, x shr zoomShift, y shr zoomShift
                ) // 10分有効

                if (image == null) {
                    Log.w("RainTileProvider", "Failed to load rain tile z=$rainZoom for map tile z=$zoom x=$x y=$y")
                    continue
                }
                val bmp = image.asAndroidBitmap()
                // 雨雲タイル内で、この地図タイルに当たる部分
                val srcSize = bmp.width / subDiv
                val src = android.graphics.Rect(
                    (x % subDiv) * srcSize, (y % subDiv) * srcSize,
                    (x % subDiv + 1) * srcSize, (y % subDiv + 1) * srcSize
                )
                val left = drawOriginX + tx * tileSize
                val top = drawOriginY + ty * tileSize
                val dst = RectF(
                    left.toFloat(),
                    top.toFloat(),
                    (left + tileSize).toFloat(),
                    (top + tileSize).toFloat()
                )
                if (!RADAR_DEBUG_OVERLAY) {
                    canvas.drawBitmap(bmp, src, dst, paint)
                    continue
                }
//                val bmp = makeLabeledTile(tileSize, tx + 1, ty + 1)
//                bmp.setDensity(Bitmap.DENSITY_NONE)  // ← これが肝！

//////////////////////////////////////////////////////////////////
                // --- デバッグ用に枠とラベルを描く ---
                val debugBmp = bmp.copy(Bitmap.Config.ARGB_8888, true)
                val c = Canvas(debugBmp)
                if (( x == centerTileX.toInt()) && ( y == centerTileY.toInt())) {
                    val paint = Paint().apply {
                        color = Color.MAGENTA     // ← Xマークの線色をここで指定
                        strokeWidth = 5f          // 線の太さ
                        style = Paint.Style.STROKE
                        isAntiAlias = true
                    }
                    val px = offsetX.toFloat()
                    val py = offsetY.toFloat()
                    val cross = 40f     // 中心タイルのGPS位置にXマークを描く
                    c.drawLine(px - cross, py - cross, px + cross, py + cross, paint)
                    c.drawLine(px - cross, py + cross, px + cross, py - cross, paint)
                }
                c.drawColor(Color.argb(80, 255, 255, 255)) // 半透明の白背景で確認用

                val border = Paint().apply {
                    color = Color.RED
                    style = Paint.Style.STROKE
                    strokeWidth = 4f
                }
//                c.drawRect(0f, 0f, tileSize.toFloat(), tileSize.toFloat(), border)
                val label = "${y % 10}${'A' + (x % 26)}"
                val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = Color.RED
                    textSize = tileSize / 5f
                    textAlign = Paint.Align.CENTER
                    isFakeBoldText = true
                }
                val cx = tileSize / 2f
                val cy = tileSize / 2f - (textPaint.descent() + textPaint.ascent()) / 2
                c.drawText(label, cx, cy, textPaint)

// テキスト位置確認ログ
                Log.d(
                    "TileDebug",
                    "Tile=($x,$y) label='$label' textSize=${textPaint.textSize} center=($cx,$cy) descent=${textPaint.descent()} ascent=${textPaint.ascent()}"
                )


///////////////////////////////////////////////////////

                Log.d(
                        "CanvasDebug",
                    "left=$left top=$top tileSize=$tileSize canvasWidth=${canvas.width} canvasHeight=${canvas.height}"
                )
                val dm = context.resources.displayMetrics
                Log.d("CanvasScale", "density=${dm.density}, scaledDensity=${dm.scaledDensity}, densityDpi=${dm.densityDpi}")
                Log.d(
                    "RainTileDebug",
                    "tile=($x,$y) left=$left top=$top tileSize=$tileSize mem=${memWidth}x${memHeight} dx=$tx dy=$ty"
                )

                canvas.drawBitmap(debugBmp, src, dst, paint)
//                canvas.drawBitmap(bmp, null, dst, paint)
//                canvas.drawBitmap(bmp, left.toFloat(), top.toFloat(), paint)
            } catch (e: Exception) {
//                Log.w("RainTile", "Failed: $tileUrl (${e.message})")
            }
        }
    }
    val elapsed = System.currentTimeMillis() - t0
    Log.d("RainTileDebug", "drawRainTiles() took ${elapsed}ms")

    val expectedTiles = rainTiles.size
    cacheManager.promoteTmpTilesIfComplete(expectedTiles)
    return cacheManager.frameEpochSec.takeIf { it > 0 }?.let { sec ->
        java.time.Instant.ofEpochSecond(sec).atZone(java.time.ZoneId.of("Asia/Tokyo"))
            .format(java.time.format.DateTimeFormatter.ofPattern("HH:mm")) + " の雨雲　Radar: RainViewer"
    } ?: "Radar: RainViewer（時刻不明）"
}



/*

private fun drawIntoCanvas(function: Any) {}

private fun RainTileProvider.getTile(context: Context, tileUrl: String) {}

fun ImageBitmap.toAndroidBitmap(): Bitmap {
    return this.asAndroidBitmap()
}
*/
/*
object RadarCache {
@Volatile var bitmap: Bitmap? = null
@Volatile var lastDataUpdatedAt: Long = 0L   // 最後にDL&合成が終わった時刻（ms）
@Volatile var updating: Boolean = false      // 更新中ガード
}
*/

/** 時計画面で雨雲レーダーを出す条件の設定（"rain": 画面に映る範囲に雨雲がある時だけ / "always": いつも） */
object RadarDisplaySetting {
    private const val PREFS = "clock_display"
    private const val KEY = "radar_mode"

    fun always(context: Context): Boolean =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY, "rain") == "always"

    fun setAlways(context: Context, value: Boolean) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putString(KEY, if (value) "always" else "rain").apply()
    }

    // 地図の寄り具合（ズームの足し引き）。画面の画素数が違うタブレットでも映る範囲を好みに合わせられるように
    private const val ZOOM_KEY = "radar_zoom_offset"
    const val ZOOM_OFFSET_MIN = -1
    const val ZOOM_OFFSET_MAX = 2

    fun zoomOffset(context: Context): Int =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getInt(ZOOM_KEY, 0)
            .coerceIn(ZOOM_OFFSET_MIN, ZOOM_OFFSET_MAX)

    /** 変えたら次の更新を待たずに作り直す（古い画像は出来るまで出しておく） */
    fun setZoomOffset(context: Context, value: Int) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putInt(ZOOM_KEY, value.coerceIn(ZOOM_OFFSET_MIN, ZOOM_OFFSET_MAX)).apply()
        RadarCache.lastDataUpdatedAt = 0L
    }

    /** 時計とレーダーを入れ替える時にレーダーを出すか */
    fun shouldShow(context: Context): Boolean = always(context) || RadarCache.hasRain
}

/** 画面に映る範囲でこのピクセル数以上が雨雲の色なら「雨雲あり」（ごく薄い雨雲の端でも拾う） */
private const val RAIN_MIN_PIXELS = 30

/**
 * レーダーを表示していない間も雨雲の有無を知るため、時計画面から定期的に呼ぶ。
 * 更新時刻になっていなければ何もしない（裏で取って合成するだけで表示はしない）
 */
suspend fun refreshRadarInBackground(context: Context) {
    if (RadarCache.screenWidth == 0) {
        // RadarMapRenderer と同じ求め方（dp × 密度）
        val density = context.resources.displayMetrics.density
        val config = context.resources.configuration
        RadarCache.screenWidth = kotlin.math.round(config.screenWidthDp * density).toInt()
        RadarCache.screenHeight = kotlin.math.round(config.screenHeightDp * density).toInt()
    }
    if (RadarCache.gpsLat == 0.0 && RadarCache.gpsLon == 0.0) {
        val (lat, lon) = getCurrentLocation(context) ?: return
        RadarCache.gpsLat = lat
        RadarCache.gpsLon = lon
    }
    maybeUpdateRadarAsync(context)
}

fun onRadarDisplayed(context: Context) {
// 表示が終わった“今この瞬間”に必要ならだけ更新をキック
    maybeUpdateRadarAsync(context)
}

private fun computeIntervalMillis(context: Context): Long {
// 雨の可能性に応じて 5〜15分（適宜ロジック差し替え）
val rainy = isRainLikely(context)  // TODO: 実装
return if (rainy) 5 * 60_000L else 15 * 60_000L
}

private fun isRainLikely(context: Context): Boolean {
// TODO: 簡易版（常に5分 or 直近タイルに降水ピクセルがあるか判定等）
return true
}

private const val MAP_RETRY_MS = 15_000L

private fun maybeUpdateRadarAsync(context: Context) {
if (RadarCache.updating) return  // 二重起動防止

val now = System.currentTimeMillis()
val needMs = computeIntervalMillis(context)
val elapsed = now - RadarCache.lastDataUpdatedAt
// 更新間隔のチェック（無いと、描き直し→再更新→描き直し…を延々と繰り返す）
// 地図タイルが欠けた合成だった時は、ダウンロードを待って15秒後に作り直す
// （ネットが切れている時に15秒毎に繰り返さないよう3回まで）
val retryForMap = RadarCache.mapIncomplete && elapsed >= MAP_RETRY_MS && RadarCache.mapRetries < 3
if (RadarCache.bitmap != null && elapsed < needMs && !retryForMap) return  // まだ更新時刻じゃないので即リターン（非ブロック）

// ここに来たら“ちょうど更新すべきタイミング”
RadarCache.updating = true
RadarCache.mapRetries = if (retryForMap) RadarCache.mapRetries + 1 else 0
RadarCache.mapIncomplete = false
CoroutineScope(Dispatchers.IO).launch {
    try {
        // 新しいメモリー画像を組み立て（地図＋雨雲＋十字）。広域と詳細（県内程度）の2枚
        val zoomOffset = RadarDisplaySetting.zoomOffset(context)
        val (bmp, attr) = composeRadarBitmap(context, RadarCache.zoomLevel + zoomOffset, judgeRain = true, farView = true)
        // 完成したら一発で差し替え
        RadarCache.attribution = attr
        RadarCache.bitmap = bmp
        RadarCache.lastDataUpdatedAt = System.currentTimeMillis()
        // 詳細は失敗しても広域は出せるので別に扱う
        runCatching { composeRadarBitmap(context, RadarCache.DETAIL_ZOOM + zoomOffset, judgeRain = false, farView = false) }
            .onSuccess { (d, a) -> RadarCache.detailAttribution = a; RadarCache.detailBitmap = d }
            .onFailure { Log.w("RadarMap", "detail radar failed: ${it.message}") }
    } catch (e: Exception) {
        // 失敗時は何もしない（フォールバック：前回のbitmapを貼り続ける）
    } finally {
        RadarCache.updating = false
    }
}
}

/** 地図＋雨雲＋十字を合成した画像と雨雲の出典表示を返す。judgeRain なら「画面内に雨雲があるか」も更新する */
private suspend fun composeRadarBitmap(
    context: Context,
    zoom: Int,
    judgeRain: Boolean,
    farView: Boolean
): Pair<Bitmap, String> = withContext(Dispatchers.IO) {
    val screenWidth = RadarCache.screenWidth
    val screenHeight = RadarCache.screenHeight
    val tileSize = 512  // 雨雲タイルサイズ

    // ✅ 正：実画面＋上下左右 tileSize 分余白
//    val width = screenWidth + tileSize * 2
//    val height = screenHeight + tileSize * 2
//    val tileSize = 512

// 半分の画面幅に必要なタイル枚数を切り上げ
    val halfTilesX = ceil((screenWidth / 2f) / tileSize).toInt() + 1
    val halfTilesY = ceil((screenHeight / 2f) / tileSize).toInt() + 1

// 奇数枚（中央1枚＋両側同数）
    val totalTilesX = (halfTilesX + 1 ) * 2
    val totalTilesY = (halfTilesY + 1) * 2

// メモリ上の描画キャンバスサイズ（ピクセル単位）
    val width = totalTilesX * tileSize
    val height = totalTilesY * tileSize

    Log.d("TileAlign", "memWidth=$width ($totalTilesX tiles), memHeight=$height ($totalTilesY tiles)")

    // 🔴 ここで “表示用中心” をメモリ画像の中心に確定
    RadarCache.gpsCenterX = width  / 2f
    RadarCache.gpsCenterY = height / 2f

    val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(bitmap)

    // 地図タイルが欠けていたら（初めてのズーム等）、裏のダウンロードが終わる頃に作り直す
    if (drawBaseMapTiles(context, canvas, width, height, zoom) > 0) RadarCache.mapIncomplete = true
    // 画面に映る範囲だけ、雨雲を重ねる前と後を比べて、薄い雨雲でも少しでもあるか調べる
    // （広域で判定する。詳細の範囲は広域の中に入っている）
    val visW = screenWidth.coerceIn(1, width)
    val visH = screenHeight.coerceIn(1, height)
    val visL = (width / 2 - visW / 2).coerceIn(0, width - visW)
    val visT = (height / 2 - visH / 2).coerceIn(0, height - visH)
    val nightOn = com.radikkoplayer.security.SecurityWatch.currentSettings.value.nightClock
    val before = if (judgeRain || nightOn) IntArray(visW * visH).also { bitmap.getPixels(it, 0, visW, visL, visT, visW, visH) } else null
    // 遠景は、雨雲を重ねる前の地図（画面に映る範囲）と雨雲タイルの位置を残し、過去1時間の雨雲の動画に使う
    val farBase = if (farView) Bitmap.createBitmap(bitmap, visL, visT, visW, visH) else null
    val placements = if (farView) mutableListOf<Pair<Pair<Int, Int>, RectF>>() else null
    val attribution = drawRainTiles(context, canvas, width, height, zoom, placements)
    if (farBase != null && placements != null) {
        val screen = RectF(0f, 0f, visW.toFloat(), visH.toFloat())
        RadarCache.farRainTiles = placements
            .map { (xy, r) -> xy to RectF(r).apply { offset(-visL.toFloat(), -visT.toFloat()) } }
            .filter { (_, r) -> RectF.intersects(r, screen) }
        RadarCache.farJmaZoom = JmaNowcastTiles.zoomFor(zoom)
        RadarCache.farBase = farBase
    }
    if (before != null) {
        val after = IntArray(visW * visH).also { bitmap.getPixels(it, 0, visW, visL, visT, visW, visH) }
        var rainPixels = 0
        for (i in before.indices) if (before[i] != after[i]) rainPixels++
        if (judgeRain) RadarCache.hasRain = rainPixels >= RAIN_MIN_PIXELS
        // 暗い部屋での表示を使う時だけ、地図を暗くして雨雲の色を残した画像も作る
        val nightBmp = if (nightOn) {
            val base = Bitmap.createBitmap(before, visW, visH, Bitmap.Config.ARGB_8888)
            for (i in before.indices) after[i] = rainColor(before[i], after[i])
            val rain = Bitmap.createBitmap(after, visW, visH, Bitmap.Config.ARGB_8888)
            Bitmap.createBitmap(visW, visH, Bitmap.Config.ARGB_8888).also {
                val c = Canvas(it)
                c.drawBitmap(base, 0f, 0f, nightMapPaint())
                base.recycle()
                c.drawBitmap(rain, 0f, 0f, null)
                rain.recycle()
                drawCrossLines(c, visW, visH)
            }
        } else null
        if (farView) RadarCache.nightBitmap = nightBmp else RadarCache.nightDetailBitmap = nightBmp
        Log.i("RadarRain", "rain pixels in view=$rainPixels -> hasRain=${RadarCache.hasRain}")
    }
    drawCrossLines(canvas, width, height)
//    drawCenterCrossLine(canvas, width, height) // ← メモリ中央青線（比較用）

    bitmap to attribution
}


object RadarCache {
//    var bitmap: Bitmap? = null
    @Volatile var bitmap: Bitmap? = null
        set(value) { field = value; bitmapState.value = value }
    // 画面が新しい合成画像で描き直されるように Compose から観測できる形でも持つ
    val bitmapState = androidx.compose.runtime.mutableStateOf<Bitmap?>(null)
    // 詳細（県内程度）の合成画像。時計画面で広域と交互に出す
    @Volatile var detailBitmap: Bitmap? = null
        set(value) { field = value; detailBitmapState.value = value }
    val detailBitmapState = androidx.compose.runtime.mutableStateOf<Bitmap?>(null)
    @Volatile var detailAttribution: String = ""
    // 暗い部屋用の広域（地図だけ暗く、雨雲は元の色。画面の大きさ）
    @Volatile var nightBitmap: Bitmap? = null
        set(value) { field = value; nightBitmapState.value = value }
    val nightBitmapState = androidx.compose.runtime.mutableStateOf<Bitmap?>(null)
    @Volatile var nightDetailBitmap: Bitmap? = null
        set(value) { field = value; nightDetailBitmapState.value = value }
    val nightDetailBitmapState = androidx.compose.runtime.mutableStateOf<Bitmap?>(null)
    /** 直近の合成で地図タイルが欠けていた（裏でダウンロード中）。少し後に作り直す */
    @Volatile var mapIncomplete: Boolean = false
    @Volatile var mapRetries: Int = 0

    // 時計画面で広域と詳細を交互に出すための状態（画面が作り直されても続きから）
    private var lastWasDetail = true
    /** 次に出すのが詳細なら true（呼ぶたびに広域・詳細が入れ替わる） */
    fun nextIsDetail(): Boolean { lastWasDetail = !lastWasDetail; return lastWasDetail }
    /** 詳細のズーム（11 で東西約85km。気象庁の雨雲は10までなので2倍に引き伸ばして重ねる） */
    const val DETAIL_ZOOM = 11
    @Volatile var lastDataUpdatedAt: Long = 0L   // 最後にDL&合成が終わった時刻（ms）
    @Volatile var updating: Boolean = false      // 更新中ガード

//    var lastUpdated: Long = 0L
//@Volatile var bitmap: Bitmap? = null
    @Volatile var gpsLat: Double = 0.0
    @Volatile var gpsLon: Double = 0.0
    @Volatile var gpsCenterX: Float = 0f
    @Volatile var gpsCenterY: Float = 0f
    @Volatile var screenWidth: Int = 0
    @Volatile var screenHeight: Int = 0
    @Volatile var attribution: String = ""   // 雨雲データの出典表示
    /** 最新の合成で、画面に映る範囲に雨雲が少しでもあったか（時計画面がレーダーを出すかの判断） */
    @Volatile var hasRain: Boolean = false
    // 遠景の雨雲の動画用: 雨雲を重ねる前の地図（画面の大きさ）と、そこへ貼る気象庁タイルの位置
    @Volatile var farBase: Bitmap? = null
    @Volatile var farRainTiles: List<Pair<Pair<Int, Int>, RectF>> = emptyList()
    @Volatile var farJmaZoom: Int = 0
//    var gpsLat: Double = 0.0
//    var gpsLon: Double = 0.0
//    var gpsCenterX: Float = 0f  // メモリ画像上でのGPS中心位置
//    var gpsCenterY: Float = 0f

    var centerTileX: Int = 0
    var centerTileY: Int = 0
//    val screenWidth: Int = 0
//    val screenHeight: Int = 0
    val zoomLevel: Int = 9

    fun setGps(lat: Double, lon: Double) {
        gpsLat = lat
        gpsLon = lon
        Log.d("RadarCache", "📍GPS updated → $lat, $lon")
    }
}


@SuppressLint("MissingPermission")
fun getCurrentLocation(context: Context, onResult: (Double, Double) -> Unit) {
    FixedLocation.fixed(context)?.let { (lat, lon) -> onResult(lat, lon); return }
    val client = LocationServices.getFusedLocationProviderClient(context)
    client.lastLocation.addOnSuccessListener { location ->
        if (location != null) {
            onResult(location.latitude, location.longitude)
        } else {
            Log.w("GPS", "location = null → fallback to default")
            onResult(35.6812, 139.7671) // 例：東京駅
        }
    }
}

/*
// 緯度経度 → タイル座標変換
fun latLonToTileXY(lat: Double, lon: Double, zoom: Int): Pair<Double, Double> {
    val n = 1 shl zoom
    val x = (lon + 180.0) / 360.0 * n
    val latRad = Math.toRadians(lat)
    val y = (1.0 - ln(tan(latRad) + 1 / cos(latRad)) / Math.PI) / 2.0 * n
    return Pair(x, y)
}
*/

fun computeTileOffset(
    gpsLat: Double,
    gpsLon: Double,
    zoom: Int,
    tileSize: Int,
    screenWidth: Int,
    screenHeight: Int
): Pair<Float, Float> {
    val (tileX, tileY) = latLonToTileXY(gpsLat, gpsLon, zoom)
    val tileXInt = floor(tileX).toInt()
    val tileYInt = floor(tileY).toInt()
    val fracX = tileX - tileXInt
    val fracY = tileY - tileYInt

    // GPSが属するタイル内でのオフセット（px単位）
    val gpsOffsetX = (fracX * tileSize).toFloat()
    val gpsOffsetY = (fracY * tileSize).toFloat()

    // メモリー画像の中央をGPS位置に合わせるため、
    // 左上貼り開始位置を調整
    val startX = (screenWidth + tileSize * 2) / 2f - gpsOffsetX
    val startY = (screenHeight + tileSize * 2) / 2f - gpsOffsetY

    return Pair(startX, startY)
}


fun ImageBitmap.toAndroidBitmap(): Bitmap {
    // ピクセル情報を1枚ずつコピーする安全な方法
    val bmp = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
    val pixels = this.toPixelMap()
    val intArray = IntArray(width * height)
    var i = 0
    for (y in 0 until height) {
        for (x in 0 until width) {
            intArray[i++] = pixels[x, y].toArgb()
        }
    }
    bmp.setPixels(intArray, 0, width, 0, 0, width, height)
    return bmp
}


/** メモリ画像中央に別色の十字線を描画（基準確認用） */
private fun drawCenterCrossLine(canvas: Canvas, width: Int, height: Int) {
    val paint = Paint().apply {
        color = Color.BLUE      // ← 青で描く（好みで変えてOK）
        strokeWidth = 2f
        isAntiAlias = true
    }

    // メモリ画像の中央座標
    val cx = width / 2f
    val cy = height / 2f

    canvas.drawLine(0f, cy, width.toFloat(), cy, paint)
    canvas.drawLine(cx, 0f, cx, height.toFloat(), paint)
}

fun makeLabeledTile(tileSize: Int, tileX: Int, tileY: Int): Bitmap {
    val bmp = Bitmap.createBitmap(tileSize, tileSize, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(bmp)
    Log.d(
        "TileDebug",
        "tileX=$tileX tileY=$tileY size=${bmp.width}x${bmp.height} density=${bmp.density}"
    )

    // --- 背景（市松模様） ---
    val bgPaint = Paint().apply { style = Paint.Style.FILL }
    val colors = arrayOf(Color.rgb(230, 230, 230), Color.rgb(255, 255, 255))
    val half = tileSize / 2f
    for (y in 0 until 2) {
        for (x in 0 until 2) {
            bgPaint.color = colors[(x + y) % 2]
            canvas.drawRect(
                x * half,
                y * half,
                (x + 1) * half,
                (y + 1) * half,
                bgPaint
            )
        }
    }

    // --- 枠線（タイル外周を強調） ---
    val borderPaint = Paint().apply {
        style = Paint.Style.STROKE
        color = Color.DKGRAY
        strokeWidth = 6f
        isAntiAlias = true
    }
    canvas.drawRect(
        3f, 3f, tileSize - 3f, tileSize - 3f, borderPaint
    )

    // --- ラベル文字 (例: 3C) ---
    val label = "${tileY + 1}${'A' + tileX}"
    val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.rgb(60, 60, 60)
        textSize = tileSize / 3f
        textAlign = Paint.Align.CENTER
        style = Paint.Style.FILL
        isFakeBoldText = true
    }
    Log.d("TileDebug", "tileSize=$tileSize bmp=${bmp.width}x${bmp.height} density=${bmp.density}")

    val x = tileSize / 2f
    val y = (tileSize / 2f) - ((textPaint.descent() + textPaint.ascent()) / 2)
    canvas.drawText(label, x, y, textPaint)

    // --- 補助グリッド線（中央分割線） ---
    val gridPaint = Paint().apply {
        style = Paint.Style.STROKE
        color = Color.LTGRAY
        strokeWidth = 2f
    }
    canvas.drawLine(half, 0f, half, tileSize.toFloat(), gridPaint)
    canvas.drawLine(0f, half, tileSize.toFloat(), half, gridPaint)

    return bmp
}


