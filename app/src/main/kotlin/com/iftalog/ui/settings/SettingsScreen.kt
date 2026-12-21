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
import com.iftalog.ui.components.rememberDismissKeyboard
import com.iftalog.ui.shareUri

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(vm: LogbookViewModel, onOpenTrucks: () -> Unit) {
    val carrier = vm.carrier.collectAsStateWithLifecycle().value
    var name by remember { mutableStateOf<String?>(null) }
    var license by remember { mutableStateOf<String?>(null) }
    var base by remember { mutableStateOf<String?>(null) }
    var distance by remember { mutableStateOf<DistanceUnit?>(null) }
    var volume by remember { mutableStateOf<VolumeUnit?>(null) }
    var picking by remember { mutableStateOf(false) }
    var pendingImport by remember { mutableStateOf<Uri?>(null) }
    val dismissKeyboard = rememberDismissKeyboard()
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
        Text("Saved on this phone. Nothing is uploaded.", color = MaterialTheme.colorScheme.onSurfaceVariant)
        OutlinedButton(onClick = onOpenTrucks, modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp)) {
            Text("Trucks")
        }
        OutlinedTextField(
            value = shownName,
            onValueChange = { name = it },
            label = { Text("Carrier name") },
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
                shownBase.ifBlank { "Base state" }.let { code ->
                    Jurisdictions.find(code)?.let { "${it.name} (${it.code})" } ?: code
                },
            )
        }
        SectionLabel("Units")
        Text("Used on fuel stops and trips. Quarter totals stay in miles and gallons.", color = MaterialTheme.colorScheme.onSurfaceVariant)
        androidx.compose.foundation.layout.Row(horizontalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(8.dp)) {
            FilterChip(shownDistance == DistanceUnit.MILES, { distance = DistanceUnit.MILES }, { Text("Miles") })
            FilterChip(shownDistance == DistanceUnit.KILOMETERS, { distance = DistanceUnit.KILOMETERS }, { Text("Kilometers") })
        }
        androidx.compose.foundation.layout.Row(horizontalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(8.dp)) {
            FilterChip(shownVolume == VolumeUnit.GALLONS, { volume = VolumeUnit.GALLONS }, { Text("Gallons") })
            FilterChip(shownVolume == VolumeUnit.LITERS, { volume = VolumeUnit.LITERS }, { Text("Liters") })
        }
        Button(
            onClick = {
                dismissKeyboard()
                vm.saveCarrier(draft())
            },
            modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp),
        ) {
            Text("Save settings")
        }
        SectionLabel("Backup")
        Text("A zip of your log and photos. Import replaces everything on this phone.", color = MaterialTheme.colorScheme.onSurfaceVariant)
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
        Text("Photos fill a fuel stop. You enter miles by state. Quarter totals round like the IFTA return.")
        Text("Enter tax rates from the IFTA sheet each quarter. This app doesn't file your return.")
        Text("Your log stays on this phone. Keep it for four years. Don't log DEF.")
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
            text = { Text("This replaces the trucks, fuel, trips, rates, and photos on this phone.") },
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
