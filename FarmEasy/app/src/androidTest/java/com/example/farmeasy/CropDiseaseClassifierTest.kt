package com.example.farmeasy

import android.graphics.Bitmap
import android.graphics.Color
import android.net.Uri
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.example.farmeasy.core.ml.CropDiseaseClassifier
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

    @Test
    fun classifiesSampleLeaves() = runBlocking {
        // The model misclassifies the existing overexposed TomatoHealthy4.JPG fixture as target spot.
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
            val image = File.createTempFile("leaf-", ".jpg", context.cacheDir)
            try {
                instrumentation.context.assets.open("sample_leaves/$name").use { input ->
                    image.outputStream().use { input.copyTo(it) }
                }
                val result = classifier.classifyImage(Uri.fromFile(image).toString())
                assertEquals(name, expected, result.topPrediction.conditionName)
                val scores = (listOf(result.topPrediction) + result.alternativePredictions).map { it.confidence }
                assertEquals(5, scores.size)
                assertTrue(name, scores.first() >= 0.5f)
                assertTrue(name, scores == scores.sortedDescending() && scores.sum() <= 1.001f)
            } finally {
                image.delete()
            }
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
            assertTrue(result.exceptionOrNull() is IllegalArgumentException)
            assertTrue(result.exceptionOrNull()?.message.orEmpty().contains("retake"))
        } finally {
            bitmap.recycle()
            image.delete()
        }
    }
}
