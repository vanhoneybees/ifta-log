package com.iftalog.core

/**
 * Reads one to three rows of seven-segment digits from a dark glass.
 * A modern cluster does not look like those rows, and the reader refuses it
 * so the normal text recognition can be used instead.
 */
fun readSevenSegmentRows(luminance: IntArray, width: Int, height: Int): List<String>? {
    if (width < 24 || height < 16 || luminance.size < width * height) return null
    val count = width * height
    var sum = 0L
    var max = 0
    for (index in 0 until count) {
        val value = luminance[index]
        sum += value
        if (value > max) max = value
    }
    val mean = (sum / count).toInt()
    if (max < 50 || max - mean < 28) return null
    val threshold = (mean + max) / 2
    val on = BooleanArray(count)
    var lit = 0
    for (index in 0 until count) {
        if (luminance[index] >= threshold) {
            on[index] = true
            lit++
        }
    }
    if (lit < width || lit * 100L / count > 30L) return null

    val rowInk = IntArray(height)
    for (y in 0 until height) {
        val start = y * width
        var ink = 0
        for (x in 0 until width) if (on[start + x]) ink++
        rowInk[y] = ink
    }
    val bands = projectionBands(
        rowInk,
        minInk = maxOf(2, width / 80),
        minThickness = maxOf(6, height / 40),
        maxGap = 2,
    )
    if (bands.size !in 1..3) return null

    val rows = ArrayList<String>(bands.size)
    for (band in bands) {
        val reading = readBand(on, width, band.first, band.last) ?: continue
        rows += reading
    }
    return rows.takeIf { it.isNotEmpty() }
}

/** Odometer text after bar digits replace the text recognizer's numbers. */
data class SegmentOdometer(
    val displayText: String,
    val parseText: String,
)

/**
 * Keeps hours and mileage words from [mlKitText] and uses [rows] for the numbers.
 * A row lined up with an hours label is shown, and left out of [SegmentOdometer.parseText].
 * When the labels do not line up with the rows, every row stays in the parse text.
 */
fun mergeSegmentOdometer(mlKitText: String, rows: List<String>): SegmentOdometer {
    val cleanRows = rows.map { it.trim() }.filter { it.isNotEmpty() }
    if (cleanRows.isEmpty()) {
        val text = mlKitText.trim()
        return SegmentOdometer(text, text)
    }
    val labels = mlKitText.lineSequence()
        .map { it.trim() }
        .filter { it.isNotEmpty() }
        .mapNotNull { line ->
            val hours = HOURS_LABEL.containsMatchIn(line)
            val odometer = ODOMETER_LABEL.containsMatchIn(line)
            when {
                hours && !odometer -> LabelHit(hours = true, line = line)
                odometer && !hours -> LabelHit(hours = false, line = line)
                else -> null
            }
        }
        .toList()
    val aligned = if (labels.size == cleanRows.size) labels else emptyList()
    val shown = ArrayList<String>(cleanRows.size)
    val parsed = ArrayList<String>(cleanRows.size)
    for (index in cleanRows.indices) {
        val label = aligned.getOrNull(index)
        val head = when {
            label == null -> ""
            label.hours -> "HRS"
            KM_WORD.containsMatchIn(label.line) && !MILES_WORD.containsMatchIn(label.line) -> "KM"
            else -> "ODO"
        }
        val line = if (head.isEmpty()) cleanRows[index] else "$head ${cleanRows[index]}"
        shown += line
        if (label?.hours != true) parsed += line
    }
    val parseLines = parsed.ifEmpty { shown }
    return SegmentOdometer(
        displayText = shown.joinToString("\n"),
        parseText = parseLines.joinToString("\n"),
    )
}

private data class LabelHit(val hours: Boolean, val line: String)

