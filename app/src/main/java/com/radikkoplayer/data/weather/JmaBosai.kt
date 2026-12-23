// JmaBosai.kt

package com.radikkoplayer.data.weather

import kotlinx.coroutines.*
import okhttp3.*
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.TimeUnit

import android.content.Context
import androidx.datastore.preferences.core.edit
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import com.radikkoplayer.data.weather.WeatherInfo


/*
class WeatherRepository(
    context: Context,
    private val fetcher: suspend () -> WeatherInfo  // ← 位置に応じた実際の取得関数を注入
) {
    private val json = kotlinx.serialization.json.Json { ignoreUnknownKeys = true }
    private val dataStore = androidx.datastore.preferences.core.PreferenceDataStoreFactory.create(
        produceFile = { File(context.filesDir, "weather_cache.preferences_pb") }
    )
    private val KEY_JSON = androidx.datastore.preferences.core.stringPreferencesKey("weather_json")

    @Volatile private var mem: WeatherInfo? = null
    private val mutex = kotlinx.coroutines.sync.Mutex()

    private suspend fun loadDisk(): WeatherInfo? =
        dataStore.data.first()[KEY_JSON]?.let { runCatching { json.decodeFromString<WeatherInfo>(it) }.getOrNull() }

    private suspend fun saveDisk(info: WeatherInfo) {
        dataStore.edit { it[KEY_JSON] = json.encodeToString(WeatherInfo.serializer(), info) }
    }

    /** 新鮮ならキャッシュ即返し。古いなら取得して更新。失敗したら古い値を返す。 */
    suspend fun getWeather(force: Boolean = false): WeatherInfo? = mutex.withLock {
        val now = System.currentTimeMillis()

        // 1) メモリ
        mem?.let { if (!force && it.isFresh(now)) return it }

        // 2) ディスク
        val disk = loadDisk()
        if (!force && disk?.isFresh(now) == true) {
            mem = disk
            return disk
        }

        // 3) ネット（取得時刻・TTLは fetcher 側で埋めるのがラク）
        val fresh = runCatching { fetcher() }.getOrNull()
        if (fresh != null) {
            val stamped = fresh.copy(updatedAtMillis = now)
            mem = stamped
            saveDisk(stamped)
            return stamped
        }

        // 4) ネット失敗 → 古いのでも返す（UIは stale 表示にしておくと親切）
        return disk?.also { mem = it }
    }
}
*/

//val place = reversePrefAndMunicipality(context, lat, lon)
//val office = place?.prefecture?.let { JmaForecastClient.resolveOfficeCodeByPrefecture(it) }
//val weather = office?.let { JmaForecastClient.fetchWeatherInfoByOffice(it, place.municipality) }
// weather をビッグ時計に渡す


object JmaForecastClient {
    // ---- HTTP ----
    private val http = okhttp3.OkHttpClient.Builder()
        .callTimeout(15, java.util.concurrent.TimeUnit.SECONDS)
        .readTimeout(15, java.util.concurrent.TimeUnit.SECONDS)
        .build()

    private fun get(url: String): okhttp3.Response =
        http.newCall(okhttp3.Request.Builder().url(url).build()).execute()

    private fun ttlFrom(resp: okhttp3.Response): Long? =
        resp.header("Cache-Control")?.let { cc ->
            Regex("max-age=(\\d+)").find(cc)?.groupValues?.getOrNull(1)?.toLongOrNull()
        }

    // ---- 都道府県名 → 予報区(office)コード (例: "東京都" → "130000") ----
    suspend fun resolveOfficeCodeByPrefecture(prefJa: String): String? =
        withContext(kotlinx.coroutines.Dispatchers.IO) {
            val url = "https://www.jma.go.jp/bosai/common/const/area.json"
            get(url).use { resp ->
                if (!resp.isSuccessful) return@withContext null
                val offices = org.json.JSONObject(resp.body!!.string()).getJSONObject("offices")
                offices.keys().asSequence().firstOrNull { code ->
                    offices.getJSONObject(code).optString("name") == prefJa
                }
            }
        }

