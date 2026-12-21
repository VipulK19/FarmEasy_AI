package com.example.farmeasy

import androidx.test.platform.app.InstrumentationRegistry
import com.example.farmeasy.data.remote.weather.*
import com.example.farmeasy.data.remote.KtorClientProvider
import com.example.farmeasy.data.repository.WeatherRepositoryImpl
import com.example.farmeasy.domain.model.*
import android.content.Context
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Test

class WeatherLocationTest {
    @Test fun villageWeatherWithoutCoordinates() = runBlocking {
        assumeTrue(InstrumentationRegistry.getArguments().getString("liveWeather") == "true")
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val finder = PlaceFinder(context)
        val prefs = context.getSharedPreferences("weather_test_only", Context.MODE_PRIVATE)
        fun repository() = WeatherRepositoryImpl(OpenMeteoService(KtorClientProvider.client), finder, prefs, "weather_test_only")
        val home = RegionContext("India", "Maharashtra", "Pune", "Baramati", "Baramati",
            "413102", null, null, "Asia/Kolkata")
        prefs.edit().clear().apply()
        try {
            val repo = repository()
            val report = repo.refreshWeather(home).getOrThrow()
            assertTrue(report.locationName.contains("Pune"))
            assertEquals(7, report.forecast.size)
            val wai = finder.search("Wai").first { it.district.contains("Satara") }
            assertEquals(wai.label, repo.refreshWeather(home, wai).getOrThrow().locationName)
            assertEquals(wai.label, repository().refreshWeather(home).getOrThrow().locationName)
            assertEquals(report.locationName, repo.refreshWeather(home, reset = true).getOrThrow().locationName)
        } finally { prefs.edit().clear().apply() }
        Unit
    }
}
