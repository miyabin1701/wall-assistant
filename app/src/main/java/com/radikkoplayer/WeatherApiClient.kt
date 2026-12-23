package com.example.weather  // ← 適宜書き換えてください

import retrofit2.Retrofit
import retrofit2.converter.gson.GsonConverterFactory
import retrofit2.http.GET
import retrofit2.http.Query
import com.radikkoplayer.data.weather.WeatherInfo

// ------------------------------
// OpenWeatherMap レスポンス用データクラス
// ------------------------------
data class WeatherApiResponse(
    val weather: List<WeatherCondition>,
    val main: WeatherMain
)

data class WeatherCondition(
    val main: String,
    val icon: String
)

data class WeatherMain(
    val temp: Float,
    val temp_min: Float,
    val temp_max: Float,
    val humidity: Int
)

// ------------------------------
// Retrofit API定義
// ------------------------------
interface WeatherApi {
    @GET("weather")
    suspend fun getCurrent(
        @Query("lat") lat: Double,
        @Query("lon") lon: Double,
        @Query("units") units: String = "metric",
        @Query("appid") apiKey: String
    ): WeatherApiResponse
}

// ------------------------------
// クライアントオブジェクト（Singleton）
// ------------------------------
object WeatherApiClient {
    private val retrofit = Retrofit.Builder()
        .baseUrl("https://api.openweathermap.org/data/2.5/")
        .addConverterFactory(GsonConverterFactory.create())
        .build()

    private val api = retrofit.create(WeatherApi::class.java)

    suspend fun getCurrentWeather(
        lat: Double,
        lon: Double,
        apiKey: String
    ): WeatherInfo? {
        return try {
            val response = api.getCurrent(lat, lon, "metric", apiKey)
            WeatherInfo(
                condition = response.weather.firstOrNull()?.main ?: "不明",
                tempNow = response.main.temp,
                tempMin = response.main.temp_min.toInt(),
                tempMax = response.main.temp_max.toInt(),
                humidity = response.main.humidity
            )
        } catch (e: Exception) {
            null
        }
    }
}
