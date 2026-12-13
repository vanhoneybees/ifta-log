package com.iftalog.extract

import android.content.Context
import com.google.ai.edge.litertlm.Backend
import com.google.ai.edge.litertlm.Contents
import com.google.ai.edge.litertlm.Conversation
import com.google.ai.edge.litertlm.ConversationConfig
import com.google.ai.edge.litertlm.Engine
import com.google.ai.edge.litertlm.EngineConfig
import com.google.ai.edge.litertlm.ResponseFormat
import com.google.ai.edge.litertlm.SamplerConfig
import java.io.File
import java.util.concurrent.Executors
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout

/**
 * One LiteRT-LM engine for the process, owned by a single background thread.
 * CPU only: the Gemma 3 1B INT4 `.litertlm` file runs there without OpenCL.
 * The engine is closed once, and it is not closed when [Engine.initialize] throws.
 */
class OnDeviceFuelModel(context: Context) {
    private val executor = Executors.newSingleThreadExecutor { runnable ->
        Thread(runnable, "ifta-fuel-model").apply { isDaemon = true }
    }
    private val dispatcher: CoroutineDispatcher = executor.asCoroutineDispatcher()
    private val mutex = Mutex()
    private val cacheDir: String = File(context.cacheDir, "llm").apply { mkdirs() }.absolutePath
    private var engine: Engine? = null
    private var loadedPath: String? = null

    suspend fun complete(modelPath: String, prompt: String): String = mutex.withLock {
        withContext(dispatcher) {
            try {
                val ready = ensureEngine(modelPath)
                try {
                    runConversation(ready, prompt, constrained = true)
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (_: Throwable) {
                    runConversation(ready, prompt, constrained = false)
                }
            } catch (timeout: kotlinx.coroutines.TimeoutCancellationException) {
                releaseEngine()
                throw ModelRunException("The on-device model took too long.", timeout)
            } catch (cancelled: CancellationException) {
                releaseEngine()
                throw cancelled
            } catch (failure: ModelRunException) {
                throw failure
            } catch (error: Throwable) {
                releaseEngine()
                throw ModelRunException(error.message ?: "The on-device model couldn't run.", error)
            }
        }
    }

    suspend fun unload() {
        mutex.withLock {
            withContext(dispatcher) { releaseEngine() }
        }
    }

    private fun ensureEngine(modelPath: String): Engine {
        val current = engine
        if (current != null && loadedPath == modelPath) return current
        releaseEngine()
        val created = Engine(
            EngineConfig(
                modelPath = modelPath,
                backend = Backend.CPU(),
                cacheDir = cacheDir,
            ),
        )
        // Do not close [created] if initialize throws. A failed engine is not stored.
        created.initialize()
        engine = created
        loadedPath = modelPath
        return created
    }

    private suspend fun runConversation(ready: Engine, prompt: String, constrained: Boolean): String {
        val config = if (constrained) constrainedConfig else plainConfig
        val conversation = ready.createConversation(config)
        try {
            val text = StringBuilder()
            withTimeout(45_000) {
                val replies = if (constrained) {
                    conversation.sendMessageAsync(
                        text = prompt,
                        maxOutputToken = 480,
                        responseFormat = fuelSchema(),
                    )
                } else {
                    conversation.sendMessageAsync(text = prompt, maxOutputToken = 480)
                }
                replies.collect { message -> text.append(message.toString()) }
            }
            return text.toString()
        } catch (error: Throwable) {
            cancelQuietly(conversation)
            throw error
        } finally {
            closeQuietly(conversation)
        }
    }

    private fun releaseEngine() {
        val current = engine ?: return
        engine = null
        loadedPath = null
        runCatching { current.close() }
    }

    private fun cancelQuietly(conversation: Conversation) {
        if (!conversation.isAlive) return
        runCatching { conversation.cancelProcess() }
    }

    private fun closeQuietly(conversation: Conversation) {
        if (!conversation.isAlive) return
        runCatching { conversation.close() }
    }

    companion object {
        private val plainConfig = ConversationConfig(
            systemInstruction = Contents.of(
                "You extract fuel-stop fields from OCR text. Reply with one JSON object and no other text.",
            ),
            samplerConfig = SamplerConfig(topK = 1, topP = 1.0, temperature = 0.0),
            maxOutputToken = 480,
        )
        private val constrainedConfig = ConversationConfig(
            systemInstruction = plainConfig.systemInstruction,
            samplerConfig = plainConfig.samplerConfig,
            maxOutputToken = 480,
            enableResponseFormat = true,
        )

        private val schemaText = """
            {
              "type": "object",
              "additionalProperties": false,
              "properties": {
                "gallons": {"type": ["number", "null"]},
                "pricePerGallon": {"type": ["number", "null"]},
                "totalCost": {"type": ["number", "null"]},
                "odometer": {"type": ["number", "null"]},
                "odometerUnit": {"type": ["string", "null"]},
                "jurisdiction": {"type": ["string", "null"]},
                "date": {"type": ["string", "null"]},
                "time": {"type": ["string", "null"]},
                "sellerName": {"type": ["string", "null"]},
                "sellerStreet": {"type": ["string", "null"]},
                "sellerCity": {"type": ["string", "null"]},
                "sellerPostal": {"type": ["string", "null"]},
                "fuelType": {"type": ["string", "null"]}
              }
            }
        """.trimIndent()

        private fun fuelSchema(): ResponseFormat = ResponseFormat.json(schemaText)
    }
}

class ModelRunException(message: String, cause: Throwable? = null) : Exception(message, cause)
