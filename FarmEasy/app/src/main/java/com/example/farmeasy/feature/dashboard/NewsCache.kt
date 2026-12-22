package com.example.farmeasy.feature.dashboard

import java.io.File
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.sync.*

internal data class NewsSnapshot(val items: List<Headline>, val checked: Long, val failed: Boolean = false)

// Shared by Home, the foreground listener and background jobs. Public content only.
internal object NewsCache {
    private val locks = FarmFeed.entries.associateWith { Mutex() }
    private val slots = Semaphore(3)
    private val state = MutableStateFlow<Map<FarmFeed, NewsSnapshot>>(emptyMap())
    val snapshots = state.asStateFlow()

    suspend fun load(dir: File, source: FarmFeed, force: Boolean): NewsSnapshot = withContext(Dispatchers.IO) {
        val started = System.currentTimeMillis()
        locks.getValue(source).withLock {
            val file = File(dir, "agriculture-${source.name}.rss")
            fun publish(value: NewsSnapshot): NewsSnapshot {
                state.update { it + (source to value) }
                return value
            }
            val saved = state.value[source] ?: runCatching {
                val items = source.parse(file.readText())
                check(items.isNotEmpty())
                publish(NewsSnapshot(items, file.lastModified()))
            }.getOrNull()
            if (saved != null && !saved.failed &&
                (saved.checked >= started || (!force && started - saved.checked in 0L until FarmFeed.INTERVAL))) {
                return@withLock saved
            }
            slots.withPermit {
                try {
                    val xml = source.download()
                    val items = source.parse(xml)
                    check(items.isNotEmpty())
                    runCatching {
                        val tmp = File.createTempFile("rss", ".tmp", dir)
                        try { tmp.writeText(xml); tmp.renameTo(file) } finally { tmp.delete() }
                    }
                    publish(NewsSnapshot(items, System.currentTimeMillis()))
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Exception) {
                    publish(NewsSnapshot(saved?.items.orEmpty(), saved?.checked ?: 0L, true))
                }
            }
        }
    }
}
