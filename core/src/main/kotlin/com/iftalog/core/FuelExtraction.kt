package com.iftalog.core

import java.math.BigDecimal
import java.math.RoundingMode
import java.time.LocalDate
import java.util.Locale

/**
 * Fields read from the pump, odometer, and receipt photos.
 * Gallons and odometer miles are the stored units. Null means the text did not say.
 * The edit screen copies these into the form and leaves every value editable.
 */
data class ExtractedFuel(
    val gallons: Double? = null,
    val pricePerGallon: Double? = null,
    val totalCost: Double? = null,
    val odometerMiles: Double? = null,
    val jurisdiction: String? = null,
    val date: String? = null,
    val time: String? = null,
    val sellerName: String? = null,
    val sellerStreet: String? = null,
    val sellerCity: String? = null,
    val sellerPostal: String? = null,
    val fuelType: FuelType? = null,
)

fun ExtractedFuel.hasAnyField(): Boolean =
    gallons != null || pricePerGallon != null || totalCost != null || odometerMiles != null ||
        jurisdiction != null || date != null || time != null || sellerName != null ||
        sellerStreet != null || sellerCity != null || sellerPostal != null || fuelType != null

/** Keeps [this] wherever it has a value, and fills the holes from [fallback]. */
fun ExtractedFuel.fillGapsFrom(fallback: ExtractedFuel): ExtractedFuel = ExtractedFuel(
    gallons = gallons ?: fallback.gallons,
    pricePerGallon = pricePerGallon ?: fallback.pricePerGallon,
    totalCost = totalCost ?: fallback.totalCost,
    odometerMiles = odometerMiles ?: fallback.odometerMiles,
    jurisdiction = jurisdiction ?: fallback.jurisdiction,
    date = date ?: fallback.date,
    time = time ?: fallback.time,
    sellerName = sellerName ?: fallback.sellerName,
    sellerStreet = sellerStreet ?: fallback.sellerStreet,
    sellerCity = sellerCity ?: fallback.sellerCity,
    sellerPostal = sellerPostal ?: fallback.sellerPostal,
    fuelType = fuelType ?: fallback.fuelType,
).withDerivedAmounts()

/**
 * When two of gallons, price, and total are known, fill the third.
 * Derived numbers stay inside the ranges a retail fuel stop can actually have.
 */
fun ExtractedFuel.withDerivedAmounts(): ExtractedFuel {
    var gallonsNow = gallons
    var priceNow = pricePerGallon
    var totalNow = totalCost
    if (totalNow == null && gallonsNow != null && priceNow != null && gallonsNow > 0.0) {
        val product = roundPlaces(gallonsNow * priceNow, 2)
        if (product in TOTAL_RANGE) totalNow = product
    }
    if (gallonsNow == null && totalNow != null && priceNow != null && priceNow > 0.0) {
        val quantity = roundPlaces(totalNow / priceNow, 3)
        if (quantity in GALLON_RANGE) gallonsNow = quantity
    }
    if (priceNow == null && totalNow != null && gallonsNow != null && gallonsNow > 0.0) {
        val each = roundPlaces(totalNow / gallonsNow, 3)
        if (each in PRICE_RANGE) priceNow = each
    }
    return copy(gallons = gallonsNow, pricePerGallon = priceNow, totalCost = totalNow)
}

/** Prompt for the on-device model. The reply is parsed by [parseFuelModelJson]. */
fun fuelExtractionPrompt(pumpText: String, odometerText: String, receiptText: String): String = """
Extract this fuel stop as one JSON object and no other text.
Use null when a value is not written in the text. Do not invent values.
gallons is US gallons. If the slip says liters, convert to US gallons.
pricePerGallon is dollars per US gallon. totalCost is the fuel total in dollars.
odometer is the vehicle's main reading as printed, not a trip meter. When the odometer text shows more than one large number, odometer is the larger number. odometerUnit is "mi" or "km".
jurisdiction is a two-letter US state or Canadian province code.
date is YYYY-MM-DD. time is HH:MM in 24-hour form.
fuelType is one of SPECIAL_DIESEL, GASOLINE, BIODIESEL, PROPANE, CNG, LNG, ETHANOL, METHANOL, OTHER, or null.
DEF is not a fuel. If the slip is only DEF, leave the fuel fields null.

{"gallons":null,"pricePerGallon":null,"totalCost":null,"odometer":null,"odometerUnit":null,"jurisdiction":null,"date":null,"time":null,"sellerName":null,"sellerStreet":null,"sellerCity":null,"sellerPostal":null,"fuelType":null}

Pump:
${clip(pumpText)}

Odometer:
${clip(odometerText)}

Receipt:
${clip(receiptText)}
""".trimIndent()

