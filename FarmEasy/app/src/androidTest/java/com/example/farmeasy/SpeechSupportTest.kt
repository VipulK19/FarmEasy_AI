package com.example.farmeasy

import android.content.Intent
import android.os.Bundle
import android.speech.*
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.filters.SdkSuppress
import kotlinx.coroutines.*
import org.junit.Test

// Only query capabilities. Do not start recording or download anything.
@SdkSuppress(minSdkVersion = 33)
class SpeechSupportTest {
    @Test fun speechInputPacks() = runBlocking {
        val runner = InstrumentationRegistry.getInstrumentation()
        val app = runner.targetContext
        if (!SpeechRecognizer.isOnDeviceRecognitionAvailable(app)) return@runBlocking
        val recognizer = withContext(Dispatchers.Main) { SpeechRecognizer.createOnDeviceSpeechRecognizer(app) }
        try {
            for (code in listOf("en-IN","hi-IN","mr-IN")) {
                val done = CompletableDeferred<String>()
                val request = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
                    .putExtra(RecognizerIntent.EXTRA_LANGUAGE, code)
                    .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                    .putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE, true)
                withContext(Dispatchers.Main) {
                    recognizer.checkRecognitionSupport(request, app.mainExecutor, object : RecognitionSupportCallback {
                        override fun onSupportResult(result: RecognitionSupport) {
                            val relevant = result.supportedOnDeviceLanguages.filter { it.take(2) in listOf("en","hi","mr") }
                            done.complete("installed=${result.installedOnDeviceLanguages}, available=$relevant")
                        }
                        override fun onError(error: Int) { done.complete("support check unavailable $error") }
                    })
                }
                val result = withTimeoutOrNull(6000) { done.await() }
                runner.sendStatus(0, Bundle().apply { putString("stream","\n$code $result\n") })
            }
        } finally { withContext(Dispatchers.Main) { recognizer.destroy() } }
    }
}
