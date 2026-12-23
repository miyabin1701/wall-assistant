// WeatherInfo.kt
@file:OptIn(kotlinx.serialization.InternalSerializationApi::class)

package com.radikkoplayer.data.weather
import kotlinx.serialization.Serializable
import kotlin.system.*
import kotlinx.serialization.InternalSerializationApi

// ------------------------------
// アプリ内部で使う共通データ構造
// ------------------------------

@kotlinx.serialization.Serializable
data class WeatherInfo(
    val condition: String = "--",
    val tempMax: Int? = null,
    val tempMin: Int? = null,
    val tempNow: Float? = null,
    val humidity: Int? = null,
    val pop: Int? = null,
    val city: String? = null,
    val updatedAtMillis: Long = System.currentTimeMillis(),
    val ttlSeconds: Long? = null,                 // ← サーバの max-age を入れる
    val provider: Provider = Provider.Unknown
) {
    enum class Provider { OpenMeteo, OpenWeather, JMA, Unknown }
}



fun WeatherInfo.isFresh(now: Long = System.currentTimeMillis()): Boolean {
    val ttl = (ttlSeconds ?: 300L).coerceIn(60L, 1800L) // 既定5分、最短1分〜最長30分
    return now - updatedAtMillis < ttl * 1000
}



//@Serializable