/**
 * Reads the three OCR transcripts with labels and number patterns.
 * Returns an empty [ExtractedFuel] when nothing usable is there.
 */
fun extractFuelByRules(pumpText: String, odometerText: String, receiptText: String): ExtractedFuel {
    val pump = pumpText.trim()
    val odometer = odometerText.trim()
    val receipt = receiptText.trim()
    val combined = listOf(pump, odometer, receipt).filter { it.isNotEmpty() }.joinToString("\n")
    val gallonReading = firstAmount(pump, GALLON_LABEL, GALLON_RANGE, PRICE_LABEL)
        ?: firstAmount(receipt, GALLON_LABEL, GALLON_RANGE, PRICE_LABEL)
    val literReading = if (gallonReading == null) {
        firstAmount(pump, LITER_LABEL, LITER_RANGE, PRICE_LABEL)
            ?: firstAmount(receipt, LITER_LABEL, LITER_RANGE, PRICE_LABEL)
    } else {
        null
    }
    val gallons = gallonReading ?: literReading?.let { roundPlaces(Units.toGallons(it, VolumeUnit.LITERS), 3) }
    val price = firstAmount(pump, PRICE_LABEL, PRICE_RANGE, null)
        ?: firstAmount(receipt, PRICE_LABEL, PRICE_RANGE, null)
    val total = lastMoney(pump, TOTAL_LABEL, TOTAL_RANGE)
        ?: lastMoney(receipt, TOTAL_LABEL, TOTAL_RANGE)
    val place = findPlace(receipt.ifBlank { combined })
    val seller = findSeller(receipt, place)
    return ExtractedFuel(
        gallons = gallons,
        pricePerGallon = price,
        totalCost = total,
        odometerMiles = readOdometerPreferringLarger(odometer) ?: readOdometer(labeledSlice(receipt, ODO_LABEL)),
        jurisdiction = place.code,
        date = readDate(receipt) ?: readDate(pump),
        time = readTime(receipt) ?: readTime(pump),
        sellerName = seller.name,
        sellerStreet = seller.street,
        sellerCity = place.city,
        sellerPostal = place.postal,
        fuelType = readFuelType(combined),
    ).withDerivedAmounts()
}

/**
 * Parses a model reply. Returns null when the reply has no JSON object.
 * An object that parses but has no usable fields returns an empty [ExtractedFuel].
 */
fun parseFuelModelJson(raw: String): ExtractedFuel? {
    val body = extractJsonObject(raw) ?: return null
    val values = parseFlatObject(body) ?: return null
    val odometer = numberValue(values["odometer"])
    val unit = stringValue(values["odometerUnit"])
    return ExtractedFuel(
        gallons = numberValue(values["gallons"])?.takeIf { it in GALLON_RANGE },
        pricePerGallon = numberValue(values["pricePerGallon"])?.takeIf { it in PRICE_RANGE },
        totalCost = numberValue(values["totalCost"])?.takeIf { it in TOTAL_RANGE },
        odometerMiles = normalizeOdometer(odometer, unit),
        jurisdiction = normalizeJurisdiction(stringValue(values["jurisdiction"])),
        date = normalizeDate(stringValue(values["date"])),
        time = normalizeClock(stringValue(values["time"])),
        sellerName = clipField(stringValue(values["sellerName"])),
        sellerStreet = clipField(stringValue(values["sellerStreet"])),
        sellerCity = clipField(stringValue(values["sellerCity"])),
        sellerPostal = clipField(stringValue(values["sellerPostal"]))?.uppercase(Locale.US),
        fuelType = fuelTypeFromToken(stringValue(values["fuelType"])),
    ).withDerivedAmounts()
}

/**
 * One reading from an odometer photo that could be the main odometer.
 * [printed] is the number on the gauge. [miles] is the stored unit.
 * [kilometers] is true when the photo gives that reading in kilometers.
 */
data class OdometerCandidate(
    val printed: Double,
    val miles: Double,
    val kilometers: Boolean,
)

