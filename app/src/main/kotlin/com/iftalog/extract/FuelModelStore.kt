package com.iftalog.extract

import android.content.Context
import android.net.Uri
import android.os.Build
import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import kotlin.coroutines.coroutineContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext

/**
 * On-device weights are not shipped in the APK. The file is Qwen2.5-0.5B-Instruct
 * at Q4_K_M (`qwen2.5-0.5b-instruct-q4_k_m.gguf`, about 490 MB, Apache 2.0).
 * llama.cpp loads that GGUF from a filesystem path.
 *
 * Resolution order:
 * 1. A file already cached in app storage.
 * 2. `assets/models/qwen2.5-0.5b-instruct-q4_k_m.gguf`, copied into the cache if a build put it there.
 * 3. One download from [DOWNLOAD_URL], or a `.gguf` file the user picks.
 *
 * [DOWNLOAD_URL] is a direct HTTPS link on a host you control. A GitHub Release
 * asset is enough. The request sends no token and does not ask for an account.
 * After the file is in the cache, extraction does not use the network.
 *
 * A phone that already saved the old Gemma weights drops that file. This runtime
 * cannot read it.
 */
class FuelModelStore(private val context: Context) {
    fun modelReady(): Boolean = isGgufModel(cachedFile())

    fun modelFile(): File? = cachedFile().takeIf(::isGgufModel)

    /** The bundled llama.cpp runtime is arm64-v8a. Other ABIs keep the text rules. */
    fun deviceSupportsModel(): Boolean =
        Build.SUPPORTED_ABIS.any { it.equals("arm64-v8a", ignoreCase = true) }

    suspend fun installBundledModel() = withContext(Dispatchers.IO) {
        forgetLegacyGemma()
        val dest = cachedFile()
        if (isGgufModel(dest)) return@withContext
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
        forgetLegacyGemma()
        val dest = cachedFile()
        val partial = partialFile()
        dest.parentFile?.mkdirs()
        if (partial.exists()) partial.delete()
        val connection = (URL(DOWNLOAD_URL).openConnection() as HttpURLConnection).apply {
            instanceFollowRedirects = true
            connectTimeout = 20_000
            readTimeout = 60_000
            setRequestProperty("Accept", "application/octet-stream")
            setRequestProperty("Accept-Encoding", "identity")
            setRequestProperty("User-Agent", "IftaLog")
        }
        var committed = false
        try {
            val code = connection.responseCode
            if (code == HttpURLConnection.HTTP_NOT_FOUND) {
                throw ModelStoreException(
                    "The model file is not published at the download address yet. Choose a .gguf file on this phone, or try again after it is published.",
                )
            }
            if (code == HttpURLConnection.HTTP_UNAUTHORIZED || code == HttpURLConnection.HTTP_FORBIDDEN) {
                throw ModelStoreException(
                    "The model download was refused ($code). The address must be a direct file link, with no sign-in.",
                )
            }
            if (code !in 200..299) {
                throw ModelStoreException("The model download failed ($code).")
            }
            val protocol = connection.url.protocol.orEmpty()
            if (!protocol.equals("https", ignoreCase = true)) {
                throw ModelStoreException("The model download left HTTPS. Nothing was saved.")
            }
            val type = connection.contentType.orEmpty()
            if (type.contains("text/html", ignoreCase = true) || type.contains("json", ignoreCase = true)) {
                throw ModelStoreException("The download was not the model file.")
            }
            val total = connection.contentLengthLong.takeIf { it > 0L }
            if (total != null && total < MIN_BYTES) {
                throw ModelStoreException("The download was too small to be the model file.")
            }
            withContext(Dispatchers.Main) { onProgress(0L, total) }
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
                throw ModelStoreException("The download was not a GGUF model.")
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
        forgetLegacyGemma()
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
                    "That file is not a GGUF model. Choose a .gguf file such as $FILE_NAME.",
                )
            }
            committed = true
        } catch (error: Throwable) {
            if (!committed) partial.delete()
            throw error
        }
    }

    private fun commit(partial: File, dest: File): Boolean {
        if (!isGgufModel(partial)) {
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
        return isGgufModel(dest)
    }

    private fun forgetLegacyGemma() {
        File(context.filesDir, "models/gemma3-1b-it-int4.litertlm").delete()
        File(context.filesDir, "models/gemma3-1b-it-int4.litertlm.partial").delete()
    }

    private fun cachedFile(): File = File(context.filesDir, "models/$FILE_NAME")

    private fun partialFile(): File = File(context.filesDir, "models/$FILE_NAME.partial")

    companion object {
        const val FILE_NAME = "qwen2.5-0.5b-instruct-q4_k_m.gguf"
        const val ASSET_PATH = "models/qwen2.5-0.5b-instruct-q4_k_m.gguf"

        /**
         * Direct file URL. Publish [FILE_NAME] as a GitHub Release asset on the
         * tag `models`, or replace this with another HTTPS URL you control.
         */
        const val DOWNLOAD_URL =
            "https://github.com/vanhoneybees/ifta-log/releases/download/models/qwen2.5-0.5b-instruct-q4_k_m.gguf"
        const val MIN_BYTES = 300L * 1024L * 1024L
        const val SIZE_LABEL = "about 490 MB"

        fun isGgufModel(file: File): Boolean {
            if (!file.isFile || file.length() < MIN_BYTES) return false
            val header = ByteArray(8)
            return try {
                file.inputStream().use { input ->
                    if (input.read(header) != 8) return false
                }
                header[0] == 'G'.code.toByte() &&
                    header[1] == 'G'.code.toByte() &&
                    header[2] == 'U'.code.toByte() &&
                    header[3] == 'F'.code.toByte() &&
                    ggufVersion(header) in 2..6
            } catch (_: IOException) {
                false
            }
        }

        private fun ggufVersion(header: ByteArray): Int =
            (header[4].toInt() and 0xFF) or
                ((header[5].toInt() and 0xFF) shl 8) or
                ((header[6].toInt() and 0xFF) shl 16) or
                ((header[7].toInt() and 0xFF) shl 24)
    }
}

class ModelStoreException(message: String) : Exception(message)
