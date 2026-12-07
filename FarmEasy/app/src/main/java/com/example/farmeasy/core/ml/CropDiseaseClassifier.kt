package com.example.farmeasy.core.ml

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.media.ExifInterface
import android.net.Uri
import com.example.farmeasy.domain.model.CropDiseaseAnalysis
import com.example.farmeasy.domain.model.DiseasePrediction
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.tensorflow.lite.DataType
import org.tensorflow.lite.Interpreter
import java.io.IOException
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.channels.FileChannel

class CropDiseaseClassifier(private val context: Context) {
    companion object {
        private const val CONFIDENCE_THRESHOLD = 0.50f
        private const val INPUT_SIZE = 128
        private const val CLASS_COUNT = 38
        private const val RETAKE_MESSAGE =
            "Couldn't identify confidently. Please retake a clear, close-up photo of a single leaf."
    }

    private val labels by lazy {
        context.assets.open("crop_disease_labels.txt").bufferedReader().use { reader ->
            reader.readLines().filter { it.isNotBlank() }
        }
    }

    private val interpreter by lazy {
        val model = context.assets.openFd("crop_disease_model.tflite").use { asset ->
            asset.createInputStream().use { stream ->
                stream.channel.map(FileChannel.MapMode.READ_ONLY, asset.startOffset, asset.length)
            }
        }
        Interpreter(model, Interpreter.Options().setNumThreads(2)).also { engine ->
            val input = engine.getInputTensor(0)
            val output = engine.getOutputTensor(0)
            if (input.dataType() != DataType.FLOAT32 ||
                !input.shape().contentEquals(intArrayOf(1, INPUT_SIZE, INPUT_SIZE, 3)) ||
                output.dataType() != DataType.FLOAT32 ||
                !output.shape().contentEquals(intArrayOf(1, CLASS_COUNT)) || labels.size != CLASS_COUNT
            ) {
                engine.close()
                error("Crop disease model and labels do not match.")
            }
        }
    }

    suspend fun classifyImage(imageUriString: String?): CropDiseaseAnalysis = withContext(Dispatchers.IO) {
        require(!imageUriString.isNullOrBlank()) { "Please select a crop leaf photo." }
        val uri = Uri.parse(imageUriString)
        val engine = interpreter
        val bitmap = decodeLeaf(uri)
        val probabilities = try {
            predict(engine, bitmap)
        } finally {
            bitmap.recycle()
        }
        val ranked = probabilities.indices.sortedByDescending { probabilities[it] }
        val best = ranked.first()
        require(probabilities[best] >= CONFIDENCE_THRESHOLD) {
            RETAKE_MESSAGE
        }

        val primary = formatClassDetails(labels[best], probabilities[best])
        val alternatives = ranked.drop(1)
            .take(4)
            .map { formatClassDetails(labels[it], probabilities[it]).prediction }

        CropDiseaseAnalysis(
            cropName = primary.cropName,
            imageUri = imageUriString,
            topPrediction = primary.prediction,
            alternativePredictions = alternatives,
            isModelAvailable = true,
            isDemoResult = false
        )
    }