/** Fields after the larger odometer reading is applied, plus the choices to confirm. */
data class OdometerResolution(
    val fields: ExtractedFuel,
    val candidates: List<OdometerCandidate>,
)

/**
 * Large readings in [text], largest first.
 * A reading counts when it is from 1,000 to 2,000,000 and is not a year from 1900 through 2099.
 * A shorter trip meter stays out of this list. A single smaller odometer still uses the rule parser.
 */
fun odometerCandidates(text: String): List<OdometerCandidate> {
    if (text.isBlank()) return emptyList()
    val kilometers = KM_LABEL.containsMatchIn(text) && !MI_LABEL.containsMatchIn(text)
    return numbersIn(text)
        .filter { it in 100.0..2_000_000.0 && it !in 1900.0..2099.0 && it >= 1_000.0 }
        .map { roundPlaces(it, 1) }
        .distinct()
        .sortedDescending()
        .map { printed ->
            val rawMiles = if (kilometers) Units.toMiles(printed, DistanceUnit.KILOMETERS) else printed
            OdometerCandidate(
                printed = printed,
                miles = roundPlaces(rawMiles, 1),
                kilometers = kilometers,
            )
        }
        .filter { it.miles in 0.0..2_000_000.0 }
}

/**
 * When [odometerText] has two or more large readings, the odometer becomes the larger one
 * and those readings are returned for the driver to confirm.
 * A smaller number printed on the same photo, such as a trip meter, yields to the one large reading.
 * A reading the photo does not show is left alone. Every other field stays as it is.
 */
fun ExtractedFuel.withLargerOdometer(odometerText: String): OdometerResolution {
    val found = odometerCandidates(odometerText)
    val miles = preferredOdometerMiles(odometerText, odometerMiles)
    val resolved = if (miles == odometerMiles) this else copy(odometerMiles = miles)
    return OdometerResolution(resolved, if (found.size >= 2) found else emptyList())
}

private fun preferredOdometerMiles(text: String, current: Double?): Double? {
    val found = odometerCandidates(text)
    if (found.isEmpty()) return current
    val best = found.first().miles
    if (found.size >= 2) return best
    if (current != null && current < best - 0.05 && odometerTextContainsReading(text, current)) return best
    return current
}

private fun odometerTextContainsReading(text: String, miles: Double): Boolean {
    if (text.isBlank()) return false
    val kilometers = KM_LABEL.containsMatchIn(text) && !MI_LABEL.containsMatchIn(text)
    return numbersIn(text).any { printed ->
        if (printed !in 1.0..2_000_000.0) return@any false
        val asMiles = if (kilometers) Units.toMiles(printed, DistanceUnit.KILOMETERS) else printed
        kotlin.math.abs(asMiles - miles) <= 0.6 || kotlin.math.abs(printed - miles) <= 0.6
    }
}

private data class Place(val code: String?, val city: String?, val postal: String?)

private data class Seller(val name: String?, val street: String?)

private const val SECTION_LIMIT = 900

private val GALLON_RANGE = 0.2..400.0
private val LITER_RANGE = 0.5..1500.0
private val PRICE_RANGE = 0.40..20.0
private val TOTAL_RANGE = 0.50..5000.0

