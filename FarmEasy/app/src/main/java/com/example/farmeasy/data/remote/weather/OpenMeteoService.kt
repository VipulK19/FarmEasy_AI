package com.example.farmeasy.data.remote.weather

import com.example.farmeasy.domain.model.ForecastItem
import com.example.farmeasy.domain.model.WeatherReport
import io.ktor.client.HttpClient
import io.ktor.client.call.body
import io.ktor.client.request.get
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Serializable
data class OpenMeteoResponse(
    @SerialName("latitude") val latitude: Double? = null,
    @SerialName("longitude") val longitude: Double? = null,
    @SerialName("current") val current: CurrentWeatherDto? = null,
    @SerialName("daily") val daily: DailyWeatherDto? = null
)

@Serializable
data class CurrentWeatherDto(
    @SerialName("temperature_2m") val temperature: Double? = null,
    @SerialName("relative_humidity_2m") val humidity: Int? = null,
    @SerialName("precipitation") val precipitation: Double? = null,
    @SerialName("weather_code") val weatherCode: Int? = null,
    @SerialName("wind_speed_10m") val windSpeed: Double? = null
)

@Serializable
data class DailyWeatherDto(
    @SerialName("time") val time: List<String>? = null,
    @SerialName("weather_code") val weatherCodes: List<Int>? = null,
    @SerialName("temperature_2m_max") val maxTemps: List<Double>? = null,
    @SerialName("temperature_2m_min") val minTemps: List<Double>? = null,
    @SerialName("precipitation_sum") val precipitationSums: List<Double>? = null
)

class OpenMeteoService(private val client: HttpClient) {

    suspend fun fetchWeather(lat: Double, lng: Double): WeatherReport {
        val url = "https://api.open-meteo.com/v1/forecast?latitude=$lat&longitude=$lng&current=temperature_2m,relative_humidity_2m,precipitation,weather_code,wind_speed_10m&daily=weather_code,temperature_2m_max,temperature_2m_min,precipitation_sum&timezone=auto"
        val response: OpenMeteoResponse = client.get(url).body()

        val current = checkNotNull(response.current) { "Open-Meteo returned no current observations." }
        val temp = checkNotNull(current.temperature)
        val hum = checkNotNull(current.humidity)
        val wind = checkNotNull(current.windSpeed)
        val precip = checkNotNull(current.precipitation)
        val code = checkNotNull(current.weatherCode)
        val conditionDesc = mapWeatherCodeToDescription(code)

        val forecastItems = mutableListOf<ForecastItem>()
        val times = response.daily?.time ?: emptyList()
        val maxs = response.daily?.maxTemps ?: emptyList()
        val mins = response.daily?.minTemps ?: emptyList()
        val pSums = response.daily?.precipitationSums ?: emptyList()
        val wCodes = response.daily?.weatherCodes ?: emptyList()

        val sdfIn = SimpleDateFormat("yyyy-MM-dd", Locale.getDefault())
        val sdfOut = SimpleDateFormat("EEE", Locale.getDefault())

        for (i in 0 until minOf(times.size, maxs.size, mins.size, pSums.size, wCodes.size)) {
            val dateStr = times[i]
            val dayName = try {
                val d = sdfIn.parse(dateStr)
                if (d != null) sdfOut.format(d) else "Day $i"
            } catch (_: Exception) {
                "Day $i"
            }
            forecastItems.add(
                ForecastItem(
                    dayOfWeek = dayName,
                    maxTemp = maxs[i],
                    minTemp = mins[i],
                    weatherCondition = mapWeatherCodeToDescription(wCodes[i]),
                    precipitationMm = pSums[i]
                )
            )
        }

        val advisory = if (precip > 5.0) {
            "Recent precipitation is elevated. Check field drainage and upcoming rainfall before irrigating or spraying."
        } else if (temp > 35.0) {
            "High temperature. Check crops for heat stress and assess soil moisture before irrigating."
        } else {
            "Check the forecast and field conditions before scheduling irrigation or field work."
        }

        return WeatherReport(
            locationName = "Farm Region (${"%.2f".format(lat)}, ${"%.2f".format(lng)})",
            temperatureCelsius = temp,
            humidityPercent = hum,
            windSpeedKmh = wind,
            conditionDescription = conditionDesc,
            precipitationMm = precip,
            advisoryNotice = advisory,
            forecast = forecastItems.take(7),
            lastUpdated = System.currentTimeMillis(),
            isCached = false
        )
    }

    private fun mapWeatherCodeToDescription(code: Int): String {
        return when (code) {
            0 -> "Clear Sky"
            1, 2, 3 -> "Partly Cloudy"
            45, 48 -> "Foggy"
            51, 53, 55 -> "Light Drizzle"
            61, 63, 65 -> "Rain Showers"
            71, 73, 75 -> "Snow Flurries"
            80, 81, 82 -> "Heavy Rain Showers"
            95, 96, 99 -> "Thunderstorm"
            else -> "Scattered Clouds"
        }
    }
}
