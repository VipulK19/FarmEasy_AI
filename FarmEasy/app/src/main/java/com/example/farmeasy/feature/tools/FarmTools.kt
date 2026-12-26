package com.example.farmeasy.feature.tools

import kotlinx.serialization.Serializable
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone

// Farm dates are calendar days in India, independent of the phone's current time zone.
internal const val DAY = 86_400_000L
internal fun farmDay(time: Long = System.currentTimeMillis()) = ((time + 19_800_000L) / DAY).toInt()
internal fun dayText(day: Int): String = dateFormat().format(Date(day * DAY))
private fun dateFormat() = SimpleDateFormat("dd/MM/yyyy", Locale.US).apply {
    timeZone = TimeZone.getTimeZone("Asia/Kolkata")
    isLenient = false
}

@Serializable
internal data class Price(
    val market: String, val variety: String, val unit: String, val day: Int,
    val min: Int, val max: Int, val rate: Int, val change: Int? = null
)

internal val commodities = linkedMapOf(
    "Onion" to "08035", "Tomato" to "08071", "Soybean" to "04017", "Wheat" to "02009",
    "Maize" to "02015", "Potato" to "08007", "Jowar" to "02011", "Cotton" to "01001",
    "Chickpea" to "03006", "Pigeon pea" to "03020"
)

private val row = Regex("""(?is)<tr\b[^>]*>(.*?)</tr>""")
private val cell = Regex("""(?is)<td\b[^>]*>(.*?)</td>""")
private val tags = Regex("<[^>]*>")
private val datePattern = Regex("""\d{2}/\d{2}/\d{4}""")

// MSAMB groups its seven-column market rows under separate trading dates.
internal fun prices(html: String, today: Int): List<Price> {
    val format = dateFormat()
    var day: Int? = null
    val values = mutableListOf<Price>()
    for (match in row.findAll(html)) {
        val c = cell.findAll(match.groupValues[1]).map {
            it.groupValues[1].replace(tags, "").replace("&nbsp;", " ").replace("&amp;", "&").trim()
        }.toList()
        if (c.size == 1) {
            day = c[0].takeIf(datePattern::matches)?.let {
                runCatching { farmDay(format.parse(it)!!.time) }.getOrNull()
            }?.takeIf { it in today - 31..today }
            continue
        }
        val tradingDay = day ?: continue
        if (c.size != 7 || c[0].isBlank() || c[2].isBlank()) continue
        val low = c[4].toIntOrNull() ?: continue
        val high = c[5].toIntOrNull() ?: continue
        val rate = c[6].toIntOrNull() ?: continue
        if (low > 0 && rate in low..high)
            values += Price(c[0], c[1], c[2], tradingDay, low, high, rate)
    }
    return values.groupBy { Triple(it.market, it.variety, it.unit) }.values.mapNotNull { history ->
        val latest = history.maxBy { it.day }
        val prev = history.filter { it.day == latest.day - 1 }.singleOrNull()
        if (history.count { it.day == latest.day } != 1) null
        else latest.copy(change = prev?.let { latest.rate - it.rate })
    }.sortedByDescending { it.day }
}

@Serializable
internal data class Entry(val id: String, val label: String, val day: Int, val paise: Long)

internal fun parsePaise(raw: String): Long? {
    if (!raw.matches(Regex("""[0-9]{1,9}(\.[0-9]{1,2})?"""))) return null
    return raw.toBigDecimal().movePointRight(2).longValueExact().takeIf { it > 0 }
}

@Serializable
internal data class Season(
    val id: String, val name: String, val start: Int, val harvest: Int,
    val done: Set<Int> = emptySet(), val entries: List<Entry> = emptyList()
) {
    val income get() = entries.filter { it.paise > 0 }.sumOf { it.paise }
    val spent get() = -entries.filter { it.paise < 0 }.sumOf { it.paise }

    // Planning prompts based on the grower's dates. No fixed watering or chemical doses.
    fun schedule(): List<Pair<Int, String>> {
        val length = harvest - start
        require(length > 0)
        return listOf(
            start to "Record sowing and seed cost",
            start + minOf(7, length / 5) to "Check emergence and gaps",
            start + length / 4 to "Check soil moisture and weeds",
            start + length / 2 to "Inspect leaves for pests and stress",
            harvest - minOf(14, length / 4) to "Check maturity and compare mandi rates",
            harvest to "Confirm harvest readiness and record sales"
        )
    }
}