private val NUMBER = Regex("""(?<![A-Za-z\d.])(\d{1,3}(?:,\d{3})+|\d+)(?:\.(\d+))?(?!\d)""")
private val MONEY = Regex("""\$\s*(\d{1,3}(?:,\d{3})+|\d+)(?:\.(\d{2}))?""")
private val PRICE_LABEL = Regex("""(?i)price\s*/\s*gal|price\s+per\s+gal|\$\s*/\s*gal|\bppg\b|unit\s*price|price\s*/\s*l\b""")
private val GALLON_LABEL = Regex("""(?i)(?<![/\w])(?:gallons?|gal|volume|qty|quantity)\b""")
private val LITER_LABEL = Regex("""(?i)(?<![/\w])(?:liters?|litres?|litre)\b""")
private val TOTAL_LABEL = Regex("""(?i)\b(?:total|amount\s+due|sale\s+amount|fuel\s+sale)\b""")
private val TOTAL_REJECT = Regex("""(?i)subtotal|\btax\b|change|balance|discount|tender|\bfee\b""")
private val ODO_LABEL = Regex("""(?i)odometer|\bodo\b|mileage""")
private val KM_LABEL = Regex("""(?i)\bkm\b|kilomet(?:er|re)s?""")
private val MI_LABEL = Regex("""(?i)\bmi\b|miles?""")
private val CITY_STATE_POSTAL = Regex(
    """([A-Za-z][A-Za-z .'-]{0,40}?)\s*,?\s+([A-Za-z]{2})\s+(\d{5}(?:-\d{4})?|[A-Za-z]\d[A-Za-z][ -]?\d[A-Za-z]\d)""",
)
private val STREET = Regex(
    """(?i)\b(\d{1,6}\s+(?:[A-Za-z0-9.'#-]+\s+){0,5}(?:street|st|avenue|ave|road|rd|boulevard|blvd|drive|dr|highway|hwy|lane|ln|way|parkway|pkwy|court|ct|trail|trl|circle|cir|place|pl))\b\.?""",
)
private val ROUTE = Regex("""(?i)\b(\d{1,6}\s+(?:I-\d{1,3}|US[\s-]?\d{1,3}|highway\s+\d{1,3}|hwy\s+\d{1,3}))\b""")
private val ISO_DATE = Regex("""\b(20\d{2})[-/.](0?[1-9]|1[0-2])[-/.](0?[1-9]|[12]\d|3[01])\b""")
private val MDY_DATE = Regex("""\b(0?[1-9]|1[0-2])[-/.](0?[1-9]|[12]\d|3[01])[-/.](20\d{2}|\d{2})\b""")
private val MONTH_DATE = Regex(
    """(?i)\b(jan(?:uary)?|feb(?:ruary)?|mar(?:ch)?|apr(?:il)?|may|jun(?:e)?|jul(?:y)?|aug(?:ust)?|sep(?:t(?:ember)?)?|oct(?:ober)?|nov(?:ember)?|dec(?:ember)?)\.?\s+(\d{1,2}),?\s+(20\d{2})\b""",
)
private val CLOCK = Regex("""(?i)\b(\d{1,2}):(\d{2})(?::\d{2})?\s*([ap]m)?\b""")
private val STATE_LABEL = Regex("""(?i)\bstate\b[:\s]+([A-Za-z][A-Za-z .]{1,30})""")
private val SKIP_SELLER = Regex(
    """(?i)thank you|thanks for|receipt|customer copy|merchant copy|\bsale\b|diesel|unleaded|gasoline|gallons?|liters?|\btotal\b|subtotal|\btax\b|visa|mastercard|debit|credit|approved|auth|invoice|\bdate\b|\btime\b|\bpump\b|terminal|welcome|www\.|https?://|\bcard\b|\bchange\b|\bcash\b|balance|\bmid\b|\btid\b""",
)

private val MONTHS = mapOf(
    "jan" to 1, "feb" to 2, "mar" to 3, "apr" to 4, "may" to 5, "jun" to 6,
    "jul" to 7, "aug" to 8, "sep" to 9, "oct" to 10, "nov" to 11, "dec" to 12,
)

private val stateNames: List<Pair<Regex, String>> = Jurisdictions.all
    .sortedByDescending { it.name.length }
    .map { jurisdiction ->
        Regex("(?i)(?<![A-Za-z])${Regex.escape(jurisdiction.name)}(?![A-Za-z])") to jurisdiction.code
    }

private fun clip(text: String): String {
    val clean = text.trim()
    if (clean.isEmpty()) return "(none)"
    return if (clean.length <= SECTION_LIMIT) clean else clean.take(SECTION_LIMIT)
}

private fun linesOf(text: String): List<String> =
    text.replace('\r', '\n').split('\n').map { it.trim() }.filter { it.isNotEmpty() }

private fun numbersIn(text: String): List<Double> =
    NUMBER.findAll(text).mapNotNull { it.value.replace(",", "").toDoubleOrNull() }.toList()

private fun firstAmount(
    text: String,
    label: Regex,
    range: ClosedFloatingPointRange<Double>,
    rejectLine: Regex?,
): Double? = labeledAmounts(text, label, range, rejectLine).firstOrNull()

