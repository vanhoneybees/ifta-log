package com.iftalog.ui.home

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.iftalog.core.FilingWindow
import com.iftalog.core.FuelType
import com.iftalog.core.IftaCalculator
import com.iftalog.core.Quarter
import com.iftalog.core.filingReminder
import com.iftalog.ui.LogbookViewModel
import com.iftalog.ui.components.FormColumn
import com.iftalog.ui.components.LoadingBox
import com.iftalog.ui.components.SectionLabel
import com.iftalog.ui.components.StatBlock
import com.iftalog.ui.formatIsoDate
import com.iftalog.ui.formatVolume
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle

@Composable
fun HomeScreen(
    vm: LogbookViewModel,
    onLogFuel: () -> Unit,
    onLogTrip: () -> Unit,
    onOpenStop: (String) -> Unit,
    onOpenQuarter: () -> Unit,
) {
    val stops = vm.stops.collectAsStateWithLifecycle().value
    val trips = vm.trips.collectAsStateWithLifecycle().value
    val vehicles = vm.vehicles.collectAsStateWithLifecycle().value
    val carrier = vm.carrier.collectAsStateWithLifecycle().value
    val rates = vm.rates.collectAsStateWithLifecycle().value
    if (stops == null || trips == null || vehicles == null || carrier == null || rates == null) {
        LoadingBox()
        return
    }
    val today = LocalDate.now()
    val quarter = Quarter.containing(today)
    val fuelType = vehicles.map { it.fuelType }.distinct().singleOrNull() ?: FuelType.SPECIAL_DIESEL
    val rateMap = rates.filter { it.quarterKey == quarter.key && it.fuelType == fuelType }
        .associate { it.jurisdiction to it.ratePerGallon }
    val sheet = IftaCalculator.worksheet(quarter, fuelType, stops, trips, rateMap)
    val reminder = filingReminder(today)
    val dueText = DateTimeFormatter.ofLocalizedDate(FormatStyle.LONG)

    FormColumn {
        Text("On this device only", color = MaterialTheme.colorScheme.onSurfaceVariant)
        if (carrier.name.isBlank()) {
            Surface(shape = RoundedCornerShape(16.dp), color = MaterialTheme.colorScheme.primaryContainer) {
                Text(
                    "Add your name in Settings. It is stamped on each fuel record as the purchaser.",
                    modifier = Modifier.padding(16.dp),
                )
            }
        }
        reminder?.let { (filing, window) ->
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = if (window == FilingWindow.OVERDUE) {
                    MaterialTheme.colorScheme.errorContainer
                } else {
                    MaterialTheme.colorScheme.secondaryContainer
                },
                modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).clickable(onClick = onOpenQuarter),
            ) {
                Column(Modifier.padding(16.dp)) {
                    Text(
                        if (window == FilingWindow.OVERDUE) "${filing.label} return is overdue" else "File ${filing.label} by ${filing.dueDate.format(dueText)}",
                        style = MaterialTheme.typography.titleMedium,
                    )
                    Text("Open the quarter worksheet.")
                }
            }
        }
        Surface(shape = RoundedCornerShape(24.dp), color = MaterialTheme.colorScheme.surfaceContainerHigh) {
            Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text("${quarter.label} · ${fuelType.label}", style = MaterialTheme.typography.titleMedium)
                Text("Due ${quarter.dueDate.format(dueText)}", color = MaterialTheme.colorScheme.onSurfaceVariant)
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    StatBlock(sheet.totalMiles.toString(), "miles")
                    StatBlock(sheet.totalGallons.toString(), "gallons")
                    StatBlock(sheet.mpg?.toPlainString() ?: "—", "mpg")
                }
                Text(
                    "${sheet.fuelStopCount} fuel stops · ${sheet.stopsMissingReceipt} missing a receipt",
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        if (vehicles.none { it.active }) {
            Text("Add a truck from the menu before you log fuel.")
        }
        Button(onClick = onLogFuel, modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp)) {
            Text("Log a fuel stop")
        }
        OutlinedButton(onClick = onLogTrip, modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp)) {
            Text("Log a trip")
        }
        SectionLabel("Recent fuel")
        if (stops.isEmpty()) {
            Text("When you fuel, take three photos: the pump, the odometer, and the receipt. Then enter the gallons, the reading, and the seller.")
        }
        stops.take(5).forEach { stop ->
            Column(
                Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .clickable { onOpenStop(stop.id) }
                    .padding(vertical = 8.dp),
            ) {
                Text("${formatIsoDate(stop.date)} · ${stop.jurisdiction} · ${stop.sellerName}", style = MaterialTheme.typography.titleMedium)
                Text(
                    "${formatVolume(stop.volumeGallons, carrier.volumeUnit)} · Unit ${stop.unitNumber}",
                    fontFamily = FontFamily.Monospace,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                if (!stop.hasReceipt) {
                    Text("No receipt photo", color = MaterialTheme.colorScheme.error)
                }
            }
        }
    }
}
