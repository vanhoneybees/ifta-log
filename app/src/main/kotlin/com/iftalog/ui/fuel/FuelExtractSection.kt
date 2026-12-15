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
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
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
import com.iftalog.core.OdometerCandidate
import com.iftalog.core.hasAnyField
import com.iftalog.extract.FuelModelStore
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
    onApply: (ExtractedFuel, List<OdometerCandidate>) -> Unit,
) {
    val assist = (LocalContext.current.applicationContext as IftaApp).fuelAssist
    val scope = rememberCoroutineScope()
    var extracting by remember { mutableStateOf(false) }
    var downloading by remember { mutableStateOf(false) }
    var modelReady by remember { mutableStateOf(assist.modelReady()) }
    val modelSupported = remember { assist.modelSupported() }
    var note by rememberSaveable { mutableStateOf("") }
    var ocrText by rememberSaveable { mutableStateOf("") }
    var showOcr by rememberSaveable { mutableStateOf(false) }
    var downloadedBytes by remember { mutableLongStateOf(0L) }
    var downloadTotal by remember { mutableStateOf<Long?>(null) }
    val anyPhoto = pump.isNotBlank() || odometer.isNotBlank() || receipt.isNotBlank()
    val totalBytes = downloadTotal
    val progressLabel = when {
        !downloading -> ""
        totalBytes != null && totalBytes > 0L ->
            "Downloaded ${megabytes(downloadedBytes)} of ${megabytes(totalBytes)}"
        downloadedBytes > 0L -> "Downloaded ${megabytes(downloadedBytes)}"
        else -> "Starting download…"
    }

    LaunchedEffect(Unit) {
        assist.installBundledModel()
        modelReady = assist.modelReady()
    }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            downloading = true
            try {
                note = try {
                    assist.importModel(uri)
                    "Reader saved on this phone."
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (error: Throwable) {
                    error.message ?: "Couldn't copy that model file."
                }
                modelReady = assist.modelReady()
            } finally {
                downloading = false
            }
        }
    }

    Column(verticalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.fillMaxWidth()) {
        SectionLabel("Autofill")
        Text(
            "Fills this stop from your photos. Check it before you save.",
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
                        if (draft.fields.hasAnyField()) onApply(draft.fields, draft.odometerChoices)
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
            Text(if (extracting) "Reading…" else "Autofill")
        }
        if (!anyPhoto) {
            Text(
                "Add a photo first.",
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        if (note.isNotBlank()) Text(note)
        if (ocrText.isNotBlank()) {
            TextButton(
                onClick = { showOcr = !showOcr },
                modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
            ) {
                Text(if (showOcr) "Hide photo text" else "Show photo text")
            }
            if (showOcr) {
                Text(
                    "Text found in the photos.",
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text(
                    ocrText,
                    fontFamily = FontFamily.Monospace,
                    style = MaterialTheme.typography.bodyMedium,
                )
            }
        }
        if (!modelSupported) {
            Text(
                "This phone reads the text in the photos.",
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        } else if (modelReady) {
            Text("Offline reader is on this phone.")
            TextButton(
                onClick = { picker.launch(arrayOf("*/*")) },
                enabled = !extracting && !downloading,
                modifier = Modifier.fillMaxWidth(),
            ) { Text("Replace file") }
        } else {
            Text(
                "Autofill uses the text in your photos. Download a reader once (${FuelModelStore.SIZE_LABEL}) for a closer fill. No account.",
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            OutlinedButton(
                onClick = {
                    downloading = true
                    downloadedBytes = 0L
                    downloadTotal = null
                    scope.launch {
                        try {
                            note = try {
                                assist.downloadModel { read, total ->
                                    downloadedBytes = read
                                    downloadTotal = total
                                }
                                "Reader saved on this phone."
                            } catch (cancelled: CancellationException) {
                                throw cancelled
                            } catch (error: Throwable) {
                                error.message ?: "Couldn't download the model."
                            }
                            modelReady = assist.modelReady()
                        } finally {
                            downloading = false
                        }
                    }
                },
                enabled = !extracting && !downloading,
                modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp),
            ) {
                Text(if (downloading && progressLabel.isNotBlank()) progressLabel else "Download reader")
            }
            if (downloading) {
                if (totalBytes != null && totalBytes > 0L) {
                    LinearProgressIndicator(
                        progress = { (downloadedBytes.toFloat() / totalBytes.toFloat()).coerceIn(0f, 1f) },
                        modifier = Modifier.fillMaxWidth(),
                    )
                } else {
                    LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                }
            }
            OutlinedButton(
                onClick = { picker.launch(arrayOf("*/*")) },
                enabled = !extracting && !downloading,
                modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp),
            ) { Text("Choose a file") }
        }
    }
}

private fun megabytes(bytes: Long): String =
    "%.0f MB".format(Locale.US, bytes / (1024.0 * 1024.0))