    // ---- 予報JSON → WeatherInfo へ要約 ----
    suspend fun fetchWeatherInfoByOffice(officeCode: String, cityLabel: String? = null): WeatherInfo? =
        withContext(kotlinx.coroutines.Dispatchers.IO) {
            val url = "https://www.jma.go.jp/bosai/forecast/data/forecast/$officeCode.json"
            get(url).use { resp ->
                if (!resp.isSuccessful) return@withContext null
                val ttl = ttlFrom(resp)
                val arr = org.json.JSONArray(resp.body!!.string())
                if (arr.length() == 0) return@withContext null
                val root = arr.getJSONObject(0) // 直近の短期予報ブロック

                val timeSeries = root.optJSONArray("timeSeries") ?: return@withContext null

                var condition: String? = null
                var pop6hMax: Int? = null
                var tMax: Int? = null
                var tMin: Int? = null

                for (i in 0 until timeSeries.length()) {
                    val ts = timeSeries.getJSONObject(i)
                    val areas = ts.optJSONArray("areas") ?: continue

                    // 基本は最初のエリアを採用。cityLabelがあれば一致優先
                    fun pickArea(): org.json.JSONObject? {
                        if (cityLabel == null) return areas.optJSONObject(0)
                        // 一致 or 前方一致で探す
                        for (j in 0 until areas.length()) {
                            val a = areas.getJSONObject(j)
                            val name = a.optJSONObject("area")?.optString("name") ?: ""
                            if (name == cityLabel || name.startsWith(cityLabel)) return a
                        }
                        return areas.optJSONObject(0)
                    }
                    val area = pickArea() ?: continue

                    // 1) 天気文（例: "晴れ　時々　くもり"）
                    area.optJSONArray("weathers")?.let { ws ->
                        if (ws.length() > 0 && condition == null) {
                            condition = ws.optString(0, null)
                        }
                    }

                    // 2) 降水確率（6時間刻み）→ 直近数区間の最大を代表に
                    area.optJSONArray("pops")?.let { pops ->
                        if (pops.length() > 0) {
                            val vals = (0 until pops.length())
                                .mapNotNull { pops.optString(it, "").takeIf { it.isNotBlank() }?.toIntOrNull() }
                            if (vals.isNotEmpty()) {
                                val cand = vals.take(4).maxOrNull() ?: vals.maxOrNull() // だいたい24h以内
                                if (cand != null) pop6hMax = cand
                            }
                        }
                    }

                    // 3) 最高/最低（今日/明日）→ 今日分 [0] を採用
                    area.optJSONArray("temps")?.let { temps ->
                        // 地域によっては temps が「最高・最低交互」ではなく timeSeries 分割されていることも
                        // まず整数にパースできるものだけ拾う
                        val ints = (0 until temps.length()).mapNotNull { temps.optString(it, "").toIntOrNull() }
                        if (ints.isNotEmpty()) {
                            // 発表回によって並びが違うことがあるので、min/maxで代表値を置く
                            tMax = (tMax ?: Int.MIN_VALUE).coerceAtLeast(ints.maxOrNull() ?: Int.MIN_VALUE)
                            tMin = (tMin ?: Int.MAX_VALUE).coerceAtMost(ints.minOrNull() ?: Int.MAX_VALUE)
                        }
                    }
                }

                WeatherInfo(
                    condition = condition ?: "--",
                    tempMax = tMax.takeIf { it != Int.MIN_VALUE },
                    tempMin = tMin.takeIf { it != Int.MAX_VALUE },
                    tempNow = null,       // 現在値は別ルート（後述）で埋める
                    humidity = null,      // 同上
                    pop = pop6hMax,
                    city = cityLabel,
                    ttlSeconds = ttl,
                    provider = WeatherInfo.Provider.JMA
                )
            }
        }
}


// ===== HTTP 共通 =====
private val http = OkHttpClient.Builder()
    .callTimeout(15, TimeUnit.SECONDS)
    .readTimeout(15, TimeUnit.SECONDS)
    .build()


private fun get(url: String): Response {
    val req = Request.Builder().url(url).build()
    return http.newCall(req).execute()
}



private fun bodyString(resp: Response) = resp.body?.string().orEmpty()

private fun ttlFrom(resp: Response): Long? {
    val cc = resp.header("Cache-Control") ?: return null
    val m = Regex("max-age=(\\d+)").find(cc) ?: return null
    return m.groupValues[1].toLongOrNull()
}

