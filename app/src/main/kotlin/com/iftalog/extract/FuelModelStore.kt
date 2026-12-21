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
 * One row in the AI model list. Several files can be saved. [selected] is the
 * only reader Autofill will load.
 */
data class ReaderOption(
    val id: String,
    val name: String,
    val detail: String,
    val ready: Boolean,
    val selected: Boolean,
    val downloadable: Boolean,
)

/**
 * On-device weights are not shipped in the APK. Each catalog reader is one
 * public Q4_K_M GGUF. llama.cpp loads the selected file from a path.
 *
 * A file stays in app storage after download. The selected id is remembered.
 * A phone that already has the Qwen file keeps that file and that selection.
 * A picked GGUF is stored on its own and does not replace the others.
 *
 * Downloads send no token and do not ask for an account. After a file is
 * cached, extraction does not use the network.
 *
 * A phone that already saved the old Gemma weights drops that file. This runtime
 * cannot read it.
 */
class FuelModelStore(private val context: Context) {
    fun readers(): List<ReaderOption> {
        adoptSavedQwen()
        val selected = selectedId()
        return SPECS.map { spec ->
            val ready = isGgufModel(fileFor(spec))
            val detail = if (spec.url == null) {
                if (ready) "On this phone" else "Pick a .gguf you already have"
            } else {
                val place = if (ready) "on this phone" else "not on this phone"
                "${spec.sizeLabel} · $place"
            }
            ReaderOption(
                id = spec.id,
                name = spec.name,
                detail = detail,
                ready = ready,
                selected = spec.id == selected && ready,
                downloadable = spec.url != null,
            )
        }
    }

    fun modelReady(): Boolean = modelFile() != null

    fun modelFile(): File? {
        adoptSavedQwen()
        val spec = selectedSpec() ?: return null
        return fileFor(spec).takeIf(::isGgufModel)
    }

    fun selectedName(): String? = readers().firstOrNull { it.selected }?.name

    /** The bundled llama.cpp runtime is arm64-v8a. Other ABIs keep the text rules. */
    fun deviceSupportsModel(): Boolean =
        Build.SUPPORTED_ABIS.any { it.equals("arm64-v8a", ignoreCase = true) }

    /** True when the selected reader changed to a file that is already saved. */
    fun select(id: String): Boolean {
        val spec = spec(id) ?: return false
        if (!isGgufModel(fileFor(spec))) return false
        val previous = selectedId()
        prefs().edit().putString(KEY_SELECTED, id).apply()
        return previous != id
    }

    suspend fun installBundledModel() = withContext(Dispatchers.IO) {
        forgetLegacyGemma()
        for (spec in SPECS) {
            val asset = spec.assetPath ?: continue
            val dest = fileFor(spec)
            if (isGgufModel(dest)) continue
            val partial = partialFile(spec)
            try {
                context.assets.open(asset).use { input ->
                    dest.parentFile?.mkdirs()
                    partial.outputStream().use { output -> input.copyTo(output) }
                }
                commit(partial, dest)
            } catch (_: IOException) {
                partial.delete()
            }
        }
        adoptSavedQwen()
    }

