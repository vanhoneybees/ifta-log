package com.iftalog.core

import java.math.BigDecimal
import java.math.RoundingMode
import java.time.LocalDate
import java.util.Locale

enum class FuelType(val label: String) {
    SPECIAL_DIESEL("Special diesel"),
    GASOLINE("Gasoline"),
    BIODIESEL("Biodiesel"),
    PROPANE("Propane (LPG)"),
    CNG("Compressed natural gas"),
    LNG("Liquefied natural gas"),
    ETHANOL("Ethanol (E85)"),
    METHANOL("Methanol (M85)"),
    OTHER("Other"),
}

enum class DistanceUnit(val singular: String, val plural: String, val short: String) {
    MILES("mile", "miles", "mi"),
    KILOMETERS("kilometer", "kilometers", "km"),
}

enum class VolumeUnit(val singular: String, val plural: String, val short: String) {
    GALLONS("gallon", "gallons", "gal"),
    LITERS("liter", "liters", "L"),
}

data class Jurisdiction(val code: String, val name: String, val country: String)

object Jurisdictions {
    val all: List<Jurisdiction> = us.map { (code, name) -> Jurisdiction(code, name, "US") } +
        canada.map { (code, name) -> Jurisdiction(code, name, "CA") }

    private val byCode: Map<String, Jurisdiction> = all.associateBy { it.code }

    fun find(code: String): Jurisdiction? = byCode[code]

    fun label(code: String): String {
        val found = byCode[code] ?: return code
        return "${found.name} (${found.code})"
    }

    val unitedStates: List<Jurisdiction> = all.filter { it.country == "US" }
    val canadaMembers: List<Jurisdiction> = all.filter { it.country == "CA" }
}

private val us = listOf(
    "AL" to "Alabama",
    "AK" to "Alaska",
    "AZ" to "Arizona",
    "AR" to "Arkansas",
    "CA" to "California",
    "CO" to "Colorado",
    "CT" to "Connecticut",
    "DE" to "Delaware",
    "DC" to "District of Columbia",
    "FL" to "Florida",
    "GA" to "Georgia",
    "ID" to "Idaho",
    "IL" to "Illinois",
    "IN" to "Indiana",
    "IA" to "Iowa",
    "KS" to "Kansas",
    "KY" to "Kentucky",
    "LA" to "Louisiana",
    "ME" to "Maine",
    "MD" to "Maryland",
    "MA" to "Massachusetts",
    "MI" to "Michigan",
    "MN" to "Minnesota",
    "MS" to "Mississippi",
    "MO" to "Missouri",
    "MT" to "Montana",
    "NE" to "Nebraska",
    "NV" to "Nevada",
    "NH" to "New Hampshire",
    "NJ" to "New Jersey",
    "NM" to "New Mexico",
    "NY" to "New York",
    "NC" to "North Carolina",
    "ND" to "North Dakota",
    "OH" to "Ohio",
    "OK" to "Oklahoma",
    "OR" to "Oregon",
    "PA" to "Pennsylvania",
    "RI" to "Rhode Island",
    "SC" to "South Carolina",
    "SD" to "South Dakota",
    "TN" to "Tennessee",
    "TX" to "Texas",
    "UT" to "Utah",
    "VT" to "Vermont",
    "VA" to "Virginia",
    "WA" to "Washington",
    "WV" to "West Virginia",
    "WI" to "Wisconsin",
    "WY" to "Wyoming",
)

private val canada = listOf(
    "AB" to "Alberta",
    "BC" to "British Columbia",
    "MB" to "Manitoba",
    "NB" to "New Brunswick",
    "NL" to "Newfoundland and Labrador",
    "NS" to "Nova Scotia",
    "ON" to "Ontario",
    "PE" to "Prince Edward Island",
    "QC" to "Quebec",
    "SK" to "Saskatchewan",
)

