package com.iftalog.ui.trip

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.text.KeyboardOptions
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.iftalog.core.FuelType
import com.iftalog.core.Jurisdictions
import com.iftalog.core.Trip
import com.iftalog.core.TripLeg
import com.iftalog.core.Units
import com.iftalog.core.parseUserDecimal
import com.iftalog.ui.LogbookViewModel
import com.iftalog.ui.components.DateField
import com.iftalog.ui.components.FormColumn
import com.iftalog.ui.components.JurisdictionDialog
import com.iftalog.ui.components.KeepScreenOn
import com.iftalog.ui.components.LoadingBox
import com.iftalog.ui.components.SectionLabel
import com.iftalog.ui.components.rememberDismissKeyboard
import com.iftalog.ui.components.todayIso
import com.iftalog.ui.formatDistance
import com.iftalog.ui.formatEntryNumber
import com.iftalog.ui.formatIsoDate
import java.util.UUID
import kotlin.math.abs

private data class LegDraft(val id: String, val jurisdiction: String, val miles: String, val taxable: Boolean)

@Composable
fun TripListScreen(vm: LogbookViewModel, onOpen: (String) -> Unit, onCreate: () -> Unit) {
    val trips = vm.trips.collectAsStateWithLifecycle().value
    val carrier = vm.carrier.collectAsStateWithLifecycle().value
    if (trips == null || carrier == null) {
        LoadingBox()
        return
    }
    Box(Modifier.fillMaxSize()) {
        LazyColumn(
            contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 12.dp, bottom = 96.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            if (trips.isEmpty()) {
                item {
                    Text(
                        "Where you went, and the miles in each state.",
                        modifier = Modifier.padding(vertical = 12.dp),
                    )
                }
            }
            items(trips, key = { it.id }) { trip ->
                val miles = trip.legs.sumOf { leg -> if (leg.miles > 0) leg.miles else 0.0 }
                Column(
                    Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(16.dp))
                        .clickable { onOpen(trip.id) }
                        .padding(vertical = 10.dp),
                ) {
                    Text(
                        "${trip.originCity.ifBlank { trip.originJurisdiction }} to ${trip.destinationCity.ifBlank { trip.destinationJurisdiction }}",
                        style = MaterialTheme.typography.titleMedium,
                    )
                    Text("${formatIsoDate(trip.startDate)} · Unit ${trip.unitNumber} · ${formatDistance(miles, carrier.distanceUnit)}")
                    Text(trip.route, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
        FloatingActionButton(
            onClick = onCreate,
            modifier = Modifier.align(Alignment.BottomEnd).padding(20.dp),
        ) { Icon(Icons.Filled.Add, contentDescription = "Log a trip") }
    }
}

@Composable
fun TripDetailScreen(tripId: String, vm: LogbookViewModel, onEdit: () -> Unit, onBack: () -> Unit) {
    val trips = vm.trips.collectAsStateWithLifecycle().value
    val carrier = vm.carrier.collectAsStateWithLifecycle().value
    var confirmDelete by remember { mutableStateOf(false) }
    if (trips == null || carrier == null) {
        LoadingBox()
        return
    }
    val trip = trips.firstOrNull { it.id == tripId }
    if (trip == null) {
        FormColumn {
            Text("That trip is no longer on this device.")
            TextButton(onClick = onBack) { Text("Back") }
        }
        return
    }
    val total = trip.legs.sumOf { if (it.miles > 0) it.miles else 0.0 }
    FormColumn {
        Text("${trip.originCity}, ${trip.originJurisdiction}", style = MaterialTheme.typography.headlineMedium)
        Text("to ${trip.destinationCity}, ${trip.destinationJurisdiction}", style = MaterialTheme.typography.titleLarge)
        Text("${formatIsoDate(trip.startDate)} – ${formatIsoDate(trip.endDate)}")
        Text("Unit ${trip.unitNumber} · ${trip.fuelType.label}")
        Text(trip.route)
        trip.beginOdometerMiles?.let { Text("Start ${formatDistance(it, carrier.distanceUnit)}", fontFamily = FontFamily.Monospace) }
        trip.endOdometerMiles?.let { Text("End ${formatDistance(it, carrier.distanceUnit)}", fontFamily = FontFamily.Monospace) }
        SectionLabel("Miles by state")
        trip.legs.forEach { leg ->
            Text(
                "${leg.jurisdiction}  ${formatDistance(leg.miles, carrier.distanceUnit)}" + if (leg.taxable) "" else "  non-taxable",
                fontFamily = FontFamily.Monospace,
            )
        }
        Text("Total ${formatDistance(total, carrier.distanceUnit)}", style = MaterialTheme.typography.titleMedium)
        if (trip.notes.isNotBlank()) Text(trip.notes)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(onClick = onEdit, modifier = Modifier.weight(1f)) { Text("Edit") }
            OutlinedButton(onClick = { confirmDelete = true }, modifier = Modifier.weight(1f)) { Text("Delete") }
        }
    }
    if (confirmDelete) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            title = { Text("Delete this trip?") },
            text = { Text("These miles come off the quarter.") },
            confirmButton = { TextButton(onClick = { vm.deleteTrip(trip) { onBack() } }) { Text("Delete") } },
            dismissButton = { TextButton(onClick = { confirmDelete = false }) { Text("Cancel") } },
        )
    }
}

