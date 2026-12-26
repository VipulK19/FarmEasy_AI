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

class UnrecognizedCropImage(
    reason: String = "The image could not be identified.",
    val observation: String = "",
    val reasonCode: String = ""
) : IllegalArgumentException(
    "Unrecognized Object. $reason Try a clear, close-up photo of one supported leaf, fruit, or vegetable."
)

data class PreparedCrop(val jpeg: ByteArray, val prediction: DiseasePrediction?, val route: String?)

class CropDiseaseClassifier(private val context: Context) {
    companion object {
        private const val CONFIDENCE_THRESHOLD = 0.65f
        private const val MINIMUM_MARGIN = 0.15f
        private const val INPUT_SIZE = 128
        private const val ROUTER_SIZE = 160
        private const val CLASS_COUNT = 38
        private const val ROUTER_CLASS_COUNT = 49
    }

    private val labels by lazy {
        readLabels("crop_disease_labels.txt").also { names ->
            check(names.size == CLASS_COUNT && names.distinct().size == names.size)
            check(names.all { it.split("___").size == 2 && "leaf:" + it.substringBefore("___") in routeLabels })
        }
    }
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
        val bitmap = decodeCropImage(context, Uri.parse(imageUriString))
        try { classifyBitmap(bitmap, imageUriString) } finally { bitmap.recycle() }
    }

    private fun classifyBitmap(bitmap: Bitmap, imageUriString: String,
                               routes: FloatArray = predict(router, bitmap, ROUTER_SIZE, routeLabels.size)): CropDiseaseAnalysis {
        val route = rank(routes).first()
        val label = routeLabels[route]
        return when {
            label.startsWith("leaf:") && confidentLeafGroup(routes) -> classifyLeaf(imageUriString, bitmap, label.substringAfter(':'))
            else -> throw UnrecognizedCropImage("No supported leaf condition.")
        }
    }

    private fun classifyLeaf(imageUri: String, bitmap: Bitmap, species: String): CropDiseaseAnalysis {
        val probabilities = predict(interpreter, bitmap, INPUT_SIZE, labels.size)
        val ranked = rank(probabilities)
        val best = ranked.first()
        if (!accepted(probabilities[best], probabilities[ranked[1]])) {
            throw UnrecognizedCropImage("The leading condition scored ${(probabilities[best] * 100).toInt()}% and was uncertain.")
        }
        if (labels[best].substringBefore("___") != species) {
            throw UnrecognizedCropImage("The two models disagreed on the crop.")
        }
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

    private fun accepted(best: Float, second: Float) =
        best >= CONFIDENCE_THRESHOLD && best - second >= MINIMUM_MARGIN

    private fun confidentLeafGroup(scores: FloatArray): Boolean {
        var leafTotal = 0f
        var otherBest = 0f
        for (index in scores.indices) {
            if (routeLabels[index].startsWith("leaf:")) leafTotal += scores[index]
            else otherBest = maxOf(otherBest, scores[index])
        }
        return accepted(leafTotal, otherBest)
    }

    private fun rank(scores: FloatArray): List<Int> {
        if (scores.any { !it.isFinite() || it !in 0f..1f }) throw UnrecognizedCropImage()
        return scores.indices.sortedByDescending { scores[it] }
    }

    // Re-encoding strips EXIF, including GPS. Use the same decoded pixels for both checks.
    suspend fun prepare(uri: String): PreparedCrop = withContext(Dispatchers.IO) {
        val bitmap = decodeCropImage(context, Uri.parse(uri))
        try {
            val scale = minOf(1f, 768f / maxOf(bitmap.width, bitmap.height))
            val resized = Bitmap.createScaledBitmap(bitmap, (bitmap.width * scale).toInt().coerceAtLeast(1),
                (bitmap.height * scale).toInt().coerceAtLeast(1), true)
            val jpeg = try {
                if (minOf(resized.width, resized.height) < 96) throw UnrecognizedCropImage(reasonCode = "small")
                val pixels = IntArray(resized.width * resized.height)
                resized.getPixels(pixels, 0, resized.width, 0, 0, resized.width, resized.height)
                var sum = 0.0
                var squares = 0.0
                for (pixel in pixels) {
                    val luma = ((pixel shr 16 and 255) * 3 + (pixel shr 8 and 255) * 6 + (pixel and 255)) / 10
                    sum += luma
                    squares += luma * luma
                }
                val mean = sum / pixels.size
                if (mean !in 12.0..245.0) throw UnrecognizedCropImage(reasonCode = "light")
                if (squares / pixels.size - mean * mean < 64) throw UnrecognizedCropImage(reasonCode = "contrast")
                java.io.ByteArrayOutputStream().use {
                    check(resized.compress(Bitmap.CompressFormat.JPEG, 82, it))
                    it.toByteArray()
                }
            } finally {
                if (resized !== bitmap) resized.recycle()
            }
            val routes = predict(router, bitmap, ROUTER_SIZE, routeLabels.size)
            val ranked = rank(routes)
            val route = routeLabels[ranked.first()].takeIf { accepted(routes[ranked[0]], routes[ranked[1]]) }
            // The router has no field, stalk or flower class. The server checks these scenes separately.
            val candidate = try { classifyBitmap(bitmap, uri, routes).topPrediction } catch (_: UnrecognizedCropImage) { null }
            PreparedCrop(jpeg, candidate, route)
        } finally {
            bitmap.recycle()
        }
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

    private data class FormattedResult(
        val cropName: String,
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

        val viral = disease.contains("virus", true)
        val mites = disease.contains("mite", true)
        val greening = disease.contains("greening", true)
        val bacterial = disease.contains("bacterial", true)
        val cause = when {
            isHealthy -> "The leaf resembles healthy examples for this crop."
            mites -> "Spider mites damage leaf cells as they feed."
            greening -> "Citrus psyllids can transmit the bacteria associated with citrus greening."
            disease.contains("mosaic", true) -> "Tomato mosaic virus can spread on contaminated hands and tools."
            viral -> "Whiteflies transmit tomato yellow leaf curl virus."
            bacterial -> "Bacterial spot can spread through infected planting material and splashing water."
            disease.contains("late blight", true) -> "Late blight is caused by a water mold and spreads rapidly during wet weather."
            else -> "$disease is associated with fungal infection. Examine the plant to confirm the diagnosis."
        }
        val bio = when {
            isHealthy -> "Continue routine monitoring."
            mites -> "Inspect leaf undersides with a hand lens and conserve predatory mites."
            viral || greening -> "Seek confirmation and inspect nearby plants for symptoms. Infected plants have no curative spray."
            else -> "Remove affected debris where practical and clean tools between plants."
        }
        val chem = when {
            isHealthy -> "No treatment indicated by this result."
            viral || greening -> "Pesticides cannot cure an infected plant. Consult local extension about vector management."
            mites -> "If scouting confirms a damaging infestation, consult local extension about a crop-registered miticide."
            else -> "Confirm the disease before using a product registered for $crop and $disease. Follow the local label."
        }
        val prev = when {
            viral || greening -> "Start with certified clean planting material and monitor neighboring plants."
            mites -> "Scout regularly in hot, dry weather and avoid unnecessary broad-spectrum insecticides."
            else -> "Inspect new growth regularly, clean tools, and avoid prolonged leaf wetness."
        }
        val severity = ""

        val prediction = DiseasePrediction(
            conditionName = formattedTitle,
            scientificName = "",
            confidence = confidence,
            severity = severity,
            rootCause = cause,
            symptoms = when {
                isHealthy -> "Check for uniform color and intact growth on nearby leaves."
                mites -> "Look underneath leaves for fine webbing and pale stippling."
                greening -> "Check for uneven blotchy mottling on either side of the midrib."
                disease.contains("mosaic", true) -> "Look for alternating light and dark green patches and distorted growth."
                viral -> "Look for upward curling, yellow margins and stunted new growth."
                bacterial -> "Check for small dark spots, sometimes surrounded by yellow tissue."
                disease.contains("rust", true) -> "Look for orange or rusty patches or raised pustules."
                disease.contains("powdery", true) -> "Look for patches of white powdery growth."
                disease.contains("early blight", true) -> "Check older leaves for brown spots with concentric rings."
                disease.contains("late blight", true) -> "Look for irregular water-soaked brown lesions and pale growth on leaf undersides."
                else -> "Compare the shape, color and distribution of spots on both sides of several leaves with a local extension guide for $disease."
            },
            biologicalTreatment = bio,
            chemicalTreatment = chem,
            preventiveMeasures = prev
        )

        return FormattedResult(cropName = crop, prediction = prediction)
    }
}

internal fun decodeCropImage(context: Context, uri: Uri, maxSide: Int = 2048): Bitmap {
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
    while (maxOf(options.outWidth, options.outHeight) / options.inSampleSize > maxSide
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
