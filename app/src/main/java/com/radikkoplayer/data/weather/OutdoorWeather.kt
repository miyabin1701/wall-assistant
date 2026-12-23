package com.radikkoplayer.data.weather

import android.util.Log
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.time.LocalDateTime
import java.time.OffsetDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import kotlin.math.cos
import kotlin.math.sqrt

/**
 * 時刻画面の屋外の天気（気象庁）
 *
 * - 予報: 位置 → 国土地理院の逆ジオコーダで市区町村コード → 気象庁 area.json で予報区（class10）と府県予報区
 * - 現在の気温・湿度: アメダスの最新観測（全観測点が1ファイル）から最寄りの観測点。
 *   湿度を測っていない観測点が多いので、気温と湿度は別々に最寄りを探す。
 *   アメダスで取れなかった分は Open-Meteo で補う
 * - 取得は10分毎（予報は1日数回、アメダスは10分毎の更新）
 */
object OutdoorWeather {
    private const val TAG = "OutdoorWeather"
    private const val REFRESH_MS = 10 * 60 * 1000L
    private const val MAX_STATION_KM = 40.0   // これより遠い観測点の値は使わない

    private data class Area(val officeCode: String, val class10Code: String, val name: String)

    private var area: Area? = null
    private var areaFor: Pair<Double, Double>? = null
    private var stations: Map<String, Pair<Double, Double>>? = null   // アメダス観測点 → (緯度, 経度)
    private var last: WeatherInfo? = null
    private var lastAt = 0L

    /** 次の get() で必ず取り直す（ネットワーク復帰時） */
    fun invalidate() { lastAt = 0L }

    suspend fun get(lat: Double, lon: Double): WeatherInfo = withContext(Dispatchers.IO) {
        val now = System.currentTimeMillis()
        last?.let { if (now - lastAt < REFRESH_MS) return@withContext it }
        val info = runCatching { fetch(lat, lon) }
            .onFailure { Log.e(TAG, "fetch failed", it) }
            .getOrNull()
        if (info != null) { last = info; lastAt = now }
        info ?: last ?: WeatherInfo(condition = "取得失敗")
    }

    private fun fetch(lat: Double, lon: Double): WeatherInfo {
        val a = resolveArea(lat, lon)

        // ---- 予報（天気・降水確率・最高/最低）----
        val root = JSONArray(read("https://www.jma.go.jp/bosai/forecast/data/forecast/${a.officeCode}.json"))
        val ts = root.getJSONObject(0).getJSONArray("timeSeries")
        fun areaIn(series: JSONObject, code: String?): JSONObject {
            val areas = series.getJSONArray("areas")
            for (i in 0 until areas.length()) {
                val o = areas.getJSONObject(i)
                if (o.getJSONObject("area").optString("code") == code) return o
            }
            return areas.getJSONObject(0)
        }
        val condition = areaIn(ts.getJSONObject(0), a.class10Code).getJSONArray("weathers").optString(0, "--")
        val pops = areaIn(ts.getJSONObject(1), a.class10Code).getJSONArray("pops")
        val pop = currentPop(ts.getJSONObject(1).getJSONArray("timeDefines"), pops)
        // 最高/最低はアメダス地点ごとなので、予報区の中で最寄りの地点を使う
        val tempSeries = ts.getJSONObject(2)
        val tempAreas = tempSeries.getJSONArray("areas")
        val st = loadStations()
        var tempArea = tempAreas.getJSONObject(0)
        var best = Double.MAX_VALUE
        for (i in 0 until tempAreas.length()) {
            val o = tempAreas.getJSONObject(i)
            val p = st[o.getJSONObject("area").optString("code")] ?: continue
            val d = distanceKm(lat, lon, p.first, p.second)
            if (d < best) { best = d; tempArea = o }
        }
        val temps = tempArea.getJSONArray("temps")
        val values = (0 until temps.length()).mapNotNull { temps.optString(it).toIntOrNull() }
        val tempMin = values.getOrNull(0)?.takeIf { values.size >= 2 && it <= values[1] }
        val tempMax = values.maxOrNull()

        // ---- 現在（アメダス最新観測）----
        val latest = read("https://www.jma.go.jp/bosai/amedas/data/latest_time.txt").trim()
        val stamp = OffsetDateTime.parse(latest).format(DateTimeFormatter.ofPattern("yyyyMMddHHmm00"))
        val obs = JSONObject(read("https://www.jma.go.jp/bosai/amedas/data/map/$stamp.json"))
        val tempNow = nearestValue(obs, st, lat, lon, "temp")
        var humidity = nearestValue(obs, st, lat, lon, "humidity")?.toInt()
        var now = tempNow?.toFloat()
        if (now == null || humidity == null) {
            // 予備: Open-Meteo（無料・キー不要）
            runCatching {
                val om = JSONObject(read(
                    "https://api.open-meteo.com/v1/forecast?latitude=$lat&longitude=$lon" +
                        "&current=temperature_2m,relative_humidity_2m&timezone=Asia%2FTokyo"
                )).getJSONObject("current")
                if (now == null) now = om.optDouble("temperature_2m").toFloat()
                if (humidity == null) humidity = om.optInt("relative_humidity_2m")
            }.onFailure { Log.w(TAG, "open-meteo failed: ${it.message}") }
        }

        Log.i(TAG, "area=${a.name}(${a.officeCode}/${a.class10Code}) $condition pop=$pop max=$tempMax min=$tempMin now=$now hum=$humidity")
        return WeatherInfo(
            condition = condition, tempMax = tempMax, tempMin = tempMin,
            tempNow = now, humidity = humidity, pop = pop, city = a.name,
            ttlSeconds = REFRESH_MS / 1000, provider = WeatherInfo.Provider.JMA
        )
    }

