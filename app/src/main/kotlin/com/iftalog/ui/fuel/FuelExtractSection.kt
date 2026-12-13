package com.iftalog.ui.fuel

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import com.iftalog.IftaApp
import com.iftalog.core.ExtractedFuel
import com.iftalog.core.hasAnyField
import com.iftalog.ui.components.SectionLabel
import java.io.File
import java.util.Locale
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.launch

@Composable
fun FuelExtractSection(
    pump: String,
    odometer: String,
    receipt: String,
    photoFile: (String) -> File,
    onApply: (ExtractedFuel) -> Unit,
) {
    val assist = (LocalContext.current.applicationContext as IftaApp).fuelAssist
    val scope = rememberCoroutineScope()
    var extracting by remember { mutableStateOf(false) }
    var downloading by remember { mutableStateOf(false) }
    var modelReady by remember { mutableStateOf(assist.modelReady()) }
    var note by rememberSaveable { mutableStateOf("") }
    var ocrText by rememberSaveable { mutableStateOf("") }
    var progress by remember { mutableStateOf("") }
    val anyPhoto = pump.isNotBlank() || odometer.isNotBlank() || receipt.isNotBlank()

    LaunchedEffect(Unit) {
        assist.installBundledModel()
        modelReady = assist.modelReady()
    }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            downloading = true
            note = try {
                assist.importModel(uri)
                "Model saved on this phone. Extraction stays offline."
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Throwable) {
                error.message ?: "Couldn't copy that model file."
            }
            modelReady = assist.modelReady()
            downloading = false
        }
    }

    Column(verticalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.fillMaxWidth()) {
        SectionLabel("Read the photos")
        Text(
            "Reads the pump, odometer, and receipt on this phone. You can change every field before you save.",
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Button(
            onClick = {
                extracting = true
                note = ""
                scope.launch {
                    try {
                        val draft = assist.extract(
                            pump = pump.ifBlank { null }?.let(photoFile),
                            odometer = odometer.ifBlank { null }?.let(photoFile),
                            receipt = receipt.ifBlank { null }?.let(photoFile),
                        )
                        ocrText = draft.ocrText
                        note = draft.note
                        if (draft.fields.hasAnyField()) onApply(draft.fields)
                    } catch (cancelled: CancellationException) {
                        throw cancelled
                    } catch (error: Throwable) {
                        note = error.message ?: "Couldn't read those photos."
                    } finally {
                        extracting = false
                    }
                }
            },
            enabled = anyPhoto && !extracting && !downloading,
            modifier = Modifier.fillMaxWidth().height(56.dp),
        ) {
            Text(if (extracting) "Reading photos…" else "Extract & Autofill")
        }
        if (!anyPhoto) {
            Text(
                "Add a pump, odometer, or receipt photo first.",
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        if (note.isNotBlank()) Text(note)
        if (modelReady) {
            Text("On-device model is saved on this phone. Reading stays offline.")
            TextButton(
                onClick = { picker.launch(arrayOf("*/*")) },
                enabled = !extracting && !downloading,
                modifier = Modifier.fillMaxWidth(),
            ) { Text("Replace the model file") }
        } else {
            Text(
                "No on-device model yet, so Extract uses the text rules. The model is Gemma 3 1B INT4, about 557 MB, and is not inside the app. A Gemma 3 270M .litertlm file works too if you already have one.",
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            OutlinedButton(
                onClick = {
                    downloading = true
                    progress = "Starting download…"
                    scope.launch {
                        note = try {
                            assist.downloadModel { read, total ->
                                progress = if (total != null && total > 0L) {
                                    "Downloaded ${megabytes(read)} of ${megabytes(total)}"
                                } else {
                                    "Downloaded ${megabytes(read)}"
                                }
                            }
                            "Model saved on this phone. Extraction stays offline."
                        } catch (cancelled: CancellationException) {
                            throw cancelled
                        } catch (error: Throwable) {
                            error.message ?: "Couldn't download the model."
                        }
                        modelReady = assist.modelReady()
                        downloading = false
                        progress = ""
                    }
                },
                enabled = !extracting && !downloading,
                modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp),
            ) {
                Text(if (downloading && progress.isNotBlank()) progress else "Download on-device model")
            }
            OutlinedButton(
                onClick = { picker.launch(arrayOf("*/*")) },
                enabled = !extracting && !downloading,
                modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp),
            ) { Text("Choose a model file on this device") }
        }
        if (ocrText.isNotBlank()) {
            SectionLabel("Text from the photos")
            Text(
                "This is what was read. Type any field the fill missed.",
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Text(
                ocrText,
                fontFamily = FontFamily.Monospace,
                style = MaterialTheme.typography.bodyMedium,
            )
        }
    }
}

private fun megabytes(bytes: Long): String =
    "%.0f MB".format(Locale.US, bytes / (1024.0 * 1024.0))
