package com.example.farmeasy.feature.dashboard

import android.widget.Toast
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import com.example.farmeasy.ui.LocalAppLanguage
import kotlinx.coroutines.*
import java.io.File
import java.text.SimpleDateFormat
import java.util.*

private data class NewsSnapshot(
    val items: List<Headline>, val checked: Long, val generation: Int = 0, val failed: Boolean = false
)

@Composable
internal fun FarmNewsSection() {
    val feed = FarmFeed.forLanguage(LocalAppLanguage.current)
    val context = LocalContext.current
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val browser = LocalUriHandler.current
    fun label(en: String, hi: String, mr: String) = when (feed) {
        FarmFeed.HI -> hi
        FarmFeed.MR -> mr
        else -> en
    }
    val snapshots = remember(feed) { mutableStateMapOf<FarmFeed, NewsSnapshot>() }
    val current = snapshots.toMap()
    val stories = remember(current) { mixNews(current.values.flatMap { it.items }) }
    var expanded by rememberSaveable(feed) { mutableStateOf(false) }
    var refresh by remember(feed) { mutableIntStateOf(0) }
    val busy = feed.publishers().any { current[it]?.generation != refresh }
    val failed = current.values.any { it.failed }
    val checked = current.values.maxOfOrNull { it.checked } ?: 0L
    val format = remember(feed) {
        SimpleDateFormat("d MMM, h:mm a", Locale.forLanguageTag("${feed.name}-IN"))
    }
    LaunchedEffect(feed, lifecycle, refresh) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            for (source in feed.publishers()) launch {
                val cache = File(context.cacheDir, "agriculture-${source.name}.rss")
                if (source !in snapshots) {
                    val saved = withContext(Dispatchers.IO) {
                        runCatching { NewsSnapshot(source.parse(cache.readText()), cache.lastModified()) }.getOrNull()
                    }
                    if (saved != null && saved.items.isNotEmpty()) snapshots[source] = saved
                }
                while (isActive) {
                    val prior = snapshots[source]
                    val age = System.currentTimeMillis() - (prior?.checked ?: 0L)
                    if (prior != null && prior.generation == refresh && !prior.failed && age in 0L until FarmFeed.INTERVAL) {
                        delay(FarmFeed.INTERVAL - age)
                        continue
                    }
                    val items = withContext(Dispatchers.IO) {
                        runCatching {
                            val xml = source.download()
                            val fresh = source.parse(xml)
                            check(fresh.isNotEmpty())
                            val app = context.applicationContext as? com.example.farmeasy.FarmEasyApplication
                            app?.auth?.getCurrentFarmer()?.value?.let { user ->
                                if (!user.isDemoUser) runCatching {
                                    com.example.farmeasy.feature.notifications.AlertSync.headlines(app,user,source,fresh)
                                }
                            }
                            runCatching {
                                val tmp = File.createTempFile("rss", ".tmp", context.cacheDir)
                                try { tmp.writeText(xml); tmp.renameTo(cache) } finally { tmp.delete() }
                            }
                            fresh
                        }.getOrNull()
                    }
                    snapshots[source] = if (items != null) {
                        NewsSnapshot(items, System.currentTimeMillis(), refresh)
                    } else NewsSnapshot(prior?.items.orEmpty(), prior?.checked ?: 0L, refresh, failed = true)
                    delay(if (items == null) 5 * 60_000L else FarmFeed.INTERVAL)
                }
            }
        }
    }

    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(label("Farming news", "खेती की खबरें", "शेतीच्या बातम्या"), Modifier.weight(1f),
            style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
        IconButton(enabled = !busy, onClick = { refresh++ }) {
            Icon(Icons.Default.Refresh, label("Refresh news", "खबरें अपडेट करें", "बातम्या अपडेट करा"))
        }
    }
    if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
    if ((!busy && failed) || checked > 0) {
        val status = when {
            failed && stories.isEmpty() -> label("News unavailable. Tap refresh to retry.", "खबरें नहीं मिलीं। रीफ्रेश करें।", "बातम्या मिळाल्या नाहीत. पुन्हा प्रयत्न करा.")
            failed && current.values.all { it.failed } -> label("Saved news", "सहेजी गई खबरें", "जतन केलेल्या बातम्या")
            failed -> label("Some sources unavailable", "कुछ स्रोत उपलब्ध नहीं हैं", "काही स्रोत उपलब्ध नाहीत")
            else -> label("Last checked", "आखिरी बार देखा", "शेवटची तपासणी")
        }
        Text(if (checked > 0) "$status · ${format.format(Date(checked))}" else status,
            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
    val error = label("Could not open article", "खबर नहीं खुली", "बातमी उघडता आली नाही")
    stories.take(if (expanded) stories.size else 3).forEach { item ->
        Spacer(Modifier.height(10.dp))
        Card(onClick = {
            runCatching { browser.openUri(item.link) }.onFailure {
                Toast.makeText(context, error, Toast.LENGTH_SHORT).show()
            }
        }, modifier = Modifier.fillMaxWidth(), colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
            contentColor = MaterialTheme.colorScheme.onSurface
        )) {
            Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("${item.source.publisher}  ·  ${format.format(Date(item.published))}",
                        color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.labelMedium)
                    Spacer(Modifier.height(6.dp))
                    Text(item.title, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium)
                }
                Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null)
            }
        }
    }
    if (stories.size > 3) TextButton(onClick = { expanded = !expanded }, modifier = Modifier.fillMaxWidth()) {
        Text(if (expanded) label("Show less", "कम दिखाएँ", "कमी दाखवा")
            else label("More news", "और खबरें", "आणखी बातम्या"))
    }
}
