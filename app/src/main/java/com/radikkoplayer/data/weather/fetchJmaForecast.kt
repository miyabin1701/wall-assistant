package com.radikkoplayer.data.weather

import android.content.Context
import android.util.Log
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

//import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.net.URL
import kotlin.math.roundToInt

//import android.content.Context
//import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
//import org.json.JSONObject
import java.io.File
//import java.net.URL
import kotlin.math.*

import com.radikkoplayer.data.weather.WeatherInfo
import kotlinx.coroutines.isActive
//import kotlinx.coroutines.isActive
import kotlinx.coroutines.currentCoroutineContext


//package com.radikkoplayer.data.weather

//import android.content.Context
//import android.util.Log
//import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
//import org.json.JSONArray
//import org.json.JSONObject
//import java.net.URL
import kotlin.math.*

import kotlinx.coroutines.*
//import org.json.JSONObject
//import java.io.File
import java.net.HttpURLConnection
//import java.net.URL
import java.util.zip.ZipInputStream
import kotlin.math.*
//import android.content.Context
import android.os.Environment
//import android.util.Log

//import android.content.Context
//import android.util.Log
//import org.json.JSONObject
//import java.io.File
import kotlin.math.*

//import android.content.Context
//import android.os.Environment
//import android.util.Log
//import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
//import org.json.JSONObject
//import java.io.File
//import java.net.URL
import java.util.zip.ZipFile
import kotlin.math.*

//import android.util.Log
//import kotlinx.coroutines.Dispatchers
//import kotlinx.coroutines.withContext
//import org.json.JSONArray
//import java.net.URL
import java.time.LocalDateTime
import java.time.ZoneId
import com.radikkoplayer.data.weather.WeatherInfo.*

import kotlinx.coroutines.delay
import kotlin.random.Random
//import java.time.LocalDateTime
//import java.time.ZoneId
import com.radikkoplayer.ui.getSmartLocation



/*
/** 天気情報モデル */
data class WeatherInfo(
    val condition: String = "--",
    val tempMax: Int? = null,
    val tempMin: Int? = null,
    val tempNow: Float? = null,
    val humidity: Int? = null,
    val pop: Int? = null,
    val city: String? = null,
    val updatedAtMillis: Long = System.currentTimeMillis(),
    val ttlSeconds: Long? = 600,
    val provider: Provider = Provider.Unknown
) {
    enum class Provider { JMA, Unknown }

    fun isFresh(now: Long = System.currentTimeMillis()): Boolean {
        val ttl = (ttlSeconds ?: 300L).coerceIn(60L, 1800L)
        return now - updatedAtMillis < ttl * 1000
    }
}
*/


/** -------------------------------------------
 *  緯度経度 → 予報地域コード キャッシュ付き変換
 *  ------------------------------------------- */
suspend fun getForecastAreaCodeCached(
    context: Context,
    lat: Double,
    lon: Double
): String = withContext(Dispatchers.IO) {
    try {
        // 気象庁地域定義JSON
        val areaJson = JSONObject(URL("https://www.jma.go.jp/bosai/common/const/area.json").readText())

        // 簡易的な都道府県代表座標（主要都市の中心）
        val stations = listOf(
            Triple("130000", Pair(35.68, 139.76), "東京都"),
            Triple("270000", Pair(34.69, 135.50), "大阪府"),
            Triple("400000", Pair(33.59, 130.40), "福岡県"),
            Triple("230000", Pair(35.17, 136.91), "愛知県"),
            Triple("010000", Pair(43.06, 141.35), "北海道"),
            Triple("040000", Pair(38.26, 140.87), "宮城県"),
            Triple("290000", Pair(34.68, 135.83), "奈良県"),
            Triple("260000", Pair(35.01, 135.76), "京都府")
        )

        // ハバースイン距離最小コード
        val nearest = stations.minByOrNull { (_, pos, _) ->
            val (slat, slon) = pos
            val dLat = Math.toRadians(lat - slat)
            val dLon = Math.toRadians(lon - slon)
            val a = sin(dLat / 2).pow(2) + cos(Math.toRadians(lat)) * cos(Math.toRadians(slat)) * sin(dLon / 2).pow(2)
            val c = 2 * atan2(sqrt(a), sqrt(1 - a))
            6371.0 * c
        } ?: stations[0]

        Log.d("WeatherDebug", "getForecastAreaCodeCached → ${nearest.first} (${nearest.third})")
        return@withContext nearest.first
    } catch (e: Exception) {
        Log.e("WeatherDebug", "getForecastAreaCodeCached failed", e)
        return@withContext "130000"
    }
}

/** -------------------------------------------
 *  JMA天気予報＋アメダス観測併用
 *  ------------------------------------------- */
suspend fun fetchJmaForecast(
    context: Context,
    lat: Double,
    lon: Double
): WeatherInfo = withContext(Dispatchers.IO) {
    try {
        val areaCode = getForecastAreaCodeCached(context, lat, lon)
        val forecastUrl = "https://www.jma.go.jp/bosai/forecast/data/forecast/${areaCode}.json"
        Log.d("WeatherDebug", "fetchJmaForecast: URL=$forecastUrl")

        // ---- JMA 予報JSON ----
        val forecastText = URL(forecastUrl).readText()
        val forecast = JSONArray(forecastText)
        val first = forecast.getJSONObject(0)
        val timeSeries = first.getJSONArray("timeSeries").getJSONObject(0)
        val areas = timeSeries.getJSONArray("areas")
        val area = areas.getJSONObject(0)
        val condition = area.getJSONArray("weathers").optString(0, "--")

        var tempNow: Float? = null
        var humidity: Int? = null
/*
        // ---- アメダス（現在観測） ----
        val amedasJson = JSONObject(URL("https://www.jma.go.jp/bosai/amedas/const/amedas.json").readText())
        val nearestId = amedasJson.keys().asSequence().minByOrNull { key ->
            val obj = amedasJson.getJSONObject(key)
            val alat = obj.optDouble("lat", 0.0)
            val alon = obj.optDouble("lon", 0.0)
            val dLat = lat - alat
            val dLon = lon - alon
            dLat * dLat + dLon * dLon
        }

        nearestId?.let { id ->
            val latestTime = java.time.LocalDateTime.now()
                .minusHours(1)
                .toString()
                .substring(0, 13) + "0000"
            val obsUrl = "https://www.jma.go.jp/bosai/amedas/data/obs/${latestTime}/${id}.json"
            try {
                val obsJson = JSONObject(URL(obsUrl).readText())
                val data = obsJson.optJSONArray(id)?.optJSONObject(0)
                tempNow = data?.optJSONArray("temp")?.optDouble(0)?.toFloat()
                humidity = data?.optJSONArray("humidity")?.optInt(0)
                Log.d("WeatherDebug", "Amedas ${id}: temp=${tempNow}, humidity=${humidity}")
            } catch (e: Exception) {
                Log.w("WeatherDebug", "Amedasデータ取得失敗: ${e.message}")
            }
        }
        */

        return@withContext WeatherInfo(
            condition = condition,
            tempNow = tempNow,
            humidity = humidity,
            provider = WeatherInfo.Provider.JMA,
            city = area.optJSONObject("area")?.optString("name", "--") ?: "--"
        )
    } catch (e: Exception) {
        Log.e("WeatherDebug", "fetchJmaForecast failed", e)
        return@withContext WeatherInfo(condition = "取得失敗")
    }
}


