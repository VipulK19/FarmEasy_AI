package com.example.farmeasy.data.remote.groq

import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/** Per signed-in container, memory only. Concurrent identical requests share successful work. */
internal class AnswerCache(private val now: () -> Long = { System.nanoTime() / 1_000_000 }) {
    private data class Entry(val value: String, val until: Long)
    private val answers = LinkedHashMap<List<String>, Entry>()
    private val locks = Array(16) { Mutex() }
    private var generation = 0
    fun clear() = synchronized(answers) { answers.clear(); generation++ }

    suspend fun answer(owner: String, language: String, feature: String, prompt: String, load: suspend () -> String): String {
        val key = listOf(owner, language, feature, prompt.trim())
        return locks[key.hashCode() and 15].withLock {
            val version = synchronized(answers) {
                answers[key]?.takeIf { it.until > now() }?.let { return@withLock it.value }
                generation
            }
            val result = load()
            synchronized(answers) {
                if (version == generation && result.isNotBlank()) {
                    val lifetime = when {
                        feature == "recommendations" -> 30 * 60_000L
                        Regex("weather|rain|price|today|market|मौसम|हवामान|पाऊस|बारिश|आज|भाव", RegexOption.IGNORE_CASE)
                            .containsMatchIn(prompt) -> 60_000L
                        else -> 10 * 60_000L
                    }
                    answers[key] = Entry(result, now() + lifetime)
                    if (answers.size > 32) answers.remove(answers.keys.first())
                }
            }
            result
        }
    }
}
