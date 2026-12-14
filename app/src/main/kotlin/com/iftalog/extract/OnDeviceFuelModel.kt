package com.iftalog.extract

import dev.ffmpegkit.llama.Llama
import dev.ffmpegkit.llama.LlamaConfig
import dev.ffmpegkit.llama.LlamaModel
import java.util.concurrent.Executors
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout

/**
 * One llama.cpp model for the process, used from a single background thread.
 * CPU only. The GGUF file is Qwen2.5-0.5B-Instruct, and its chat template comes
 * from the file. The model is closed after a failure so the next attempt loads it again.
 * The native library is not loaded until the first completion, so a missing
 * library falls back to the text rules instead of crashing the app at startup.
 */
class OnDeviceFuelModel {
    private val executor = Executors.newSingleThreadExecutor { runnable ->
        Thread(runnable, "ifta-fuel-model").apply { isDaemon = true }
    }
    private val dispatcher: CoroutineDispatcher = executor.asCoroutineDispatcher()
    private val mutex = Mutex()
    private var model: LlamaModel? = null
    private var loadedPath: String? = null

    suspend fun complete(modelPath: String, prompt: String): String = mutex.withLock {
        withContext(dispatcher) {
            try {
                val ready = ensureModel(modelPath)
                withTimeout(45_000) {
                    Llama.complete(
                        model = ready,
                        prompt = prompt,
                        systemPrompt = SYSTEM_PROMPT,
                        maxTokens = 480,
                    ).text
                }
            } catch (timeout: kotlinx.coroutines.TimeoutCancellationException) {
                releaseModel()
                throw ModelRunException("The on-device model took too long.", timeout)
            } catch (cancelled: CancellationException) {
                releaseModel()
                throw cancelled
            } catch (failure: ModelRunException) {
                throw failure
            } catch (error: Throwable) {
                releaseModel()
                throw ModelRunException(error.message ?: "The on-device model couldn't run.", error)
            }
        }
    }

    suspend fun unload() {
        mutex.withLock {
            withContext(dispatcher) { releaseModel() }
        }
    }

    private suspend fun ensureModel(modelPath: String): LlamaModel {
        val current = model
        if (current != null && current.isLoaded && loadedPath == modelPath) return current
        releaseModel()
        val created = Llama.loadModel(modelPath, CONFIG)
        model = created
        loadedPath = modelPath
        return created
    }

    private fun releaseModel() {
        val current = model ?: return
        model = null
        loadedPath = null
        runCatching { Llama.releaseModel(current) }
    }

    companion object {
        private const val SYSTEM_PROMPT =
            "You extract fuel-stop fields from OCR text. Reply with one JSON object and no other text."

        private val CONFIG = LlamaConfig(
            contextSize = 3_072,
            threads = Runtime.getRuntime().availableProcessors().coerceIn(2, 4),
            gpuLayers = 0,
            temperature = 0f,
            topP = 1f,
            topK = 1,
            seed = 1,
        )
    }
}

class ModelRunException(message: String, cause: Throwable? = null) : Exception(message, cause)
