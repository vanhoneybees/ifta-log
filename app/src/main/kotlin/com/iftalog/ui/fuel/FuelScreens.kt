package com.iftalog.ui.fuel

import android.content.ActivityNotFoundException
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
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
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.lifecycle.compose.collectAsStateWithLifecycle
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
import com.iftalog.core.ExtractedFuel
import com.iftalog.core.FuelStop
import com.iftalog.core.OdometerCandidate
import com.iftalog.core.FuelType
import com.iftalog.core.Jurisdictions
import com.iftalog.core.Units
import com.iftalog.core.Vehicle
import com.iftalog.core.normalizeTime
import com.iftalog.core.parseIsoDate
import com.iftalog.core.parseUserDecimal
import com.iftalog.core.plainDecimal
import com.iftalog.core.pricePerGallon
import com.iftalog.core.priorOdometerMiles
import com.iftalog.core.sellerLine
import com.iftalog.ui.LogbookViewModel
import com.iftalog.ui.TripPrefill
import com.iftalog.ui.components.DateField
import com.iftalog.ui.components.FormColumn
import com.iftalog.ui.components.FullPhoto
import com.iftalog.ui.components.JurisdictionDialog
import com.iftalog.ui.components.LoadingBox
import com.iftalog.ui.components.PhotoThumb
import com.iftalog.ui.components.SectionLabel
import com.iftalog.ui.components.todayIso
import com.iftalog.ui.formatDistance
import com.iftalog.ui.formatEntryNumber
import com.iftalog.ui.formatIsoDate
import com.iftalog.ui.formatVolume
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import java.util.UUID

private enum class PhotoSlot(val kind: String, val label: String, val hint: String) {
    PUMP("pump", "Pump", "Gallons on the display"),
    ODOMETER("odometer", "Odometer", "The reading"),
    RECEIPT("receipt", "Receipt", "The whole slip"),
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FuelListScreen(vm: LogbookViewModel, onOpen: (String) -> Unit, onCreate: () -> Unit) {
    val stops = vm.stops.collectAsStateWithLifecycle().value
    var query by rememberSaveable { mutableStateOf("") }
    if (stops == null) {
        LoadingBox()
        return
    }
    val shown = stops.filter { stop ->
        val haystack = "${stop.sellerName} ${stop.sellerCity} ${stop.jurisdiction} ${stop.unitNumber}"
        query.isBlank() || haystack.contains(query, ignoreCase = true)
    }
    Box(Modifier.fillMaxSize()) {
        LazyColumn(
            contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 12.dp, bottom = 96.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            item {
                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true,
                    label = { Text("Search seller, city, state, unit") },
                )
            }
            if (shown.isEmpty()) {
                item {
                    Text(
                        if (stops.isEmpty()) {
                            "No fuel stops yet. Photograph the pump, the odometer, and the receipt each time you fuel."
                        } else {
                            "Nothing matches that search."
                        },
                        modifier = Modifier.padding(vertical = 24.dp),
                    )
                }
            }
            items(shown, key = { it.id }) { stop ->
                FuelRow(stop, vm, onOpen)
            }
        }
        FloatingActionButton(
            onClick = onCreate,
            modifier = Modifier.align(Alignment.BottomEnd).padding(20.dp),
        ) {
            Icon(Icons.Filled.Add, contentDescription = "Log a fuel stop")
        }
    }
}

