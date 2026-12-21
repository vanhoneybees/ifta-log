package com.iftalog.core

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class SevenSegmentTest {
    @Test
    fun readsHoursAndOdometerRows() {
        val image = drawRows(
            width = 420,
            height = 230,
            rows = listOf(
                16 to "12345.6",
                92 to "437901.8",
                168 to "2506.2",
            ),
        )
        assertEquals(listOf("12345.6", "437901.8", "2506.2"), readSevenSegmentRows(image.pixels, image.width, image.height))
    }

    @Test
    fun readsOneMileageRow() {
        val image = drawRows(width = 360, height = 90, rows = listOf(16 to "482331.6"))
        assertEquals(listOf("482331.6"), readSevenSegmentRows(image.pixels, image.width, image.height))
    }

    @Test
    fun refusesAFlatImage() {
        val pixels = IntArray(80 * 40) { 40 }
        assertNull(readSevenSegmentRows(pixels, 80, 40))
    }

    @Test
    fun refusesFourDigitRows() {
        val image = drawRows(
            width = 280,
            height = 280,
            rows = listOf(8 to "1234", 72 to "2345", 136 to "3456", 200 to "4567"),
        )
        assertNull(readSevenSegmentRows(image.pixels, image.width, image.height))
    }

    @Test
    fun hoursLabelIsKeptOffTheMileage() {
        val merged = mergeSegmentOdometer(
            """
            HRS 99999.9
            ODO 11111.1
            """.trimIndent(),
            listOf("12345.6", "482331.6"),
        )
        assertEquals("HRS 12345.6\nODO 482331.6", merged.displayText)
        assertEquals("ODO 482331.6", merged.parseText)
        assertEquals(482331.6, extractFuelByRules("", merged.parseText, "").odometerMiles!!, 0.05)
        assertTrue(odometerCandidates(merged.parseText).size < 2)
    }

    @Test
    fun unlabeledRowsBothStay() {
        val merged = mergeSegmentOdometer("bright glass", listOf("25000.4", "180000.5"))
        assertEquals("25000.4\n180000.5", merged.parseText)
        assertEquals(listOf(180000.5, 25000.4), odometerCandidates(merged.parseText).map { it.printed })
        assertEquals(180000.5, extractFuelByRules("", merged.parseText, "").odometerMiles!!, 0.05)
    }

    @Test
    fun oneLabelDoesNotDropTheOtherRow() {
        val merged = mergeSegmentOdometer("HRS", listOf("12345.6", "482331.6"))
        assertEquals("12345.6\n482331.6", merged.parseText)
    }

    @Test
    fun kilometerLabelStaysOnThatRow() {
        val merged = mergeSegmentOdometer("ODOMETER KM", listOf("123456.7"))
        assertEquals("KM 123456.7", merged.parseText)
        assertEquals(Units.toMiles(123456.7, DistanceUnit.KILOMETERS), extractFuelByRules("", merged.parseText, "").odometerMiles!!, 0.05)
    }
}

private class GrayImage(val width: Int, val height: Int) {
    val pixels = IntArray(width * height) { 12 }
}

private fun drawRows(width: Int, height: Int, rows: List<Pair<Int, String>>): GrayImage {
    val image = GrayImage(width, height)
    for ((top, text) in rows) {
        var x = 12
        var index = 0
        while (index < text.length) {
            val character = text[index]
            if (character == '.') {
                x += 4
                fill(image, x, top + DIGIT_HEIGHT - 10, x + 5, top + DIGIT_HEIGHT - 3)
                x += 10
                index++
                continue
            }
            val bars = digitBars(character) ?: error("No digit $character")
            for (bar in bars) {
                val rect = barRect(bar)
                fill(
                    image,
                    x + (DIGIT_WIDTH * rect.x0).toInt(),
                    top + (DIGIT_HEIGHT * rect.y0).toInt(),
                    x + (DIGIT_WIDTH * rect.x1).toInt(),
                    top + (DIGIT_HEIGHT * rect.y1).toInt(),
                )
            }
            x += DIGIT_WIDTH + if (text.getOrNull(index + 1) == '.') 2 else 8
            index++
        }
    }
    return image
}

private fun fill(image: GrayImage, left: Int, top: Int, right: Int, bottom: Int) {
    val x0 = left.coerceIn(0, image.width)
    val x1 = right.coerceIn(0, image.width)
    val y0 = top.coerceIn(0, image.height)
    val y1 = bottom.coerceIn(0, image.height)
    for (y in y0 until y1) {
        val start = y * image.width
        for (x in x0 until x1) image.pixels[start + x] = 255
    }
}

private const val DIGIT_WIDTH = 24
private const val DIGIT_HEIGHT = 52
