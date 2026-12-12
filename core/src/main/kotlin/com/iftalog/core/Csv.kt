package com.iftalog.core

import java.util.Locale

object Csv {
    fun fuelStops(stops: List<FuelStop>): String = buildString {
        append('\uFEFF')
        appendLine(row(
            "Date",
            "Time",
            "Unit",
            "Purchaser",
            "Jurisdiction",
            "Seller",
            "Street",
            "City",
            "Postal",
            "Fuel type",
            "Gallons",
            "Liters",
            "Total amount",
            "Odometer miles",
            "Odometer km",
            "Receipt on file",
            "Pump photo",
            "Odometer photo",
            "Receipt photo",
            "Notes",
        ))
        for (stop in stops.sortedWith(compareBy({ it.date }, { it.time }))) {
            appendLine(row(
                stop.date,
                stop.time,
                stop.unitNumber,
                stop.purchaserName,
                stop.jurisdiction,
                stop.sellerName,
                stop.sellerStreet,
                stop.sellerCity,
                stop.sellerPostal,
                stop.fuelType.label,
                plainDecimal(stop.volumeGallons, 3),
                plainDecimal(Units.fromGallons(stop.volumeGallons, VolumeUnit.LITERS), 3),
                stop.totalAmount?.let { plainDecimal(it, 2) }.orEmpty(),
                stop.odometerMiles?.let { plainDecimal(it, 1) }.orEmpty(),
                stop.odometerMiles?.let { plainDecimal(Units.fromMiles(it, DistanceUnit.KILOMETERS), 1) }.orEmpty(),
                if (stop.hasReceipt) "yes" else "no",
                stop.pumpPhoto.orEmpty(),
                stop.odometerPhoto.orEmpty(),
                stop.receiptPhoto.orEmpty(),
                stop.notes,
            ))
        }
    }

    fun trips(trips: List<Trip>): String = buildString {
        append('\uFEFF')
        appendLine(row(
            "Start",
            "End",
            "Unit",
            "Fuel type",
            "Origin city",
            "Origin jurisdiction",
            "Destination city",
            "Destination jurisdiction",
            "Route",
            "Begin odometer miles",
            "End odometer miles",
            "Jurisdiction",
            "Miles",
            "Kilometers",
            "Taxable",
            "Notes",
        ))
        for (trip in trips.sortedBy { it.startDate }) {
            if (trip.legs.isEmpty()) {
                appendLine(tripRow(trip, null))
            } else {
                for (leg in trip.legs) appendLine(tripRow(trip, leg))
            }
        }
    }

    fun worksheet(sheet: QuarterWorksheet): String = buildString {
        append('\uFEFF')
        appendLine(row(
            "Quarter",
            "Fuel type",
            "Jurisdiction",
            "Total miles",
            "Taxable miles",
            "Taxable gallons",
            "Tax-paid gallons",
            "Net gallons",
            "Rate per gallon",
            "Tax",
        ))
        for (line in sheet.lines) {
            appendLine(row(
                sheet.quarter.key,
                sheet.fuelType.label,
                line.code,
                line.totalMiles.toString(),
                line.taxableMiles.toString(),
                line.taxableGallons?.toString().orEmpty(),
                line.taxPaidGallons.toString(),
                line.netGallons?.toString().orEmpty(),
                line.ratePerGallon?.let(::formatRate).orEmpty(),
                line.tax?.let(::formatDollars).orEmpty(),
            ))
        }
    }

    private fun tripRow(trip: Trip, leg: TripLeg?): String = row(
        trip.startDate,
        trip.endDate,
        trip.unitNumber,
        trip.fuelType.label,
        trip.originCity,
        trip.originJurisdiction,
        trip.destinationCity,
        trip.destinationJurisdiction,
        trip.route,
        trip.beginOdometerMiles?.let { plainDecimal(it, 1) }.orEmpty(),
        trip.endOdometerMiles?.let { plainDecimal(it, 1) }.orEmpty(),
        leg?.jurisdiction.orEmpty(),
        leg?.let { plainDecimal(it.miles, 1) }.orEmpty(),
        leg?.let { plainDecimal(Units.fromMiles(it.miles, DistanceUnit.KILOMETERS), 1) }.orEmpty(),
        when (leg?.taxable) {
            true -> "yes"
            false -> "no"
            null -> ""
        },
        trip.notes,
    )
}

fun renderWorksheet(sheet: QuarterWorksheet, carrierName: String, iftaLicense: String): String = buildString {
    appendLine("IFTA worksheet ${sheet.quarter.label}")
    appendLine("Fuel: ${sheet.fuelType.label}")
    if (carrierName.isNotBlank()) appendLine("Carrier: $carrierName")
    if (iftaLicense.isNotBlank()) appendLine("IFTA license: $iftaLicense")
    appendLine("Period: ${sheet.quarter.start} through ${sheet.quarter.endInclusive}")
    appendLine("Return due: ${sheet.quarter.dueDate}")
    appendLine()
    appendLine("Total miles: ${sheet.totalMiles}")
    appendLine("Taxable miles: ${sheet.taxableMiles}")
    appendLine("Total gallons: ${sheet.totalGallons}")
    appendLine("Average mpg: ${sheet.mpg?.toPlainString() ?: "n/a"}")
    appendLine("Fuel stops: ${sheet.fuelStopCount}")
    appendLine("Stops missing a receipt photo: ${sheet.stopsMissingReceipt}")
    appendLine()
    appendLine("Jurisdiction | taxable miles | taxable gal | tax-paid gal | net gal | rate | tax")
    for (line in sheet.lines) {
        val tax = when {
            line.tax == null -> "rate needed"
            line.tax.signum() < 0 -> "credit ${formatDollars(line.tax.abs())}"
            else -> formatDollars(line.tax)
        }
        appendLine(
            String.format(
                Locale.US,
                "%s | %d | %s | %d | %s | %s | %s",
                line.code,
                line.taxableMiles,
                line.taxableGallons?.toString() ?: "n/a",
                line.taxPaidGallons,
                line.netGallons?.toString() ?: "n/a",
                line.ratePerGallon?.let(::formatRate) ?: "n/a",
                tax,
            ),
        )
    }
    appendLine()
    if (sheet.taxKnown != null) {
        val total = sheet.taxKnown
        if (total.signum() < 0) {
            appendLine("Tax where a rate was entered: credit ${formatDollars(total.abs())}")
        } else {
            appendLine("Tax where a rate was entered: ${formatDollars(total)}")
        }
    }
    if (sheet.jurisdictionsMissingRate > 0) {
        appendLine("Jurisdictions still needing a rate: ${sheet.jurisdictionsMissingRate}")
    }
    appendLine()
    appendLine("Miles and gallons on this worksheet are rounded to the nearest whole number, jurisdiction by jurisdiction, then totaled.")
    appendLine("Enter rates from the quarterly IFTA tax rate sheet, including any surcharge.")
    appendLine("Gallons with no receipt photo stay in total fuel and are excluded from tax-paid gallons.")
    appendLine("This is a worksheet. It does not file the return.")
}

private fun row(vararg cells: String): String = cells.joinToString(",") { cell(it) }

private fun cell(value: String): String = "\"" + value.replace("\"", "\"\"") + "\""
