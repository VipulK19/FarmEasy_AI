package com.example.farmeasy.domain.model

@kotlinx.serialization.Serializable
data class WeatherPlace(
    val name: String, val district: String, val state: String,
    val lat: Double, val lng: Double
) {
    val label get() = listOf(name, district, state).filter { it.isNotBlank() }.distinct().joinToString(", ")
    val valid get() = name.isNotBlank() && lat in -90.0..90.0 && lng in -180.0..180.0
}

internal fun placeKey(text: String) = java.text.Normalizer.normalize(
    text.lowercase().trim().removeSuffix(" district"), java.text.Normalizer.Form.NFD
).replace(Regex("[\\u0300-\\u036f ]"), "")

internal fun chooseHome(region: RegionContext, places: List<WeatherPlace>): WeatherPlace? {
    return places.filter { it.valid && placeKey(it.name) == placeKey(region.locality) &&
        placeKey(it.state) == placeKey(region.state) && placeKey(it.district) == placeKey(region.district)
    }.distinctBy { it.lat to it.lng }.singleOrNull()
}
