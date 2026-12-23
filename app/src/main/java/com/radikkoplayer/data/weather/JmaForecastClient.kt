// JmaForecastClient.kt
package your.pkg.data.jma

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.TimeUnit
//import your.pkg.data.weather.WeatherInfo
import com.radikkoplayer.data.weather.WeatherInfo


// 例：ViewModel
//viewModelScope.launch {
//    val place = reversePrefAndMunicipality(context, lat, lon) // suspend
//    val office = place?.prefecture?.let { JmaForecastClient.resolveOfficeCodeByPrefecture(it) }
//    val info = office?.let { JmaForecastClient.fetchWeatherInfoByOffice(it, place.municipality) }
//    // info を WeatherRepository(...) に渡してキャッシュ or そのまま UI へ
//}


object JmaForecastClient {
    private val http = OkHttpClient.Builder()
        .callTimeout(15, TimeUnit.SECONDS)
        .readTimeout(15, TimeUnit.SECONDS)
        .build()

    private fun ttlFromCacheControl(cc: String?): Long? =
        cc?.let { Regex("""max-age=(\d+)""").find(it)?.groupValues?.getOrNull(1)?.toLongOrNull() }

    /** 都道府県名（例 "東京都"）→ officeコード（例 "130000"） */
    suspend fun resolveOfficeCodeByPrefecture(prefJa: String): String? =
        withContext(Dispatchers.IO) {
            val req = Request.Builder()
                .url("https://www.jma.go.jp/bosai/common/const/area.json").build()
            http.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return@withContext null
                val offices: JSONObject = JSONObject(resp.body!!.string()).getJSONObject("offices")
                val iter: Iterator<String> = offices.keys()
                while (iter.hasNext()) {
                    val code: String = iter.next()
                    val name: String = offices.getJSONObject(code).optString("name")
                    if (name == prefJa) return@withContext code
                }
                null
            }
        }

    /** 予報JSON → WeatherInfo（天気文/降水確率/最高・最低） */
    suspend fun fetchWeatherInfoByOffice(
        officeCode: String,
        cityLabel: String? = null
    ): WeatherInfo? = withContext(Dispatchers.IO) {
        val req = Request.Builder()
            .url("https://www.jma.go.jp/bosai/forecast/data/forecast/$officeCode.json").build()
        http.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) return@withContext null
            val ttl = ttlFromCacheControl(resp.header("Cache-Control"))
            val arr = JSONArray(resp.body!!.string())
            if (arr.length() == 0) return@withContext null
            val root = arr.getJSONObject(0)
            val timeSeries = root.optJSONArray("timeSeries") ?: return@withContext null

            var condition: String? = null
            var pop6hMax: Int? = null
            var tMax: Int? = null
            var tMin: Int? = null

            for (i in 0 until timeSeries.length()) {
                val ts = timeSeries.getJSONObject(i)
                val areas = ts.optJSONArray("areas") ?: continue

                // cityLabel があればそのエリア優先、なければ先頭
                val picked = run {
                    var p = areas.optJSONObject(0)
                    if (cityLabel != null) {
                        for (j in 0 until areas.length()) {
                            val a = areas.getJSONObject(j)
                            val nm: String = a.optJSONObject("area")?.optString("name").orEmpty()
                            if (nm == cityLabel || nm.startsWith(cityLabel)) { p = a; break }
                        }
                    }
                    p
                } ?: continue

                picked.optJSONArray("weathers")?.let { ws ->
                    if (ws.length() > 0 && condition == null) condition = ws.optString(0, null)
                }
                picked.optJSONArray("pops")?.let { pops ->
                    val vals = (0 until pops.length())
                        .mapNotNull { pops.optString(it, "").toIntOrNull() }
                    if (vals.isNotEmpty()) pop6hMax = vals.take(4).maxOrNull() ?: vals.maxOrNull()
                }
                picked.optJSONArray("temps")?.let { temps ->
                    val ints = (0 until temps.length()).mapNotNull { temps.optString(it, "").toIntOrNull() }
                    if (ints.isNotEmpty()) {
                        tMax = listOfNotNull(tMax, ints.maxOrNull()).maxOrNull()
                        tMin = listOfNotNull(tMin, ints.minOrNull()).minOrNull()
                    }
                }
            }

            WeatherInfo(
                condition = condition ?: "--",
                tempMax = tMax, tempMin = tMin,
                tempNow = null, humidity = null, pop = pop6hMax,
                city = cityLabel, ttlSeconds = ttl, provider = WeatherInfo.Provider.JMA
            )
        }
    }
}
