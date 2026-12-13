package com.iftalog.extract

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.ExifInterface
import android.net.Uri
import androidx.core.content.FileProvider
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import java.io.File
import java.io.IOException
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext

/**
 * Latin text recognition using the ML Kit model that is packaged in the APK.
 * Nothing is downloaded and no Play services call is made.
 */
class FuelOcr(private val context: Context) {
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

    private fun decodeSampled(file: File): Bitmap? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(file.absolutePath, bounds)
        var sample = 1
        val width = bounds.outWidth
        val height = bounds.outHeight
        if (width > 0 && height > 0) {
            while (width / sample > 2000 || height / sample > 2000) sample *= 2
        }
        val options = BitmapFactory.Options().apply { inSampleSize = sample }
        return BitmapFactory.decodeFile(file.absolutePath, options)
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