@Composable
private fun FuelRow(stop: FuelStop, vm: LogbookViewModel, onOpen: (String) -> Unit) {
    val carrier = vm.carrier.collectAsStateWithLifecycle().value
    val unit = carrier?.volumeUnit
    Row(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .clickable { onOpen(stop.id) }
            .padding(4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        val photo = stop.receiptPhoto ?: stop.pumpPhoto
        PhotoThumb(
            file = photo?.let { vm.photoFile(it) },
            description = "Fuel stop photo",
            modifier = Modifier.size(72.dp),
        )
        Column(Modifier.padding(start = 12.dp).weight(1f)) {
            Text("${stop.jurisdiction} · ${stop.sellerName.ifBlank { "Fuel stop" }}", style = MaterialTheme.typography.titleMedium)
            Text(
                "${formatIsoDate(stop.date)} · Unit ${stop.unitNumber}",
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Text(
                buildString {
                    if (unit != null) append(formatVolume(stop.volumeGallons, unit))
                    append(" · ")
                    append(stop.fuelType.label)
                },
                fontFamily = FontFamily.Monospace,
            )
            if (!stop.hasReceipt) {
                Text("No receipt photo — not tax-paid", color = MaterialTheme.colorScheme.error)
            }
        }
    }
}

@Composable
fun FuelDetailScreen(
    stopId: String,
    vm: LogbookViewModel,
    onEdit: () -> Unit,
    onBack: () -> Unit,
    onLogTrip: (TripPrefill) -> Unit,
) {
    val stops = vm.stops.collectAsStateWithLifecycle().value
    val trips = vm.trips.collectAsStateWithLifecycle().value
    val carrier = vm.carrier.collectAsStateWithLifecycle().value
    var confirmDelete by remember { mutableStateOf(false) }
    var viewing by remember { mutableStateOf<Pair<String, String>?>(null) }
    if (stops == null || trips == null || carrier == null) {
        LoadingBox()
        return
    }
    val stop = stops.firstOrNull { it.id == stopId }
    if (stop == null) {
        FormColumn {
            Text("That fuel stop is no longer on this device.")
            TextButton(onClick = onBack) { Text("Back") }
        }
        return
    }
    val prior = priorOdometerMiles(stop.vehicleId, stop.date, stop.time, stops, trips, stop.id)
    val reading = stop.odometerMiles
    val delta = if (prior != null && reading != null && reading >= prior) reading - prior else null
    FormColumn {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
            PhotoBlock("Pump", stop.pumpPhoto, vm) { viewing = it to "Pump" }
            PhotoBlock("Odometer", stop.odometerPhoto, vm) { viewing = it to "Odometer" }
            PhotoBlock("Receipt", stop.receiptPhoto, vm) { viewing = it to "Receipt" }
        }
        Text(
            listOf(stop.sellerName, stop.jurisdiction).filter { it.isNotBlank() }.joinToString(" · ").ifBlank { "Fuel stop" },
            style = MaterialTheme.typography.headlineMedium,
        )
        if (listOf(stop.sellerStreet, stop.sellerCity, stop.sellerPostal).any { it.isNotBlank() }) {
            Text(sellerLine(stop), color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Text("${formatIsoDate(stop.date)} at ${stop.time}")
        Text("Unit ${stop.unitNumber} · ${stop.fuelType.label}")
        if (stop.purchaserName.isNotBlank()) Text("Purchaser: ${stop.purchaserName}")
        Text(
            formatVolume(stop.volumeGallons, carrier.volumeUnit, 3),
            fontFamily = FontFamily.Monospace,
            style = MaterialTheme.typography.titleLarge,
        )
        stop.totalAmount?.let { total ->
            Text("Paid ${"%.2f".format(total)}", fontFamily = FontFamily.Monospace)
            pricePerGallon(stop)?.let { each ->
                Text("${"%.3f".format(each)} per US gallon", color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        reading?.let { miles ->
            Text("Odometer ${formatDistance(miles, carrier.distanceUnit)}", fontFamily = FontFamily.Monospace)
        }
        if (!stop.hasReceipt) {
            Text(
                "No receipt photo. These gallons stay in total fuel and are not counted as tax-paid.",
                color = MaterialTheme.colorScheme.error,
            )
        }
        if (delta != null) {
            Text("${formatDistance(delta, carrier.distanceUnit)} since the previous reading.")
            Button(
                onClick = {
                    onLogTrip(
                        TripPrefill(
                            vehicleId = stop.vehicleId,
                            date = stop.date,
                            beginMiles = prior,
                            endMiles = reading,
                            jurisdiction = stop.jurisdiction,
                        ),
                    )
                },
                modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp),
            ) { Text("Split those miles by state") }
        }
        if (stop.notes.isNotBlank()) Text(stop.notes)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(onClick = onEdit, modifier = Modifier.weight(1f)) {
                Icon(Icons.Filled.Edit, contentDescription = null)
                Text(" Edit")
            }
            OutlinedButton(onClick = { confirmDelete = true }, modifier = Modifier.weight(1f)) {
                Icon(Icons.Filled.Delete, contentDescription = null)
                Text(" Delete")
            }
        }
    }
    viewing?.let { (path, label) ->
        FullPhoto(vm.photoFile(path), label) { viewing = null }
    }
    if (confirmDelete) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            title = { Text("Delete this fuel stop?") },
            text = { Text("The photos for this stop are deleted with it.") },
            confirmButton = {
                TextButton(onClick = { vm.deleteStop(stop) { onBack() } }) { Text("Delete") }
            },
            dismissButton = { TextButton(onClick = { confirmDelete = false }) { Text("Cancel") } },
        )
    }
}

@Composable
private fun RowScope.PhotoBlock(label: String, path: String?, vm: LogbookViewModel, onView: (String) -> Unit) {
    Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
        PhotoThumb(
            file = path?.let { vm.photoFile(it) },
            description = label,
            modifier = Modifier.fillMaxWidth().height(110.dp).clickable(enabled = path != null) { path?.let(onView) },
        )
        Text(label, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(top = 4.dp))
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FuelEditScreen(stopId: String?, vm: LogbookViewModel, onBack: () -> Unit) {
    val stops = vm.stops.collectAsStateWithLifecycle().value
    val trips = vm.trips.collectAsStateWithLifecycle().value
    val vehicles = vm.vehicles.collectAsStateWithLifecycle().value
    val carrier = vm.carrier.collectAsStateWithLifecycle().value
    val existing = stopId?.let { id -> stops?.firstOrNull { it.id == id } }
    var vehicleId by rememberSaveable { mutableStateOf("") }
    var date by rememberSaveable { mutableStateOf(todayIso()) }
    var time by rememberSaveable { mutableStateOf(LocalTime.now().format(DateTimeFormatter.ofPattern("HH:mm"))) }
    var jurisdiction by rememberSaveable { mutableStateOf("") }
    var seller by rememberSaveable { mutableStateOf("") }
    var street by rememberSaveable { mutableStateOf("") }
    var city by rememberSaveable { mutableStateOf("") }
    var postal by rememberSaveable { mutableStateOf("") }
    var gallonsText by rememberSaveable { mutableStateOf("") }
    var totalText by rememberSaveable { mutableStateOf("") }
    var odometerText by rememberSaveable { mutableStateOf("") }
    var fuelTypeName by rememberSaveable { mutableStateOf(FuelType.SPECIAL_DIESEL.name) }
    var notes by rememberSaveable { mutableStateOf("") }
    var pump by rememberSaveable { mutableStateOf("") }
    var odometerPhoto by rememberSaveable { mutableStateOf("") }
    var receipt by rememberSaveable { mutableStateOf("") }
    var original by rememberSaveable { mutableStateOf("") }
    var session by rememberSaveable { mutableStateOf("") }
    var hydrated by rememberSaveable { mutableStateOf(stopId == null) }
    var touched by rememberSaveable { mutableStateOf(false) }
    var error by rememberSaveable { mutableStateOf("") }
    var showEmptyFields by rememberSaveable { mutableStateOf(false) }
    var pinnedFields by rememberSaveable { mutableStateOf("") }
    var saving by remember { mutableStateOf(false) }
    var confirmLeave by remember { mutableStateOf(false) }
    var confirmNoReceipt by remember { mutableStateOf(false) }
    var odometerChoices by remember { mutableStateOf<List<OdometerCandidate>>(emptyList()) }
    var pickingJurisdiction by remember { mutableStateOf(false) }
    var pickingVehicle by remember { mutableStateOf(false) }
    var photoMenu by remember { mutableStateOf<PhotoSlot?>(null) }
    var viewing by remember { mutableStateOf<Pair<String, String>?>(null) }
    var pendingSlot by remember { mutableStateOf<PhotoSlot?>(null) }
    var pendingPath by remember { mutableStateOf<String?>(null) }

    fun mark() { touched = true }
    fun pin(key: String) { pinnedFields = pinField(pinnedFields, key) }
    fun shown(key: String, value: String) =
        showEmptyFields || value.isNotBlank() || key in fieldKeys(pinnedFields)
    fun pathOf(slot: PhotoSlot) = when (slot) {
        PhotoSlot.PUMP -> pump
        PhotoSlot.ODOMETER -> odometerPhoto
        PhotoSlot.RECEIPT -> receipt
    }
    fun setPath(slot: PhotoSlot, path: String) {
        when (slot) {
            PhotoSlot.PUMP -> pump = path
            PhotoSlot.ODOMETER -> odometerPhoto = path
            PhotoSlot.RECEIPT -> receipt = path
        }
    }
    fun assign(slot: PhotoSlot, path: String) {
        val old = pathOf(slot)
        setPath(slot, path)
        var next = addPath(session, path)
        if (old.isNotBlank() && old != path && old !in paths(original)) {
            vm.deletePhoto(old)
            next = removePath(next, old)
        }
        session = next
        mark()
    }
    fun clearSlot(slot: PhotoSlot) {
        val old = pathOf(slot)
        setPath(slot, "")
        if (old.isNotBlank() && old !in paths(original)) {
            vm.deletePhoto(old)
            session = removePath(session, old)
        }
        mark()
    }
    fun abandon() {
        paths(session).filter { it !in paths(original) }.forEach { vm.deletePhoto(it) }
        onBack()
    }

    LaunchedEffect(existing?.id, vehicles, carrier) {
        if (hydrated) return@LaunchedEffect
        val stop = existing ?: return@LaunchedEffect
        val units = carrier ?: return@LaunchedEffect
        vehicleId = stop.vehicleId
        date = stop.date
        time = stop.time
        jurisdiction = stop.jurisdiction
        seller = stop.sellerName
        street = stop.sellerStreet
        city = stop.sellerCity
        postal = stop.sellerPostal
        gallonsText = formatEntryNumber(Units.fromGallons(stop.volumeGallons, units.volumeUnit), 3)
        totalText = stop.totalAmount?.let { formatEntryNumber(it, 2) }.orEmpty()
        odometerText = stop.odometerMiles?.let { formatEntryNumber(Units.fromMiles(it, units.distanceUnit), 1) }.orEmpty()
        fuelTypeName = stop.fuelType.name
        notes = stop.notes
        pump = stop.pumpPhoto.orEmpty()
        odometerPhoto = stop.odometerPhoto.orEmpty()
        receipt = stop.receiptPhoto.orEmpty()
        original = listOfNotNull(stop.pumpPhoto, stop.odometerPhoto, stop.receiptPhoto).joinToString("\n")
        hydrated = true
    }
    LaunchedEffect(vehicles, stops, carrier) {
        val fleet = vehicles ?: return@LaunchedEffect
        val history = stops ?: return@LaunchedEffect
        val profile = carrier ?: return@LaunchedEffect
        if (stopId != null || vehicleId.isNotBlank() || fleet.isEmpty()) return@LaunchedEffect
        val suggested = history.firstOrNull()?.vehicleId?.let { id -> fleet.firstOrNull { it.id == id } }
            ?: fleet.firstOrNull { it.active }
        if (suggested != null) {
            vehicleId = suggested.id
            fuelTypeName = suggested.fuelType.name
        }
        if (jurisdiction.isBlank()) {
            jurisdiction = profile.baseJurisdiction.ifBlank { history.firstOrNull()?.jurisdiction.orEmpty() }
        }
    }
    LaunchedEffect(gallonsText, odometerText, totalText, jurisdiction, seller, street, city, postal, notes) {
        if (gallonsText.isNotBlank()) pin("gallons")
        if (odometerText.isNotBlank()) pin("odometer")
        if (totalText.isNotBlank()) pin("total")
        if (jurisdiction.isNotBlank()) pin("jurisdiction")
        if (seller.isNotBlank()) pin("seller")
        if (street.isNotBlank()) pin("street")
        if (city.isNotBlank()) pin("city")
        if (postal.isNotBlank()) pin("postal")
        if (notes.isNotBlank()) pin("notes")
    }

    val camera = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { ok ->
        val slot = pendingSlot
        val path = pendingPath
        pendingSlot = null
        pendingPath = null
        if (slot == null || path == null) return@rememberLauncherForActivityResult
        val file = vm.photoFile(path)
        if (ok && file.isFile && file.length() > 0L) assign(slot, path) else vm.deletePhoto(path)
    }
    val gallery = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        val slot = pendingSlot
        pendingSlot = null
        if (uri == null || slot == null) return@rememberLauncherForActivityResult
        try {
            assign(slot, vm.copyPhoto(uri, slot.kind))
        } catch (exception: Exception) {
            error = exception.message ?: "Couldn't read that photo."
        }
    }

    BackHandler {
        if (touched) confirmLeave = true else onBack()
    }

    if (stops != null && stopId != null && existing == null) {
        FormColumn {
            Text("That fuel stop is no longer on this device.")
            TextButton(onClick = onBack) { Text("Back") }
        }
        return
    }
    if (stops == null || trips == null || vehicles == null || carrier == null || !hydrated) {
        LoadingBox()
        return
    }

    val activeVehicles = vehicles.filter { it.active || it.id == vehicleId }
    val selected = vehicles.firstOrNull { it.id == vehicleId }
    val odometerMiles = parseUserDecimal(odometerText)?.let { Units.toMiles(it, carrier.distanceUnit) }
    val prior = if (vehicleId.isBlank()) {
        null
    } else {
        priorOdometerMiles(vehicleId, date, time, stops, trips, stopId)
    }
    val delta = if (prior != null && odometerMiles != null && odometerMiles >= prior) odometerMiles - prior else null

    fun applyExtracted(fields: ExtractedFuel) {
        fields.gallons?.let { amount ->
            gallonsText = formatEntryNumber(Units.fromGallons(amount, carrier.volumeUnit), 3)
        }
        fields.totalCost?.let { total -> totalText = formatEntryNumber(total, 2) }
        fields.odometerMiles?.let { miles ->
            odometerText = formatEntryNumber(Units.fromMiles(miles, carrier.distanceUnit), 1)
        }
        fields.jurisdiction?.takeIf { Jurisdictions.find(it) != null }?.let { jurisdiction = it }
        fields.date?.takeIf { parseIsoDate(it) != null }?.let { date = it }
        fields.time?.let { raw -> normalizeTime(raw)?.let { time = it } }
        fields.sellerName?.let { seller = it }
        fields.sellerStreet?.let { street = it }
        fields.sellerCity?.let { city = it }
        fields.sellerPostal?.let { postal = it }
        fields.fuelType?.let { fuelTypeName = it.name }
    }

    fun saveNow() {
        val gallons = parseUserDecimal(gallonsText)
        if (gallons == null) {
            showEmptyFields = true
            error = "Enter the fuel amount from the pump."
            return
        }
        if (odometerText.isNotBlank() && odometerMiles == null) {
            error = "Enter the odometer as a number."
            return
        }
        val total = if (totalText.isBlank()) null else parseUserDecimal(totalText)
        if (totalText.isNotBlank() && total == null) {
            error = "Enter the total paid as a number."
            return
        }
        val truck = selected
        if (truck == null) {
            error = "Choose a truck."
            return
        }
        saving = true
        error = ""
        val kept = listOf(pump, odometerPhoto, receipt).filter { it.isNotBlank() }.toSet()
        val retired = paths(original).filter { it !in kept }
        val stop = FuelStop(
            id = stopId ?: UUID.randomUUID().toString(),
            vehicleId = truck.id,
            unitNumber = truck.unitNumber,
            purchaserName = carrier.name.trim(),
            date = date,
            time = normalizeTime(time) ?: time,
            jurisdiction = jurisdiction,
            sellerName = seller,
            sellerStreet = street,
            sellerCity = city,
            sellerPostal = postal,
            fuelType = runCatching { FuelType.valueOf(fuelTypeName) }.getOrDefault(FuelType.SPECIAL_DIESEL),
            volumeGallons = Units.toGallons(gallons, carrier.volumeUnit),
            totalAmount = total,
            odometerMiles = odometerMiles,
            pumpPhoto = pump.ifBlank { null },
            odometerPhoto = odometerPhoto.ifBlank { null },
            receiptPhoto = receipt.ifBlank { null },
            notes = notes,
        )
        vm.saveStop(stop, retired) { message ->
            saving = false
            if (message == null) onBack() else error = message
        }
    }

    FormColumn {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = { if (touched) confirmLeave = true else onBack() }) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                }
                Text(if (stopId == null) "Log fuel" else "Edit fuel stop", style = MaterialTheme.typography.titleLarge)
            }
            if (carrier.name.isBlank()) {
                Text(
                    "Add your name in Settings before you save. IFTA wants the purchaser on the fuel record.",
                    color = MaterialTheme.colorScheme.error,
                )
            }
            OutlinedButton(onClick = { pickingVehicle = true }, modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp)) {
                Text(selected?.let { "Unit ${it.unitNumber}" } ?: "Choose a truck")
            }
            SectionLabel("Photos")
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                PhotoSlot.entries.forEach { slot ->
                    Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                        PhotoThumb(
                            file = pathOf(slot).ifBlank { null }?.let { vm.photoFile(it) },
                            description = slot.label,
                            modifier = Modifier.fillMaxWidth().height(104.dp).clip(RoundedCornerShape(16.dp)).clickable {
                                photoMenu = slot
                            },
                        )
                        Text(slot.label, style = MaterialTheme.typography.labelLarge, modifier = Modifier.padding(top = 4.dp))
                        Text(slot.hint, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
            FuelExtractSection(
                pump = pump,
                odometer = odometerPhoto,
                receipt = receipt,
                photoFile = vm::photoFile,
                onApply = { fields, choices ->
                    applyExtracted(fields)
                    error = ""
                    mark()
                    odometerChoices = choices
                },
            )
            val showGallons = shown("gallons", gallonsText)
            val showOdometer = shown("odometer", odometerText)
            val showTotal = shown("total", totalText)
            val showJurisdiction = shown("jurisdiction", jurisdiction)
            val showSeller = shown("seller", seller)
            val showStreet = shown("street", street)
            val showCity = shown("city", city)
            val showPostal = shown("postal", postal)
            val showNotes = shown("notes", notes)
            val anyBlank = listOf(gallonsText, odometerText, totalText, jurisdiction, seller, street, city, postal, notes)
                .any { it.isBlank() }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Box(Modifier.weight(1.2f)) { DateField("Date", date) { date = it; mark() } }
                OutlinedTextField(
                    value = time,
                    onValueChange = { time = it; mark() },
                    label = { Text("Time") },
                    modifier = Modifier.weight(0.8f),
                    singleLine = true,
                )
            }
            if (anyBlank) {
                OutlinedButton(
                    onClick = { showEmptyFields = !showEmptyFields },
                    modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp),
                ) {
                    Text(if (showEmptyFields) "Hide empty fields" else "Show empty fields")
                }
            }
            if (showGallons || showOdometer || showTotal || showJurisdiction || showSeller || showStreet || showCity || showPostal) {
                SectionLabel("From the pump and the receipt")
            }
            if (showGallons) {
                OutlinedTextField(
                    value = gallonsText,
                    onValueChange = { gallonsText = it; pin("gallons"); mark() },
                    label = { Text(carrier.volumeUnit.plural.replaceFirstChar { it.uppercase() }) },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                )
            }
            if (showOdometer) {
                OutlinedTextField(
                    value = odometerText,
                    onValueChange = { odometerText = it; pin("odometer"); mark() },
                    label = { Text("Odometer (${carrier.distanceUnit.short})") },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                )
            }
            if (showOdometer && prior != null) {
                Text("Previous reading ${formatDistance(prior, carrier.distanceUnit)}.")
            }
            if (delta != null) {
                Text("${formatDistance(delta, carrier.distanceUnit)} since that reading. Save, then split the miles by state.")
            }
            if (showTotal) {
                OutlinedTextField(
                    value = totalText,
                    onValueChange = { totalText = it; pin("total"); mark() },
                    label = { Text("Total paid") },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                )
            }
            if (showJurisdiction) {
                OutlinedButton(onClick = { pickingJurisdiction = true }, modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp)) {
                    Text(jurisdiction.ifBlank { "Where you fueled" }.let { code ->
                        Jurisdictions.find(code)?.let { "${it.name} (${it.code})" } ?: code
                    })
                }
            }
            if (showSeller) {
                OutlinedTextField(seller, { seller = it; pin("seller"); mark() }, label = { Text("Seller") }, modifier = Modifier.fillMaxWidth(), singleLine = true)
            }
            if (showStreet) {
                OutlinedTextField(street, { street = it; pin("street"); mark() }, label = { Text("Street") }, modifier = Modifier.fillMaxWidth(), singleLine = true)
            }
            if (showCity || showPostal) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    if (showCity) {
                        OutlinedTextField(city, { city = it; pin("city"); mark() }, label = { Text("City") }, modifier = Modifier.weight(1f), singleLine = true)
                    }
                    if (showPostal) {
                        OutlinedTextField(
                            postal,
                            { postal = it; pin("postal"); mark() },
                            label = { Text("Postal") },
                            modifier = Modifier.weight(if (showCity) 0.7f else 1f),
                            singleLine = true,
                        )
                    }
                }
            }
            SectionLabel("Fuel")
            Text("Don't log DEF. It is not an IFTA fuel.", color = MaterialTheme.colorScheme.onSurfaceVariant)
            FlowChips(fuelTypeName) { fuelTypeName = it; mark() }
            if (showNotes) {
                OutlinedTextField(notes, { notes = it; pin("notes"); mark() }, label = { Text("Notes") }, modifier = Modifier.fillMaxWidth(), minLines = 2)
            }
            if (error.isNotBlank()) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Filled.Warning, contentDescription = null, tint = MaterialTheme.colorScheme.error)
                    Text(error, color = MaterialTheme.colorScheme.error, modifier = Modifier.padding(start = 8.dp))
                }
            }
            Button(
                onClick = {
                    if (receipt.isBlank()) confirmNoReceipt = true else saveNow()
                },
                enabled = !saving,
                modifier = Modifier.fillMaxWidth().height(56.dp),
            ) { Text(if (saving) "Saving…" else "Save fuel stop") }
            TextButton(onClick = { if (touched) confirmLeave = true else onBack() }, modifier = Modifier.fillMaxWidth()) {
                Text("Cancel")
            }
    }

    if (pickingVehicle) {
        VehicleChoice(activeVehicles, { vehicleId = it.id; fuelTypeName = it.fuelType.name; mark(); pickingVehicle = false }, { pickingVehicle = false })
    }
    if (pickingJurisdiction) {
        JurisdictionDialog(
            recent = stops.map { it.jurisdiction },
            onPick = { jurisdiction = it; mark(); pickingJurisdiction = false },
            onDismiss = { pickingJurisdiction = false },
        )
    }
    photoMenu?.let { slot ->
        AlertDialog(
            onDismissRequest = { photoMenu = null },
            title = { Text(slot.label) },
            text = { Text("Use the camera, or choose a photo you already took.") },
            confirmButton = {
                TextButton(onClick = {
                    photoMenu = null
                    try {
                        val created = vm.createPhoto(slot.kind)
                        pendingSlot = slot
                        pendingPath = created.relativePath
                        camera.launch(created.uri)
                    } catch (exception: ActivityNotFoundException) {
                        pendingPath?.let { vm.deletePhoto(it) }
                        pendingSlot = null
                        pendingPath = null
                        error = "No camera app is installed. Choose an existing photo instead."
                    }
                }) { Text("Take photo") }
            },
            dismissButton = {
                Column {
                    TextButton(onClick = {
                        photoMenu = null
                        pendingSlot = slot
                        gallery.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                    }) { Text("Choose existing") }
                    if (pathOf(slot).isNotBlank()) {
                        TextButton(onClick = { viewing = pathOf(slot) to slot.label; photoMenu = null }) { Text("View") }
                        TextButton(onClick = { clearSlot(slot); photoMenu = null }) { Text("Remove") }
                    }
                    TextButton(onClick = { photoMenu = null }) { Text("Cancel") }
                }
            },
        )
    }
    viewing?.let { (path, label) -> FullPhoto(vm.photoFile(path), label) { viewing = null } }
    if (confirmNoReceipt) {
        AlertDialog(
            onDismissRequest = { confirmNoReceipt = false },
            title = { Text("Save without a receipt photo?") },
            text = { Text("These gallons still count as fuel used. They will not count as tax-paid gallons.") },
            confirmButton = { TextButton(onClick = { confirmNoReceipt = false; saveNow() }) { Text("Save anyway") } },
            dismissButton = { TextButton(onClick = { confirmNoReceipt = false }) { Text("Add the receipt") } },
        )
    }
    if (confirmLeave) {
        AlertDialog(
            onDismissRequest = { confirmLeave = false },
            title = { Text("Leave without saving?") },
            text = { Text("Photos you took for this stop and didn't save will be discarded.") },
            confirmButton = { TextButton(onClick = { abandon() }) { Text("Leave") } },
            dismissButton = { TextButton(onClick = { confirmLeave = false }) { Text("Keep editing") } },
        )
    }
    if (odometerChoices.size >= 2) {
        AlertDialog(
            onDismissRequest = { odometerChoices = emptyList() },
            title = { Text("Which number is the odometer?") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text("More than one reading is on this photo. The larger number is filled in. Tap the odometer.")
                    odometerChoices.forEach { candidate ->
                        val number = plainDecimal(candidate.printed, 1)
                        val label = if (candidate.kilometers) "$number km" else number
                        TextButton(
                            onClick = {
                                odometerText = formatEntryNumber(
                                    Units.fromMiles(candidate.miles, carrier.distanceUnit),
                                    1,
                                )
                                pin("odometer")
                                mark()
                                odometerChoices = emptyList()
                            },
                            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                        ) {
                            Text(label, modifier = Modifier.fillMaxWidth(), style = MaterialTheme.typography.titleMedium)
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { odometerChoices = emptyList() }) { Text("Keep the larger number") }
            },
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun FlowChips(selectedName: String, onSelect: (String) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        FuelType.entries.chunked(2).forEach { row ->
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                row.forEach { type ->
                    FilterChip(
                        selected = type.name == selectedName,
                        onClick = { onSelect(type.name) },
                        label = { Text(type.label) },
                        modifier = Modifier.weight(1f),
                    )
                }
                if (row.size == 1) Box(Modifier.weight(1f))
            }
        }
    }
}

@Composable
private fun VehicleChoice(vehicles: List<Vehicle>, onPick: (Vehicle) -> Unit, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Truck") },
        text = {
            if (vehicles.isEmpty()) {
                Text("Add a truck first, from the menu on the home screen.")
            } else {
                Column {
                    vehicles.forEach { vehicle ->
                        TextButton(onClick = { onPick(vehicle) }, modifier = Modifier.fillMaxWidth()) {
                            Text("Unit ${vehicle.unitNumber} · ${vehicle.fuelType.label}", modifier = Modifier.fillMaxWidth())
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Close") } },
    )
}

private fun fieldKeys(raw: String) = raw.split(',').filter { it.isNotBlank() }.toSet()

private fun pinField(raw: String, key: String): String =
    if (key in fieldKeys(raw)) raw else if (raw.isBlank()) key else "$raw,$key"

private fun paths(raw: String) = raw.split('\n').filter { it.isNotBlank() }.toSet()

private fun addPath(raw: String, path: String) = (paths(raw) + path).joinToString("\n")

private fun removePath(raw: String, path: String) = (paths(raw) - path).joinToString("\n")