private fun labeledAmounts(
    text: String,
    label: Regex,
    range: ClosedFloatingPointRange<Double>,
    rejectLine: Regex?,
): List<Double> {
    if (text.isBlank()) return emptyList()
    val lines = linesOf(text)
    val found = ArrayList<Double>()
    for (index in lines.indices) {
        val line = lines[index]
        if (rejectLine?.containsMatchIn(line) == true) continue
        if (TOTAL_REJECT.containsMatchIn(line) && label === TOTAL_LABEL) continue
        val match = label.find(line) ?: continue
        val after = line.substring(match.range.last + 1)
        val onLine = numbersIn(after).lastOrNull { it in range }
            ?: numbersIn(line.substring(0, match.range.first)).lastOrNull { it in range }
        if (onLine != null) {
            found += onLine
            continue
        }
        val next = lines.getOrNull(index + 1) ?: continue
        if (PRICE_LABEL.containsMatchIn(next) || GALLON_LABEL.containsMatchIn(next) || LITER_LABEL.containsMatchIn(next)) {
            continue
        }
        if (label !== TOTAL_LABEL && TOTAL_LABEL.containsMatchIn(next)) continue
        numbersIn(next).firstOrNull { it in range }?.let { found += it }
    }
    return found
}

private fun lastMoney(text: String, label: Regex, range: ClosedFloatingPointRange<Double>): Double? {
    val lines = linesOf(text)
    val found = ArrayList<Double>()
    for (index in lines.indices) {
        val line = lines[index]
        if (TOTAL_REJECT.containsMatchIn(line)) continue
        if (!label.containsMatchIn(line)) continue
        val money = MONEY.findAll(line).mapNotNull { it.value.filter { ch -> ch.isDigit() || ch == '.' }.toDoubleOrNull() }
            .lastOrNull { it in range }
        if (money != null) {
            found += money
            continue
        }
        val after = numbersIn(line.substringAfterLast("total", line)).lastOrNull { it in range }
        if (after != null) {
            found += after
            continue
        }
        val next = lines.getOrNull(index + 1) ?: continue
        val nextMoney = MONEY.findAll(next).mapNotNull { raw ->
            raw.value.filter { it.isDigit() || it == '.' }.toDoubleOrNull()
        }.lastOrNull { it in range }
        if (nextMoney != null) {
            found += nextMoney
            continue
        }
        numbersIn(next).firstOrNull { it in range }?.let { found += it }
    }
    return found.lastOrNull() ?: labeledAmounts(text, label, range, TOTAL_REJECT).lastOrNull()
}

/** Uses the larger reading when the odometer photo has two or more large numbers. */
private fun readOdometerPreferringLarger(text: String): Double? =
    preferredOdometerMiles(text, readOdometer(text))

private fun readOdometer(text: String): Double? {
    if (text.isBlank()) return null
    val kilometers = KM_LABEL.containsMatchIn(text) && !MI_LABEL.containsMatchIn(text)
    val labeled = labeledAmounts(text, ODO_LABEL, 1.0..2_000_000.0, null).lastOrNull()
    val loose = numbersIn(text).filter { it in 100.0..2_000_000.0 && it !in 1900.0..2099.0 }
    val chosen = labeled ?: loose.filter { it >= 1000.0 }.maxOrNull() ?: loose.singleOrNull() ?: return null
    val miles = if (kilometers) Units.toMiles(chosen, DistanceUnit.KILOMETERS) else chosen
    return miles.takeIf { it in 0.0..2_000_000.0 }?.let { roundPlaces(it, 1) }
}

private fun labeledSlice(text: String, label: Regex): String {
    val match = label.find(text) ?: return ""
    val start = match.range.first
    return text.substring(start, minOf(text.length, match.range.last + 1 + 40))
}

private fun findPlace(text: String): Place {
    if (text.isBlank()) return Place(null, null, null)
    for (line in linesOf(text)) {
        val match = CITY_STATE_POSTAL.find(line) ?: continue
        val code = match.groupValues[2].uppercase(Locale.US)
        if (Jurisdictions.find(code) == null) continue
        val city = clipField(match.groupValues[1].trim(' ', ',', '.'))
        val postal = match.groupValues[3].uppercase(Locale.US)
        return Place(code, city, postal)
    }
    val labeled = STATE_LABEL.find(text)?.groupValues?.getOrNull(1)
    normalizeJurisdiction(labeled)?.let { return Place(it, null, null) }
    for ((pattern, code) in stateNames) {
        if (pattern.containsMatchIn(text)) return Place(code, null, null)
    }
    return Place(null, null, null)
}

