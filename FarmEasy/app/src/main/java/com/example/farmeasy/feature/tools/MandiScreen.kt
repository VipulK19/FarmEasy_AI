package com.example.farmeasy.feature.tools

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.farmeasy.ui.localized
import com.example.farmeasy.ui.components.FarmEasyTopBar
import kotlinx.coroutines.*
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.foundation.lazy.rememberLazyListState
import okhttp3.OkHttpClient
import okhttp3.Request
import java.util.concurrent.TimeUnit

private const val board = "https://www.msamb.com/ApmcDetail/"
private const val source = board + "APMCPriceInformation"
private val client by lazy { OkHttpClient.Builder().callTimeout(20, TimeUnit.SECONDS).build() }

internal fun fetchPrices(code: String): List<Price> {
    require(code in commodities.values)
    val request = Request.Builder().url(board + "DataGridBind?commodityCode=$code&apmcCode=null")
        .header("X-Requested-With", "XMLHttpRequest").header("Referer", source).build()
    return client.newCall(request).execute().use {
        check(it.isSuccessful)
        prices(it.body!!.string(), farmDay()).also { rows -> check(rows.isNotEmpty()) }
    }
}

@Composable
internal fun MandiScreen(back: () -> Unit) {
    val context = LocalContext.current
    val uri = LocalUriHandler.current
    val cache = remember { context.getSharedPreferences("msamb_rates", 0) }
    var crop by rememberSaveable { mutableStateOf("Onion") }
    var search by rememberSaveable { mutableStateOf("") }
    var refresh by remember { mutableIntStateOf(0) }
    val code = commodities.getValue(crop)
    var rows by remember(code) { mutableStateOf(emptyList<Price>()) }
    var busy by remember(code) { mutableStateOf(true) }
    var failed by remember(code) { mutableStateOf(false) }
    val scroll = rememberLazyListState()
    LaunchedEffect(code, search) { scroll.scrollToItem(0) }
    LaunchedEffect(code, refresh) {
        busy = true
        failed = false
        rows = withContext(Dispatchers.IO) {
            runCatching { Json.decodeFromString<List<Price>>(cache.getString(code, "[]")!!) }
                .getOrDefault(emptyList())
        }
        while (isActive) {
            try {
                val latest = withContext(Dispatchers.IO) { fetchPrices(code) }
                rows = latest
                failed = false
                withContext(Dispatchers.IO) {
                    cache.edit().putString(code, Json.encodeToString(latest)).apply()
                }
            } catch (e: CancellationException) { throw e }
            catch (_: Exception) { failed = true }
            finally { busy = false }
            delay(30 * 60_000L)
        }
    }
    Scaffold(topBar = { FarmEasyTopBar("Live Mandi Bhav", true, back) }) { padding ->
        Column(Modifier.padding(padding).padding(horizontal = 16.dp)) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                TextButton(onClick = { runCatching { uri.openUri(source) } }) { Text(localized("Maharashtra • MSAMB ↗")) }
                OutlinedButton(onClick = { refresh++ }, enabled = !busy) { Text(localized("Refresh")) }
            }
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(commodities.keys.toList()) { name ->
                    FilterChip(crop == name, { crop = name }, { Text(localized(name)) })
                }
            }
            OutlinedTextField(search, { search = it }, Modifier.fillMaxWidth(), singleLine = true,
                label = { Text(localized("Search market or variety")) })
            if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
            if (failed) Text(localized(if (rows.isEmpty()) "Rates unavailable. Refresh or open MSAMB."
                else "Saved rates only. Check the dates."), color = MaterialTheme.colorScheme.error)
            val visible = rows.filter { p ->
                listOf(p.market, p.variety, marketNames[p.market].orEmpty()).any { it.contains(search.trim(), true) }
            }
            Text(localized("General rate • change from previous day"), style = MaterialTheme.typography.bodySmall,
                modifier = Modifier.padding(vertical = 10.dp))
            if (visible.isEmpty() && !busy && !failed) Text(localized("No matching market"))
            LazyColumn(state = scroll, verticalArrangement = Arrangement.spacedBy(10.dp),
                contentPadding = PaddingValues(bottom = 24.dp)) {
                items(visible) { p ->
                    Card(Modifier.fillMaxWidth()) {
                        Column(Modifier.padding(14.dp)) {
                            Text(listOfNotNull(marketNames[p.market], p.market, p.variety.takeUnless { it == "---" })
                                .joinToString(" · "), fontWeight = FontWeight.Bold)
                            Text(dayText(p.day), style = MaterialTheme.typography.bodySmall)
                            val unit = if (p.unit == "क्विंटल") localized("quintal") else p.unit
                            Text("₹${p.rate} / $unit", style = MaterialTheme.typography.titleLarge,
                                color = MaterialTheme.colorScheme.primary)
                            Text("₹${p.min} – ₹${p.max}" + (p.change?.let {
                                "     " + (if (it > 0) "+" else if (it < 0) "−" else "") + "₹" + kotlin.math.abs(it)
                            } ?: ""))
                        }
                    }
                }
            }
        }
    }
}

private val marketNames = mapOf("कोल्हापूर" to "Kolhapur", "पुणे" to "Pune", "सांगली" to "Sangli",
    "नाशिक" to "Nashik", "मुंबई" to "Mumbai", "सातारा" to "Satara", "सोलापूर" to "Solapur",
    "अकोला" to "Akola", "नागपूर" to "Nagpur", "लासलगाव" to "Lasalgaon", "रत्नागिरी" to "Ratnagiri")
