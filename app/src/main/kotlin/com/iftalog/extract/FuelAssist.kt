package com.iftalog.extract

import android.app.Application
import android.net.Uri
import com.iftalog.core.ExtractedFuel
import com.iftalog.core.OdometerCandidate
import com.iftalog.core.extractFuelByRules
import com.iftalog.core.fillGapsFrom
import com.iftalog.core.fuelExtractionPrompt
import com.iftalog.core.hasAnyField
import com.iftalog.core.parseFuelModelJson
import com.iftalog.core.plainDecimal
import com.iftalog.core.withLargerOdometer
import java.io.File
import kotlin.coroutines.cancellation.CancellationException

data class AutofillDraft(
    val fields: ExtractedFuel,
    val ocrText: String,
    val note: String,
    val odometerChoices: List<OdometerCandidate> = emptyList(),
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

    fun readers(): List<ReaderOption> = store.readers()

    suspend fun installBundledModel() = store.installBundledModel()

    /** Switches the one reader Autofill loads. Other saved files stay on disk. */
    suspend fun selectReader(id: String) {
        val previous = store.modelFile()?.absolutePath
        if (!store.select(id)) return
        if (store.modelFile()?.absolutePath != previous) model.unload()
    }

    suspend fun downloadModel(
        id: String,
        selectWhenDone: Boolean,
        onProgress: (Long, Long?) -> Unit,
    ) {
        val previous = store.modelFile()?.absolutePath
        val replacing = store.readers().any { it.id == id && it.selected }
        store.download(id, selectWhenDone, onProgress)
        if (replacing || store.modelFile()?.absolutePath != previous) model.unload()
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
            val why = problems.joinToString(" ").ifBlank { "Couldn't read these photos." }
            return AutofillDraft(ExtractedFuel(), ocrText, "$why Enter this stop yourself.")
        }
        val odometerText = odometerRead.parseText
        val rules = extractFuelByRules(pumpRead.text, odometerText, receiptRead.text)
        if (!store.deviceSupportsModel()) {
            return draft(rules, ocrText, odometerText) {
                note(rules, modelMissing = false, problem = "This phone can't use the offline reader.")
            }
        }
        val modelPath = store.modelFile()?.absolutePath
        val modelName = store.selectedName()
        if (modelPath == null) {
            return draft(rules, ocrText, odometerText) {
                note(rules, modelMissing = true, problem = null)
            }
        }
        var failure: String? = null
        val parsed = try {
            val reply = model.complete(
                modelPath,
                fuelExtractionPrompt(pumpRead.text, odometerText, receiptRead.text),
            )
            parseFuelModelJson(reply)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Throwable) {
            failure = error.message ?: "The reader failed."
            null
        }
        if (parsed == null || !parsed.hasAnyField()) {
            return draft(rules, ocrText, odometerText) {
                note(
                    rules,
                    modelMissing = false,
                    problem = failure ?: "The reader didn't find the fields.",
                )
            }
        }
        val merged = parsed.fillGapsFrom(rules)
        val name = modelName ?: "the reader"
        return draft(merged, ocrText, odometerText) { resolved ->
            val mixed = resolved != parsed
            if (mixed) {
                "Filled with $name. A few gaps came from the photo text.${priceSentence(resolved)} Check it before you save."
            } else {
                "Filled with $name.${priceSentence(resolved)} Check it before you save."
            }
        }
    }

    private fun draft(
        fields: ExtractedFuel,
        ocrText: String,
        odometerText: String,
        noteFor: (ExtractedFuel) -> String,
    ): AutofillDraft {
        val resolution = fields.withLargerOdometer(odometerText)
        val note = noteFor(resolution.fields)
        val full = if (resolution.candidates.isEmpty()) {
            note
        } else {
            "$note More than one odometer number. Pick the main one."
        }
        return AutofillDraft(
            fields = resolution.fields,
            ocrText = ocrText,
            note = full,
            odometerChoices = resolution.candidates,
        )
    }

    private suspend fun readPhoto(label: String, file: File?): PhotoRead {
        if (file == null) return PhotoRead("", null)
        if (!file.isFile || file.length() == 0L) {
            return PhotoRead("", "$label photo is missing.")
        }
        return try {
            if (label == "Odometer") {
                val read = ocr.readOdometer(file)
                PhotoRead(read.displayText, null, read.parseText)
            } else {
                PhotoRead(ocr.read(file).trim(), null)
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Throwable) {
            PhotoRead("", "Couldn't read the $label photo.")
        }
    }

    private fun note(fields: ExtractedFuel, modelMissing: Boolean, problem: String?): String {
        val lead = when {
            modelMissing -> "Filled from the photo text."
            problem != null -> "Filled from the photo text. $problem"
            else -> "Filled from the photo text."
        }
        val tail = if (fields.hasAnyField()) {
            " Check it before you save."
        } else {
            " No fuel info found. Check the photo text, then fill what's missing."
        }
        return lead + priceSentence(fields) + tail
    }

    private fun priceSentence(fields: ExtractedFuel): String {
        val price = fields.pricePerGallon ?: return ""
        return " Price ${plainDecimal(price, 3)} per gallon."
    }

    private data class PhotoRead(
        val text: String,
        val problem: String?,
        val parseText: String = text,
    )
}