private fun findSeller(receipt: String, place: Place): Seller {
    if (receipt.isBlank()) return Seller(null, null)
    val lines = linesOf(receipt)
    var street: String? = null
    var streetIndex = -1
    for (index in lines.indices) {
        val found = STREET.find(lines[index])?.groupValues?.getOrNull(1)
            ?: ROUTE.find(lines[index])?.groupValues?.getOrNull(1)
        if (found != null) {
            street = clipField(found.trim())
            streetIndex = index
            break
        }
    }
    val name = when {
        streetIndex > 0 -> lines.take(streetIndex).lastOrNull { looksLikeSeller(it) }
        else -> lines.firstOrNull { looksLikeSeller(it) && !it.equals(place.city, ignoreCase = true) }
    }
    return Seller(clipField(name), street)
}

private fun looksLikeSeller(line: String): Boolean {
    if (line.length !in 3..60) return false
    if (SKIP_SELLER.containsMatchIn(line)) return false
    if (STREET.containsMatchIn(line) || ROUTE.containsMatchIn(line) || CITY_STATE_POSTAL.containsMatchIn(line)) return false
    if (ISO_DATE.containsMatchIn(line) || MDY_DATE.containsMatchIn(line) || CLOCK.containsMatchIn(line)) return false
    return line.count { it.isLetter() } >= 3
}

private fun readDate(text: String): String? {
    if (text.isBlank()) return null
    ISO_DATE.find(text)?.let { match ->
        toIso(match.groupValues[1].toInt(), match.groupValues[2].toInt(), match.groupValues[3].toInt())?.let { return it }
    }
    MONTH_DATE.find(text)?.let { match ->
        val month = MONTHS[match.groupValues[1].take(3).lowercase(Locale.US)] ?: return@let
        toIso(match.groupValues[3].toInt(), month, match.groupValues[2].toInt())?.let { return it }
    }
    MDY_DATE.find(text)?.let { match ->
        val yearRaw = match.groupValues[3].toInt()
        val year = if (yearRaw >= 100) yearRaw else if (yearRaw >= 70) 1900 + yearRaw else 2000 + yearRaw
        toIso(year, match.groupValues[1].toInt(), match.groupValues[2].toInt())?.let { return it }
    }
    return null
}

private fun toIso(year: Int, month: Int, day: Int): String? =
    runCatching { LocalDate.of(year, month, day).toString() }.getOrNull()

private fun readTime(text: String): String? {
    if (text.isBlank()) return null
    val matches = CLOCK.findAll(text).toList()
    if (matches.isEmpty()) return null
    val preferred = matches.minByOrNull { match ->
        val start = (match.range.first - 16).coerceAtLeast(0)
        val nearby = text.substring(start, match.range.first)
        if (nearby.contains("time", ignoreCase = true)) 0 else 1
    } ?: return null
    return clockMatchTo24h(preferred)
}

private fun clockMatchTo24h(match: MatchResult): String? {
    var hour = match.groupValues[1].toIntOrNull() ?: return null
    val minute = match.groupValues[2].toIntOrNull() ?: return null
    if (minute !in 0..59) return null
    when (match.groupValues[3].lowercase(Locale.US)) {
        "pm" -> if (hour in 1..11) hour += 12
        "am" -> if (hour == 12) hour = 0
        else -> if (hour !in 0..23) return null
    }
    if (hour !in 0..23) return null
    return normalizeTime("%02d:%02d".format(Locale.US, hour, minute))
}

private fun readFuelType(text: String): FuelType? {
    if (text.isBlank()) return null
    val upper = text.uppercase(Locale.US).replace(Regex("""DIESEL\s+EXHAUST(\s+FLUID)?"""), " ")
    return when {
        Regex("""BIODIESEL|\bB20\b|\bB5\b|\bB99\b|\bB100\b""").containsMatchIn(upper) -> FuelType.BIODIESEL
        Regex("""\bE85\b|ETHANOL""").containsMatchIn(upper) -> FuelType.ETHANOL
        Regex("""\bM85\b|METHANOL""").containsMatchIn(upper) -> FuelType.METHANOL
        Regex("""\bLPG\b|PROPANE|LP-GAS""").containsMatchIn(upper) -> FuelType.PROPANE
        Regex("""\bCNG\b|COMPRESSED\s+NATURAL""").containsMatchIn(upper) -> FuelType.CNG
        Regex("""\bLNG\b|LIQUEFIED\s+NATURAL""").containsMatchIn(upper) -> FuelType.LNG
        Regex("""UNLEADED|GASOLINE|\bPREMIUM\b|\bMIDGRADE\b|\bREGULAR\b""").containsMatchIn(upper) -> FuelType.GASOLINE
        Regex("""\bULSD\b|#2\s*DIESEL|\bDIESEL\b|\bDSL\b""").containsMatchIn(upper) -> FuelType.SPECIAL_DIESEL
        else -> null
    }
}