    /** 位置から気象庁の府県予報区と一次細分区域を決める（5km以上動いたら引き直す） */
    private fun resolveArea(lat: Double, lon: Double): Area {
        area?.let { a -> areaFor?.let { if (distanceKm(it.first, it.second, lat, lon) < 5.0) return a } }
        val resolved = runCatching {
            val muni = JSONObject(read(
                "https://mreversegeocoder.gsi.go.jp/reverse-geocoder/LonLatToAddress?lat=$lat&lon=$lon"
            )).getJSONObject("results").getString("muniCd").padStart(5, '0')
            val areaJson = JSONObject(read("https://www.jma.go.jp/bosai/common/const/area.json"))
            val c20s = areaJson.getJSONObject("class20s")
            val c20key = c20s.keys().asSequence().first { it.startsWith(muni) }
            val c15 = areaJson.getJSONObject("class15s").getJSONObject(c20s.getJSONObject(c20key).getString("parent"))
            val c10code = c15.getString("parent")
            val c10 = areaJson.getJSONObject("class10s").getJSONObject(c10code)
            val office = c10.getString("parent")
            Area(office, c10code, c20s.getJSONObject(c20key).optString("name"))
        }.onFailure { Log.w(TAG, "area resolve failed: ${it.message}") }.getOrNull()
        val a = resolved ?: area ?: Area("290000", "290010", "奈良県")   // 失敗時は前回値、初回は奈良
        area = a
        if (resolved != null) areaFor = lat to lon
        return a
    }

    private fun loadStations(): Map<String, Pair<Double, Double>> {
        stations?.let { return it }
        val t = JSONObject(read("https://www.jma.go.jp/bosai/amedas/const/amedastable.json"))
        val map = mutableMapOf<String, Pair<Double, Double>>()
        for (id in t.keys()) {
            val o = t.getJSONObject(id)
            val la = o.getJSONArray("lat"); val lo = o.getJSONArray("lon")
            map[id] = (la.getDouble(0) + la.getDouble(1) / 60.0) to (lo.getDouble(0) + lo.getDouble(1) / 60.0)
        }
        stations = map
        return map
    }

    /** 指定要素（temp / humidity）を観測している最寄りの観測点の値（品質フラグ 0 のみ） */
    private fun nearestValue(obs: JSONObject, st: Map<String, Pair<Double, Double>>,
                             lat: Double, lon: Double, key: String): Double? {
        var best: Double? = null
        var bestD = MAX_STATION_KM
        for (id in obs.keys()) {
            val v = obs.getJSONObject(id).optJSONArray(key) ?: continue
            if (v.isNull(0) || v.optInt(1, 1) != 0) continue
            val p = st[id] ?: continue
            val d = distanceKm(lat, lon, p.first, p.second)
            if (d < bestD) { bestD = d; best = v.getDouble(0) }
        }
        return best
    }

    /** 降水確率: 今の時刻を含む時間帯の値 */
    private fun currentPop(times: JSONArray, pops: JSONArray): Int? {
        val now = LocalDateTime.now(ZoneId.of("Asia/Tokyo"))
        var result: Int? = null
        for (i in 0 until minOf(times.length(), pops.length())) {
            val start = OffsetDateTime.parse(times.getString(i)).atZoneSameInstant(ZoneId.of("Asia/Tokyo")).toLocalDateTime()
            if (!start.isAfter(now)) pops.optString(i).toIntOrNull()?.let { result = it }
        }
        return result ?: pops.optString(0).toIntOrNull()
    }

    private fun distanceKm(la1: Double, lo1: Double, la2: Double, lo2: Double): Double {
        val dy = (la2 - la1) * 111.0
        val dx = (lo2 - lo1) * 111.0 * cos(Math.toRadians((la1 + la2) / 2))
        return sqrt(dx * dx + dy * dy)
    }

    private fun read(url: String): String {
        val c = URL(url).openConnection() as HttpURLConnection
        c.connectTimeout = 8_000
        c.readTimeout = 10_000
        return try { c.inputStream.bufferedReader().use { it.readText() } } finally { c.disconnect() }
    }
}
