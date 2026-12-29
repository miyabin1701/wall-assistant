package com.radikkoplayer.ui

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.Log
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import org.json.JSONArray
import java.net.HttpURLConnection
import java.net.URL

/**
 * 気象庁「高解像度降水ナウキャスト」(hrpns) の雨雲タイル
 *
 * - 気象庁ホームページの雨雲の動きで使われているタイル（公開APIではないので失敗時は RainViewer へ戻す）
 * - 256px、偶数ズーム（4/6/8/10）のみ。奇数ズームは透明画像が返る
 * - 表示時は「出典：気象庁ホームページ」と、地図に重ねて加工したことを入れること（公共データ利用規約）
 */
object JmaNowcastTiles {
    private const val TAG = "JmaNowcast"
    private const val TIMES_URL = "https://www.jma.go.jp/bosai/jmatile/data/nowc/targetTimes_N1.json"
    private const val FRAME_CHECK_MS = 2 * 60 * 1000L   // 観測は5分毎なので2分毎に新フレームを確認
    const val TILE_SIZE = 256
    const val MAX_ZOOM = 10
    const val ATTRIBUTION = "出典：気象庁ホームページ　加工（地図に重ねて）して作成"

    private data class Frame(val basetime: String, val validtime: String)

    @Volatile private var frame: Frame? = null
    @Volatile private var frameCheckedAt = 0L
    // 現フレームのタイル（"z/x/y" → Bitmap）。フレームが変わったら作り直す
    private val tiles = HashMap<String, Bitmap>()
    private val fetchLimit = Semaphore(4)   // 同時ダウンロード数（気象庁サーバーへの負荷を抑える）

    /** 表示中フレームの観測時刻（日本時間 "HH:mm"）。validtime は UTC の yyyyMMddHHmmss */
    fun frameTimeText(): String? = frame?.validtime?.let(::timeText)

    fun timeText(validtime: String): String? = runCatching {
        parseUtc(validtime).withZoneSameInstant(java.time.ZoneId.of("Asia/Tokyo"))
            .format(java.time.format.DateTimeFormatter.ofPattern("HH:mm"))
    }.getOrNull()

    private fun parseUtc(validtime: String) =
        java.time.LocalDateTime.parse(validtime, java.time.format.DateTimeFormatter.ofPattern("yyyyMMddHHmmss"))
            .atZone(java.time.ZoneOffset.UTC)

    // ---- 過去のコマ（シフトレジスタ）----
    // 取った雨雲タイルを PNG のままファイルに残し、遠景の動画に使う。新しいコマが入ると1時間より古いコマを消す
    // （取得量は増えない。PNG のままなのでメモリも使わない。アプリを入れ直しても続きから使える）
    private const val HISTORY_MS = 62 * 60 * 1000L

    private fun historyDir() = java.io.File(com.radikkoplayer.App.instance.cacheDir, "nowc_history")

    private fun ageMs(validtime: String) =
        runCatching { System.currentTimeMillis() - parseUtc(validtime).toInstant().toEpochMilli() }.getOrDefault(Long.MAX_VALUE)

    private fun saveHistory(f: Frame, zoom: Int, x: Int, y: Int, png: ByteArray) {
        val dir = java.io.File(historyDir(), f.validtime)
        if (!dir.exists()) {
            dir.mkdirs()
            historyDir().listFiles()?.filter { ageMs(it.name) > HISTORY_MS }?.forEach { it.deleteRecursively() }
        }
        java.io.File(dir, "${zoom}_${x}_${y}.png").writeBytes(png)
    }

    /** 残っているコマの観測時刻（古い順、直近1時間） */
    fun historyFrames(): List<String> =
        historyDir().listFiles()?.filter { it.isDirectory && ageMs(it.name) <= HISTORY_MS }?.map { it.name }?.sorted().orEmpty()

    /** 残っているコマのタイル（無ければ null） */
    fun historyTile(validtime: String, zoom: Int, x: Int, y: Int): Bitmap? =
        java.io.File(java.io.File(historyDir(), validtime), "${zoom}_${x}_${y}.png").takeIf { it.exists() }
            ?.let { BitmapFactory.decodeFile(it.path) }

    /** 地図ズームに対して使うズーム（地図以上の最小の偶数、上限10） */
    fun zoomFor(mapZoom: Int): Int {
        val even = if (mapZoom % 2 == 0) mapZoom else mapZoom + 1
        return even.coerceIn(4, MAX_ZOOM)
    }

    private suspend fun latestFrame(): Frame? = withContext(Dispatchers.IO) {
        val now = System.currentTimeMillis()
        frame?.let { if (now - frameCheckedAt < FRAME_CHECK_MS) return@withContext it }
        try {
            val arr = JSONArray(URL(TIMES_URL).readText())
            for (i in 0 until arr.length()) {
                val o = arr.getJSONObject(i)
                val elements = o.optJSONArray("elements")?.toString().orEmpty()
                if ("hrpns" !in elements) continue
                val newFrame = Frame(o.getString("basetime"), o.getString("validtime"))
                if (newFrame != frame) {
                    Log.i(TAG, "frame ${frame?.basetime} -> ${newFrame.basetime}")
                    synchronized(tiles) { tiles.clear() }
                    frame = newFrame
                }
                frameCheckedAt = now
                return@withContext newFrame
            }
            frame
        } catch (e: Exception) {
            Log.w(TAG, "targetTimes fetch failed: ${e.message}")
            frame   // 取れなければ前回のフレームのまま
        }
    }

    /**
     * 指定タイルをまとめて取得する。フレーム時刻が取れなければ null（RainViewer に切替える合図）
     * 個々のタイルの失敗は結果から抜けるだけ
     */
    suspend fun fetch(zoom: Int, coords: Collection<Pair<Int, Int>>): Map<Pair<Int, Int>, Bitmap>? {
        val f = latestFrame() ?: return null
        return coroutineScope {
            coords.distinct().map { (x, y) ->
                async(Dispatchers.IO) {
                    val key = "$zoom/$x/$y"
                    synchronized(tiles) { tiles[key] }?.let { return@async (x to y) to it }
                    val bmp = fetchLimit.withPermit { download(f, zoom, x, y) } ?: return@async null
                    synchronized(tiles) { tiles[key] = bmp }
                    (x to y) to bmp
                }
            }.awaitAll().filterNotNull().toMap()
        }
    }

    private fun download(f: Frame, zoom: Int, x: Int, y: Int): Bitmap? {
        val url = "https://www.jma.go.jp/bosai/jmatile/data/nowc/${f.basetime}/none/${f.validtime}/surf/hrpns/$zoom/$x/$y.png"
        return try {
            val conn = URL(url).openConnection() as HttpURLConnection
            conn.connectTimeout = 5_000
            conn.readTimeout = 7_000
            try {
                if (conn.responseCode != 200) {
                    Log.w(TAG, "HTTP ${conn.responseCode}: $url")
                    null
                } else {
                    val png = conn.inputStream.use { it.readBytes() }
                    runCatching { saveHistory(f, zoom, x, y, png) }.onFailure { Log.w(TAG, "history save failed: ${it.message}") }
                    BitmapFactory.decodeByteArray(png, 0, png.size)
                }
            } finally {
                conn.disconnect()
            }
        } catch (e: Exception) {
            Log.w(TAG, "tile failed $zoom/$x/$y: ${e.message}")
            null
        }
    }
}