// ===== 1) 予報区コードの解決（都道府県名→office code） =====
// 例: "東京都" → "130000"
suspend fun jmaResolveOfficeCodeByPrefecture(prefJa: String): String? = withContext(Dispatchers.IO) {
    val url = "https://www.jma.go.jp/bosai/common/const/area.json"
    get(url).use { resp ->
        if (!resp.isSuccessful) return@withContext null
        val json = JSONObject(bodyString(resp))
        val offices = json.getJSONObject("offices") // {"130000": {"name":"東京都", ...}, ...}
        val keys = offices.keys()
        while (keys.hasNext()) {
            val code = keys.next()
            val name = offices.getJSONObject(code).optString("name")
            if (name == prefJa) return@withContext code
        }
        null
    }
}

// ===== 2) 警報/注意報（豪雨・洪水・雷など） =====
data class JmaAlert(
    val name: String,          // 例: 大雨警報
    val level: String,         // 例: 特別警報/警報/注意報
    val status: String?,       // 例: 発表/解除/継続 など（存在すれば）
    val areaName: String       // 対象市町村名
)
enum class AlertTier { NONE, ADVISORY, WARNING, EMERGENCY }

data class WarningResult(
    val alerts: List<JmaAlert>,
    val highestTier: AlertTier,
    val ttlSeconds: Long? = null,
    val issuedAt: String? = null // 例: 2025-10-13T10:00+09:00
)

suspend fun jmaFetchWarnings(officeCode: String): WarningResult = withContext(Dispatchers.IO) {
    val url = "https://www.jma.go.jp/bosai/warning/data/warning/$officeCode.json"
    get(url).use { resp ->
        val ttl = ttlFrom(resp)
        val root = JSONObject(bodyString(resp))
        val issued = root.optString("reportDatetime", null) // 無ければ null

        // JSON 構造は areaTypes[] → areas[] → warnings[] が基本（例外はログで確認）
        val out = mutableListOf<JmaAlert>()
        val areaTypes = root.optJSONArray("areaTypes") ?: JSONArray()
        for (i in 0 until areaTypes.length()) {
            val areas = areaTypes.getJSONObject(i).optJSONArray("areas") ?: continue
            for (j in 0 until areas.length()) {
                val a = areas.getJSONObject(j)
                val areaName = a.optJSONObject("area")?.optString("name") ?: continue
                val warns = a.optJSONArray("warnings") ?: continue
                for (k in 0 until warns.length()) {
                    val w = warns.getJSONObject(k)
                    val nm   = w.optString("name")    // 例: 大雨
                    val lvl  = w.optString("status")  // 例: 警報/注意報/特別警報/解除
                    val stat = w.optString("statusCode", null) // 実装側で使いたければ
                    if (lvl.isNotBlank() && !lvl.contains("解除")) {
                        out += JmaAlert(name = if (nm.endsWith("警報") || nm.endsWith("注意報")) nm else nm + when {
                            lvl.contains("警報") -> "警報"
                            lvl.contains("注意報") -> "注意報"
                            else -> ""
                        }, level = lvl, status = stat, areaName = areaName)
                    }
                }
            }
        }

        // 重要度マッピング（必要に応じ調整）
        fun tierOf(a: JmaAlert): AlertTier = when {
            a.level.contains("特別警報") -> AlertTier.EMERGENCY
            a.name.contains("土砂災害警戒情報") -> AlertTier.WARNING
            a.level.contains("警報") -> AlertTier.WARNING
            a.level.contains("注意報") -> AlertTier.ADVISORY
            else -> AlertTier.NONE
        }

        val highest = out.map(::tierOf).maxOrNull() ?: AlertTier.NONE
        WarningResult(alerts = out, highestTier = highest, ttlSeconds = ttl, issuedAt = issued)
    }
}

// ===== 3) 地震（最新1件） =====
data class QuakeItem(
    val time: String,      // 例: 2025-10-06T17:30:00+09:00
    val region: String,    // 例: 福島県沖
    val magnitude: String?,// 例: 4.9
    val maxIntensity: String? // 例: 5弱 / 4 / 3 / …
)

suspend fun jmaFetchLatestQuake(): QuakeItem? = withContext(Dispatchers.IO) {
    val url = "https://www.jma.go.jp/bosai/quake/data/list.json"
    get(url).use { resp ->
        if (!resp.isSuccessful) return@withContext null
        val arr = JSONArray(bodyString(resp))
        if (arr.length() == 0) return@withContext null
        val j = arr.getJSONObject(0)
        QuakeItem(
            time = j.optString("at"),
            region = j.optString("anm"),       // 日本語地域名（en_anm は英語）
            magnitude = j.optString("mag", null),
            maxIntensity = j.optString("maxi", null)
        )
    }
}


