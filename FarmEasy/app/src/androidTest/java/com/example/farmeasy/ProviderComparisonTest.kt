package com.example.farmeasy

import android.net.Uri
import com.example.farmeasy.core.ml.CropDiseaseClassifier
import android.os.Bundle
import android.util.Base64
import androidx.test.platform.app.InstrumentationRegistry
import com.example.farmeasy.data.remote.KtorClientProvider
import io.ktor.client.plugins.timeout
import io.ktor.client.request.*
import io.ktor.client.statement.bodyAsText
import io.ktor.http.*
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.*
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.io.File

// Explicit opt-in. Uses the signed-in user's usual quotas. No history, region or private photos.
class ProviderComparisonTest {
    @Test fun compare() = runBlocking {
        val args = InstrumentationRegistry.getArguments()
        assumeTrue(args.getString("liveProviders") == "true")
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val auth = (instrumentation.targetContext.applicationContext as FarmEasyApplication).auth
        auth.restore().getOrThrow()
        var failed = 0
        var checked = 0
        val mode = args.getString("mode") ?: "both"
        val extended = args.getString("extended") == "true"
        suspend fun run(label: String, input: JsonObject, image: Boolean) {
            if (args.getString("case")?.let { it != label } == true) return
            val path = if (image) "crop-report" else "groq-advisory"
            val order = if (extended) listOf("groq", "nvidia-only") else listOf("nvidia-only", "groq")
            for (provider in if (mode == "both") order else listOf(mode)) {
                checked++
                val start = System.currentTimeMillis()
                val summary = auth.authenticated { token, _ ->
                    val response = KtorClientProvider.client.post("${auth.projectNamespace}/functions/v1/$path") {
                        bearerAuth(token)
                        header("apikey", BuildConfig.SUPABASE_PUBLISHABLE_KEY)
                        header("X-FarmEasy-AI", provider)
                        timeout { requestTimeoutMillis = 105000; socketTimeoutMillis = 100000 }
                        contentType(ContentType.Application.Json)
                        setBody(input.toString())
                    }
                    val data = Json.parseToJsonElement(response.bodyAsText()).jsonObject
                    val meta = listOfNotNull(data["vision"], data["advisory"]).map { it.jsonObject }
                    if (!response.status.isSuccess() || meta.isEmpty() ||
                        (provider != "dual-v1" && meta.any { it["provider"]?.jsonPrimitive?.content != provider.removeSuffix("-only") })
                    ) failed++
                    if (image && mode == "dual-v1") {
                        val crop = data["crop"]?.jsonPrimitive?.content
                        val condition = data["condition"]?.jsonPrimitive?.content
                        val uncertain = data["status"]?.jsonPrimitive?.content == "uncertain"
                        if (uncertain) {
                            if ("advice" in data) failed++
                        } else if (label == "carrot") {
                            if (crop != "carrot" || condition != "no visible damage") failed++
                        } else if (crop != "tomato" || condition != "early blight") failed++
                    }
                    val info = data.filterKeys { it in listOf("status","error","reason","crop","condition","vision","advisory") }
                    val answer = data["answer"]?.jsonPrimitive?.content.orEmpty()
                    if (!image && (answer.isBlank() || (input["language"]?.jsonPrimitive?.content != "English" && answer.none { it in 'ऀ'..'ॿ' }))) failed++
                    if (label == "recommendations" && answer.lines().count { it.split('|').size == 5 } != 3) failed++
                    "${response.status.value} $info ${answer.take(260)}"
                }.getOrElse { failed++; it.javaClass.simpleName }
                instrumentation.sendStatus(0, Bundle().apply {
                    putString("stream", "\n$label $provider ${System.currentTimeMillis()-start}ms $summary\n")
                })
            }
        }
        if (extended) {
            run("voice", buildJsonObject {
                put("language", "English")
                put("feature", "voice")
                put("prompt", "Answer in simple English for a farmer listening on a phone. Use plain text, no Markdown or tables. Start with the main answer. Keep it under 100 words unless more detail is requested.\nQuestion: Why are the leaves on my tomato plant yellow?")
            }, false)
            run("recommendations", buildJsonObject {
                put("language", "English")
                put("feature", "recommendations")
                put("prompt", "Give three short seasonal suggestions for Indian farmers. Use one line each with exactly five fields Category|Title|Action|Rationale|Safety. No heading, table, numbering, products or chemical doses.")
            }, false)
        } else for (language in listOf("English","Hindi","Marathi")) run(language, buildJsonObject {
            put("language", language)
            put("prompt", "In two short sentences, how can a farmer check soil moisture before irrigating tomatoes?")
        }, false)
        for (name in listOf("sample_produce/carrot.jpg", "sample_leaves/TomatoEarlyBlight3.JPG")) {
            val context = instrumentation.targetContext
            val image = File.createTempFile("public-test-", ".jpg", context.cacheDir)
            val prepared = try {
                instrumentation.context.assets.open(name).use { source ->
                    image.outputStream().use { source.copyTo(it) }
                }
                CropDiseaseClassifier(context).prepare(Uri.fromFile(image).toString())
            } finally {
                image.delete()
            }
            run(name.substringAfter('/').substringBefore('.'), buildJsonObject {
                put("language","English")
                put("image",Base64.encodeToString(prepared.jpeg, Base64.NO_WRAP))
                if (mode == "dual-v1" || extended) {
                    prepared.prediction?.let { put("local", it.conditionName) }
                    prepared.route?.let { put("route", it) }
                }
            }, true)
        }
        check(checked > 0)
        check(failed == 0) { "$failed provider checks failed" }
    }
}