/*
/*
suspend fun fetchJmaForecast(
    context: Context,
    jpPlace: JpPlace
): WeatherInfo = withContext(Dispatchers.IO) {

    // ---- 1. 都道府県コードを推定 ----
    val areaCode = when (jpPlace.prefecture) {
        "東京都" -> "130000"
        "大阪府" -> "270000"
        "奈良県" -> "290000"
        "愛知県" -> "230000"
        "福岡県" -> "400000"
        "北海道" -> "016000"
        else -> "130000"
    }

    // ---- 2. 府県予報を取得 ----
    val forecastUrl = "https://www.jma.go.jp/bosai/forecast/data/forecast/$areaCode.json"
    val json = URL(forecastUrl).readText()
    val root = JSONArray(json)

    // 第1オブジェクト内に細分区域ごとの予報がある
    val timeSeries = root.getJSONObject(0).getJSONArray("timeSeries")
    val areas = timeSeries.getJSONObject(0).getJSONArray("areas")

    // 市名または地域名でマッチ（例: 奈良市, 大阪市など）
    val matchedArea = (0 until areas.length())
        .map { areas.getJSONObject(it) }
        .firstOrNull { a ->
            val name = a.getJSONObject("area").getString("name")
            (jpPlace.municipality ?: "").contains(name) || name.contains(jpPlace.prefecture ?: "")
        } ?: areas.getJSONObject(0)

    val condition = matchedArea.getJSONArray("weathers").optString(0, "―")

    // ---- 3. 気温情報（最高/最低） ----
    val tempSeries = root.getJSONObject(1)
        .getJSONArray("timeSeries")
        .getJSONObject(1)
        .getJSONArray("areas")
        .getJSONObject(0)

    val tempMax = tempSeries.optJSONArray("tempsMax")?.optString(0)?.toFloatOrNull() ?: 0f
    val tempMin = tempSeries.optJSONArray("tempsMin")?.optString(0)?.toFloatOrNull() ?: 0f

    // ---- 4. 降水確率 ----
    val popsSeries = root.getJSONObject(1)
        .getJSONArray("timeSeries")
        .getJSONObject(0)
        .getJSONArray("areas")
        .getJSONObject(0)

    val pop = popsSeries.optJSONArray("pops")?.optString(0)?.toIntOrNull() ?: 0

    // ---- 5. 現在の気温・湿度（AMeDAS） ----
    val amedasJson = fetchAmedasData(jpPlace)
    val tempNow = amedasJson?.optDouble("temp", Double.NaN)?.takeIf { !it.isNaN() }?.toFloat()
        ?: (tempMax + tempMin) / 2
    val humidity = amedasJson?.optInt("humidity") ?: 60

    // ---- 6. WeatherInfoにまとめて返す ----
    return@withContext WeatherInfo(
        condition = condition,
        tempMax = tempMax.roundToInt(),
        tempMin = tempMin.roundToInt(),
        tempNow = tempNow,
        humidity = humidity,
        pop = pop,
        city = jpPlace.municipality ?: jpPlace.prefecture ?: "不明",
        provider = WeatherInfo.Provider.JMA,
        ttlSeconds = 600  // 10分有効
    )
}


private fun fetchAmedasData(jpPlace: JpPlace): JSONObject? {
    return try {
        // 気象庁の観測地点IDを都道府県→代表点で対応
        val pointId = when (jpPlace.prefecture) {
            "東京都" -> "44132" // 東京
            "大阪府" -> "62078" // 大阪
            "奈良県" -> "63051" // 奈良
            "北海道" -> "47412" // 札幌
            "愛知県" -> "51106" // 名古屋
            "福岡県" -> "82182" // 福岡
            else -> "44132"
        }

        val baseUrl = "https://www.jma.go.jp/bosai/amedas/data/latest_time.txt"
        val latestTime = URL(baseUrl).readText().trim()  // e.g. "20251025T105000"
        val amedasUrl = "https://www.jma.go.jp/bosai/amedas/data/obs/${latestTime}/$pointId.json"
        val json = JSONObject(URL(amedasUrl).readText())
        json.optJSONObject(pointId)
    } catch (_: Exception) {
        null
    }
}
*/

/*
suspend fun fetchJmaForecast(
    context: Context,
    jpPlace: JpPlace
): WeatherInfo = withContext(Dispatchers.IO) {
    // 必要なら都道府県名からエリアコードへ変換（仮の例）
    val area = jpPlace.prefecture ?: "東京都"

    // 実際にはここで JMA の天気 API にアクセスし、JSON を取得する
    // 仮の処理として手動で組み立てた天気データを返す
    return@withContext WeatherInfo(
        condition = "晴れ",
        tempMax = 30,
        tempMin = 20,
        tempNow = 27.3f,
        humidity = 60,
        pop = 40,
        city = area,
        provider = WeatherInfo.Provider.JMA,
        ttlSeconds = 600  // 10分間有効
    )
}
*/


// -----------------------------
// データクラス
// -----------------------------
/*
data class WeatherInfo(
    val condition: String,
    val tempMax: Int,
    val tempMin: Int,
    val tempNow: Float?,
    val humidity: Int,
    val pop: Int,
    val city: String,
    val provider: Provider,
    val ttlSeconds: Int
) {
    enum class Provider { JMA }
}
*/

data class AmedasStation(
    val id: String,
    val name: String,
    val lat: Double,
    val lon: Double,
    val class15: String
)

