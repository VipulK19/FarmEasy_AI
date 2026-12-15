package com.example.farmeasy

import com.example.farmeasy.feature.voice.*
import com.example.farmeasy.navigation.Screen
import com.example.farmeasy.core.common.offlineLocale
import com.example.farmeasy.data.remote.groq.AnswerCache
import kotlinx.coroutines.*
import org.junit.Assert.*
import org.junit.Test

class VoiceOptimizationTest {
    @Test fun chooseInstalledInputPackWithoutChangingLanguages() {
        val packs = listOf("en-US")
        assertEquals("en-US", offlineLocale("en-IN", packs))
        assertEquals("en-IN", offlineLocale("en-IN", packs + "en_IN"))
        assertNull(offlineLocale("hi-IN", packs))
        assertNull(offlineLocale("mr-IN", packs + "hi-IN"))
    }

    @Test fun speechLanguageAndRoutes() {
        val mr = "माझ्या गावात उद्या पाऊस पडेल का?"
        assertEquals("Marathi", detectedLanguage(mr, null, "English"))
        assertEquals("Hindi", detectedLanguage("मेरे टमाटर के पत्ते पीले क्यों हो रहे हैं?", null, "Marathi"))
        assertEquals("English", detectedLanguage("Water my tomatoes?", null, "Hindi"))
        assertEquals("Marathi", detectedLanguage("कापूस", "mr-IN", "Hindi"))
        assertEquals(Screen.Weather.route, voiceDestination(mr))
        val noisy = "माज़ा गावा तुद्या पाउस पडिल का?"
        assertEquals("Marathi", detectedLanguage(noisy, null, "English"))
        assertEquals(Screen.Weather.route, voiceDestination(noisy))
        assertEquals(Screen.Weather.route, voiceDestination("क्या कल बारिश होगी?"))
        assertEquals(Screen.Weather.route, voiceDestination("Will it rain in my village tomorrow?"))
        assertNull(voiceDestination("Should I water today if it will rain tomorrow?"))
        assertNull(voiceDestination("कल बारिश होगी तो क्या मैं बुवाई करूं?"))
        assertEquals(Screen.Schemes.route, voiceDestination("Show me government subsidies for tractors."))
        assertEquals(Screen.Loans.route, voiceDestination("कर्ज उघडा"))
        assertNull(voiceDestination("Why are tomato leaves yellow?"))
        assertNull(playbackCommand("Should I stop watering?"))
        assertEquals(Playback.REPEAT, playbackCommand("पुन्हा सांगा"))
        assertEquals(Playback.STOP, playbackCommand("रुको"))
        assertEquals(Playback.PAUSE, playbackCommand("Pause."))
        assertEquals(Playback.RESUME, playbackCommand("पुढे वाचा"))
    }

    @Test fun repeatedRequestsCoalesceWithoutCrossingContexts() = runBlocking {
        var time = 0L
        val cache = AnswerCache { time }
        var calls = 0
        suspend fun ask(user: String = "a", language: String = "Hindi", feature: String = "chat", prompt: String = "wheat") =
            cache.answer(user,language,feature,prompt) { delay(5); (++calls).toString() }
        assertEquals(listOf("1"), List(8) { async { ask() } }.awaitAll().distinct())
        assertEquals("2", ask(user="b"))
        assertEquals("3", ask(language="Marathi"))
        assertEquals("4", ask(feature="voice"))
        assertEquals("5", ask(prompt="weather"))
        time = 61000
        assertEquals("6", ask(prompt="weather"))
        assertEquals("1", ask())
        cache.clear()
        assertEquals("7", ask())
        time += 600001
        assertEquals("8", ask())
    }

    @Test fun failuresNeverCached() = runBlocking {
        val cache = AnswerCache()
        val first = runCatching { cache.answer("a","English","voice","test") { error("offline") } }
        assertTrue(first.isFailure)
        assertEquals("ok", cache.answer("a","English","voice","test") { "ok" })
    }
}