    suspend fun download(
        id: String,
        selectWhenDone: Boolean,
        onProgress: (Long, Long?) -> Unit,
    ) = withContext(Dispatchers.IO) {
        forgetLegacyGemma()
        val spec = spec(id) ?: throw ModelStoreException("That reader isn't in the list.")
        val url = spec.url ?: throw ModelStoreException("Choose a file for that one.")
        val dest = fileFor(spec)
        val partial = partialFile(spec)
        dest.parentFile?.mkdirs()
        if (partial.exists()) partial.delete()
        val connection = (URL(url).openConnection() as HttpURLConnection).apply {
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
                    "The reader isn't available to download yet. Choose a file, or try again later.",
                )
            }
            if (code == HttpURLConnection.HTTP_UNAUTHORIZED || code == HttpURLConnection.HTTP_FORBIDDEN) {
                throw ModelStoreException(
                    "Download was refused ($code). The link has to be a direct file, with no sign-in.",
                )
            }
            if (code !in 200..299) {
                throw ModelStoreException("Download failed ($code).")
            }
            val protocol = connection.url.protocol.orEmpty()
            if (!protocol.equals("https", ignoreCase = true)) {
                throw ModelStoreException("Download wasn't secure. Nothing was saved.")
            }
            val total = connection.contentLengthLong.takeIf { it > 0L }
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
                throw ModelStoreException("That download wasn't a reader file.")
            }
            committed = true
            val keepCurrent = selectedSpec()?.let { isGgufModel(fileFor(it)) } == true
            if (selectWhenDone || !keepCurrent) {
                prefs().edit().putString(KEY_SELECTED, spec.id).apply()
            }
        } catch (error: Throwable) {
            if (!committed) partial.delete()
            throw error
        } finally {
            connection.disconnect()
        }
    }

    suspend fun import(uri: Uri) = withContext(Dispatchers.IO) {
        forgetLegacyGemma()
        val spec = spec(ID_FILE) ?: return@withContext
        val dest = fileFor(spec)
        val partial = partialFile(spec)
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
                    "That isn't a reader file. Choose a .gguf file.",
                )
            }
            committed = true
            prefs().edit().putString(KEY_SELECTED, spec.id).apply()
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
            throw ModelStoreException("Couldn't replace the saved reader.")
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

    /** A Qwen file from the single-reader build stays selected until the user picks another. */
    private fun adoptSavedQwen() {
        if (prefs().contains(KEY_SELECTED)) return
        val qwen = spec(ID_QWEN) ?: return
        if (!isGgufModel(fileFor(qwen))) return
        prefs().edit().putString(KEY_SELECTED, ID_QWEN).apply()
    }

    private fun selectedId(): String? = prefs().getString(KEY_SELECTED, null)

    private fun selectedSpec(): ReaderSpec? {
        val id = selectedId() ?: return null
        return spec(id)
    }

    private fun spec(id: String): ReaderSpec? = SPECS.firstOrNull { it.id == id }

    private fun fileFor(spec: ReaderSpec): File = File(context.filesDir, "models/${spec.fileName}")

    private fun partialFile(spec: ReaderSpec): File =
        File(context.filesDir, "models/${spec.fileName}.partial")

    private fun prefs() = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    private data class ReaderSpec(
        val id: String,
        val name: String,
        val sizeLabel: String,
        val fileName: String,
        val assetPath: String?,
        val url: String?,
    )

    companion object {
        private const val PREFS = "fuel_reader"
        private const val KEY_SELECTED = "selected"
        private const val ID_QWEN = "qwen2.5-0.5b"
        private const val ID_FILE = "gguf-file"

        private val SPECS = listOf(
            ReaderSpec(
                id = "smollm2-360m",
                name = "SmolLM2 360M Instruct",
                sizeLabel = "about 260 MB",
                fileName = "smollm2-360m-instruct-q4_k_m.gguf",
                assetPath = "models/smollm2-360m-instruct-q4_k_m.gguf",
                url = "https://huggingface.co/bartowski/SmolLM2-360M-Instruct-GGUF/resolve/main/SmolLM2-360M-Instruct-Q4_K_M.gguf",
            ),
            ReaderSpec(
                id = ID_QWEN,
                name = "Qwen2.5 0.5B Instruct",
                sizeLabel = "about 380 MB",
                fileName = "qwen2.5-0.5b-instruct-q4_k_m.gguf",
                assetPath = "models/qwen2.5-0.5b-instruct-q4_k_m.gguf",
                url = "https://huggingface.co/bartowski/Qwen2.5-0.5B-Instruct-GGUF/resolve/main/Qwen2.5-0.5B-Instruct-Q4_K_M.gguf",
            ),
            ReaderSpec(
                id = "smollm2-135m",
                name = "SmolLM2 135M Instruct",
                sizeLabel = "about 100 MB",
                fileName = "smollm2-135m-instruct-q4_k_m.gguf",
                assetPath = "models/smollm2-135m-instruct-q4_k_m.gguf",
                url = "https://huggingface.co/bartowski/SmolLM2-135M-Instruct-GGUF/resolve/main/SmolLM2-135M-Instruct-Q4_K_M.gguf",
            ),
            ReaderSpec(
                id = ID_FILE,
                name = "A GGUF file",
                sizeLabel = "",
                fileName = "chosen.gguf",
                assetPath = null,
                url = null,
            ),
        )

        /** A GGUF file llama.cpp can open. Size is not part of the check. */
        fun isGgufModel(file: File): Boolean {
            if (!file.isFile) return false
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
