package com.iftalog.ui.garage

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.iftalog.core.FuelType
import com.iftalog.core.Vehicle
import com.iftalog.ui.LogbookViewModel
import com.iftalog.ui.components.FormColumn
import com.iftalog.ui.components.LoadingBox
import com.iftalog.ui.components.rememberDismissKeyboard
import java.util.UUID

@Composable
fun GarageScreen(vm: LogbookViewModel) {
    val vehicles = vm.vehicles.collectAsStateWithLifecycle().value
    var editing by remember { mutableStateOf<Vehicle?>(null) }
    var creating by remember { mutableStateOf(false) }
    if (vehicles == null) {
        LoadingBox()
        return
    }
    FormColumn {
        Text("The unit number is saved with each fuel stop.", color = MaterialTheme.colorScheme.onSurfaceVariant)
        if (vehicles.isEmpty()) {
            Text("Add the truck you fuel.")
        }
        vehicles.forEach { vehicle ->
            Column(Modifier.fillMaxWidth().heightIn(min = 64.dp), verticalArrangement = Arrangement.Center) {
                Text("Unit ${vehicle.unitNumber}", style = MaterialTheme.typography.titleMedium)
                val details = listOf(vehicle.fuelType.label, vehicle.plate, vehicle.vin)
                    .filter { it.isNotBlank() }
                    .joinToString(" · ")
                if (details.isNotBlank()) Text(details, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Row {
                    TextButton(onClick = { editing = vehicle }) { Text("Edit") }
                    TextButton(onClick = { vm.setVehicleActive(vehicle.id, !vehicle.active) }) {
                        Text(if (vehicle.active) "Deactivate" else "Activate")
                    }
                }
                if (!vehicle.active) Text("Inactive", color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        Button(onClick = { creating = true }, modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp)) {
            Text("Add a truck")
        }
    }
    if (creating || editing != null) {
        VehicleDialog(
            initial = editing,
            onDismiss = { creating = false; editing = null },
            onSave = { vehicle ->
                vm.saveVehicle(vehicle) { message ->
                    if (message == null) {
                        creating = false
                        editing = null
                    }
                }
            },
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun VehicleDialog(initial: Vehicle?, onDismiss: () -> Unit, onSave: (Vehicle) -> Unit) {
    var unit by remember { mutableStateOf(initial?.unitNumber.orEmpty()) }
    var vin by remember { mutableStateOf(initial?.vin.orEmpty()) }
    var plate by remember { mutableStateOf(initial?.plate.orEmpty()) }
    var fleet by remember { mutableStateOf(initial?.fleetNumber.orEmpty()) }
    var fuelName by remember { mutableStateOf((initial?.fuelType ?: FuelType.SPECIAL_DIESEL).name) }
    var error by remember { mutableStateOf("") }
    val dismissKeyboard = rememberDismissKeyboard()
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (initial == null) "Add a truck" else "Edit unit ${initial.unitNumber}") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(unit, { unit = it }, label = { Text("Unit number") }, singleLine = true)
                OutlinedTextField(plate, { plate = it }, label = { Text("Plate") }, singleLine = true)
                OutlinedTextField(vin, { vin = it }, label = { Text("VIN") }, singleLine = true)
                OutlinedTextField(fleet, { fleet = it }, label = { Text("Fleet number") }, singleLine = true)
                Text("Usual fuel")
                FuelType.entries.chunked(2).forEach { row ->
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        row.forEach { type ->
                            FilterChip(
                                selected = type.name == fuelName,
                                onClick = { fuelName = type.name },
                                label = { Text(type.label.substringBefore(" ")) },
                                modifier = Modifier.weight(1f),
                            )
                        }
                        if (row.size == 1) androidx.compose.foundation.layout.Spacer(Modifier.weight(1f))
                    }
                }
                if (error.isNotBlank()) Text(error, color = MaterialTheme.colorScheme.error)
            }
        },
        confirmButton = {
            TextButton(onClick = {
                dismissKeyboard()
                if (unit.isBlank()) {
                    error = "Enter a unit number."
                    return@TextButton
                }
                onSave(
                    Vehicle(
                        id = initial?.id ?: UUID.randomUUID().toString(),
                        unitNumber = unit,
                        vin = vin,
                        plate = plate,
                        fleetNumber = fleet,
                        fuelType = FuelType.valueOf(fuelName),
                        active = initial?.active ?: true,
                    ),
                )
            }) { Text("Save") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}