// -----------------------------
// 公開関数（外部呼び出し用）
// -----------------------------
suspend fun fetchJmaForecast(
    context: Context,
    lat: Double,
    lon: Double
/*
): WeatherInfo {
    Log.d("WeatherDebug", "fetchJmaForecast: 入った (isActive=${kotlinx.coroutines.currentCoroutineContext().isActive})")
    return withContext(Dispatchers.IO) {
        Log.d("WeatherDebug", "withContext 内 実行開始")
        // 以下省略

        return@withContext WeatherInfo(
            condition = "",
            tempMax = 0,
            tempMin = 0,
            tempNow = null, // ← 後で amedas の観測値APIに統合予定
            humidity = 0, // ← 同上
            pop = 0,
            city = "name",
            provider = WeatherInfo.Provider.JMA,
            ttlSeconds = 600 )
    }
}
        */
): WeatherInfo = withContext(Dispatchers.IO) {
    // ✅ 現在のコルーチンコンテキストを取得
    val ctx = currentCoroutineContext()

    Log.d("WeatherDebug", "getForecastAreaCodeCached 呼び出し時 isActive=${ctx.isActive}")

    // 1. 地域コードをキャッシュから取得 or 計算
    val areaCode = getForecastAreaCodeCached(context, lat, lon)
    Log.d("WeatherDebug", "areaCode=$areaCode")

    // 2. JMA予報APIからデータ取得
    val url = "https://www.jma.go.jp/bosai/forecast/data/forecast/${areaCode}.json"
    val json = URL(url).readText()
    val root = org.json.JSONArray(json)

    val timeSeries = root.getJSONObject(0)
        .getJSONArray("timeSeries")
        .getJSONObject(0)
    val area = timeSeries.getJSONArray("areas").getJSONObject(0)

    val condition = area.getJSONArray("weathers").optString(0)
    val pop = area.optJSONArray("pops")?.optString(0)?.ifBlank { "--" } ?: "--"
    val temps = area.optJSONArray("temps")
    val tempMax = temps?.optString(0)?.ifBlank { "--" } ?: "--"
    val tempMin = temps?.optString(1)?.ifBlank { "--" } ?: "--"

    // 3. AMeDAS 現在観測データ取得
    val amedasJson = fetchNearestAmedasObservations(context,lat, lon)
    val tempNow = amedasJson?.optDouble("temp", Double.NaN)
        ?.takeIf { !it.isNaN() }  // NaNならnullを返す
        ?.toFloat()
    val humidity = amedasJson?.optInt("humidity") ?: 0

//    return@withContext WeatherInfo(
//      return withContext(Dispatchers.IO) {
          Log.d("WeatherDebug", "withContext entered")
          WeatherInfo(
              condition = condition,
              tempMax = tempMax.toIntOrNull() ?: 0,
              tempMin = tempMin.toIntOrNull() ?: 0,
              tempNow = tempNow, // ← 後で amedas の観測値APIに統合予定
              humidity = humidity, // ← 同上
              pop = pop.toIntOrNull() ?: 0,
              city = area.getJSONObject("area").getString("name"),
              provider = WeatherInfo.Provider.JMA,
              ttlSeconds = 600
          )
//      }
}


// -----------------------------
// キャッシュ付き 地域コード取得
// -----------------------------
suspend fun getForecastAreaCodeCached(
    context: Context,
    lat: Double,
    lon: Double
): String = withContext(Dispatchers.IO) {
    val prefs = context.getSharedPreferences("weather_cache", Context.MODE_PRIVATE)
    val key = "area_${lat.toInt()}_${lon.toInt()}"
    Log.d("WeatherDebug", "getForecastAreaCodeCached 中に入った")   // ← ここが実行されない or ブレークしない

    // キャッシュ利用
    prefs.getString(key, null)?.let { return@withContext it }
    Log.d("WeatherDebug", "getForecastAreaCodeCached 中に入った2")   // ← ここが実行されない or ブレークしない

    val code = getNearestForecastArea(context, lat, lon)
    Log.d("WeatherDebug", "getForecastAreaCodeCached 中に入った3")   // ← ここが実行されない or ブレークしない

    prefs.edit().putString(key, code).apply()
    return@withContext code
}

// -----------------------------
// 最近傍観測所から地域コード取得
// -----------------------------
suspend fun getNearestForecastArea(
    context: Context,
    lat: Double,
    lon: Double
): String = withContext(Dispatchers.IO) {
    val stations = loadAmedasStations(context)

    return@withContext stations.minByOrNull { station ->
        haversineDistance(lat, lon, station.lat, station.lon)
    }?.class15 ?: "130010" // fallback: 東京地方
}

// -----------------------------
// AMeDAS観測点のロード
// -----------------------------
fun loadAmedasStations(context: Context): List<AmedasStation> {
    val cacheFile = File(context.cacheDir, "amedastable.json")
    val text = if (!cacheFile.exists()) {
        val url = "https://www.jma.go.jp/bosai/amedas/const/amedastable.json"
        val t = URL(url).readText()
        cacheFile.writeText(t)
        t
    } else {
        cacheFile.readText()
    }

    val list = mutableListOf<AmedasStation>()
    val root = JSONObject(text)

    val keys = root.keys()
    while (keys.hasNext()) {
        val id = keys.next()
        val obj = root.getJSONObject(id)
        val lat = obj.optDouble("lat", Double.NaN)
        val lon = obj.optDouble("lon", Double.NaN)
        val name = obj.optString("name", "")
        val class15 = obj.optJSONArray("class15s")?.optString(0) ?: continue

        if (!lat.isNaN() && !lon.isNaN())
            list.add(AmedasStation(id,name, lat, lon, class15))
    }
    return list
}

// -----------------------------
// 球面距離（ハバースイン式）
// -----------------------------
fun haversineDistance(lat1: Double, lon1: Double, lat2: Double, lon2: Double): Double {
    val R = 6371.0 // km
    val dLat = Math.toRadians(lat2 - lat1)
    val dLon = Math.toRadians(lon2 - lon1)
    val a = sin(dLat / 2).pow(2.0) +
            cos(Math.toRadians(lat1)) * cos(Math.toRadians(lat2)) *
            sin(dLon / 2).pow(2.0)
    return R * 2 * atan2(sqrt(a), sqrt(1 - a))
}


