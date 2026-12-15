package com.example.farmeasy

import com.example.farmeasy.domain.model.*
import org.junit.Assert.*
import org.junit.Test

class WeatherPlaceTest {
    private val home = RegionContext("India", "Maharashtra", "Pune", "Baramati", "Baramati",
        "413102", null, null, "Asia/Kolkata")
    private val place = WeatherPlace("Bārāmati", "Pune District", "Maharashtra", 18.15, 74.58)

    @Test fun matchesLocalSpellingAndDistrict() {
        assertEquals(place, chooseHome(home, listOf(place.copy(district = "Satara"), place)))
    }
    @Test fun noSilentGuessForDuplicateOrWrongRegion() {
        assertNull(chooseHome(home, listOf(place, place.copy(lat = 19.24))))
        assertNull(chooseHome(home, listOf(place.copy(state = "Rajasthan"))))
        assertNull(chooseHome(home, listOf(place.copy(lat = Double.NaN))))
    }
}
