package com.iftalog.extract

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.media.ExifInterface
import android.net.Uri
import androidx.core.content.FileProvider
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import com.iftalog.core.mergeSegmentOdometer
import com.iftalog.core.readSevenSegmentRows
import java.io.File
import java.io.IOException
import kotlin.coroutines.cancellation.CancellationException
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext

/** Text from one odometer photo. [parseText] is what mileage rules should read. */
data class OdometerOcr(val displayText: String, val parseText: String)

/**
 * Latin text recognition using the ML Kit model that is packaged in the APK.
 * Nothing is downloaded and no Play services call is made.
 * An odometer photo is also checked for up to three rows of seven-segment digits.
 */
class FuelOcr(private val context: Context) {
    suspend fun readOdometer(file: File): OdometerOcr = withContext(Dispatchers.IO) {
        if (!file.isFile || file.length() == 0L) throw IOException("That photo is missing.")
        var mlKit = ""
        var failure: Throwable? = null
        try {
            mlKit = read(file).trim()
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Throwable) {
            failure = error
        }
        val rows = try {
            segmentRows(file)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Throwable) {
            null
        }
        if (!rows.isNullOrEmpty()) {
            val merged = mergeSegmentOdometer(mlKit, rows)
            return@withContext OdometerOcr(merged.displayText, merged.parseText)
        }
        if (failure == null) return@withContext OdometerOcr(mlKit, mlKit)
        throw failure
    }

    suspend fun read(file: File): String = withContext(Dispatchers.IO) {
        if (!file.isFile || file.length() == 0L) throw IOException("That photo is missing.")
        val recognizer = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
        var owned: Bitmap? = null
        try {
            val image = try {
                inputImage(file) { bitmap -> owned = bitmap }
            } catch (error: Throwable) {
                val fallback = decodeSampled(file) ?: throw error
                owned = fallback
                InputImage.fromBitmap(fallback, rotationDegrees(file))
            }
            suspendCancellableCoroutine { continuation ->
                continuation.invokeOnCancellation { recycle(owned) }
                recognizer.process(image)
                    .addOnSuccessListener { result ->
                        recycle(owned)
                        if (continuation.isActive) continuation.resume(result.text.orEmpty())
                    }
                    .addOnFailureListener { error ->
                        recycle(owned)
                        if (continuation.isActive) continuation.resumeWithException(error)
                    }
            }
        } finally {
            runCatching { recognizer.close() }
        }
    }

    private fun segmentRows(file: File): List<String>? {
        val decoded = decodeSampled(file, maxEdge = 960) ?: return null
        val upright = rotate(decoded, rotationDegrees(file))
        if (upright != decoded) recycle(decoded)
        try {
            val width = upright.width
            val height = upright.height
            if (width < 24 || height < 16) return null
            val pixels = IntArray(width * height)
            upright.getPixels(pixels, 0, width, 0, 0, width, height)
            val luminance = IntArray(pixels.size) { index ->
                val color = pixels[index]
                val red = (color shr 16) and 0xFF
                val green = (color shr 8) and 0xFF
                val blue = color and 0xFF
                (red * 77 + green * 150 + blue * 29) shr 8
            }
            return readSevenSegmentRows(luminance, width, height)
        } finally {
            recycle(upright)
        }
    }

    private fun rotate(bitmap: Bitmap, degrees: Int): Bitmap {
        if (degrees == 0) return bitmap
        val matrix = Matrix().apply { postRotate(degrees.toFloat()) }
        return Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, matrix, true)
    }

    private fun inputImage(file: File, onBitmap: (Bitmap) -> Unit): InputImage {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(file.absolutePath, bounds)
        val tooBig = bounds.outWidth > 2400 || bounds.outHeight > 2400
        if (!tooBig && bounds.outWidth > 0 && bounds.outHeight > 0) {
            val uri = fileUri(file)
            return InputImage.fromFilePath(context, uri)
        }
        val bitmap = decodeSampled(file) ?: throw IOException("Couldn't open that photo.")
        onBitmap(bitmap)
        return InputImage.fromBitmap(bitmap, rotationDegrees(file))
    }

    private fun fileUri(file: File): Uri =
        FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)

    private fun decodeSampled(file: File, maxEdge: Int = 2000): Bitmap? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(file.absolutePath, bounds)
        var sample = 1
        val width = bounds.outWidth
        val height = bounds.outHeight
        if (width > 0 && height > 0) {
            while (width / sample > maxEdge || height / sample > maxEdge) sample *= 2
        }
        val options = BitmapFactory.Options().apply { inSampleSize = sample }
        val decoded = BitmapFactory.decodeFile(file.absolutePath, options) ?: return null
        val longest = maxOf(decoded.width, decoded.height)
        if (longest <= maxEdge) return decoded
        val scale = maxEdge.toFloat() / longest.toFloat()
        val scaled = Bitmap.createScaledBitmap(
            decoded,
            (decoded.width * scale).toInt().coerceAtLeast(1),
            (decoded.height * scale).toInt().coerceAtLeast(1),
            true,
        )
        if (scaled != decoded) recycle(decoded)
        return scaled
    }

    private fun rotationDegrees(file: File): Int {
        val orientation = runCatching {
            ExifInterface(file.absolutePath).getAttributeInt(
                ExifInterface.TAG_ORIENTATION,
                ExifInterface.ORIENTATION_NORMAL,
            )
        }.getOrDefault(ExifInterface.ORIENTATION_NORMAL)
        return when (orientation) {
            ExifInterface.ORIENTATION_ROTATE_90 -> 90
            ExifInterface.ORIENTATION_ROTATE_180 -> 180
            ExifInterface.ORIENTATION_ROTATE_270 -> 270
            else -> 0
        }
    }

    private fun recycle(bitmap: Bitmap?) {
        if (bitmap != null && !bitmap.isRecycled) bitmap.recycle()
    }
}