// -----------------------------
// AMeDAS観測データ取得
// -----------------------------
suspend fun fetchNearestAmedasObservations(
    context: Context,
    lat: Double,
    lon: Double
): JSONObject? = withContext(Dispatchers.IO) {
    val stations = loadAmedasStations(context)
    val nearest = stations.minByOrNull {
        haversineDistance(lat, lon, it.lat, it.lon)
    } ?: return@withContext null

    val latestTime = URL("https://www.jma.go.jp/bosai/amedas/data/latest_time.txt").readText().trim()
    val obsUrl = "https://www.jma.go.jp/bosai/amedas/data/obs/${latestTime}/${nearest.id}.json"
    val json = JSONObject(URL(obsUrl).readText())

    return@withContext json.optJSONObject(nearest.id)
}

/*
// -----------------------------
// AMeDAS観測点データ読み込み
// -----------------------------
fun loadAmedasStations(context: Context): List<AmedasStation> {
    val cacheFile = File(context.cacheDir, "amedas.json")
    val text = if (!cacheFile.exists()) {
        val url = "https://www.jma.go.jp/bosai/amedas/const/amedas.json"
        val t = URL(url).readText()
        cacheFile.writeText(t)
        t
    } else {
        cacheFile.readText()
    }

    val list = mutableListOf<AmedasStation>()
    val root = JSONObject(text)
    val keys = root.keys()
    while (keys.hasNext()) {
        val id = keys.next()
        val obj = root.getJSONObject(id)
        val lat = obj.optDouble("lat", Double.NaN)
        val lon = obj.optDouble("lon", Double.NaN)
        val name = obj.optString("name", "")
        val class15 = obj.optJSONArray("class15s")?.optString(0) ?: continue
        if (!lat.isNaN() && !lon.isNaN()) {
            list.add(AmedasStation(id, name, lat, lon, class15))
        }
    }
    return list
}
*/
*/


data class WeatherSummary(
    val condition: String?,          // 今日の天気
    val tempMinToday: Float?,        // 今日の最低
    val tempMaxToday: Float?,        // 今日の最高
    val tempMinTomorrow: Float?,     // 明日の最低
    val tempMaxTomorrow: Float?,     // 明日の最高
    val rainProbabilities: List<Int>,// 時間帯別降水確率[%]
    val city: String?                // 地域名
)


/**
 * JMAの forecast/{areaCode}.json を1回だけDLして解析
 */
suspend fun fetchJmaForecastAll(context: Context, lat: Double, lon: Double): WeatherSummary =
    withContext(Dispatchers.IO) {
        try {
            // エリアコードを取得
            val areaCode = getForecastAreaCodeCached(context, lat, lon)
            val url = "https://www.jma.go.jp/bosai/forecast/data/forecast/${areaCode}.json"
            Log.d("WeatherDebug", "fetchJmaForecastAll: URL=$url")

            // ---- 一度だけDL ----
            val jsonText = URL(url).readText()
            val forecast = JSONArray(jsonText)

            var condition: String? = null
            var city: String? = null
            var tempMinToday: Float? = null
            var tempMaxToday: Float? = null
            var tempMinTomorrow: Float? = null
            var tempMaxTomorrow: Float? = null
            val rainProbList = mutableListOf<Int>()

            // ---- 今日の天気 ----
            try {
                val first = forecast.getJSONObject(0)
                val timeSeries = first.getJSONArray("timeSeries").getJSONObject(0)
                val area = timeSeries.getJSONArray("areas").getJSONObject(0)
                condition = area.optJSONArray("weathers")?.optString(0)
                city = area.optJSONObject("area")?.optString("name")
            } catch (e: Exception) {
                Log.w("WeatherDebug", "weather parse failed: ${e.message}")
            }

            // ---- 降水確率（時間別） ----
            try {
                val first = forecast.getJSONObject(0)
                val timeSeries = first.getJSONArray("timeSeries").getJSONObject(1)
                val area = timeSeries.getJSONArray("areas").getJSONObject(0)
                val pops = area.optJSONArray("pops")
                if (pops != null) {
                    for (i in 0 until pops.length()) {
                        val v = pops.optString(i)
                        if (v.isNotEmpty()) rainProbList += v.toIntOrNull() ?: 0
                    }
                }
            } catch (e: Exception) {
                Log.w("WeatherDebug", "rain parse failed: ${e.message}")
            }

            // ---- 当日気温 ----
            try {
                val first = forecast.getJSONObject(0)
                val timeSeries = first.getJSONArray("timeSeries").getJSONObject(2)
                val area = timeSeries.getJSONArray("areas").getJSONObject(0)
                val temps = area.optJSONArray("temps")
                if (temps != null && temps.length() >= 2) {
                    tempMinToday = temps.optString(0).toFloatOrNull()
                    tempMaxToday = temps.optString(1).toFloatOrNull()
                }
            } catch (e: Exception) {
                Log.w("WeatherDebug", "today temp parse failed: ${e.message}")
            }

            // ---- 明日気温 ----
            try {
                val second = forecast.getJSONObject(1)
                val timeSeries = second.getJSONArray("timeSeries").getJSONObject(1)
                val area = timeSeries.getJSONArray("areas").getJSONObject(0)
                val tempsMin = area.optJSONArray("tempsMin")
                val tempsMax = area.optJSONArray("tempsMax")
                tempMinTomorrow = tempsMin?.optString(1)?.toFloatOrNull()
                tempMaxTomorrow = tempsMax?.optString(1)?.toFloatOrNull()
            } catch (e: Exception) {
                Log.w("WeatherDebug", "tomorrow temp parse failed: ${e.message}")
            }

            return@withContext WeatherSummary(
                condition = condition,
                tempMinToday = tempMinToday,
                tempMaxToday = tempMaxToday,
                tempMinTomorrow = tempMinTomorrow,
                tempMaxTomorrow = tempMaxTomorrow,
                rainProbabilities = rainProbList,
                city = city
            )
        } catch (e: Exception) {
            Log.e("WeatherDebug", "fetchJmaForecastAll failed", e)
            return@withContext WeatherSummary(
                condition = "取得失敗",
                tempMinToday = null,
                tempMaxToday = null,
                tempMinTomorrow = null,
                tempMaxTomorrow = null,
                rainProbabilities = emptyList(),
                city = null
            )
        }
    }


data class StationInfo(
    val stationId: String,     // 観測所コード（例: "64036"）
    val class20: String,       // 天気予報区域コード（例: "290010"）
    val class20Name: String,   // 天気予報区域名（例: "北部"）
    val gpsLat: Double,           // 取得時の端末GPS緯度
    val gpsLon: Double,           // 取得時の端末GPS経度
    val csvTimestamp: Long,    // 使った観測所リスト(.csv)のタイムスタンプ
    val lastLocationTime: Long = 0L   // ← 追加
)

