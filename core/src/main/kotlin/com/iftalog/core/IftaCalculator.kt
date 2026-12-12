package com.iftalog.core

import java.math.BigDecimal
import java.math.RoundingMode

data class JurisdictionLine(
    val code: String,
    val name: String,
    val totalMiles: Long,
    val taxableMiles: Long,
    val taxableGallons: Long?,
    val taxPaidGallons: Long,
    val netGallons: Long?,
    val ratePerGallon: BigDecimal?,
    val tax: BigDecimal?,
)

data class QuarterWorksheet(
    val quarter: Quarter,
    val fuelType: FuelType,
    val totalMiles: Long,
    val taxableMiles: Long,
    val totalGallons: Long,
    val mpg: BigDecimal?,
    val lines: List<JurisdictionLine>,
    val taxKnown: BigDecimal?,
    val jurisdictionsMissingRate: Int,
    val stopsMissingReceipt: Int,
    val fuelStopCount: Int,
    val tripCount: Int,
    val odometerSpanMiles: Double?,
    val loggedMilesExact: Double,
    val exactGallons: Double,
    val exactMiles: Double,
)

/**
 * Builds one fuel type's IFTA worksheet for a quarter.
 *
 * Miles are totaled by jurisdiction and then rounded to the nearest mile.
 * Gallons are totaled and then rounded to the nearest gallon. Fleet mpg is
 * total rounded miles divided by total rounded gallons, shown to two decimals.
 * Taxable gallons in a jurisdiction are that jurisdiction's rounded taxable
 * miles divided by the two-decimal mpg, rounded to the nearest gallon.
 *
 * Gallons with no receipt photo stay in total fuel. They are not tax-paid.
 * A missing receipt does not remove fuel from the mpg denominator.
 */
object IftaCalculator {
    fun worksheet(
        quarter: Quarter,
        fuelType: FuelType,
        stops: List<FuelStop>,
        trips: List<Trip>,
        rates: Map<String, Double>,
    ): QuarterWorksheet {
        val fuelStops = stops.filter { stop ->
            stop.fuelType == fuelType && parseIsoDate(stop.date)?.let(quarter::contains) == true
        }
        val fuelTrips = trips.filter { trip ->
            trip.fuelType == fuelType && parseIsoDate(trip.startDate)?.let(quarter::contains) == true
        }

        data class Acc(var miles: Double = 0.0, var taxable: Double = 0.0, var paid: Double = 0.0)
        val buckets = linkedMapOf<String, Acc>()
        fun bucket(code: String) = buckets.getOrPut(code) { Acc() }

        var exactMiles = 0.0
        for (trip in fuelTrips) {
            for (leg in trip.legs) {
                val miles = if (leg.miles > 0.0) leg.miles else 0.0
                exactMiles += miles
                val acc = bucket(leg.jurisdiction)
                acc.miles += miles
                if (leg.taxable) acc.taxable += miles
            }
        }

        var exactGallons = 0.0
        var missingReceipt = 0
        for (stop in fuelStops) {
            val gallons = if (stop.volumeGallons > 0.0) stop.volumeGallons else 0.0
            exactGallons += gallons
            if (stop.hasReceipt) {
                bucket(stop.jurisdiction).paid += gallons
            } else {
                missingReceipt += 1
            }
        }

        val totalMiles = buckets.values.sumOf { roundToLong(it.miles) }
        val taxableMiles = buckets.values.sumOf { roundToLong(it.taxable) }
        val totalGallons = roundToLong(exactGallons)
        val mpg = if (totalGallons == 0L || totalMiles == 0L) {
            null
        } else {
            BigDecimal.valueOf(totalMiles)
                .divide(BigDecimal.valueOf(totalGallons), 2, RoundingMode.HALF_UP)
                .takeUnless { it.compareTo(BigDecimal.ZERO) == 0 }
        }

        val lines = buckets.map { (code, acc) ->
            val roundedTaxable = roundToLong(acc.taxable)
            val taxableGallons = mpg?.let { taxableGallons(roundedTaxable, it) }
            val paid = roundToLong(acc.paid)
            val net = taxableGallons?.minus(paid)
            val rate = rates[code]?.let { BigDecimal.valueOf(it) }
            val tax = if (net != null && rate != null) {
                BigDecimal.valueOf(net).multiply(rate).setScale(2, RoundingMode.HALF_UP)
            } else {
                null
            }
            val known = Jurisdictions.find(code)
            JurisdictionLine(
                code = code,
                name = known?.name ?: code,
                totalMiles = roundToLong(acc.miles),
                taxableMiles = roundedTaxable,
                taxableGallons = taxableGallons,
                taxPaidGallons = paid,
                netGallons = net,
                ratePerGallon = rate,
                tax = tax,
            )
        }.sortedWith(compareBy({ countryRank(it.code) }, { it.code }))

        val knownTaxes = lines.mapNotNull { it.tax }
        val taxKnown = if (knownTaxes.isEmpty()) {
            null
        } else {
            knownTaxes.fold(BigDecimal.ZERO, BigDecimal::add).setScale(2, RoundingMode.HALF_UP)
        }

        return QuarterWorksheet(
            quarter = quarter,
            fuelType = fuelType,
            totalMiles = totalMiles,
            taxableMiles = taxableMiles,
            totalGallons = totalGallons,
            mpg = mpg,
            lines = lines,
            taxKnown = taxKnown,
            jurisdictionsMissingRate = lines.count { line ->
                line.ratePerGallon == null && (line.taxableMiles > 0L || line.taxPaidGallons > 0L)
            },
            stopsMissingReceipt = missingReceipt,
            fuelStopCount = fuelStops.size,
            tripCount = fuelTrips.size,
            odometerSpanMiles = odometerSpan(fuelStops, fuelTrips),
            loggedMilesExact = exactMiles,
            exactGallons = exactGallons,
            exactMiles = exactMiles,
        )
    }
}