    private fun decodeLeaf(uri: Uri): Bitmap {
        val resolver = context.contentResolver
        val options = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, options) }
        require(options.outWidth > 0 && options.outHeight > 0) {
            "Couldn't open this image. Please select another crop leaf photo."
        }

        val orientation = try {
            resolver.openInputStream(uri)?.use {
                ExifInterface(it).getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)
            }
        } catch (_: IOException) {
            null
        }
        options.inSampleSize = 1
        while (minOf(options.outWidth, options.outHeight) / options.inSampleSize / 2 >= INPUT_SIZE) {
            options.inSampleSize *= 2
        }
        options.inJustDecodeBounds = false
        options.inPreferredConfig = Bitmap.Config.ARGB_8888
        val decoded = resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, options) }
        requireNotNull(decoded) { "Couldn't open this image. Please select another crop leaf photo." }
        val transform = Matrix().apply {
            when (orientation) {
                ExifInterface.ORIENTATION_FLIP_HORIZONTAL -> setScale(-1f, 1f)
                ExifInterface.ORIENTATION_ROTATE_180 -> setRotate(180f)
                ExifInterface.ORIENTATION_FLIP_VERTICAL -> setScale(1f, -1f)
                ExifInterface.ORIENTATION_TRANSPOSE -> {
                    setRotate(90f)
                    postScale(-1f, 1f)
                }
                ExifInterface.ORIENTATION_ROTATE_90 -> setRotate(90f)
                ExifInterface.ORIENTATION_TRANSVERSE -> {
                    setRotate(270f)
                    postScale(-1f, 1f)
                }
                ExifInterface.ORIENTATION_ROTATE_270 -> setRotate(270f)
            }
        }
        val oriented = Bitmap.createBitmap(decoded, 0, 0, decoded.width, decoded.height, transform, true)
        if (oriented !== decoded) decoded.recycle()
        val resized = Bitmap.createScaledBitmap(oriented, INPUT_SIZE, INPUT_SIZE, true)
        if (resized !== oriented) oriented.recycle()
        return resized
    }

    private fun predict(engine: Interpreter, bitmap: Bitmap): FloatArray {
        val pixels = IntArray(bitmap.width * bitmap.height)
        bitmap.getPixels(pixels, 0, bitmap.width, 0, 0, bitmap.width, bitmap.height)
        val firstColor = pixels.first() and 0xFFFFFF
        require(pixels.any { (it and 0xFFFFFF) != firstColor }) { RETAKE_MESSAGE }
        val input = ByteBuffer.allocateDirect(pixels.size * 3 * Float.SIZE_BYTES).order(ByteOrder.nativeOrder())
        // The CNN was trained on raw RGB values in the range 0–255.
        for (pixel in pixels) {
            input.putFloat((pixel ushr 16 and 0xFF).toFloat())
            input.putFloat((pixel ushr 8 and 0xFF).toFloat())
            input.putFloat((pixel and 0xFF).toFloat())
        }
        input.rewind()
        val output = arrayOf(FloatArray(labels.size))
        synchronized(engine) {
            engine.run(input, output)
        }
        return output.single()
    }

    data class FormattedResult(
        val cropName: String,
        val diseaseName: String,
        val formattedTitle: String,
        val prediction: DiseasePrediction
    )

    /**
     * Splits label (e.g. "Tomato___Late_blight") into crop ("Tomato") and disease ("Late blight")
     * and maps to disease pathology details.
     */
    private fun formatClassDetails(rawClassName: String, confidence: Float): FormattedResult {
        val parts = rawClassName.split("___")
        val crop = parts.getOrNull(0)?.replace("_", " ")?.replace("(including sour)", "")?.replace(", bell", "")?.trim() ?: "Crop"
        val disease = parts.getOrNull(1)?.replace("_", " ")?.trim() ?: "Healthy"
        val formattedTitle = "$crop - $disease"
        val isHealthy = disease.contains("healthy", ignoreCase = true)

        val scientificName = when {
            disease.contains("scab", true) -> "Venturia inaequalis"
            disease.contains("black rot", true) -> "Botryosphaeria obtusa"
            disease.contains("cedar", true) -> "Gymnosporangium juniperi-virginianae"
            disease.contains("rust", true) -> "Puccinia sorghi"
            disease.contains("late blight", true) -> "Phytophthora infestans"
            disease.contains("early blight", true) -> "Alternaria solani"
            disease.contains("powdery", true) -> "Podosphaera spp."
            disease.contains("yellow leaf curl", true) -> "Begomovirus (TYLCV)"
            disease.contains("mosaic", true) -> "Tobamovirus (ToMV)"
            disease.contains("bacterial spot", true) -> "Xanthomonas spp."
            else -> if (isHealthy) "Normal Flora" else "Pathogen spp."
        }

        val symptoms = if (isHealthy) {
            "The model matched this leaf to the healthy class."
        } else {
            "The model matched this leaf to $disease."
        }

        val bio = if (isHealthy) {
            "Continue routine crop monitoring."
        } else {
            "Confirm the diagnosis before choosing a biological treatment."
        }

        val chem = if (isHealthy) {
            "No chemical fungicide or pesticide required."
        } else {
            "Consult local agricultural extension for crop-specific treatment after confirming the diagnosis."
        }

        val prev = "Maintain proper plant spacing, ensure field drainage, and practice regular crop rotation."
        val severity = if (isHealthy) "Healthy / No Infection" else "Severity not assessed"

        val prediction = DiseasePrediction(
            conditionName = formattedTitle,
            scientificName = scientificName,
            confidence = confidence,
            severity = severity,
            symptoms = symptoms,
            biologicalTreatment = bio,
            chemicalTreatment = chem,
            preventiveMeasures = prev
        )

        return FormattedResult(cropName = crop, diseaseName = disease, formattedTitle = formattedTitle, prediction = prediction)
    }
}
