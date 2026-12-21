package com.iftalog.ui.home

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.iftalog.core.FilingWindow
import com.iftalog.core.FuelType
import com.iftalog.core.IftaCalculator
import com.iftalog.core.Quarter
import com.iftalog.core.Trip
import com.iftalog.core.filingReminder
import com.iftalog.core.parseIsoDate
import com.iftalog.ui.LogbookViewModel
import com.iftalog.ui.components.FormColumn
import com.iftalog.ui.components.LoadingBox
import com.iftalog.ui.components.SectionLabel
import com.iftalog.ui.formatIsoDate
import com.iftalog.ui.formatVolume
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.time.temporal.ChronoUnit
import kotlin.math.roundToInt

@Composable
fun HomeScreen(
    vm: LogbookViewModel,
    onLogFuel: () -> Unit,
    onLogTrip: () -> Unit,
    onOpenStop: (String) -> Unit,
    onOpenQuarter: () -> Unit,
    onOpenTrucks: () -> Unit,
    onOpenSettings: () -> Unit,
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
    val dueText = DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM)
    val paidGallons = sheet.lines.sumOf { it.taxPaidGallons }
    val quarterDays = ChronoUnit.DAYS.between(quarter.start, quarter.endInclusive) + 1
    val elapsedDays = ChronoUnit.DAYS.between(quarter.start, today).coerceIn(0L, quarterDays)
    val daysLeft = quarterDays - elapsedDays
    val scheme = MaterialTheme.colorScheme
    val slices = truckSlices(
        milesByTruck(trips, quarter),
        listOf(scheme.primary, scheme.tertiary, Color(0xFF9CC4FF), scheme.outline, Color(0xFF5C6B7C)),
    )

    FormColumn {
        if (vehicles.none { it.active }) {
            Text(
                "Add a truck before you log.",
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.clickable(onClick = onOpenTrucks),
            )
        }
        if (carrier.name.isBlank()) {
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = MaterialTheme.colorScheme.primaryContainer,
                modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).clickable(onClick = onOpenSettings),
            ) {
                Text(
                    "Add your name in Settings. It goes on each fuel stop.",
                    modifier = Modifier.padding(16.dp),
                )
            }
        }
        Button(onClick = onLogFuel, modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp)) {
            Text("Log a fuel stop")
        }
        OutlinedButton(onClick = onLogTrip, modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp)) {
            Text("Log a trip")
        }
        Surface(
            shape = RoundedCornerShape(24.dp),
            color = MaterialTheme.colorScheme.surfaceContainerHigh,
            modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(24.dp)).clickable(onClick = onOpenQuarter),
        ) {
            Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Column(Modifier.weight(1f)) {
                        Text(quarter.label, style = MaterialTheme.typography.titleLarge)
                        Text(fuelType.label, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Text(
                        "Due ${quarter.dueDate.format(dueText)}",
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(top = 4.dp),
                    )
                }
                Row(Modifier.fillMaxWidth()) {
                    RingStat(
                        fraction = share(sheet.taxableMiles, sheet.totalMiles),
                        value = sheet.totalMiles.toString(),
                        label = "Miles",
                        caption = if (sheet.totalMiles == 0L) "No miles" else "${sheet.taxableMiles} taxable",
                    )
                    RingStat(
                        fraction = share(paidGallons, sheet.totalGallons),
                        value = sheet.totalGallons.toString(),
                        label = "Gallons",
                        caption = when {
                            sheet.totalGallons == 0L -> "No fuel"
                            sheet.stopsMissingReceipt > 0 -> "${sheet.stopsMissingReceipt} no receipt"
                            else -> "Tax-paid"
                        },
                    )
                    RingStat(
                        fraction = elapsedDays.toFloat() / quarterDays.toFloat(),
                        value = daysLeft.toString(),
                        label = "Quarter",
                        caption = if (daysLeft == 0L) "Ended" else "Days left",
                    )
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
                    MiniStat(sheet.mpg?.toPlainString() ?: "—", "mpg")
                    MiniStat(sheet.fuelStopCount.toString(), "stops")
                    MiniStat(sheet.tripCount.toString(), "trips")
                }
            }
        }

        Surface(shape = RoundedCornerShape(24.dp), color = MaterialTheme.colorScheme.surfaceContainerHigh) {
            Column(Modifier.fillMaxWidth().padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text("Miles by truck", style = MaterialTheme.typography.titleMedium)
                if (slices.isEmpty()) {
                    Text("Log a trip to see miles by truck.", color = MaterialTheme.colorScheme.onSurfaceVariant)
                } else {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Donut(slices, Modifier.size(132.dp))
                        Column(
                            Modifier.padding(start = 16.dp).weight(1f),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            slices.forEach { slice ->
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Box(Modifier.size(10.dp).clip(CircleShape).background(slice.color))
                                    Text(
                                        if (slice.label == "Other") "Other" else "Unit ${slice.label}",
                                        modifier = Modifier.padding(start = 8.dp).weight(1f),
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    Text(
                                        slice.miles.roundToInt().toString(),
                                        fontFamily = FontFamily.Monospace,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                            }
                        }
                    }
                }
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
                        if (window == FilingWindow.OVERDUE) {
                            "${filing.label} return is overdue"
                        } else {
                            "File ${filing.label} by ${filing.dueDate.format(dueText)}"
                        },
                        style = MaterialTheme.typography.titleMedium,
                    )
                    Text("Review this quarter.")
                }
            }
        }
        SectionLabel("Recent fuel")
        if (stops.isEmpty()) {
            Text("Photo the pump, odometer, and receipt. Autofill fills the rest.")
        }
        stops.take(5).forEach { stop ->
            Column(
                Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .clickable { onOpenStop(stop.id) }
                    .padding(vertical = 8.dp),
            ) {
                Text(
                    "${formatIsoDate(stop.date)} · ${stop.jurisdiction} · ${stop.sellerName}",
                    style = MaterialTheme.typography.titleMedium,
                )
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

private fun share(part: Long, total: Long): Float = if (total <= 0L) 0f else part.toFloat() / total.toFloat()

private fun milesByTruck(trips: List<Trip>, quarter: Quarter): List<Pair<String, Double>> =
    trips.filter { trip -> parseIsoDate(trip.startDate)?.let(quarter::contains) == true }
        .groupBy { it.unitNumber.ifBlank { "Truck" } }
        .map { (unit, group) ->
            unit to group.sumOf { trip -> trip.legs.sumOf { leg -> if (leg.miles > 0.0) leg.miles else 0.0 } }
        }
        .filter { it.second > 0.0 }
        .sortedByDescending { it.second }

private fun truckSlices(miles: List<Pair<String, Double>>, colors: List<Color>): List<TruckSlice> {
    if (miles.isEmpty()) return emptyList()
    val top = miles.take(4)
    val rest = miles.drop(4).sumOf { it.second }
    val labeled = if (rest > 0.0) top + ("Other" to rest) else top
    return labeled.mapIndexed { index, (label, amount) ->
        TruckSlice(label, amount, colors[index % colors.size])
    }
}

private data class TruckSlice(val label: String, val miles: Double, val color: Color)

@Composable
private fun RowScope.RingStat(fraction: Float, value: String, label: String, caption: String) {
    val accent = MaterialTheme.colorScheme.primary
    val track = MaterialTheme.colorScheme.surfaceVariant
    Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.weight(1f)) {
        Box(Modifier.size(92.dp), contentAlignment = Alignment.Center) {
            Canvas(Modifier.fillMaxSize()) {
                val stroke = Stroke(width = 9.dp.toPx(), cap = StrokeCap.Round)
                val diameter = size.minDimension - stroke.width
                val topLeft = Offset((size.width - diameter) / 2f, (size.height - diameter) / 2f)
                val arc = Size(diameter, diameter)
                drawArc(track, 0f, 360f, false, topLeft, arc, style = stroke)
                val sweep = 360f * fraction.coerceIn(0f, 1f)
                if (sweep > 0f) drawArc(accent, -90f, sweep, false, topLeft, arc, style = stroke)
            }
            Text(
                value,
                fontFamily = FontFamily.Monospace,
                fontWeight = FontWeight.SemiBold,
                fontSize = 16.sp,
                maxLines = 1,
            )
        }
        Text(label, style = MaterialTheme.typography.labelLarge, modifier = Modifier.padding(top = 6.dp))
        Text(
            caption,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun Donut(slices: List<TruckSlice>, modifier: Modifier = Modifier) {
    val track = MaterialTheme.colorScheme.surfaceVariant
    val total = slices.sumOf { it.miles }.toFloat()
    Box(modifier, contentAlignment = Alignment.Center) {
        Canvas(Modifier.fillMaxSize()) {
            val stroke = Stroke(width = 16.dp.toPx(), cap = StrokeCap.Butt)
            val diameter = size.minDimension - stroke.width
            val topLeft = Offset((size.width - diameter) / 2f, (size.height - diameter) / 2f)
            val arc = Size(diameter, diameter)
            drawArc(track, 0f, 360f, false, topLeft, arc, style = stroke)
            if (total <= 0f) return@Canvas
            val gap = if (slices.size > 1) 4f else 0f
            var angle = -90f
            slices.forEach { slice ->
                val sweep = 360f * (slice.miles.toFloat() / total)
                val drawn = (sweep - gap).coerceAtLeast(0.5f)
                drawArc(slice.color, angle + gap / 2f, drawn, false, topLeft, arc, style = stroke)
                angle += sweep
            }
        }
        Text(
            slices.sumOf { it.miles }.roundToInt().toString(),
            fontFamily = FontFamily.Monospace,
            fontWeight = FontWeight.SemiBold,
            fontSize = 16.sp,
        )
    }
}

@Composable
private fun MiniStat(value: String, label: String) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(value, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.SemiBold)
        Text(label, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}