private val HOURS_LABEL = Regex("""(?i)\b(?:engine\s+)?hours?\b|\bhrs?\b""")
private val ODOMETER_LABEL = Regex("""(?i)odometer|\bodo\b|mileage|\bmi\b|miles?|\bkm\b|kilomet(?:er|re)s?""")
private val KM_WORD = Regex("""(?i)\bkm\b|kilomet(?:er|re)s?""")
private val MILES_WORD = Regex("""(?i)\bmi\b|miles?""")
private val READING = Regex("""(?:\d{4,8}|\d{3,8}\.\d)""")

private fun readBand(on: BooleanArray, width: Int, y0: Int, y1: Int): String? {
    val bandHeight = y1 - y0 + 1
    if (bandHeight < 6) return null
    val columnInk = IntArray(width)
    for (y in y0..y1) {
        val start = y * width
        for (x in 0 until width) if (on[start + x]) columnInk[x]++
    }
    val columns = projectionBands(
        columnInk,
        minInk = maxOf(2, bandHeight / 12),
        minThickness = 1,
        maxGap = 1,
    )
    if (columns.size < 3) return null
    val nominalWidth = maxOf(8, bandHeight * 24 / 52)
    val wide = columns.map { it.last - it.first + 1 }.filter { it * 100 >= bandHeight * 40 }
    val digitWidth = if (wide.isEmpty()) nominalWidth else wide.sorted()[wide.size / 2]
    val builder = StringBuilder()
    var previousRight = -1
    for (column in columns) {
        val span = inkSpan(on, width, column.first, column.last, y0, y1)
        if (span <= 0) continue
        val spanFraction = span.toFloat() / bandHeight.toFloat()
        if (spanFraction < 0.08f) continue
        val columnWidth = column.last - column.first + 1
        if (span >= columnWidth * 3 && spanFraction >= 0.65f) {
            builder.append('1')
            previousRight = column.last
            continue
        }
        if (spanFraction < 0.45f) {
            if (builder.isEmpty() || '.' in builder) return null
            val center = inkCenterY(on, width, column.first, column.last, y0, y1)
            if (center < y0 + bandHeight * 0.35f) return null
            builder.append('.')
            previousRight = column.last
            continue
        }
        var left = column.first
        val right = column.last
        if (right - left + 1 < digitWidth * 85 / 100) {
            val minLeft = if (previousRight < 0) 0 else previousRight + 1
            left = (right - digitWidth + 1).coerceAtLeast(minLeft)
        }
        val digit = classifyDigit(on, width, left, right, y0, y1) ?: return null
        builder.append(digit)
        previousRight = right
    }
    val text = builder.toString()
    return text.takeIf { READING.matches(it) }
}

private fun projectionBands(ink: IntArray, minInk: Int, minThickness: Int, maxGap: Int): List<IntRange> {
    val runs = ArrayList<IntRange>()
    var start = -1
    for (index in ink.indices) {
        if (ink[index] >= minInk) {
            if (start < 0) start = index
        } else if (start >= 0) {
            runs += start until index
            start = -1
        }
    }
    if (start >= 0) runs += start until ink.size
    val merged = ArrayList<IntRange>()
    for (run in runs) {
        if (run.isEmpty()) continue
        val previous = merged.lastOrNull()
        val gap = if (previous == null) Int.MAX_VALUE else run.first - (previous.last + 1)
        if (previous != null && gap <= maxGap) {
            merged[merged.lastIndex] = previous.first..run.last
        } else {
            merged += run.first..run.last
        }
    }
    return merged.filter { it.last - it.first + 1 >= minThickness }
}

private fun inkSpan(on: BooleanArray, width: Int, x0: Int, x1: Int, y0: Int, y1: Int): Int {
    var minY = Int.MAX_VALUE
    var maxY = -1
    for (y in y0..y1) {
        val start = y * width
        for (x in x0..x1) {
            if (!on[start + x]) continue
            if (y < minY) minY = y
            if (y > maxY) maxY = y
        }
    }
    return if (maxY < 0) 0 else maxY - minY + 1
}