/*
suspend fun getNearestStation(context: Context, lat: Double, lon: Double): StationInfo =
    withContext(Dispatchers.IO) {

        val cacheFile = File(context.cacheDir, "last_station.json")
        val amedasJsonFile = File(context.cacheDir, "amedas.json")
        val zipFile = File(context.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS), "amedas.zip")

        var lastCsvTimestamp = 0L
        var needUpdate = false

        // --- 前回キャッシュ確認 ---
        var lastLat = 0.0
        var lastLon = 0.0
        if (cacheFile.exists()) {
            val cache = JSONObject(cacheFile.readText())
            lastLat = cache.optDouble("lat", 0.0)
            lastLon = cache.optDouble("lon", 0.0)
            lastCsvTimestamp = cache.optLong("csvTimestamp", 0L)
            val dist = calcDistanceKm(lat, lon, lastLat, lastLon)
            if (dist >= 50.0) needUpdate = true
        }

        // --- ZIPダウンロード＋CSVタイムスタンプ取得 ---
        var currentCsvTimestamp = 0L
        if (!amedasJsonFile.exists() || needUpdate) {
            try {
                val url = URL("https://www.jma.go.jp/bosai/amedas/const/amedas.zip")
                val conn = url.openConnection() as HttpURLConnection
                conn.connectTimeout = 8000
                conn.readTimeout = 8000
                conn.requestMethod = "GET"
                conn.connect()

                if (conn.responseCode == 200) {
                    conn.inputStream.use { input ->
                        zipFile.outputStream().use { input.copyTo(it) }
                    }
                } else if (conn.responseCode == 404) {
                    throw Exception("気象庁サイトに amedas.zip が見つかりません（404）。")
                } else {
                    throw Exception("amedas.zip ダウンロード失敗: HTTP ${conn.responseCode}")
                }
            } catch (e: Exception) {
                Log.e("WeatherDebug", "amedas.zip download error: ${e.message}")
                // --- 手動ダウンロードを促す ---
                throw Exception(
                    """
                    気象庁 amedas.zip のダウンロードに失敗しました。
                    以下のURLから手動でダウンロードして、次の場所に配置してください：
                    
                      URL: https://www.jma.go.jp/bosai/amedas/const/amedas.zip
                      保存先: ${zipFile.absolutePath}
                    
                    詳細: ${e.message}
                    """.trimIndent()
                )
            }

            // zip内のjson展開 & csvタイムスタンプ取得
            ZipInputStream(zipFile.inputStream()).use { zis ->
                var entry = zis.nextEntry
                while (entry != null) {
                    if (entry.name.endsWith(".json")) {
                        amedasJsonFile.outputStream().use { zis.copyTo(it) }
                    } else if (entry.name.endsWith(".csv")) {
                        currentCsvTimestamp = entry.time
                    }
                    entry = zis.nextEntry
                }
            }
        } else {
            // 既存 zip がある場合、csv タイムスタンプを再確認
            if (zipFile.exists()) {
                ZipInputStream(zipFile.inputStream()).use { zis ->
                    var entry = zis.nextEntry
                    while (entry != null) {
                        if (entry.name.endsWith(".csv")) {
                            currentCsvTimestamp = entry.time
                            break
                        }
                        entry = zis.nextEntry
                    }
                }
            }
        }

        // --- CSV更新判定 ---
        if (currentCsvTimestamp > lastCsvTimestamp) needUpdate = true

        val amedasJson = JSONObject(amedasJsonFile.readText())

        // --- 粗抽出（±0.5°） ---
        val roughCandidates = mutableListOf<Pair<String, JSONObject>>()
        val keys = amedasJson.keys()
        while (keys.hasNext()) {
            val id = keys.next()
            val obj = amedasJson.getJSONObject(id)
            val alat = obj.optDouble("lat", 0.0)
            val alon = obj.optDouble("lon", 0.0)
            if (abs(alat - lat) < 0.5 && abs(alon - lon) < 0.5) {
                roughCandidates += id to obj
            }
        }

        // --- 詳細距離で最も近い観測所を選択 ---
        var nearest: Pair<String, JSONObject>? = null
        var minDist = Double.MAX_VALUE
        for ((id, obj) in roughCandidates) {
            val alat = obj.optDouble("lat", 0.0)
            val alon = obj.optDouble("lon", 0.0)
            val d = calcDistanceKm(lat, lon, alat, alon)
            if (d < minDist) {
                minDist = d
                nearest = id to obj
            }
        }

        val (stationId, nearestObj) = nearest ?: throw Exception("観測所が見つかりません")
        val class20 = nearestObj.optString("class20", "--")
        val class20Name = nearestObj.optString("class20Name", "--")

        val result = StationInfo(stationId, class20, class20Name, lat, lon, currentCsvTimestamp)

        // --- キャッシュ保存（csvタイムスタンプ含む） ---
        cacheFile.writeText(
            JSONObject()
                .put("stationId", stationId)
                .put("class20", class20)
                .put("class20Name", class20Name)
                .put("lat", lat)
                .put("lon", lon)
                .put("csvTimestamp", currentCsvTimestamp)
                .toString()
        )

        return@withContext result
    }

fun calcDistanceKm(lat1: Double, lon1: Double, lat2: Double, lon2: Double): Double {
    val R = 6371.0
    val dLat = Math.toRadians(lat2 - lat1)
    val dLon = Math.toRadians(lon2 - lon1)
    val a = sin(dLat / 2).pow(2.0) + cos(Math.toRadians(lat1)) * cos(Math.toRadians(lat2)) * sin(dLon / 2).pow(2.0)
    val c = 2 * atan2(sqrt(a), sqrt(1 - a))
    return R * c
}


data class StationInfo(
    val stationId: String,
    val class20: String,
    val class20Name: String,
    val gpsLat: Double,       // 現在地（観測所ではない）
    val gpsLon: Double,
    val csvTimestamp: Long
)
*/