@Composable
fun TripEditScreen(tripId: String?, vm: LogbookViewModel, onBack: () -> Unit) {
    KeepScreenOn()
    val trips = vm.trips.collectAsStateWithLifecycle().value
    val vehicles = vm.vehicles.collectAsStateWithLifecycle().value
    val carrier = vm.carrier.collectAsStateWithLifecycle().value
    var vehicleId by rememberSaveable { mutableStateOf("") }
    var fuelTypeName by rememberSaveable { mutableStateOf(FuelType.SPECIAL_DIESEL.name) }
    var startDate by rememberSaveable { mutableStateOf(todayIso()) }
    var endDate by rememberSaveable { mutableStateOf(todayIso()) }
    var originCity by rememberSaveable { mutableStateOf("") }
    var originJurisdiction by rememberSaveable { mutableStateOf("") }
    var destinationCity by rememberSaveable { mutableStateOf("") }
    var destinationJurisdiction by rememberSaveable { mutableStateOf("") }
    var route by rememberSaveable { mutableStateOf("") }
    var beginText by rememberSaveable { mutableStateOf("") }
    var endText by rememberSaveable { mutableStateOf("") }
    var notes by rememberSaveable { mutableStateOf("") }
    var legsRaw by rememberSaveable { mutableStateOf("") }
    var hydrated by rememberSaveable { mutableStateOf(tripId == null) }
    var touched by rememberSaveable { mutableStateOf(false) }
    var prefillApplied by rememberSaveable { mutableStateOf(false) }
    var error by rememberSaveable { mutableStateOf("") }
    var saving by remember { mutableStateOf(false) }
    var confirmLeave by remember { mutableStateOf(false) }
    var pickingVehicle by remember { mutableStateOf(false) }
    var pickingField by remember { mutableStateOf<String?>(null) }
    var pickingLeg by remember { mutableStateOf<String?>(null) }
    val dismissKeyboard = rememberDismissKeyboard()
    val existing = tripId?.let { id -> trips?.firstOrNull { it.id == id } }

    fun mark() { touched = true }

    LaunchedEffect(existing?.id, carrier) {
        if (hydrated) return@LaunchedEffect
        val trip = existing ?: return@LaunchedEffect
        val units = carrier ?: return@LaunchedEffect
        vehicleId = trip.vehicleId
        fuelTypeName = trip.fuelType.name
        startDate = trip.startDate
        endDate = trip.endDate
        originCity = trip.originCity
        originJurisdiction = trip.originJurisdiction
        destinationCity = trip.destinationCity
        destinationJurisdiction = trip.destinationJurisdiction
        route = trip.route
        beginText = trip.beginOdometerMiles?.let { formatEntryNumber(Units.fromMiles(it, units.distanceUnit), 1) }.orEmpty()
        endText = trip.endOdometerMiles?.let { formatEntryNumber(Units.fromMiles(it, units.distanceUnit), 1) }.orEmpty()
        notes = trip.notes
        legsRaw = encodeLegs(trip.legs.map { leg ->
            LegDraft(leg.id, leg.jurisdiction, formatEntryNumber(Units.fromMiles(leg.miles, units.distanceUnit), 1), leg.taxable)
        })
        hydrated = true
    }
    LaunchedEffect(carrier, vehicles) {
        val units = carrier ?: return@LaunchedEffect
        val fleet = vehicles ?: return@LaunchedEffect
        if (tripId != null || prefillApplied) return@LaunchedEffect
        val prefill = vm.tripPrefill
        prefillApplied = true
        if (prefill == null) return@LaunchedEffect
        vm.tripPrefill = null
        vehicleId = prefill.vehicleId
        val truck = fleet.firstOrNull { it.id == prefill.vehicleId }
        if (truck != null) fuelTypeName = truck.fuelType.name
        startDate = prefill.date
        endDate = prefill.date
        originJurisdiction = prefill.jurisdiction
        destinationJurisdiction = prefill.jurisdiction
        beginText = prefill.beginMiles?.let { formatEntryNumber(Units.fromMiles(it, units.distanceUnit), 1) }.orEmpty()
        endText = prefill.endMiles?.let { formatEntryNumber(Units.fromMiles(it, units.distanceUnit), 1) }.orEmpty()
        val begin = prefill.beginMiles
        val end = prefill.endMiles
        if (begin != null && end != null && end >= begin && prefill.jurisdiction.isNotBlank()) {
            val shown = formatEntryNumber(Units.fromMiles(end - begin, units.distanceUnit), 1)
            legsRaw = encodeLegs(listOf(LegDraft(UUID.randomUUID().toString(), prefill.jurisdiction, shown, true)))
        }
        touched = true
    }

    BackHandler { if (touched) confirmLeave = true else onBack() }

    if (trips != null && tripId != null && existing == null) {
        FormColumn {
            Text("That trip is no longer on this device.")
            TextButton(onClick = onBack) { Text("Back") }
        }
        return
    }
    if (trips == null || vehicles == null || carrier == null || !hydrated) {
        LoadingBox()
        return
    }

    val legs = decodeLegs(legsRaw)
    val selected = vehicles.firstOrNull { it.id == vehicleId }
    val beginMiles = parseUserDecimal(beginText)?.let { Units.toMiles(it, carrier.distanceUnit) }
    val endMiles = parseUserDecimal(endText)?.let { Units.toMiles(it, carrier.distanceUnit) }
    val legMiles = legs.sumOf { draft ->
        val parsed = parseUserDecimal(draft.miles) ?: return@sumOf 0.0
        Units.toMiles(parsed, carrier.distanceUnit)
    }
    val odometerDelta = if (beginMiles != null && endMiles != null && endMiles >= beginMiles) endMiles - beginMiles else null

    fun saveNow() {
        dismissKeyboard()
        val truck = selected
        if (truck == null) {
            error = "Choose a truck."
            return
        }
        if (beginText.isNotBlank() && beginMiles == null) {
            error = "Enter the starting odometer as a number."
            return
        }
        if (endText.isNotBlank() && endMiles == null) {
            error = "Enter the ending odometer as a number."
            return
        }
        val builtLegs = legs.mapNotNull { draft ->
            val entered = parseUserDecimal(draft.miles) ?: return@mapNotNull null
            TripLeg(draft.id, draft.jurisdiction, Units.toMiles(entered, carrier.distanceUnit), draft.taxable)
        }
        if (builtLegs.size != legs.size) {
            error = "Enter miles as a number on every leg."
            return
        }
        saving = true
        error = ""
        val trip = Trip(
            id = tripId ?: UUID.randomUUID().toString(),
            vehicleId = truck.id,
            unitNumber = truck.unitNumber,
            fuelType = runCatching { FuelType.valueOf(fuelTypeName) }.getOrDefault(truck.fuelType),
            startDate = startDate,
            endDate = endDate,
            originCity = originCity,
            originJurisdiction = originJurisdiction,
            destinationCity = destinationCity,
            destinationJurisdiction = destinationJurisdiction,
            route = route,
            beginOdometerMiles = beginMiles,
            endOdometerMiles = endMiles,
            notes = notes,
            legs = builtLegs,
        )
        vm.saveTrip(trip) { message ->
            saving = false
            if (message == null) onBack() else error = message
        }
    }

    FormColumn {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = { if (touched) confirmLeave = true else onBack() }) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
            }
            Text(if (tripId == null) "Log trip" else "Edit trip", style = MaterialTheme.typography.titleLarge)
        }
        OutlinedButton(onClick = { pickingVehicle = true }, modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp)) {
            Text(selected?.let { "Unit ${it.unitNumber}" } ?: "Choose a truck")
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Box(Modifier.weight(1f)) { DateField("Start", startDate) { startDate = it; mark() } }
            Box(Modifier.weight(1f)) { DateField("End", endDate) { endDate = it; mark() } }
        }
        OutlinedTextField(originCity, { originCity = it; mark() }, label = { Text("Origin city") }, modifier = Modifier.fillMaxWidth(), singleLine = true)
        OutlinedButton(onClick = { pickingField = "origin" }, modifier = Modifier.fillMaxWidth()) {
            Text(originJurisdiction.ifBlank { "Origin state" }.let { Jurisdictions.find(it)?.let { j -> "${j.name} (${j.code})" } ?: it })
        }
        OutlinedTextField(destinationCity, { destinationCity = it; mark() }, label = { Text("Destination city") }, modifier = Modifier.fillMaxWidth(), singleLine = true)
        OutlinedButton(onClick = { pickingField = "destination" }, modifier = Modifier.fillMaxWidth()) {
            Text(destinationJurisdiction.ifBlank { "Destination state" }.let { Jurisdictions.find(it)?.let { j -> "${j.name} (${j.code})" } ?: it })
        }
        OutlinedTextField(route, { route = it; mark() }, label = { Text("Route") }, modifier = Modifier.fillMaxWidth(), singleLine = true)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedTextField(
                beginText,
                { beginText = it; mark() },
                label = { Text("Begin odometer") },
                modifier = Modifier.weight(1f),
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
            )
            OutlinedTextField(
                endText,
                { endText = it; mark() },
                label = { Text("End odometer") },
                modifier = Modifier.weight(1f),
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
            )
        }
        SectionLabel("Miles by state")
        Text("Add each state in order. Turn Taxable off for miles that aren't IFTA miles.", color = MaterialTheme.colorScheme.onSurfaceVariant)
        legs.forEach { leg ->
            Column(Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = { pickingLeg = leg.id }, modifier = Modifier.weight(0.6f)) {
                        Text(leg.jurisdiction.ifBlank { "State" })
                    }
                    OutlinedTextField(
                        value = leg.miles,
                        onValueChange = { value ->
                            legsRaw = encodeLegs(legs.map { if (it.id == leg.id) it.copy(miles = value) else it })
                            mark()
                        },
                        label = { Text(carrier.distanceUnit.short) },
                        modifier = Modifier.weight(1f),
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    )
                    IconButton(onClick = {
                        legsRaw = encodeLegs(legs.filter { it.id != leg.id })
                        mark()
                    }) { Icon(Icons.Filled.Delete, contentDescription = "Remove leg") }
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Taxable", modifier = Modifier.weight(1f))
                    Switch(
                        checked = leg.taxable,
                        onCheckedChange = { checked ->
                            legsRaw = encodeLegs(legs.map { if (it.id == leg.id) it.copy(taxable = checked) else it })
                            mark()
                        },
                    )
                }
            }
        }
        TextButton(
            onClick = {
                legsRaw = encodeLegs(legs + LegDraft(UUID.randomUUID().toString(), "", "", true))
                mark()
            },
        ) { Text("Add a jurisdiction") }
        Text("Total ${formatDistance(legMiles, carrier.distanceUnit)}.", fontFamily = FontFamily.Monospace)
        if (odometerDelta != null) {
            val gap = odometerDelta - legMiles
            Text(
                "Odometer difference ${formatDistance(odometerDelta, carrier.distanceUnit)}. Gap ${formatDistance(gap, carrier.distanceUnit)}.",
                color = if (abs(gap) > 1.0) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        OutlinedTextField(notes, { notes = it; mark() }, label = { Text("Notes") }, modifier = Modifier.fillMaxWidth(), minLines = 2)
        if (error.isNotBlank()) Text(error, color = MaterialTheme.colorScheme.error)
        Button(onClick = { saveNow() }, enabled = !saving, modifier = Modifier.fillMaxWidth().height(56.dp)) {
            Text(if (saving) "Saving…" else "Save trip")
        }
        TextButton(onClick = { if (touched) confirmLeave = true else onBack() }, modifier = Modifier.fillMaxWidth()) { Text("Cancel") }
    }

    if (pickingVehicle) {
        AlertDialog(
            onDismissRequest = { pickingVehicle = false },
            title = { Text("Truck") },
            text = {
                Column {
                    vehicles.filter { it.active || it.id == vehicleId }.forEach { vehicle ->
                        TextButton(onClick = {
                            vehicleId = vehicle.id
                            fuelTypeName = vehicle.fuelType.name
                            mark()
                            pickingVehicle = false
                        }, modifier = Modifier.fillMaxWidth()) { Text("Unit ${vehicle.unitNumber}") }
                    }
                    if (vehicles.none { it.active }) Text("Add a truck from the Add truck button on Home.")
                }
            },
            confirmButton = { TextButton(onClick = { pickingVehicle = false }) { Text("Close") } },
        )
    }
    val recent = trips.map { it.originJurisdiction } + trips.map { it.destinationJurisdiction }
    if (pickingField != null) {
        JurisdictionDialog(
            recent = recent,
            onPick = { code ->
                if (pickingField == "origin") originJurisdiction = code else destinationJurisdiction = code
                mark()
                pickingField = null
            },
            onDismiss = { pickingField = null },
        )
    }
    if (pickingLeg != null) {
        JurisdictionDialog(
            recent = recent,
            onPick = { code ->
                legsRaw = encodeLegs(decodeLegs(legsRaw).map { if (it.id == pickingLeg) it.copy(jurisdiction = code) else it })
                mark()
                pickingLeg = null
            },
            onDismiss = { pickingLeg = null },
        )
    }
    if (confirmLeave) {
        AlertDialog(
            onDismissRequest = { confirmLeave = false },
            title = { Text("Leave without saving?") },
            confirmButton = { TextButton(onClick = onBack) { Text("Leave") } },
            dismissButton = { TextButton(onClick = { confirmLeave = false }) { Text("Keep editing") } },
        )
    }
}

private fun encodeLegs(legs: List<LegDraft>): String = legs.joinToString("\u001E") { leg ->
    listOf(leg.id, leg.jurisdiction, leg.miles, if (leg.taxable) "1" else "0").joinToString("\u001F")
}

private fun decodeLegs(raw: String): List<LegDraft> = raw.split('\u001E').filter { it.isNotBlank() }.mapNotNull { part ->
    val bits = part.split('\u001F')
    if (bits.size != 4) null else LegDraft(bits[0], bits[1], bits[2], bits[3] == "1")
}
