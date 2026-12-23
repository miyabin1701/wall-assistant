package com.radikkoplayer.ui

import android.content.Context
import java.io.File

/**
 * 「固定の位置を使う」設定（時計・HA設定の画面）
 * ON の時は GPS を使わず、ここで入れた位置で天気・雨雲を出す（画面写真に自宅の位置を出さない、GPS の無い端末など）
 * 位置を取る関数（getCurrentLocation / getSmartLocation など）の頭で fixed() を見る
 */
object FixedLocation {
    private const val PREFS = "fixed_location"

    /** 選べる場所の例（緯度, 経度） */
    val presets = listOf(
        "東京駅" to (35.6812 to 139.7671),
        "大阪城" to (34.6873 to 135.5262)
    )

    @Volatile private var cached: Triple<Boolean, Double, Double>? = null

    private fun load(context: Context): Triple<Boolean, Double, Double> = cached ?: run {
        val p = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        // float だと 35.6812 が 35.68119812… に化けて入力欄に出るので文字列で持つ
        Triple(p.getBoolean("enabled", false),
            runCatching { p.getString("lat", null) }.getOrNull()?.toDoubleOrNull() ?: 35.6812,
            runCatching { p.getString("lon", null) }.getOrNull()?.toDoubleOrNull() ?: 139.7671)
            .also { cached = it }
    }

    fun enabled(context: Context) = load(context).first
    fun lat(context: Context) = load(context).second
    fun lon(context: Context) = load(context).third

    /** 固定の位置（OFF なら null） */
    fun fixed(context: Context): Pair<Double, Double>? =
        load(context).takeIf { it.first }?.let { it.second to it.third }

    fun save(context: Context, enabled: Boolean, lat: Double, lon: Double) {
        if (Triple(enabled, lat, lon) == load(context)) return
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putBoolean("enabled", enabled).putString("lat", lat.toString()).putString("lon", lon.toString()).apply()
        cached = Triple(enabled, lat, lon)
        // 前の位置で覚えている物を捨てて、次の更新で新しい位置から取り直させる
        LocationCache.last = null
        LocationCache.lastUpdated = 0L
        RadarCache.gpsLat = 0.0
        RadarCache.gpsLon = 0.0
        RadarCache.lastDataUpdatedAt = 0L
        File(context.filesDir, "station_cache.json").delete()
        com.radikkoplayer.data.weather.OutdoorWeather.invalidate()
    }
}