// ------------------------------------------------------------
//  観測所データ準備（ZIPチェック・DL・解凍・距離評価）
// ------------------------------------------------------------
suspend fun prepareStationData(context: Context): StationInfo = withContext(Dispatchers.IO) {
    val downloadDir = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS)
    val zipFile = File(downloadDir, "ame_master.zip")
    val tmpDir = File(context.cacheDir, "tmp_amedas").apply { mkdirs() }

    val defaultCache = StationInfo(
        stationId = "00000",
        class20 = "",
        class20Name = "",
        gpsLat = 90.0,
        gpsLon = 0.0,
        csvTimestamp = 0L,
        lastLocationTime = 0L
    )
    val cache = loadStationCache(context) ?: defaultCache
    val now = System.currentTimeMillis()

    val elapsedMinutes = (now - cache.lastLocationTime) / 60000
    var result: StationInfo

    if (elapsedMinutes < 30) {
        Log.i("StationInit", "位置情報キャッシュ再利用：${elapsedMinutes}分以内")
        result = cache
    } else {
        val loc = getSmartLocation(context)
        val currentLat = loc?.latitude ?: cache.gpsLat
        val currentLon = loc?.longitude ?: cache.gpsLon
        val distKm = calcDistanceKm(cache.gpsLat, cache.gpsLon, currentLat, currentLon)

        val needDownload = !zipFile.exists()
        var csvTimestamp = cache.csvTimestamp
        var needCsvUpdate = false

        if (zipFile.exists()) {
            try {
                csvTimestamp = unzipAndGetCsvTimestamp(zipFile, tmpDir)
                if (csvTimestamp != cache.csvTimestamp) needCsvUpdate = true
            } catch (e: Exception) {
                Log.w("StationInit", "CSV更新確認失敗: ${e.message}")
                needCsvUpdate = true
            }
        }

        val needRefresh = (cache == defaultCache) || needDownload || distKm > 10.0 || needCsvUpdate
        result = if (needRefresh) {
            try {
                if (!zipFile.exists()) {
                    downloadFile(
                        "https://www.jma.go.jp/jma/kishou/know/amedas/ame_master.zip",
                        zipFile
                    )
                }
                val newStation = findNearestStation(context, tmpDir, currentLat, currentLon)
                val updated = newStation.copy(csvTimestamp = csvTimestamp, lastLocationTime = now)
                saveStationCache(context, updated)
                tmpDir.deleteRecursively()
                updated
            } catch (e: Exception) {
                Log.e("StationInit", "ZIP取得または展開失敗: ${e.message}")
                result = cache
                return@withContext result  // ← これで関数終了
            }
        } else {
            val updated = cache.copy(gpsLat = currentLat, gpsLon = currentLon, lastLocationTime = now)
            saveStationCache(context, updated)
            updated
        }
    }

    result
}

// ------------------------------------------------------------
//  ファイル操作ユーティリティ
// ------------------------------------------------------------
fun downloadFile(url: String, destFile: File) {
    URL(url).openStream().use { input ->
        destFile.outputStream().use { output ->
            input.copyTo(output)
        }
    }
}

fun unzipAndGetCsvTimestamp(zipFile: File, outputDir: File): Long {
    var latestTimestamp = 0L
    ZipFile(zipFile).use { zip ->
        zip.entries().asSequence().forEach { entry ->
            val outFile = File(outputDir, entry.name)
            if (!entry.isDirectory) {
                zip.getInputStream(entry).use { input ->
                    outFile.outputStream().use { output -> input.copyTo(output) }
                }
                if (entry.name.endsWith(".csv")) {
                    latestTimestamp = entry.lastModifiedTime.toMillis()
                }
            }
        }
    }
    return latestTimestamp
}

// ------------------------------------------------------------
//  球面距離（ハバースイン式）
// ------------------------------------------------------------
fun calcDistanceKm(lat1: Double, lon1: Double, lat2: Double, lon2: Double): Double {
    val R = 6371.0 // km
    val dLat = Math.toRadians(lat2 - lat1)
    val dLon = Math.toRadians(lon2 - lon1)
    val a = sin(dLat / 2).pow(2.0) +
            cos(Math.toRadians(lat1)) * cos(Math.toRadians(lat2)) *
            sin(dLon / 2).pow(2.0)
    return 2 * R * asin(sqrt(a))
}


/** -------------------------------------------------------
 *  JSONキャッシュ 読み込み
 *  ------------------------------------------------------- */
fun loadStationCache(context: Context): StationInfo? {
    val cacheFile = File(context.filesDir, "station_cache.json")
    if (!cacheFile.exists()) return null
    return try {
        val text = cacheFile.readText()
        val obj = JSONObject(text)
        StationInfo(
            stationId = obj.optString("stationId", "00000"),
            class20 = obj.optString("class20", ""),
            class20Name = obj.optString("class20Name", ""),
            gpsLat = obj.optDouble("gpsLat", 90.0),
            gpsLon = obj.optDouble("gpsLon", 0.0),
            csvTimestamp = obj.optLong("csvTimestamp", 0L)
        )
    } catch (e: Exception) {
        Log.w("StationCache", "キャッシュ読み込み失敗: ${e.message}")
        null
    }
}

/** -------------------------------------------------------
 *  JSONキャッシュ 保存
 *  ------------------------------------------------------- */
fun saveStationCache(context: Context, info: StationInfo) {
    val cacheFile = File(context.filesDir, "station_cache.json")
    try {
        val obj = JSONObject().apply {
            put("stationId", info.stationId)
            put("class20", info.class20)
            put("class20Name", info.class20Name)
            put("gpsLat", info.gpsLat)
            put("gpsLon", info.gpsLon)
            put("csvTimestamp", info.csvTimestamp)
        }
        cacheFile.writeText(obj.toString())
        Log.i("StationCache", "キャッシュ保存完了: ${cacheFile.absolutePath}")
    } catch (e: Exception) {
        Log.e("StationCache", "キャッシュ保存失敗: ${e.message}")
    }
}

/** -------------------------------------------------------
 *  最近傍観測所検索（CSVファイルを走査）
 *  ------------------------------------------------------- */