/** Miles and US gallons are the stored units. Entry screens convert. */
object Units {
    const val LITERS_PER_GALLON = 3.785411784
    const val GALLONS_PER_LITER = 1.0 / LITERS_PER_GALLON
    const val KILOMETERS_PER_MILE = 1.609344
    const val MILES_PER_KILOMETER = 1.0 / KILOMETERS_PER_MILE

    fun toMiles(value: Double, unit: DistanceUnit): Double = when (unit) {
        DistanceUnit.MILES -> value
        DistanceUnit.KILOMETERS -> value * MILES_PER_KILOMETER
    }

    fun fromMiles(miles: Double, unit: DistanceUnit): Double = when (unit) {
        DistanceUnit.MILES -> miles
        DistanceUnit.KILOMETERS -> miles * KILOMETERS_PER_MILE
    }

    fun toGallons(value: Double, unit: VolumeUnit): Double = when (unit) {
        VolumeUnit.GALLONS -> value
        VolumeUnit.LITERS -> value * GALLONS_PER_LITER
    }

    fun fromGallons(gallons: Double, unit: VolumeUnit): Double = when (unit) {
        VolumeUnit.GALLONS -> gallons
        VolumeUnit.LITERS -> gallons * LITERS_PER_GALLON
    }
}

data class Quarter(val year: Int, val number: Int) {
    init {
        require(number in 1..4) { "Quarter must be 1..4" }
    }

    val key: String = "${year}Q$number"
    val label: String = "Q$number $year"

    val start: LocalDate = LocalDate.of(year, (number - 1) * 3 + 1, 1)
    val endInclusive: LocalDate = start.plusMonths(3).minusDays(1)

    val dueDate: LocalDate = when (number) {
        1 -> LocalDate.of(year, 4, 30)
        2 -> LocalDate.of(year, 7, 31)
        3 -> LocalDate.of(year, 10, 31)
        else -> LocalDate.of(year + 1, 1, 31)
    }

    fun contains(date: LocalDate): Boolean = !date.isBefore(start) && !date.isAfter(endInclusive)

    fun previous(): Quarter = if (number == 1) Quarter(year - 1, 4) else Quarter(year, number - 1)

    fun next(): Quarter = if (number == 4) Quarter(year + 1, 1) else Quarter(year, number + 1)

    companion object {
        fun containing(date: LocalDate): Quarter = Quarter(date.year, (date.monthValue - 1) / 3 + 1)

        fun fromKey(key: String): Quarter? {
            val match = KEY.matchEntire(key) ?: return null
            return Quarter(match.groupValues[1].toInt(), match.groupValues[2].toInt())
        }

        private val KEY = Regex("""(\d{4})Q([1-4])""")
    }
}

enum class FilingWindow { DUE, OVERDUE }

fun filingReminder(today: LocalDate): Pair<Quarter, FilingWindow>? {
    val previous = Quarter.containing(today).previous()
    val due = previous.dueDate
    return when {
        !today.isAfter(due) -> previous to FilingWindow.DUE
        !today.isAfter(due.plusDays(45)) -> previous to FilingWindow.OVERDUE
        else -> null
    }
}

data class Carrier(
    val name: String,
    val iftaLicense: String,
    val baseJurisdiction: String,
    val distanceUnit: DistanceUnit,
    val volumeUnit: VolumeUnit,
) {
    companion object {
        val EMPTY = Carrier(
            name = "",
            iftaLicense = "",
            baseJurisdiction = "",
            distanceUnit = DistanceUnit.MILES,
            volumeUnit = VolumeUnit.GALLONS,
        )
    }
}

data class Vehicle(
    val id: String,
    val unitNumber: String,
    val vin: String,
    val plate: String,
    val fleetNumber: String,
    val fuelType: FuelType,
    val active: Boolean,
)