private fun inkCenterY(on: BooleanArray, width: Int, x0: Int, x1: Int, y0: Int, y1: Int): Int {
    var total = 0
    var weight = 0
    for (y in y0..y1) {
        val start = y * width
        for (x in x0..x1) {
            if (!on[start + x]) continue
            total++
            weight += y
        }
    }
    return if (total == 0) y0 else weight / total
}

private fun classifyDigit(
    on: BooleanArray,
    width: Int,
    x0: Int,
    x1: Int,
    y0: Int,
    y1: Int,
): Char? {
    var bits = 0
    for (bar in Bar.entries) {
        if (regionLit(on, width, x0, x1, y0, y1, barRect(bar))) bits = bits or bar.mask
    }
    return DIGITS[bits]
}

private fun regionLit(
    on: BooleanArray,
    width: Int,
    x0: Int,
    x1: Int,
    y0: Int,
    y1: Int,
    rect: SegmentRect,
): Boolean {
    val cellWidth = x1 - x0 + 1
    val cellHeight = y1 - y0 + 1
    val left = (x0 + cellWidth * rect.x0).toInt().coerceIn(x0, x1)
    var right = (x0 + cellWidth * rect.x1).toInt().coerceIn(left + 1, x1 + 1)
    val top = (y0 + cellHeight * rect.y0).toInt().coerceIn(y0, y1)
    var bottom = (y0 + cellHeight * rect.y1).toInt().coerceIn(top + 1, y1 + 1)
    if (right > width) right = width
    val imageHeight = on.size / width
    if (bottom > imageHeight) bottom = imageHeight
    var lit = 0
    var area = 0
    for (y in top until bottom) {
        val start = y * width
        for (x in left until right) {
            area++
            if (on[start + x]) lit++
        }
    }
    return area > 0 && lit * 100 >= area * 45
}

internal enum class Bar(val mask: Int) {
    A(1),
    B(2),
    C(4),
    D(8),
    E(16),
    F(32),
    G(64),
}

internal data class SegmentRect(val x0: Float, val y0: Float, val x1: Float, val y1: Float)

internal fun digitBars(digit: Char): Set<Bar>? = when (digit) {
    '0' -> setOf(Bar.A, Bar.B, Bar.C, Bar.E, Bar.F, Bar.G)
    '1' -> setOf(Bar.C, Bar.F)
    '2' -> setOf(Bar.A, Bar.C, Bar.D, Bar.E, Bar.G)
    '3' -> setOf(Bar.A, Bar.C, Bar.D, Bar.F, Bar.G)
    '4' -> setOf(Bar.B, Bar.C, Bar.D, Bar.F)
    '5' -> setOf(Bar.A, Bar.B, Bar.D, Bar.F, Bar.G)
    '6' -> setOf(Bar.A, Bar.B, Bar.D, Bar.E, Bar.F, Bar.G)
    '7' -> setOf(Bar.A, Bar.C, Bar.F)
    '8' -> setOf(Bar.A, Bar.B, Bar.C, Bar.D, Bar.E, Bar.F, Bar.G)
    '9' -> setOf(Bar.A, Bar.B, Bar.C, Bar.D, Bar.F, Bar.G)
    else -> null
}

internal fun barRect(bar: Bar): SegmentRect = when (bar) {
    Bar.A -> SegmentRect(0.22f, 0.00f, 0.78f, 0.20f)
    Bar.B -> SegmentRect(0.00f, 0.08f, 0.30f, 0.48f)
    Bar.C -> SegmentRect(0.70f, 0.08f, 1.00f, 0.48f)
    Bar.D -> SegmentRect(0.22f, 0.40f, 0.78f, 0.60f)
    Bar.E -> SegmentRect(0.00f, 0.52f, 0.30f, 0.92f)
    Bar.F -> SegmentRect(0.70f, 0.52f, 1.00f, 0.92f)
    Bar.G -> SegmentRect(0.22f, 0.80f, 0.78f, 1.00f)
}

private val DIGITS: Map<Int, Char> = buildMap {
    for (digit in '0'..'9') {
        val bars = digitBars(digit) ?: continue
        put(bars.sumOf { it.mask }, digit)
    }
}
