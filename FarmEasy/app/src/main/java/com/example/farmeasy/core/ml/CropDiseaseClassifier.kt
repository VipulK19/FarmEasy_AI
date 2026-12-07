package com.example.farmeasy.core.ml

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.media.ExifInterface
import android.net.Uri
import com.example.farmeasy.domain.model.CropDiseaseAnalysis
import com.example.farmeasy.domain.model.CropImageKind
import com.example.farmeasy.domain.model.DiseasePrediction
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.tensorflow.lite.DataType
import org.tensorflow.lite.Interpreter
import java.io.IOException
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.channels.FileChannel

class UnrecognizedCropImage : IllegalArgumentException(
    "Unrecognized Object. Try a clear, close-up photo of one supported leaf, fruit, or vegetable."
)

class CropDiseaseClassifier(private val context: Context) {
    companion object {
        private const val CONFIDENCE_THRESHOLD = 0.65f
        private const val MINIMUM_MARGIN = 0.15f
        private const val INPUT_SIZE = 128
        private const val ROUTER_SIZE = 160
        private const val CLASS_COUNT = 38
        private const val ROUTER_CLASS_COUNT = 49
    }

    private val labels by lazy { readLabels("crop_disease_labels.txt") }
    private val routeLabels by lazy {
        readLabels("crop_image_router_labels.txt").also { names ->
            check(names.size == ROUTER_CLASS_COUNT && names.distinct().size == names.size && "unknown" in names)
        }
    }
    private val interpreter by lazy { openModel("crop_disease_model.tflite", INPUT_SIZE, CLASS_COUNT) }
    private val router by lazy { openModel("crop_image_router.tflite", ROUTER_SIZE, routeLabels.size) }

    private fun readLabels(name: String): List<String> =
        context.assets.open(name).bufferedReader().use { it.readLines().filter(String::isNotBlank) }

    private fun openModel(name: String, size: Int, classes: Int): Interpreter {
        val model = context.assets.openFd(name).use { asset ->
            asset.createInputStream().use { stream ->
                stream.channel.map(FileChannel.MapMode.READ_ONLY, asset.startOffset, asset.length)
            }
        }
        return Interpreter(model, Interpreter.Options().setNumThreads(2)).also { engine ->
            val input = engine.getInputTensor(0)
            val output = engine.getOutputTensor(0)
            if (input.dataType() != DataType.FLOAT32 ||
                !input.shape().contentEquals(intArrayOf(1, size, size, 3)) ||
                output.dataType() != DataType.FLOAT32 ||
                !output.shape().contentEquals(intArrayOf(1, classes))
            ) {
                engine.close()
                error("Crop disease model and labels do not match.")
            }
        }
    }

    suspend fun classifyImage(imageUriString: String?): CropDiseaseAnalysis = withContext(Dispatchers.IO) {
        require(!imageUriString.isNullOrBlank()) { "Please select a crop photo." }
        val bitmap = decodeImage(Uri.parse(imageUriString))
        try {
            val routes = predict(router, bitmap, ROUTER_SIZE, routeLabels.size)
            val route = rankedScores(routes).first()
            val label = routeLabels[route]
            when {
                label.startsWith("produce:") -> produceResult(imageUriString, label.substringAfter(':'), routes[route])
                label.startsWith("leaf:") -> classifyLeaf(imageUriString, bitmap, label.substringAfter(':'))
                else -> throw UnrecognizedCropImage()
            }
        } finally {
            bitmap.recycle()
        }
    }

    private fun classifyLeaf(imageUri: String, bitmap: Bitmap, species: String): CropDiseaseAnalysis {
        check(labels.size == CLASS_COUNT)
        val probabilities = predict(interpreter, bitmap, INPUT_SIZE, labels.size)
        val ranked = rankedScores(probabilities)
        val best = ranked.first()
        if (labels[best].substringBefore("___") != species) throw UnrecognizedCropImage()
        val primary = formatClassDetails(labels[best], probabilities[best])
        val alternatives = ranked.drop(1)
            .take(4)
            .map { formatClassDetails(labels[it], probabilities[it]).prediction }

        return CropDiseaseAnalysis(
            cropName = primary.cropName,
            imageUri = imageUri,
            topPrediction = primary.prediction,
            alternativePredictions = alternatives,
            isModelAvailable = true,
            isDemoResult = false
        )
    }

    private fun rankedScores(scores: FloatArray): List<Int> {
        if (scores.any { !it.isFinite() || it !in 0f..1f }) throw UnrecognizedCropImage()
        val ranked = scores.indices.sortedByDescending { scores[it] }
        val best = scores[ranked[0]]
        if (best < CONFIDENCE_THRESHOLD || best - scores[ranked[1]] < MINIMUM_MARGIN) {
            throw UnrecognizedCropImage()
        }
        return ranked
    }

    private fun produceResult(imageUri: String, label: String, confidence: Float): CropDiseaseAnalysis {
        val name = label.replaceFirstChar { it.titlecase() }
        return CropDiseaseAnalysis(
            cropName = name,
            imageUri = imageUri,
            topPrediction = DiseasePrediction(conditionName = name, confidence = confidence, severity = ""),
            imageKind = CropImageKind.PRODUCE
        )
    }

    private fun decodeImage(uri: Uri): Bitmap {
        val resolver = context.contentResolver
        val options = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, options) }
        require(options.outWidth > 0 && options.outHeight > 0) {
            "Couldn't open this image. Please select another crop photo."
        }

        val orientation = try {
            resolver.openInputStream(uri)?.use {
                ExifInterface(it).getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)
            }
        } catch (_: IOException) {
            null
        }
        options.inSampleSize = 1
        while (minOf(options.outWidth, options.outHeight) / options.inSampleSize / 2 >= ROUTER_SIZE ||
            maxOf(options.outWidth, options.outHeight) / options.inSampleSize > 2048
        ) {
            options.inSampleSize *= 2
        }
        options.inJustDecodeBounds = false
        options.inPreferredConfig = Bitmap.Config.ARGB_8888
        val decoded = resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, options) }
        requireNotNull(decoded) { "Couldn't open this image. Please select another crop photo." }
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
        return oriented
    }

    private fun predict(engine: Interpreter, bitmap: Bitmap, size: Int, classes: Int): FloatArray {
        val resized = Bitmap.createScaledBitmap(bitmap, size, size, true)
        val pixels = IntArray(size * size)
        try {
            resized.getPixels(pixels, 0, size, 0, 0, size, size)
        } finally {
            if (resized !== bitmap) resized.recycle()
        }
        val firstColor = pixels.first() and 0xFFFFFF
        if (pixels.all { (it and 0xFFFFFF) == firstColor }) throw UnrecognizedCropImage()
        val input = ByteBuffer.allocateDirect(pixels.size * 3 * Float.SIZE_BYTES).order(ByteOrder.nativeOrder())
        // The disease CNN expects raw RGB; the router normalizes RGB inside its graph.
        for (pixel in pixels) {
            input.putFloat((pixel ushr 16 and 0xFF).toFloat())
            input.putFloat((pixel ushr 8 and 0xFF).toFloat())
            input.putFloat((pixel and 0xFF).toFloat())
        }
        input.rewind()
        val output = arrayOf(FloatArray(classes))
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