data class FuelStop(
    val id: String,
    val vehicleId: String,
    val unitNumber: String,
    val purchaserName: String,
    val date: String,
    val time: String,
    val jurisdiction: String,
    val sellerName: String,
    val sellerStreet: String,
    val sellerCity: String,
    val sellerPostal: String,
    val fuelType: FuelType,
    val volumeGallons: Double,
    val totalAmount: Double?,
    val odometerMiles: Double?,
    val pumpPhoto: String?,
    val odometerPhoto: String?,
    val receiptPhoto: String?,
    val notes: String,
) {
    val hasReceipt: Boolean get() = !receiptPhoto.isNullOrBlank()
}

data class TripLeg(
    val id: String,
    val jurisdiction: String,
    val miles: Double,
    val taxable: Boolean,
)

data class Trip(
    val id: String,
    val vehicleId: String,
    val unitNumber: String,
    val fuelType: FuelType,
    val startDate: String,
    val endDate: String,
    val originCity: String,
    val originJurisdiction: String,
    val destinationCity: String,
    val destinationJurisdiction: String,
    val route: String,
    val beginOdometerMiles: Double?,
    val endOdometerMiles: Double?,
    val notes: String,
    val legs: List<TripLeg>,
)

data class TaxRate(
    val quarterKey: String,
    val jurisdiction: String,
    val fuelType: FuelType,
    val ratePerGallon: Double,
)

fun parseIsoDate(value: String): LocalDate? = runCatching { LocalDate.parse(value) }.getOrNull()

/** Accepts 9:05 and 09:05. Returns null when the text is not a time of day. */
fun normalizeTime(raw: String): String? {
    val parts = raw.trim().split(":")
    if (parts.size != 2) return null
    val hour = parts[0].toIntOrNull() ?: return null
    val minute = parts[1].toIntOrNull() ?: return null
    if (hour !in 0..23 || minute !in 0..59) return null
    return "%02d:%02d".format(Locale.US, hour, minute)
}

/**
 * Parses a number typed on a phone. A comma is a thousands separator when a dot
 * is also present, and a decimal separator when it is the only mark.
 * "1,234" stays one thousand two hundred thirty four.
 */
fun parseUserDecimal(raw: String): Double? {
    var text = raw.trim().replace(" ", "").replace("\u00A0", "")
    if (text.isEmpty()) return null
    val lastComma = text.lastIndexOf(',')
    val lastDot = text.lastIndexOf('.')
    text = when {
        lastComma >= 0 && lastDot >= 0 && lastComma > lastDot ->
            text.replace(".", "").replace(',', '.')
        lastComma >= 0 && lastDot >= 0 -> text.replace(",", "")
        lastComma >= 0 && text.count { it == ',' } == 1 && text.substringAfter(',').length != 3 ->
            text.replace(',', '.')
        else -> text.replace(",", "")
    }
    if (text.count { it == '.' } > 1) return null
    return text.toDoubleOrNull()
}

fun plainDecimal(value: Double, scale: Int): String =
    BigDecimal.valueOf(value).setScale(scale, RoundingMode.HALF_UP).stripTrailingZeros().toPlainString()

fun sellerLine(stop: FuelStop): String = listOf(
    stop.sellerStreet,
    stop.sellerCity,
    stop.jurisdiction,
    stop.sellerPostal,
).filter { it.isNotBlank() }.joinToString(", ")

fun pricePerGallon(stop: FuelStop): Double? {
    val total = stop.totalAmount ?: return null
    if (stop.volumeGallons <= 0.0 || total < 0.0) return null
    return total / stop.volumeGallons
}

/**
 * Latest saved odometer for [vehicleId] from a fuel date strictly before
 * [beforeDate], or from an earlier time on that same date.
 * Trip readings count only when the trip ended on an earlier date, so the
 * trip created from this fuel stop is not treated as the previous reading.
 */