private fun normalizeJurisdiction(raw: String?): String? {
    if (raw.isNullOrBlank()) return null
    val trimmed = raw.trim().trim('"', '.', ',')
    Jurisdictions.find(trimmed.uppercase(Locale.US))?.let { return it.code }
    val named = Jurisdictions.all.firstOrNull { it.name.equals(trimmed, ignoreCase = true) }
    return named?.code
}

private fun normalizeOdometer(value: Double?, unit: String?): Double? {
    if (value == null || value !in 1.0..2_000_000.0) return null
    val token = unit?.trim()?.lowercase(Locale.US).orEmpty()
    val miles = when (token) {
        "km", "kilometer", "kilometers", "kilometre", "kilometres" ->
            Units.toMiles(value, DistanceUnit.KILOMETERS)
        else -> value
    }
    return miles.takeIf { it in 0.0..2_000_000.0 }?.let { roundPlaces(it, 1) }
}

private fun normalizeDate(raw: String?): String? {
    if (raw.isNullOrBlank()) return null
    parseIsoDate(raw.trim())?.let { return it.toString() }
    return readDate(raw)
}

private fun normalizeClock(raw: String?): String? {
    if (raw.isNullOrBlank()) return null
    return readTime(raw) ?: normalizeTime(raw.trim())
}

private fun fuelTypeFromToken(raw: String?): FuelType? {
    if (raw.isNullOrBlank()) return null
    val token = raw.trim()
    FuelType.entries.firstOrNull { it.name.equals(token, ignoreCase = true) || it.label.equals(token, ignoreCase = true) }
        ?.let { return it }
    return readFuelType(token)
}

private fun numberValue(value: JsonValue?): Double? = when (value) {
    is JsonValue.Num -> value.number
    is JsonValue.Str -> value.text.replace(",", "").trim().toDoubleOrNull()
    else -> null
}

private fun stringValue(value: JsonValue?): String? = when (value) {
    is JsonValue.Str -> value.text.trim().ifBlank { null }
    is JsonValue.Num -> value.number.toString()
    else -> null
}

private fun clipField(value: String?): String? {
    val clean = value?.trim()?.trim('"', ',') ?: return null
    if (clean.isEmpty() || clean.equals("null", ignoreCase = true)) return null
    return clean.take(80)
}

private fun roundPlaces(value: Double, places: Int): Double =
    BigDecimal.valueOf(value).setScale(places, RoundingMode.HALF_UP).toDouble()

private sealed interface JsonValue {
    data object Null : JsonValue
    data class Num(val number: Double) : JsonValue
    data class Str(val text: String) : JsonValue
    data class Bool(val value: Boolean) : JsonValue
}

private fun extractJsonObject(raw: String): String? {
    val start = raw.indexOf('{')
    if (start < 0) return null
    var depth = 0
    var inString = false
    var escaped = false
    for (index in start until raw.length) {
        val char = raw[index]
        if (inString) {
            if (escaped) {
                escaped = false
            } else if (char == '\\') {
                escaped = true
            } else if (char == '"') {
                inString = false
            }
            continue
        }
        when (char) {
            '"' -> inString = true
            '{' -> depth += 1
            '}' -> {
                depth -= 1
                if (depth == 0) return raw.substring(start, index + 1)
            }
        }
    }
    return null
}

private class JsonCursor(val text: String) {
    var index: Int = 0

    fun skip() {
        while (index < text.length && text[index].isWhitespace()) index += 1
    }

    fun peek(): Char? = text.getOrNull(index)

    fun eat(expected: Char): Boolean {
        skip()
        if (peek() != expected) return false
        index += 1
        return true
    }
}

