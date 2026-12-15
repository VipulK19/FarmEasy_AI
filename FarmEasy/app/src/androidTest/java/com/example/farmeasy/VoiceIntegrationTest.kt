package com.example.farmeasy

import android.os.Build
import android.os.Bundle
import android.speech.SpeechRecognizer
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import androidx.test.platform.app.InstrumentationRegistry
import com.example.farmeasy.data.remote.KtorClientProvider
import com.example.farmeasy.data.remote.groq.GroqService
import kotlinx.coroutines.*
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.Locale

// Only public synthetic speech. Never opens or records the microphone.
class VoiceIntegrationTest {
    @Test fun syntheticSpeechAndCachedAnswer() = runBlocking {
        assumeTrue(InstrumentationRegistry.getArguments().getString("liveSpeech") == "true")
        val runner = InstrumentationRegistry.getInstrumentation()
        val app = runner.targetContext.applicationContext as FarmEasyApplication
        fun report(message: String) = runner.sendStatus(0, Bundle().apply { putString("stream","\n$message\n") })
        val local = Build.VERSION.SDK_INT >= 31 && SpeechRecognizer.isOnDeviceRecognitionAvailable(app)
        report("On-device speech service: $local")
        app.auth.restore().getOrThrow()
        val service = GroqService(KtorClientProvider.client,app.auth)
        val init = CompletableDeferred<Int>()
        val tts = TextToSpeech(app) { init.complete(it) }
        val file = File.createTempFile("synthetic-", ".wav", app.cacheDir)
        try {
            check(withTimeout(15000) { init.await() } == TextToSpeech.SUCCESS)
            val voices = tts.voices.orEmpty().filter { !it.isNetworkConnectionRequired && "notInstalled" !in it.features.orEmpty() }
            report("Installed voices: " + voices.map { it.locale.language }.filter { it in setOf("en","hi","mr") }.distinct())
            suspend fun synthesize(lang: String, phrase: String): ByteArray {
                val done = CompletableDeferred<Boolean>()
                tts.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                    override fun onStart(id: String?) {}
                    override fun onDone(id: String?) { done.complete(true) }
                    @Deprecated("callback") override fun onError(id: String?) { done.complete(false) }
                })
                tts.language = Locale.forLanguageTag("$lang-IN")
                tts.voice = voices.first { it.locale.language == lang }
                check(tts.synthesizeToFile(phrase, Bundle(), file, "test") == TextToSpeech.SUCCESS)
                check(withTimeout(20000) { done.await() })
                val wav = ByteBuffer.wrap(file.readBytes()).order(ByteOrder.LITTLE_ENDIAN)
                check(wav.getShort(22).toInt() == 1 && wav.getShort(34).toInt() == 16)
                val rate = wav.getInt(24)
                val frames = (wav.limit()-44)/2
                val pcm = ByteBuffer.allocate((frames * 16000L / rate).toInt()*2).order(ByteOrder.LITTLE_ENDIAN)
                repeat(pcm.capacity()/2) { i -> pcm.putShort(wav.getShort(44 + 2 * (i.toLong()*rate/16000).toInt())) }
                return pcm.array()
            }
            val transcript = service.transcribe(synthesize("en", "How can I check the soil before watering tomatoes?"))
            report("Whisper: ${transcript.language}, contains tomato: ${transcript.text.contains("tomato",true)}")
            check(transcript.text.contains("tomato",true))
            val first = service.getAgriculturalAdvice(transcript.text,"English","voice")
            val second = service.getAgriculturalAdvice(transcript.text,"English","voice")
            check(first.text.isNotBlank() && first.text == second.text)
            report("Voice advice and repeated question OK")
            for ((lang, question) in listOf("hi" to "मेरे टमाटर के पत्ते पीले क्यों हो रहे हैं",
                "mr" to "माझ्या गावात उद्या पाऊस पडेल का")) {
                val heard = service.transcribe(synthesize(lang,question))
                val detected = com.example.farmeasy.feature.voice.detectedLanguage(heard.text,heard.language,"English")
                report("$lang: ${heard.language}, $detected, ${heard.text.take(100)}")
                check(heard.text.isNotBlank())
                check(detected == if (lang == "hi") "Hindi" else "Marathi")
            }
        } finally {
            tts.shutdown()
            file.delete()
        }
        Unit
    }
}
