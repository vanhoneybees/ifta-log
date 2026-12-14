package com.iftalog.extract

import android.app.Application
import android.net.Uri
import com.iftalog.core.ExtractedFuel
import com.iftalog.core.extractFuelByRules
import com.iftalog.core.fillGapsFrom
import com.iftalog.core.fuelExtractionPrompt
import com.iftalog.core.hasAnyField
import com.iftalog.core.parseFuelModelJson
import com.iftalog.core.plainDecimal
import java.io.File
import kotlin.coroutines.cancellation.CancellationException

data class AutofillDraft(
    val fields: ExtractedFuel,
    val ocrText: String,
    val note: String,
)

/**
 * Reads the three fuel photos, asks the on-device model for JSON, and fills
 * any hole with the rule parser. The model is skipped when it is missing,
 * the phone cannot run it, it is too slow, or the reply is not valid JSON.
 */
class FuelAssist(app: Application) {
    private val ocr = FuelOcr(app)
    private val store = FuelModelStore(app)
    private val model = OnDeviceFuelModel()

    fun modelReady(): Boolean = store.modelReady()

    fun modelSupported(): Boolean = store.deviceSupportsModel()

    suspend fun installBundledModel() = store.installBundledModel()

    suspend fun downloadModel(onProgress: (Long, Long?) -> Unit) {
        store.download(onProgress)
        model.unload()
    }

    suspend fun importModel(uri: Uri) {
        store.import(uri)
        model.unload()
    }

    suspend fun extract(pump: File?, odometer: File?, receipt: File?): AutofillDraft {
        val pumpRead = readPhoto("Pump", pump)
        val odometerRead = readPhoto("Odometer", odometer)
        val receiptRead = readPhoto("Receipt", receipt)
        val ocrText = buildString {
            appendLine("Pump")
            appendLine(pumpRead.text.ifBlank { "(no text)" })
            appendLine()
            appendLine("Odometer")
            appendLine(odometerRead.text.ifBlank { "(no text)" })
            appendLine()
            appendLine("Receipt")
            appendLine(receiptRead.text.ifBlank { "(no text)" })
        }.trimEnd().take(12_000)
        val problems = listOfNotNull(pumpRead.problem, odometerRead.problem, receiptRead.problem)
        if (pumpRead.text.isBlank() && odometerRead.text.isBlank() && receiptRead.text.isBlank()) {
            val why = problems.joinToString(" ").ifBlank { "No text could be read from the photos." }
            return AutofillDraft(ExtractedFuel(), ocrText, "$why Type the fields from the photos.")
        }
        val rules = extractFuelByRules(pumpRead.text, odometerRead.text, receiptRead.text)
        if (!store.deviceSupportsModel()) {
            return AutofillDraft(
                fields = rules,
                ocrText = ocrText,
                note = note(
                    rules,
                    modelMissing = false,
                    problem = "This phone can't run the on-device model.",
                ),
            )
        }
        val modelPath = store.modelFile()?.absolutePath
        if (modelPath == null) {
            return AutofillDraft(
                fields = rules,
                ocrText = ocrText,
                note = note(rules, modelMissing = true, problem = null),
            )
        }
        var failure: String? = null
        val parsed = try {
            val reply = model.complete(
                modelPath,
                fuelExtractionPrompt(pumpRead.text, odometerRead.text, receiptRead.text),
            )
            parseFuelModelJson(reply)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Throwable) {
            failure = error.message ?: "The on-device model failed."
            null
        }
        if (parsed == null || !parsed.hasAnyField()) {
            return AutofillDraft(
                fields = rules,
                ocrText = ocrText,
                note = note(
                    rules,
                    modelMissing = false,
                    problem = failure ?: "The on-device model didn't return usable fields.",
                ),
            )
        }
        val merged = parsed.fillGapsFrom(rules)
        val mixed = merged != parsed
        return AutofillDraft(
            fields = merged,
            ocrText = ocrText,
            note = if (mixed) {
                "Filled by the on-device model. Gaps were filled from the text.${priceSentence(merged)} Check every field before you save."
            } else {
                "Filled by the on-device model.${priceSentence(merged)} Check every field before you save."
            },
        )
    }

    private suspend fun readPhoto(label: String, file: File?): PhotoRead {
        if (file == null) return PhotoRead("", null)
        if (!file.isFile || file.length() == 0L) {
            return PhotoRead("", "$label photo is missing.")
        }
        return try {
            PhotoRead(ocr.read(file).trim(), null)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Throwable) {
            PhotoRead("", "Couldn't read the $label photo.")
        }
    }

    private fun note(fields: ExtractedFuel, modelMissing: Boolean, problem: String?): String {
        val lead = when {
            modelMissing -> "Filled from the text. The on-device model is not on this phone yet."
            problem != null -> "Filled from the text. $problem"
            else -> "Filled from the text."
        }
        val tail = if (fields.hasAnyField()) {
            " Check every field before you save."
        } else {
            " No fuel fields were found. Show the text from the photos if you need to type them."
        }
        return lead + priceSentence(fields) + tail
    }

    private fun priceSentence(fields: ExtractedFuel): String {
        val price = fields.pricePerGallon ?: return ""
        return " Price per gallon read as ${plainDecimal(price, 3)}."
    }

    private data class PhotoRead(val text: String, val problem: String?)
}
