package com.iftalog.ui

import com.iftalog.core.DistanceUnit
import com.iftalog.core.Units
import com.iftalog.core.VolumeUnit
import com.iftalog.core.parseIsoDate
import com.iftalog.core.plainDecimal
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle

private val longDate: DateTimeFormatter = DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM)

fun formatIsoDate(iso: String): String = parseIsoDate(iso)?.format(longDate) ?: iso

fun formatDistance(miles: Double, unit: DistanceUnit, places: Int = 1): String {
    val shown = Units.fromMiles(miles, unit)
    return plainDecimal(shown, places) + " " + unit.short
}

fun formatVolume(gallons: Double, unit: VolumeUnit, places: Int = 1): String {
    val shown = Units.fromGallons(gallons, unit)
    return plainDecimal(shown, places) + " " + unit.short
}

fun formatEntryNumber(value: Double, places: Int): String = plainDecimal(value, places)
