package com.iftalog.ui.fuel

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.material3.Button
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.ui.Alignment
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
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import com.iftalog.IftaApp
import com.iftalog.core.ExtractedFuel
import com.iftalog.core.OdometerCandidate
import com.iftalog.core.hasAnyField
import com.iftalog.extract.ReaderOption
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
    var downloadingId by remember { mutableStateOf<String?>(null) }
    var copying by remember { mutableStateOf(false) }
    var readers by remember { mutableStateOf(assist.readers()) }
    val modelSupported = remember { assist.modelSupported() }
    var note by rememberSaveable { mutableStateOf("") }
    var ocrText by rememberSaveable { mutableStateOf("") }
    var showOcr by rememberSaveable { mutableStateOf(false) }
    var showModels by rememberSaveable { mutableStateOf(false) }
    var downloadedBytes by remember { mutableLongStateOf(0L) }
    var downloadTotal by remember { mutableStateOf<Long?>(null) }
    val anyPhoto = pump.isNotBlank() || odometer.isNotBlank() || receipt.isNotBlank()
    val downloading = downloadingId != null
    val busy = downloading || copying
    val totalBytes = downloadTotal
    val busyName = readers.firstOrNull { it.id == downloadingId }?.name
    val progressLabel = when {
        !downloading -> ""
        totalBytes != null && totalBytes > 0L ->
            "Downloaded ${megabytes(downloadedBytes)} of ${megabytes(totalBytes)}"
        downloadedBytes > 0L -> "Downloaded ${megabytes(downloadedBytes)}"
        else -> "Starting download…"
    }
    val using = readers.firstOrNull { it.selected }

    fun refreshReaders() {
        readers = assist.readers()
    }

    fun downloadReader(id: String, selectWhenDone: Boolean) {
        if (downloadingId != null || copying || extracting) return
        val name = readers.firstOrNull { it.id == id }?.name ?: "That model"
        val noneSelected = readers.none { it.selected }
        downloadingId = id
        downloadedBytes = 0L
        downloadTotal = null
        showModels = true
        scope.launch {
            try {
                note = try {
                    assist.downloadModel(id, selectWhenDone) { read, total ->
                        downloadedBytes = read
                        downloadTotal = total
                    }
                    if (selectWhenDone || noneSelected) "Using $name." else "$name is saved."
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (error: Throwable) {
                    error.message ?: "Couldn't download the model."
                }
                refreshReaders()
            } finally {
                downloadingId = null
            }
        }
    }

    LaunchedEffect(Unit) {
        assist.installBundledModel()
        refreshReaders()
    }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        if (uri == null || downloadingId != null || copying || extracting) {
            return@rememberLauncherForActivityResult
        }
        copying = true
        scope.launch {
            try {
                note = try {
                    assist.importModel(uri)
                    "Using a GGUF file."
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (error: Throwable) {
                    error.message ?: "Couldn't copy that model file."
                }
                refreshReaders()
            } finally {
                copying = false
            }
        }
    }

    fun chooseFile() {
        if (downloadingId != null || copying || extracting) return
        picker.launch(arrayOf("*/*"))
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
            enabled = anyPhoto && !extracting && !busy,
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
        } else {
            TextButton(
                onClick = { showModels = !showModels },
                enabled = !extracting && !busy,
                modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
            ) {
                Text(if (showModels) "Hide AI models" else "AI model")
            }
            Text(
                if (using == null) {
                    "No AI model selected. Autofill uses the photo text."
                } else {
                    "Using ${using.name}."
                },
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            if (showModels) {
                Text(
                    "Tap a circle to use that model. Download saves one without switching.",
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                readers.forEach { option ->
                    ReaderRow(
                        option = option,
                        enabled = !extracting && !busy,
                        onSelect = {
                            when {
                                option.ready && (downloadingId != null || copying || extracting) -> Unit
                                option.ready -> scope.launch {
                                    assist.selectReader(option.id)
                                    refreshReaders()
                                }
                                option.downloadable -> downloadReader(option.id, selectWhenDone = true)
                                else -> chooseFile()
                            }
                        },
                        onDownload = { downloadReader(option.id, selectWhenDone = false) },
                        onChooseFile = { chooseFile() },
                    )
                }
            }
            if (copying) {
                Text("Copying that file…")
                LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
            } else if (downloading) {
                if (busyName != null && progressLabel.isNotBlank()) {
                    Text("$busyName. $progressLabel")
                }
                if (totalBytes != null && totalBytes > 0L) {
                    LinearProgressIndicator(
                        progress = { (downloadedBytes.toFloat() / totalBytes.toFloat()).coerceIn(0f, 1f) },
                        modifier = Modifier.fillMaxWidth(),
                    )
                } else {
                    LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                }
            }
        }
    }
}

@Composable
private fun ReaderRow(
    option: ReaderOption,
    enabled: Boolean,
    onSelect: () -> Unit,
    onDownload: () -> Unit,
    onChooseFile: () -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Row(
            modifier = Modifier
                .weight(1f)
                .heightIn(min = 48.dp)
                .selectable(
                    selected = option.selected,
                    enabled = enabled,
                    role = Role.RadioButton,
                    onClick = onSelect,
                ),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            RadioButton(
                selected = option.selected,
                onClick = null,
                enabled = enabled,
            )
            Column {
                Text(option.name)
                Text(
                    option.detail,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    style = MaterialTheme.typography.bodySmall,
                )
            }
        }
        if (!option.ready && option.downloadable) {
            TextButton(onClick = onDownload, enabled = enabled) { Text("Download") }
        } else if (!option.downloadable) {
            TextButton(onClick = onChooseFile, enabled = enabled) { Text("Choose") }
        }
    }
}

private fun megabytes(bytes: Long): String =
    "%.0f MB".format(Locale.US, bytes / (1024.0 * 1024.0))
