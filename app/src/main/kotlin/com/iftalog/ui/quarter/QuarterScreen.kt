package com.iftalog.ui.quarter

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.iftalog.core.FuelType
import com.iftalog.core.IftaCalculator
import com.iftalog.core.JurisdictionLine
import com.iftalog.core.Quarter
import com.iftalog.core.TaxRate
import com.iftalog.core.formatDollars
import com.iftalog.core.formatRate
import com.iftalog.core.parseUserDecimal
import com.iftalog.core.plainDecimal
import com.iftalog.core.renderWorksheet
import com.iftalog.ui.LogbookViewModel
import com.iftalog.ui.components.FormColumn
import com.iftalog.ui.shareText
import com.iftalog.ui.shareUri
import com.iftalog.ui.components.LoadingBox
import com.iftalog.ui.components.SectionLabel
import com.iftalog.ui.components.StatBlock
import java.math.BigDecimal
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import kotlin.math.abs

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun QuarterScreen(vm: LogbookViewModel) {
    val stops = vm.stops.collectAsStateWithLifecycle().value
    val trips = vm.trips.collectAsStateWithLifecycle().value
    val carrier = vm.carrier.collectAsStateWithLifecycle().value
    val rates = vm.rates.collectAsStateWithLifecycle().value
    val today = LocalDate.now()
    var year by rememberSaveable { mutableIntState(Quarter.containing(today).year) }
    var number by rememberSaveable { mutableIntState(Quarter.containing(today).number) }
    var fuelName by rememberSaveable { mutableStateOf(FuelType.SPECIAL_DIESEL.name) }
    if (stops == null || trips == null || carrier == null || rates == null) {
        LoadingBox()
        return
    }
    val quarter = Quarter(year, number)
    val fuelType = runCatching { FuelType.valueOf(fuelName) }.getOrDefault(FuelType.SPECIAL_DIESEL)
    val rateMap = rates.filter { it.quarterKey == quarter.key && it.fuelType == fuelType }
        .associate { it.jurisdiction to it.ratePerGallon }
    val sheet = IftaCalculator.worksheet(quarter, fuelType, stops, trips, rateMap)
    val context = LocalContext.current
    val due = DateTimeFormatter.ofLocalizedDate(FormatStyle.LONG)
    val gap = sheet.odometerSpanMiles?.let { it - sheet.loggedMilesExact }

    FormColumn {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween, modifier = Modifier.fillMaxWidth()) {
            OutlinedButton(onClick = {
                val previous = quarter.previous()
                year = previous.year
                number = previous.number
            }) { Text("Prev") }
            Text(quarter.label, style = MaterialTheme.typography.headlineMedium)
            OutlinedButton(onClick = {
                val next = quarter.next()
                year = next.year
                number = next.number
            }) { Text("Next") }
        }
        Text("${quarter.start} through ${quarter.endInclusive}. Due ${quarter.dueDate.format(due)}.")
        Text(fuelType.label, style = MaterialTheme.typography.titleMedium)
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf(FuelType.SPECIAL_DIESEL, FuelType.GASOLINE, FuelType.BIODIESEL).forEach { type ->
                FilterChip(
                    selected = type == fuelType,
                    onClick = { fuelName = type.name },
                    label = { Text(type.label.substringBefore(" ")) },
                    modifier = Modifier.weight(1f),
                )
            }
        }
        Surface(shape = RoundedCornerShape(24.dp), color = MaterialTheme.colorScheme.surfaceContainerHigh) {
            Row(Modifier.fillMaxWidth().heightIn(min = 88.dp), horizontalArrangement = Arrangement.SpaceEvenly, verticalAlignment = Alignment.CenterVertically) {
                StatBlock(sheet.totalMiles.toString(), "total mi")
                StatBlock(sheet.taxableMiles.toString(), "taxable mi")
                StatBlock(sheet.totalGallons.toString(), "gallons")
                StatBlock(sheet.mpg?.toPlainString() ?: "—", "mpg")
            }
        }
        Text(
            "Entered ${plainDecimal(sheet.exactMiles, 1)} mi and ${plainDecimal(sheet.exactGallons, 3)} gal. The return uses miles and gallons rounded per jurisdiction.",
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        if (sheet.mpg == null && sheet.fuelStopCount == 0 && sheet.tripCount == 0) {
            Text("Log fuel and add trips with miles by state. This worksheet fills in from those records.")
        } else if (sheet.mpg == null && sheet.totalMiles == 0L && sheet.totalGallons > 0L) {
            Text("Fuel is logged. Add a trip with miles in each state before taxable gallons can be calculated. Nothing here is a credit yet.")
        } else if (sheet.mpg == null && sheet.totalGallons == 0L && sheet.totalMiles > 0L) {
            Text("Miles are logged. Add the fuel you bought this quarter to compute miles per gallon.")
        }
        if (sheet.stopsMissingReceipt > 0) {
            Text(
                "${sheet.stopsMissingReceipt} stop(s) have no receipt photo. Those gallons stay in total fuel and are not tax-paid.",
                color = MaterialTheme.colorScheme.error,
            )
        }
        if (gap != null) {
            Text(
                "Odometer span ${plainDecimal(sheet.odometerSpanMiles ?: 0.0, 1)} mi. Trip legs ${plainDecimal(sheet.loggedMilesExact, 1)} mi. Difference ${plainDecimal(gap, 1)} mi.",
                color = if (abs(gap) > 5.0) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        SectionLabel("By jurisdiction")
        Text("Enter the rate per US gallon from this quarter's IFTA rate sheet, including any surcharge.", color = MaterialTheme.colorScheme.onSurfaceVariant)
        sheet.lines.forEach { line ->
            JurisdictionCard(line, quarter, fuelType, rateMap[line.code], vm)
        }
        if (sheet.lines.isEmpty()) {
            Text("No miles or fuel for this fuel type in ${quarter.label}.")
        }
        sheet.taxKnown?.let { tax ->
            val label = if (tax.signum() < 0) "Credit where a rate is entered" else "Tax where a rate is entered"
            Text("$label ${formatDollars(tax.abs())}", style = MaterialTheme.typography.titleLarge)
        }
        if (sheet.jurisdictionsMissingRate > 0) {
            Text("${sheet.jurisdictionsMissingRate} jurisdiction(s) still need a rate.")
        }
        Button(
            onClick = {
                val text = renderWorksheet(sheet, carrier.name, carrier.iftaLicense)
                shareText(context, text, "IFTA ${quarter.label}")
            },
            modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp),
        ) {
            Icon(Icons.Filled.Share, contentDescription = null)
            Text("  Share worksheet")
        }
        OutlinedButton(
            onClick = {
                vm.exportQuarter(quarter, fuelType) { uri ->
                    shareUri(context, uri, "application/zip", "IFTA ${quarter.key}")
                }
            },
            modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp),
        ) { Text("Export CSV zip") }
        Text(
            "This is a worksheet. It does not file the return, and IFTA Log is not affiliated with IFTA, Inc.",
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun JurisdictionCard(
    line: JurisdictionLine,
    quarter: Quarter,
    fuelType: FuelType,
    savedRate: Double?,
    vm: LogbookViewModel,
) {
    var draft by remember(line.code, quarter.key, fuelType, savedRate) {
        mutableStateOf(savedRate?.let { formatRate(BigDecimal.valueOf(it)) }.orEmpty())
    }
    var focused by remember { mutableStateOf(false) }
    Surface(shape = RoundedCornerShape(16.dp), color = MaterialTheme.colorScheme.surfaceContainerHigh) {
        Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text("${line.name} (${line.code})", style = MaterialTheme.typography.titleMedium, modifier = Modifier.fillMaxWidth())
            Text(
                "${line.taxableMiles} taxable mi · ${line.taxableGallons?.toString() ?: "—"} taxable gal · ${line.taxPaidGallons} tax-paid gal",
                fontFamily = FontFamily.Monospace,
            )
            val net = line.netGallons
            if (net != null) {
                val netLabel = if (net < 0) "${-net} gal credit" else "$net gal due"
                Text("Net $netLabel", fontFamily = FontFamily.Monospace)
            }
            OutlinedTextField(
                value = draft,
                onValueChange = { draft = it },
                label = { Text("Rate per US gallon") },
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                modifier = Modifier
                    .fillMaxWidth()
                    .onFocusChanged { state ->
                        if (focused && !state.isFocused) {
                            commitRate(draft, quarter, fuelType, line.code, vm)
                        }
                        focused = state.isFocused
                    },
            )
            line.tax?.let { tax ->
                val caption = if (tax.signum() < 0) "Credit ${formatDollars(tax.abs())}" else "Tax ${formatDollars(tax)}"
                Text(caption, style = MaterialTheme.typography.titleMedium)
            }
        }
    }
}

private fun commitRate(draft: String, quarter: Quarter, fuelType: FuelType, code: String, vm: LogbookViewModel) {
    val trimmed = draft.trim()
    if (trimmed.isEmpty()) {
        vm.deleteRate(quarter.key, code, fuelType)
        return
    }
    val parsed = parseUserDecimal(trimmed) ?: return
    if (parsed < 0.0) return
    vm.saveRate(TaxRate(quarter.key, code, fuelType, parsed))
}

private fun mutableIntState(value: Int) = mutableStateOf(value)