fun findNearestStation(
    context: Context,
    csvDir: File,
    lat: Double,
    lon: Double
): StationInfo {
    var nearestStationId = "00000"
    var nearestClass20 = ""
    var nearestClass20Name = ""
    var minDistance = Double.MAX_VALUE
    var nearestLat = lat
    var nearestLon = lon

    // AMeDAS CSVは amedas.csv または station.csv と仮定
    val csvFile = csvDir.listFiles()?.find { it.extension == "csv" }
        ?: throw IllegalStateException("CSVファイルが見つかりません")

    csvFile.forEachLine { line ->
        if (line.isBlank() || line.startsWith("#")) return@forEachLine
        // 想定列: id,name,class10,class20,class20Name,lat,lon,...
        val cols = line.split(",")
        if (cols.size < 7) return@forEachLine

        val id = cols[0].trim()
        val class20 = cols[3].trim()
        val class20Name = cols[4].trim()
        val alat = cols[5].toDoubleOrNull() ?: return@forEachLine
        val alon = cols[6].toDoubleOrNull() ?: return@forEachLine

        val dist = calcDistanceKm(lat, lon, alat, alon)
        if (dist < minDistance) {
            minDistance = dist
            nearestStationId = id
            nearestClass20 = class20
            nearestClass20Name = class20Name
            nearestLat = alat
            nearestLon = alon
        }
    }

    Log.i("StationFinder", "最近傍観測所: $nearestStationId / ${"%.2f".format(minDistance)} km")

    return StationInfo(
        stationId = nearestStationId,
        class20 = nearestClass20,
        class20Name = nearestClass20Name,
        gpsLat = lat,          // 現在位置を保持
        gpsLon = lon,
        csvTimestamp = 0L      // ここでは更新されない（prepareStationDataで上書き）
    )
}


/** -------------------------------------------------------
 *  球面距離（ハバースイン式）
 *  ------------------------------------------------------- */
/*
fun calcDistanceKm(lat1: Double, lon1: Double, lat2: Double, lon2: Double): Double {

    val R = 6371.0 // km
    val dLat = Math.toRadians(lat2 - lat1)
    val dLon = Math.toRadians(lon2 - lon1)
    val a = sin(dLat / 2).pow(2.0) +
            cos(Math.toRadians(lat1)) * cos(Math.toRadians(lat2)) *
            sin(dLon / 2).pow(2.0)
    return 2 * R * asin(sqrt(a))
}
*/


/*
// ------------------------------------------------------------
// Provider列挙
// ------------------------------------------------------------
enum class Provider { JMA, Unknown }

// ------------------------------------------------------------
// WeatherInfo データ構造
// ------------------------------------------------------------
@kotlinx.serialization.Serializable
data class WeatherInfo(
    val condition: String = "--",           // 天気
    val tempMax: Int? = null,               // 最高気温
    val tempMin: Int? = null,               // 最低気温
    val tempNow: Float? = null,             // 現在気温（※アメダス未使用時null）
    val humidity: Int? = null,              // 現在湿度（※アメダス未使用時null）
    val pop: Int? = null,                   // 現在時刻の降水確率
    val city: String? = null,               // エリア名（例: 北部）
    val updatedAtMillis: Long = System.currentTimeMillis(),
    val ttlSeconds: Long? = null,           // サーバ側 max-age
    val provider: Provider = Provider.Unknown
)

// ------------------------------------------------------------
// StationInfo（観測所情報）
// ------------------------------------------------------------
data class StationInfo(
    val stationId: String,
    val class20: String,
    val class20Name: String,
    val gpsLat: Double,
    val gpsLon: Double,
    val csvTimestamp: Long
)
*/

/*
// ------------------------------------------------------------
// メイン：直近観測所の天気予報取得 → WeatherInfo 生成
// ------------------------------------------------------------
suspend fun fetchWeatherInfoFromJma(station: StationInfo): WeatherInfo =
    withContext(Dispatchers.IO) {
        try {
            val areaCode = station.class20.ifEmpty { "290000" }
            val url = "https://www.jma.go.jp/bosai/forecast/data/forecast/${areaCode}.json"
            val text = URL(url).readText()
            val root = JSONArray(text)
            val first = root.getJSONObject(0)
            val timeSeries = first.getJSONArray("timeSeries")

            // --- 天気 ---
            val weatherAreaArray = timeSeries.getJSONObject(0).getJSONArray("areas")
            val areaObj = weatherAreaArray.toListOfJSONObjects()
                .firstOrNull { it.getJSONObject("area").optString("name") == station.class20Name }
                ?: weatherAreaArray.getJSONObject(0)
            val condition = areaObj.getJSONArray("weathers").optString(0, "--")

            // --- 降水確率 ---
            val popSeries = timeSeries.getJSONObject(1)
            val popAreaArray = popSeries.getJSONArray("areas")
            val popObj = popAreaArray.toListOfJSONObjects()
                .firstOrNull { it.getJSONObject("area").optString("name") == station.class20Name }
                ?: popAreaArray.getJSONObject(0)

            val popArray = popObj.getJSONArray("pops")
            val rainProbabilities = (0 until popArray.length()).map {
                val v = popArray.optString(it, "")
                if (v.isNotEmpty()) v.toIntOrNull() ?: 0 else 0
            }
            val currentPop = getCurrentRainProbability(rainProbabilities)

            // --- 気温 ---
            var maxTemp: Int? = null
            var minTemp: Int? = null
            try {
                val tempsSeries = timeSeries.getJSONObject(2)
                val tempAreaArray = tempsSeries.getJSONArray("areas")
                val tempObj = tempAreaArray.toListOfJSONObjects()
                    .firstOrNull { it.getJSONObject("area").optString("name") == station.class20Name }
                    ?: tempAreaArray.getJSONObject(0)
                val temps = tempObj.getJSONArray("temps")
                minTemp = temps.optString(0, "").toIntOrNull()
                maxTemp = temps.optString(1, "").toIntOrNull()
            } catch (_: Exception) {
                Log.w("WeatherFetch", "気温データ未取得")
            }

            Log.i(
                "WeatherFetch",
                "エリア=${station.class20Name}, 天気=$condition, Tmin=$minTemp, Tmax=$maxTemp, Pop=$currentPop%"
            )

            return@withContext WeatherInfo(
                condition = condition,
                tempMax = maxTemp,
                tempMin = minTemp,
                pop = currentPop,
                city = station.class20Name,
                provider = Provider.JMA
            )
        } catch (e: Exception) {
            Log.e("WeatherFetch", "fetchWeatherInfoFromJma failed", e)
            return@withContext WeatherInfo(condition = "取得失敗")
        }
    }
*/


