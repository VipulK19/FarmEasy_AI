package com.example.farmeasy.feature.dashboard

import com.example.farmeasy.ui.components.*
import androidx.compose.animation.animateContentSize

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
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import java.text.SimpleDateFormat
import java.util.*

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
    val prefs = remember(context) { context.getSharedPreferences("farmeasy_prefs", 0) }
    var language by remember { mutableStateOf(NewsLanguage.saved(prefs.getString("news_language", null))) }
    val snapshots by NewsCache.snapshots.collectAsStateWithLifecycle()
    val current = snapshots.filterKeys { it in language.sources }
    val stories = remember(current) { mixNews(current.values.flatMap { it.items }) }
    var expanded by rememberSaveable(language) { mutableStateOf(false) }
    var refresh by remember { mutableIntStateOf(0) }
    var loading by remember { mutableStateOf(emptySet<FarmFeed>()) }
    val busy = language.sources.any { it in loading || it !in current }
    val failed = current.values.any { it.failed }
    val checked = current.values.maxOfOrNull { it.checked } ?: 0L
    val preview = language.sources.size
    val format = remember(feed) {
        SimpleDateFormat("d MMM, h:mm a", Locale.forLanguageTag("${feed.name}-IN"))
    }
    LaunchedEffect(lifecycle, refresh) {
        var requested = refresh > 0
        lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            val force = requested
            requested = false
            for (source in FarmFeed.entries) launch {
                var manual = force
                while (isActive) {
                    val prior = NewsCache.snapshots.value[source]
                    if (manual || prior == null || prior.failed ||
                        System.currentTimeMillis() - prior.checked >= FarmFeed.INTERVAL) loading = loading + source
                    val result = try {
                        NewsCache.load(context.cacheDir, source, manual)
                    } finally {
                        loading = loading - source
                    }
                    manual = false
                    val app = context.applicationContext as? com.example.farmeasy.FarmEasyApplication
                    app?.auth?.getCurrentFarmer()?.value?.let { user ->
                        if (!user.isDemoUser && !result.failed) runCatching {
                            com.example.farmeasy.feature.notifications.AlertSync.headlines(app,user,source,result.items)
                        }
                    }
                    delay(if (result.failed) 300_000L else
                        (result.checked + FarmFeed.INTERVAL - System.currentTimeMillis()).coerceIn(1000L, FarmFeed.INTERVAL))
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
    FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        for (option in NewsLanguage.entries) {
            FilterChip(selected = language == option, onClick = {
                language = option
                prefs.edit().putString("news_language", option.name).apply()
            }, label = {
                Text(when (option) {
                    NewsLanguage.ALL -> label("All", "सभी", "सर्व")
                    NewsLanguage.EN -> "English"
                    NewsLanguage.HI -> "हिन्दी"
                    NewsLanguage.MR -> "मराठी"
                })
            })
        }
    }
    if (language != NewsLanguage.ALL) Text(
        label("Alerts stay on for all languages.", "सूचनाएँ सभी भाषाओं में मिलेंगी।", "सूचना सर्व भाषांमध्ये मिळतील."),
        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant
    )
    if (busy && stories.isEmpty()) FeatureSkeleton(Skeleton.News)
    else if (busy) LoadingOverlay()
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
    androidx.compose.foundation.layout.Column(Modifier.animateContentSize()) {
    stories.take(if (expanded) stories.size else preview).forEach { item ->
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
    }
    if (stories.size > preview) TextButton(onClick = { expanded = !expanded }, modifier = Modifier.fillMaxWidth()) {
        Text(if (expanded) label("Show less", "कम दिखाएँ", "कमी दाखवा")
            else label("More news", "और खबरें", "आणखी बातम्या"))
    }
}
