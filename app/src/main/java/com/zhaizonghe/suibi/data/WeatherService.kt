package com.zhaizonghe.suibi.data

import com.zhaizonghe.suibi.util.condition
import java.net.HttpURLConnection
import java.net.URL
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONObject

data class Weather(val code: Int, val temperature: Double, val humidity: Int, val wind: Double) {
    val description get() = condition(code).text
}

class WeatherService {
    suspend fun current(latitude: Double, longitude: Double): Weather? = withTimeoutOrNull(15_000) {
        withContext(Dispatchers.IO) {
            val url = URL(
                "https://api.open-meteo.com/v1/forecast?latitude=$latitude&longitude=$longitude" +
                    "&current=temperature_2m,relative_humidity_2m,weather_code,wind_speed_10m&timezone=auto"
            )
            val connection = url.openConnection() as HttpURLConnection
            try {
                connection.connectTimeout = 6_000
                connection.readTimeout = 8_000
                connection.instanceFollowRedirects = false
                if (connection.responseCode != 200) return@withContext null
                val json = connection.inputStream.bufferedReader().use { it.readText() }
                val current = JSONObject(json).getJSONObject("current")
                Weather(
                    current.getInt("weather_code"),
                    current.getDouble("temperature_2m"),
                    current.getInt("relative_humidity_2m"),
                    current.getDouble("wind_speed_10m"),
                )
            } finally {
                connection.disconnect()
            }
        }
    }
}