// ------------------------------------------------------------
// メイン：直近観測所の天気予報取得 → WeatherInfo 生成
// ------------------------------------------------------------
suspend fun fetchWeatherInfoFromJma(context: Context): WeatherInfo =
    withContext(Dispatchers.IO) {
        try {
            // --- 1. 現在の観測所データを取得（キャッシュ含む） ---
            val station = prepareStationData(context)

            val areaCode = station.class20.ifEmpty { "290000" }
            val url = "https://www.jma.go.jp/bosai/forecast/data/forecast/${areaCode}.json"
            val text = URL(url).readText()
            val root = JSONArray(text)
            val first = root.getJSONObject(0)
            val timeSeries = first.getJSONArray("timeSeries")

            // --- 2. 天気 ---
            val weatherAreaArray = timeSeries.getJSONObject(0).getJSONArray("areas")
            val areaObj = weatherAreaArray.toListOfJSONObjects()
                .firstOrNull { it.getJSONObject("area").optString("name") == station.class20Name }
                ?: weatherAreaArray.getJSONObject(0)
            val condition = areaObj.getJSONArray("weathers").optString(0, "--")

            // --- 3. 降水確率 ---
            val popSeries = timeSeries.getJSONObject(1)
            val popAreaArray = popSeries.getJSONArray("areas")
            val popObj = popAreaArray.toListOfJSONObjects()
                .firstOrNull { it.getJSONObject("area").optString("name") == station.class20Name }
                ?: popAreaArray.getJSONObject(0)

            val popArray = popObj.getJSONArray("pops")
            val rainProbabilities = (0 until popArray.length()).map {
                val v = popArray.optString(it, "")
                if (v.isNotEmpty()) v.toIntOrNull() ?: 0 else 0
            }
            val currentPop = getCurrentRainProbability(rainProbabilities)

            // --- 4. 気温 ---
            var maxTemp: Int? = null
            var minTemp: Int? = null
            try {
                val tempsSeries = timeSeries.getJSONObject(2)
                val tempAreaArray = tempsSeries.getJSONArray("areas")
                val tempObj = tempAreaArray.toListOfJSONObjects()
                    .firstOrNull { it.getJSONObject("area").optString("name") == station.class20Name }
                    ?: tempAreaArray.getJSONObject(0)
                val temps = tempObj.getJSONArray("temps")
                minTemp = temps.optString(0, "").toIntOrNull()
                maxTemp = temps.optString(1, "").toIntOrNull()
            } catch (_: Exception) {
                Log.w("WeatherFetch", "気温データ未取得")
            }

            Log.i(
                "WeatherFetch",
                "エリア=${station.class20Name}, 天気=$condition, Tmin=$minTemp, Tmax=$maxTemp, Pop=$currentPop%"
            )

            // --- WeatherInfo 生成して返す ---
            return@withContext WeatherInfo(
                condition = condition,
                tempMax = maxTemp,
                tempMin = minTemp,
                pop = currentPop,
                city = station.class20Name,
                provider = Provider.JMA
            )
        } catch (e: Exception) {
            Log.e("WeatherFetch", "fetchWeatherInfoFromJma failed", e)
            return@withContext WeatherInfo(condition = "取得失敗")
        }
    }


// ------------------------------------------------------------
// 現在時刻に対応する降水確率を返す
// ------------------------------------------------------------
fun getCurrentRainProbability(rainList: List<Int>): Int {
    if (rainList.isEmpty()) return 0
    val hour = LocalDateTime.now(ZoneId.of("Asia/Tokyo")).hour
    val index = when (hour) {
        in 0..5 -> 0
        in 6..11 -> 1
        in 12..17 -> 2
        in 18..23 -> 3
        else -> 0
    }
    return rainList.getOrNull(index) ?: 0
}

// ------------------------------------------------------------
// JSONArray → List<JSONObject> 拡張
// ------------------------------------------------------------
private fun JSONArray.toListOfJSONObjects(): List<org.json.JSONObject> {
    val list = mutableListOf<org.json.JSONObject>()
    for (i in 0 until this.length()) {
        val obj = this.optJSONObject(i)
        if (obj != null) list.add(obj)
    }
    return list
}


// グローバル変数 or ViewModel内プロパティとして保持
private var lastWeatherBlock = -1

suspend fun shouldUpdateWeather(): Boolean {
    val now = LocalDateTime.now(ZoneId.of("Asia/Tokyo"))
    val hour = now.hour
    val minute = now.minute

    // ✅ 5, 11, 17, 23時に更新（5,11,17,23 ≡ hour%6==5）
    val isForecastHour = (hour % 6 == 5)
    val currentBlock = now.hour / 6  // 0〜3 の範囲（6時間単位）

    // ✅ 5時などの更新タイミング ±15分 以内なら更新対象
    val inForecastWindow = isForecastHour && ( currentBlock != lastWeatherBlock )
    if ( inForecastWindow ) {
        lastWeatherBlock = currentBlock
        return true
    }
    return false
}


private val weatherCache by lazy {
    object {
        var lastTime = 0L
        var lastData: WeatherInfo? = null
    }
}


suspend fun updateWeatherIfNeeded(context: Context, station: StationInfo ) : WeatherInfo? {

    if (!shouldUpdateWeather()) {
        Log.d("WeatherUpdate", "気象庁データはまだ有効（再取得しません）")
        return weatherCache.lastData
    }

    // ✅ ランダム遅延 ±0-6分（180秒）
    val randomDelay = Random.nextLong(0L, 360_000L)
    Log.d("WeatherUpdate", "更新前ランダム遅延 ${randomDelay / 1000} 秒")
    delay(randomDelay)

    Log.d("WeatherUpdate", "天気予報再取得開始")
    val newWeather = fetchWeatherInfoFromJma(context)

    weatherCache.lastData = newWeather
    weatherCache.lastTime = System.currentTimeMillis()
    return newWeather
}


object LocationCache {
    var lat: Double? = null
    var lon: Double? = null
    var lastUpdated: Long = 0L
}


/*
suspend fun getCachedLocation(context: Context): Pair<Double, Double>? {
    // すでに取得済みならキャッシュを返す
    if (LocationCache.lat != null && LocationCache.lon != null) {
        Log.d("Location", "✅ 位置情報キャッシュ使用")
        return Pair(LocationCache.lat!!, LocationCache.lon!!)
    }

    // 初回取得
    Log.d("Location", "📡 初回位置情報取得中...")
    val fused = LocationServices.getFusedLocationProviderClient(context)

    return suspendCancellableCoroutine { cont ->
        try {
            fused.lastLocation.addOnSuccessListener { location ->
                if (location != null) {
                    LocationCache.lat = location.latitude
                    LocationCache.lon = location.longitude
                    LocationCache.lastUpdated = System.currentTimeMillis()
                    cont.resume(Pair(location.latitude, location.longitude))
                } else {
                    cont.resume(null)
                }
            }.addOnFailureListener {
                cont.resume(null)
            }
        } catch (e: SecurityException) {
            Log.e("Location", "⚠️ 権限エラー: ${e.message}")
            cont.resume(null)
        }
    }
}
*/