private fun parseFlatObject(text: String): Map<String, JsonValue>? {
    val cursor = JsonCursor(text)
    if (!cursor.eat('{')) return null
    val values = HashMap<String, JsonValue>()
    cursor.skip()
    if (cursor.peek() == '}') return values
    while (cursor.index < text.length) {
        val key = parseJsonString(cursor) ?: return null
        if (!cursor.eat(':')) return null
        val value = parseJsonValue(cursor) ?: return null
        values[key] = value
        cursor.skip()
        when (cursor.peek()) {
            ',' -> {
                cursor.index += 1
                cursor.skip()
                if (cursor.peek() == '}') return values
            }
            '}' -> return values
            else -> return null
        }
    }
    return null
}

private fun parseJsonValue(cursor: JsonCursor): JsonValue? {
    cursor.skip()
    return when (cursor.peek()) {
        '"' -> parseJsonString(cursor)?.let { JsonValue.Str(it) }
        '{' -> skipNested(cursor, '{', '}')?.let { JsonValue.Null }
        '[' -> skipNested(cursor, '[', ']')?.let { JsonValue.Null }
        't' -> if (cursor.text.startsWith("true", cursor.index)) {
            cursor.index += 4
            JsonValue.Bool(true)
        } else {
            null
        }
        'f' -> if (cursor.text.startsWith("false", cursor.index)) {
            cursor.index += 5
            JsonValue.Bool(false)
        } else {
            null
        }
        'n' -> if (cursor.text.startsWith("null", cursor.index)) {
            cursor.index += 4
            JsonValue.Null
        } else {
            null
        }
        '-', in '0'..'9' -> parseJsonNumber(cursor)
        else -> null
    }
}

private fun parseJsonNumber(cursor: JsonCursor): JsonValue? {
    val start = cursor.index
    if (cursor.peek() == '-') cursor.index += 1
    if (cursor.peek()?.isDigit() != true) return null
    while (cursor.peek()?.isDigit() == true) cursor.index += 1
    if (cursor.peek() == '.') {
        cursor.index += 1
        if (cursor.peek()?.isDigit() != true) return null
        while (cursor.peek()?.isDigit() == true) cursor.index += 1
    }
    val exponent = cursor.peek()
    if (exponent == 'e' || exponent == 'E') {
        cursor.index += 1
        if (cursor.peek() == '+' || cursor.peek() == '-') cursor.index += 1
        if (cursor.peek()?.isDigit() != true) return null
        while (cursor.peek()?.isDigit() == true) cursor.index += 1
    }
    val number = cursor.text.substring(start, cursor.index).toDoubleOrNull() ?: return null
    if (number.isNaN() || number.isInfinite()) return null
    return JsonValue.Num(number)
}

private fun parseJsonString(cursor: JsonCursor): String? {
    cursor.skip()
    if (cursor.peek() != '"') return null
    cursor.index += 1
    val out = StringBuilder()
    while (cursor.index < cursor.text.length) {
        val char = cursor.text[cursor.index]
        cursor.index += 1
        when {
            char == '"' -> return out.toString()
            char == '\\' -> {
                val escaped = cursor.text.getOrNull(cursor.index) ?: return null
                cursor.index += 1
                when (escaped) {
                    '"', '\\', '/' -> out.append(escaped)
                    'b' -> out.append('\b')
                    'f' -> out.append('\u000C')
                    'n' -> out.append('\n')
                    'r' -> out.append('\r')
                    't' -> out.append('\t')
                    'u' -> {
                        val hex = cursor.text.substring(cursor.index, minOf(cursor.index + 4, cursor.text.length))
                        if (hex.length < 4) return null
                        val code = hex.toIntOrNull(16) ?: return null
                        out.append(code.toChar())
                        cursor.index += 4
                    }
                    else -> return null
                }
            }
            else -> out.append(char)
        }
    }
    return null
}

private fun skipNested(cursor: JsonCursor, open: Char, close: Char): String? {
    if (cursor.peek() != open) return null
    val start = cursor.index
    var depth = 0
    var inString = false
    var escaped = false
    while (cursor.index < cursor.text.length) {
        val char = cursor.text[cursor.index]
        cursor.index += 1
        if (inString) {
            if (escaped) escaped = false
            else if (char == '\\') escaped = true
            else if (char == '"') inString = false
            continue
        }
        when (char) {
            '"' -> inString = true
            open -> depth += 1
            close -> {
                depth -= 1
                if (depth == 0) return cursor.text.substring(start, cursor.index)
            }
        }
    }
    return null
}
