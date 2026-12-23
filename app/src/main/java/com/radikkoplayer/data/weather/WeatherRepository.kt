// WeatherRepository.kt
package com.radikkoplayer.data.weather

import android.content.Context
import android.util.Log
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

val Context.weatherDataStore: DataStore<Preferences> by preferencesDataStore(name = "weather_cache")

class WeatherRepository(
    private val appContext: Context,
    private val fetcher: suspend () -> WeatherInfo
) {
    private val json = Json { ignoreUnknownKeys = true }
    private val KEY_JSON = stringPreferencesKey("weather_json")
    @Volatile private var mem: WeatherInfo? = null
    private val mutex = Mutex()

    suspend fun getWeather(
        lat: Double,
        lon: Double,
        force: Boolean = false
    ): WeatherInfo? = mutex.withLock {
        val now = System.currentTimeMillis()

        mem?.let { if (!force && it.isFresh(now)) return it }

        val disk = appContext.weatherDataStore.data.first()[KEY_JSON]
            ?.let { runCatching { json.decodeFromString(WeatherInfo.serializer(), it) }.getOrNull() }
        if (!force && disk?.isFresh(now) == true) { mem = disk; return disk }

//        val fresh = runCatching { fetcher() }.getOrNull()
        val fresh = try {
            fetchJmaForecast(appContext, lat, lon)
        } catch (e: Exception) {
            Log.e("WeatherDebug", "fetchJmaForecast failed: ${e.message}", e)
            null
        }
        if (fresh != null) {
            val stamped = fresh.copy(updatedAtMillis = now)
            mem = stamped
            appContext.weatherDataStore.edit {
                it[KEY_JSON] = json.encodeToString(WeatherInfo.serializer(), stamped)
            }
            return stamped
        }

        mem = disk
        return disk
    }
}
