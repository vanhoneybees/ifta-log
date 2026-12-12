package com.iftalog.ui.settings

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.iftalog.core.Carrier
import com.iftalog.core.DistanceUnit
import com.iftalog.core.Jurisdictions
import com.iftalog.core.VolumeUnit
import com.iftalog.ui.LogbookViewModel
import com.iftalog.ui.components.FormColumn
import com.iftalog.ui.components.JurisdictionDialog
import com.iftalog.ui.components.LoadingBox
import com.iftalog.ui.components.SectionLabel
import com.iftalog.ui.shareUri

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(vm: LogbookViewModel) {
    val carrier = vm.carrier.collectAsStateWithLifecycle().value
    var name by remember { mutableStateOf<String?>(null) }
    var license by remember { mutableStateOf<String?>(null) }
    var base by remember { mutableStateOf<String?>(null) }
    var distance by remember { mutableStateOf<DistanceUnit?>(null) }
    var volume by remember { mutableStateOf<VolumeUnit?>(null) }
    var picking by remember { mutableStateOf(false) }
    var pendingImport by remember { mutableStateOf<Uri?>(null) }
    val context = LocalContext.current
    val opener = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        pendingImport = uri
    }
    if (carrier == null) {
        LoadingBox()
        return
    }
    val shownName = name ?: carrier.name
    val shownLicense = license ?: carrier.iftaLicense
    val shownBase = base ?: carrier.baseJurisdiction
    val shownDistance = distance ?: carrier.distanceUnit
    val shownVolume = volume ?: carrier.volumeUnit

    fun draft() = Carrier(shownName.trim(), shownLicense.trim(), shownBase, shownDistance, shownVolume)

    FormColumn {
        Text("These records stay on this phone. Nothing is uploaded.", color = MaterialTheme.colorScheme.onSurfaceVariant)
        OutlinedTextField(
            value = shownName,
            onValueChange = { name = it },
            label = { Text("Purchaser / carrier name") },
            modifier = Modifier.fillMaxWidth(),
            singleLine = true,
        )
        OutlinedTextField(
            value = shownLicense,
            onValueChange = { license = it },
            label = { Text("IFTA license") },
            modifier = Modifier.fillMaxWidth(),
            singleLine = true,
        )
        OutlinedButton(onClick = { picking = true }, modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp)) {
            Text(
                shownBase.ifBlank { "Base jurisdiction" }.let { code ->
                    Jurisdictions.find(code)?.let { "${it.name} (${it.code})" } ?: code
                },
            )
        }
        SectionLabel("What you type at the pump")
        Text("The quarter worksheet still uses miles and US gallons.", color = MaterialTheme.colorScheme.onSurfaceVariant)
        androidx.compose.foundation.layout.Row(horizontalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(8.dp)) {
            FilterChip(shownDistance == DistanceUnit.MILES, { distance = DistanceUnit.MILES }, { Text("Miles") })
            FilterChip(shownDistance == DistanceUnit.KILOMETERS, { distance = DistanceUnit.KILOMETERS }, { Text("Kilometers") })
        }
        androidx.compose.foundation.layout.Row(horizontalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(8.dp)) {
            FilterChip(shownVolume == VolumeUnit.GALLONS, { volume = VolumeUnit.GALLONS }, { Text("Gallons") })
            FilterChip(shownVolume == VolumeUnit.LITERS, { volume = VolumeUnit.LITERS }, { Text("Liters") })
        }
        Button(onClick = { vm.saveCarrier(draft()) }, modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp)) {
            Text("Save settings")
        }
        SectionLabel("Backup")
        Text("A backup is a zip of the logbook and the photos. Keep copies for four years. Importing replaces everything on this device.", color = MaterialTheme.colorScheme.onSurfaceVariant)
        OutlinedButton(
            onClick = {
                vm.exportBackup { uri -> shareUri(context, uri, "application/zip", "IFTA Log backup") }
            },
            modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp),
        ) { Text("Export backup") }
        OutlinedButton(
            onClick = { opener.launch(arrayOf("application/zip", "application/octet-stream")) },
            modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp),
        ) { Text("Import backup") }
        SectionLabel("About")
        Text("IFTA Log stores fuel purchases and distance records for the International Fuel Tax Agreement. Photograph the pump, the odometer, and the receipt. Enter the miles you drove in each state on a trip. The quarter screen rounds miles and gallons the way the return does.")
        Text("Tax rates change every quarter. Enter them from the IFTA rate sheet. This app does not file your return and is not affiliated with IFTA, Inc.")
        Text("Keep the records for four years from the due date or the filing date, whichever is later. The app does not delete them for you. Diesel exhaust fluid is not a fuel on the return.")
    }
    if (picking) {
        JurisdictionDialog(
            recent = listOf(shownBase),
            onPick = { base = it; picking = false },
            onDismiss = { picking = false },
        )
    }
    pendingImport?.let { uri ->
        AlertDialog(
            onDismissRequest = { pendingImport = null },
            title = { Text("Replace this logbook?") },
            text = { Text("Importing replaces the trucks, fuel stops, trips, rates, and photos stored on this device.") },
            confirmButton = {
                TextButton(onClick = {
                    vm.importBackup(uri)
                    pendingImport = null
                }) { Text("Replace") }
            },
            dismissButton = { TextButton(onClick = { pendingImport = null }) { Text("Cancel") } },
        )
    }
}