internal fun roundToLong(value: Double): Long =
    BigDecimal.valueOf(value).setScale(0, RoundingMode.HALF_UP).longValueExact()

internal fun taxableGallons(miles: Long, mpg: BigDecimal): Long {
    if (mpg.compareTo(BigDecimal.ZERO) == 0) return 0L
    return BigDecimal.valueOf(miles)
        .divide(mpg, 8, RoundingMode.HALF_UP)
        .setScale(0, RoundingMode.HALF_UP)
        .longValueExact()
}

internal fun odometerSpan(stops: List<FuelStop>, trips: List<Trip>): Double? {
    val readings = linkedMapOf<String, MutableList<Double>>()
    fun add(vehicleId: String, value: Double?) {
        if (value == null) return
        readings.getOrPut(vehicleId) { mutableListOf() }.add(value)
    }
    for (stop in stops) add(stop.vehicleId, stop.odometerMiles)
    for (trip in trips) {
        add(trip.vehicleId, trip.beginOdometerMiles)
        add(trip.vehicleId, trip.endOdometerMiles)
    }
    var span = 0.0
    var any = false
    for (values in readings.values) {
        if (values.size >= 2) {
            span += values.max() - values.min()
            any = true
        }
    }
    return if (any) span else null
}

private fun countryRank(code: String): Int = when (Jurisdictions.find(code)?.country) {
    "US" -> 0
    "CA" -> 1
    else -> 2
}

fun formatDollars(amount: BigDecimal): String {
    val scaled = amount.setScale(2, RoundingMode.HALF_UP)
    val body = scaled.abs().toPlainString()
    return if (scaled.signum() < 0) "-$$body" else "$$body"
}

fun formatRate(rate: BigDecimal): String =
    rate.setScale(4, RoundingMode.HALF_UP).toPlainString()
