package com.example.farmeasy

import android.graphics.Bitmap
import android.graphics.Color
import android.net.Uri
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.example.farmeasy.core.ml.CropDiseaseClassifier
import com.example.farmeasy.core.ml.UnrecognizedCropImage
import com.example.farmeasy.domain.model.CropDiseaseAnalysis
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

@RunWith(AndroidJUnit4::class)
class CropDiseaseClassifierTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context = instrumentation.targetContext
    private val classifier = CropDiseaseClassifier(context)

    private suspend fun classifyAsset(path: String): CropDiseaseAnalysis {
        val directory = File(context.cacheDir, "crop-photos").apply { mkdirs() }
        val image = File.createTempFile("crop-", ".jpg", directory)
        try {
            instrumentation.context.assets.open(path).use { input ->
                image.outputStream().use { input.copyTo(it) }
            }
            val uri = androidx.core.content.FileProvider.getUriForFile(context, "${context.packageName}.crop.photos", image)
            return classifier.classifyImage(uri.toString())
        } finally {
            image.delete()
        }
    }

    @Test
    fun classifiesSampleLeaves() = runBlocking {
        val samples = mapOf(
            "AppleCedarRust1.JPG" to "Apple - Cedar apple rust",
            "AppleScab2.JPG" to "Apple - Apple scab",
            "CornCommonRust2.JPG" to "Corn (maize) - Common rust",
            "PotatoEarlyBlight2.JPG" to "Potato - Early blight",
            "PotatoHealthy2.JPG" to "Potato - healthy",
            "TomatoEarlyBlight3.JPG" to "Tomato - Early blight",
            "TomatoYellowCurlVirus5.JPG" to "Tomato - Tomato Yellow Leaf Curl Virus"
        )
        for ((name, expected) in samples) {
            val result = classifyAsset("sample_leaves/$name")
            assertEquals(name, expected, result.topPrediction.conditionName)
            assertTrue(name, result.topPrediction.rootCause.isNotBlank())
            assertTrue(name, result.topPrediction.symptoms.isNotBlank())
            assertTrue(name, result.topPrediction.rootCause != result.topPrediction.symptoms)
            val scores = (listOf(result.topPrediction) + result.alternativePredictions).map { checkNotNull(it.confidence) }
            assertEquals(5, scores.size)
            assertTrue(name, scores.first() >= 0.65f)
            assertTrue(name, scores == scores.sortedDescending() && scores.sum() <= 1.001f)
        }
    }

    @Test
    fun rejectsBlankPhoto() = runBlocking {
        val image = File.createTempFile("blank-", ".png", context.cacheDir)
        val bitmap = Bitmap.createBitmap(256, 256, Bitmap.Config.ARGB_8888)
        try {
            bitmap.eraseColor(Color.WHITE)
            image.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
            val result = runCatching { classifier.classifyImage(Uri.fromFile(image).toString()) }
            assertTrue(result.exceptionOrNull() is UnrecognizedCropImage)
            assertTrue(result.exceptionOrNull()?.message.orEmpty().startsWith("Unrecognized Object"))
        } finally {
            bitmap.recycle()
            image.delete()
        }
    }

    @Test
    fun neverReportsProduceIdentityAsDiagnosis() = runBlocking {
        for (name in listOf("Apple", "Carrot")) {
            val result = runCatching { classifyAsset("sample_produce/${name.lowercase()}.jpg") }
            assertTrue(result.exceptionOrNull() is UnrecognizedCropImage)
        }
    }

    // Only opt in on a signed-in device. Never send a user's own photo.
    @Test
    fun privateReportRoundTrip() = runBlocking {
        org.junit.Assume.assumeTrue(InstrumentationRegistry.getArguments().getString("liveCrop") == "true")
        val app = context.applicationContext as FarmEasyApplication
        app.auth.restore().getOrThrow()
        val user = checkNotNull(app.auth.getCurrentFarmer().value) { "Sign in before running liveCrop" }
        val repository = app.containerFor(user).diseaseRepository
        val image = File.createTempFile("health-", ".jpg", context.cacheDir)
        try {
            instrumentation.context.assets.open("sample_produce/carrot.jpg").use { source ->
                image.outputStream().use { source.copyTo(it) }
            }
            val report = repository.analyzeCrop("carrot", Uri.fromFile(image).toString()).getOrThrow()
            assertTrue("Saving failed", report.saved)
            try {
                val repeated = repository.analyzeCrop("carrot", Uri.fromFile(image).toString()).getOrThrow()
                assertEquals("Repeated photo must reuse its saved report", report.id, repeated.id)
                assertEquals("Carrot", report.cropName)
                assertEquals("carrot", report.farmerCrop)
                assertTrue(report.scene in setOf("field", "plant", "detail"))
                assertTrue(report.topPrediction.confidence == null)
                assertTrue(report.topPrediction.conditionName != report.cropName)
                assertTrue(report.topPrediction.action.isNotBlank())
                repository.refreshReports().getOrThrow()
                val stored = repository.getAnalysisHistory().first().first { it.id == report.id }
                assertEquals(report, stored)
                assertTrue(repository.photo(report.id).getOrThrow().size > 100)
            } finally {
                repository.remove(report.id).getOrThrow()
            }
        } finally {
            image.delete()
        }
        Unit
    }

    @Test
    fun rejectsUnrelatedPhoto() = runBlocking {
        val result = runCatching { classifyAsset("sample_unknown/rocket.jpg") }
        assertTrue(result.exceptionOrNull() is UnrecognizedCropImage)
    }

    @Test
    fun rejectsAmbiguousTomatoLeaf() = runBlocking {
        val result = runCatching { classifyAsset("sample_leaves/TomatoHealthy4.JPG") }
        assertTrue(result.exceptionOrNull() is UnrecognizedCropImage)
    }
}