fun priorOdometerMiles(
    vehicleId: String,
    beforeDate: String,
    beforeTime: String,
    stops: List<FuelStop>,
    trips: List<Trip>,
    excludeStopId: String? = null,
): Double? {
    val time = normalizeTime(beforeTime) ?: "00:00"
    val values = ArrayList<Double>()
    for (stop in stops) {
        if (stop.vehicleId != vehicleId || stop.id == excludeStopId) continue
        val reading = stop.odometerMiles ?: continue
        val stopTime = normalizeTime(stop.time) ?: "00:00"
        val earlier = stop.date < beforeDate || (stop.date == beforeDate && stopTime < time)
        if (earlier) values.add(reading)
    }
    for (trip in trips) {
        if (trip.vehicleId != vehicleId) continue
        if (trip.endDate < beforeDate) {
            trip.beginOdometerMiles?.let(values::add)
            trip.endOdometerMiles?.let(values::add)
        }
    }
    return values.maxOrNull()
}

object FuelStopValidator {
    fun validate(stop: FuelStop): String? {
        if (stop.vehicleId.isBlank() || stop.unitNumber.isBlank()) return "Choose a truck."
        if (stop.purchaserName.isBlank()) {
            return "Add your name in Settings. IFTA wants the purchaser on every fuel record."
        }
        if (parseIsoDate(stop.date) == null) return "Enter the date on the receipt."
        if (normalizeTime(stop.time) == null) return "Enter the time as HH:MM."
        if (Jurisdictions.find(stop.jurisdiction) == null) {
            return "Choose the state or province where you fueled."
        }
        if (stop.sellerName.isBlank()) return "Enter the seller's name from the receipt."
        if (stop.sellerCity.isBlank()) return "Enter the seller's city."
        if (stop.volumeGallons <= 0.0) return "Enter the fuel amount from the pump."
        if (stop.odometerMiles != null && stop.odometerMiles < 0.0) return "Odometer can't be negative."
        if (stop.totalAmount != null && stop.totalAmount < 0.0) return "The total paid can't be negative."
        return null
    }
}

object TripValidator {
    fun validate(trip: Trip): String? {
        if (trip.vehicleId.isBlank() || trip.unitNumber.isBlank()) return "Choose a truck."
        val start = parseIsoDate(trip.startDate) ?: return "Enter the date the trip started."
        val end = parseIsoDate(trip.endDate) ?: return "Enter the date the trip ended."
        if (end.isBefore(start)) return "The end date is before the start date."
        if (trip.originCity.isBlank() || Jurisdictions.find(trip.originJurisdiction) == null) {
            return "Enter the origin city and state."
        }
        if (trip.destinationCity.isBlank() || Jurisdictions.find(trip.destinationJurisdiction) == null) {
            return "Enter the destination city and state."
        }
        if (trip.route.isBlank()) return "Enter the route, such as I-35."
        if (trip.legs.isEmpty()) return "Add the miles for at least one state or province."
        for (leg in trip.legs) {
            if (Jurisdictions.find(leg.jurisdiction) == null) return "Every leg needs a jurisdiction."
            if (leg.miles <= 0.0) return "Every leg needs miles greater than zero."
        }
        val begin = trip.beginOdometerMiles
        val finish = trip.endOdometerMiles
        if (begin != null && begin < 0.0) return "The starting odometer can't be negative."
        if (finish != null && finish < 0.0) return "The ending odometer can't be negative."
        if (begin != null && finish != null && finish + 0.05 < begin) {
            return "The ending odometer is lower than the start. If the odometer was replaced, clear one reading and enter the miles by state."
        }
        return null
    }
}

object VehicleValidator {
    fun validate(vehicle: Vehicle): String? {
        if (vehicle.unitNumber.isBlank()) return "Enter a unit number."
        return null
    }
}

/** Rejects zip entry names that could write outside the destination directory. */
fun isSafeZipEntryName(name: String): Boolean {
    if (name.isBlank()) return false
    val normalized = name.replace('\\', '/')
    if (normalized.startsWith("/")) return false
    if (normalized.contains(':')) return false
    val parts = normalized.split('/')
    return parts.isNotEmpty() && parts.all { it.isNotEmpty() && it != ".." && it != "." }
}
