package com.iftalog.extract

import android.content.Context
import android.net.Uri
import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import kotlin.coroutines.coroutineContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext

/**
 * Gemma weights are not shipped in the APK. `gemma3-1b-it-int4.litertlm` is about
 * 557 MB, which is too large to put in assets, and LiteRT-LM loads a filesystem path.
 *
 * Resolution order:
 * 1. A file already cached in app storage.
 * 2. `assets/models/gemma3-1b-it-int4.litertlm`, copied into the cache if a build put it there.
 * 3. A file the user picks on the device, or one download of the Hugging Face file.
 *
 * The Hugging Face repo is Gemma-license gated. A download without that acceptance
 * fails, and the user can choose a `.litertlm` file they downloaded themselves.
 * After the file is in the cache, extraction does not use the network.
 *
 * Default file: gemma3-1b-it-int4.litertlm from litert-community/Gemma3-1B-IT.
 * A smaller Gemma 3 270M `.litertlm` (about 304 MB, often `gemma3-270m-it-q8.litertlm`)
 * is accepted too. The cache keeps whichever file was saved last, under one name.
 */
class FuelModelStore(private val context: Context) {
    fun modelReady(): Boolean = isLiteRtModel(cachedFile())

    fun modelFile(): File? = cachedFile().takeIf(::isLiteRtModel)

    suspend fun installBundledModel() = withContext(Dispatchers.IO) {
        val dest = cachedFile()
        if (isLiteRtModel(dest)) return@withContext
        val partial = partialFile()
        try {
            context.assets.open(ASSET_PATH).use { input ->
                dest.parentFile?.mkdirs()
                partial.outputStream().use { output -> input.copyTo(output) }
            }
            commit(partial, dest)
        } catch (_: IOException) {
            partial.delete()
        }
    }

    suspend fun download(onProgress: (Long, Long?) -> Unit) = withContext(Dispatchers.IO) {
        val dest = cachedFile()
        val partial = partialFile()
        dest.parentFile?.mkdirs()
        if (partial.exists()) partial.delete()
        val connection = (URL(DOWNLOAD_URL).openConnection() as HttpURLConnection).apply {
            instanceFollowRedirects = true
            connectTimeout = 20_000
            readTimeout = 60_000
            setRequestProperty("Accept", "application/octet-stream")
            setRequestProperty("User-Agent", "IftaLog")
        }
        var committed = false
        try {
            val code = connection.responseCode
            if (code == HttpURLConnection.HTTP_UNAUTHORIZED || code == HttpURLConnection.HTTP_FORBIDDEN) {
                throw ModelStoreException(LICENSE_MESSAGE)
            }
            if (code !in 200..299) {
                throw ModelStoreException("The model download failed ($code). ${LICENSE_MESSAGE}")
            }
            val protocol = connection.url.protocol.orEmpty()
            if (!protocol.equals("https", ignoreCase = true)) {
                throw ModelStoreException("The model download left HTTPS. Nothing was saved.")
            }
            val type = connection.contentType.orEmpty()
            if (type.contains("text/html", ignoreCase = true) || type.contains("json", ignoreCase = true)) {
                throw ModelStoreException("The download was not the model file. $LICENSE_MESSAGE")
            }
            val total = connection.contentLengthLong.takeIf { it > 0L }
            if (total != null && total < MIN_BYTES) {
                throw ModelStoreException("The download was too small to be the Gemma model. $LICENSE_MESSAGE")
            }
            connection.inputStream.use { input ->
                partial.outputStream().use { output ->
                    val buffer = ByteArray(64 * 1024)
                    var readSum = 0L
                    var lastReport = 0L
                    while (true) {
                        coroutineContext.ensureActive()
                        val count = input.read(buffer)
                        if (count < 0) break
                        output.write(buffer, 0, count)
                        readSum += count
                        if (readSum - lastReport >= 512L * 1024L) {
                            lastReport = readSum
                            withContext(Dispatchers.Main) { onProgress(readSum, total) }
                        }
                    }
                    withContext(Dispatchers.Main) { onProgress(readSum, total) }
                }
            }
            if (!commit(partial, dest)) {
                throw ModelStoreException("The download was not a LiteRT-LM model. $LICENSE_MESSAGE")
            }
            committed = true
        } catch (error: Throwable) {
            if (!committed) partial.delete()
            throw error
        } finally {
            connection.disconnect()
        }
    }

    suspend fun import(uri: Uri) = withContext(Dispatchers.IO) {
        val dest = cachedFile()
        val partial = partialFile()
        dest.parentFile?.mkdirs()
        if (partial.exists()) partial.delete()
        var committed = false
        try {
            context.contentResolver.openInputStream(uri).use { input ->
                checkNotNull(input) { "Couldn't open that file." }
                partial.outputStream().use { output -> input.copyTo(output) }
            }
            if (!commit(partial, dest)) {
                throw ModelStoreException(
                    "That file is not a LiteRT-LM model. Choose a .litertlm file such as gemma3-1b-it-int4.litertlm.",
                )
            }
            committed = true
        } catch (error: Throwable) {
            if (!committed) partial.delete()
            throw error
        }
    }

    private fun commit(partial: File, dest: File): Boolean {
        if (!isLiteRtModel(partial)) {
            partial.delete()
            return false
        }
        if (dest.exists() && !dest.delete()) {
            partial.delete()
            throw ModelStoreException("Couldn't replace the saved model.")
        }
        if (!partial.renameTo(dest)) {
            partial.copyTo(dest, overwrite = true)
            partial.delete()
        }
        return isLiteRtModel(dest)
    }

    private fun cachedFile(): File = File(context.filesDir, "models/$FILE_NAME")

    private fun partialFile(): File = File(context.filesDir, "models/$FILE_NAME.partial")

    companion object {
        const val FILE_NAME = "gemma3-1b-it-int4.litertlm"
        const val ASSET_PATH = "models/gemma3-1b-it-int4.litertlm"
        const val DOWNLOAD_URL =
            "https://huggingface.co/litert-community/Gemma3-1B-IT/resolve/main/gemma3-1b-it-int4.litertlm"
        const val MIN_BYTES = 80L * 1024L * 1024L
        const val LICENSE_MESSAGE =
            "Accept the Gemma license on the Hugging Face model page while signed in, then try again. Or download the .litertlm file yourself and choose it on this phone."

        fun isLiteRtModel(file: File): Boolean {
            if (!file.isFile || file.length() < MIN_BYTES) return false
            val header = ByteArray(8)
            return try {
                file.inputStream().use { input ->
                    if (input.read(header) != 8) return false
                }
                header.decodeToString() == "LITERTLM"
            } catch (_: IOException) {
                false
            }
        }
    }
}

class ModelStoreException(message: String) : Exception(message)
