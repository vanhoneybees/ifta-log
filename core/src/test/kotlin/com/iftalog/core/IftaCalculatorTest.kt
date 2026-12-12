package com.iftalog.core

import java.math.BigDecimal
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class IftaCalculatorTest {
    @Test
    fun roundsTheWayTheReturnDoesAndWithholdsCreditWithoutAReceipt() {
        val tx = stop(id = "tx", jurisdiction = "TX", gallons = 100.4, odometer = 1000.0, receipt = "photos/r.jpg")
        val ok = stop(
            id = "ok",
            date = "2026-11-03",
            jurisdiction = "OK",
            gallons = 50.2,
            odometer = 2300.6,
            receipt = null,
        )
        val gasoline = stop(id = "gas", gallons = 10.0, fuelType = FuelType.GASOLINE)
        val previousQuarter = stop(id = "old", date = "2026-09-01", gallons = 20.0)
        val sheet = IftaCalculator.worksheet(
            quarter = Quarter(2026, 4),
            fuelType = FuelType.SPECIAL_DIESEL,
            stops = listOf(tx, ok, gasoline, previousQuarter),
            trips = listOf(
                trip(),
                trip(fuelType = FuelType.GASOLINE, legs = listOf(TripLeg("g", "TX", 999.0, true))),
            ),
            rates = mapOf("TX" to 0.20),
        )

        assertEquals(1252L, sheet.totalMiles)
        assertEquals(1201L, sheet.taxableMiles)
        assertEquals(151L, sheet.totalGallons)
        assertEquals(BigDecimal("8.29"), sheet.mpg)
        assertEquals(2, sheet.fuelStopCount)
        assertEquals(1, sheet.stopsMissingReceipt)
        assertEquals(1, sheet.tripCount)

        val texas = sheet.lines.first { it.code == "TX" }
        val oklahoma = sheet.lines.first { it.code == "OK" }
        assertEquals(1051L, texas.totalMiles)
        assertEquals(1000L, texas.taxableMiles)
        assertEquals(121L, texas.taxableGallons)
        assertEquals(100L, texas.taxPaidGallons)
        assertEquals(21L, texas.netGallons)
        assertEquals(BigDecimal("4.20"), texas.tax)

        assertEquals(201L, oklahoma.totalMiles)
        assertEquals(201L, oklahoma.taxableMiles)
        assertEquals(24L, oklahoma.taxableGallons)
        assertEquals(0L, oklahoma.taxPaidGallons)
        assertEquals(24L, oklahoma.netGallons)
        assertNull(oklahoma.tax)
        assertEquals(1, sheet.jurisdictionsMissingRate)
        assertEquals(BigDecimal("4.20"), sheet.taxKnown)
        assertEquals(1300.6, sheet.odometerSpanMiles!!, 0.000001)
        assertEquals(1251.1, sheet.loggedMilesExact, 0.000001)
        assertEquals(listOf("TX", "OK"), sheet.lines.map { it.code })
    }

    @Test
    fun halfUpDoesNotUseBankersRounding() {
        assertEquals(1L, roundToLong(0.5))
        assertEquals(0L, roundToLong(0.4))
        assertEquals(2L, roundToLong(1.5))
        assertEquals(3L, roundToLong(2.5))
    }

    @Test
    fun fractionalPurchasesInOneJurisdictionRoundAfterTheyAreSummed() {
        val sheet = IftaCalculator.worksheet(
            quarter = Quarter(2026, 4),
            fuelType = FuelType.SPECIAL_DIESEL,
            stops = listOf(
                stop(id = "a", gallons = 0.4, odometer = null),
                stop(id = "b", date = "2026-11-03", gallons = 0.4, odometer = null),
            ),
            trips = emptyList(),
            rates = emptyMap(),
        )
        assertEquals(1L, sheet.totalGallons)
        assertEquals(1L, sheet.lines.single().taxPaidGallons)
        assertNull(sheet.mpg)
        assertNull(sheet.lines.single().taxableGallons)
    }

    @Test
    fun zeroRateIsARealRateAndACreditShowsAsNegativeTax() {
        val sheet = IftaCalculator.worksheet(
            quarter = Quarter(2026, 4),
            fuelType = FuelType.SPECIAL_DIESEL,
            stops = listOf(stop(gallons = 100.0)),
            trips = listOf(trip(legs = listOf(TripLeg("l", "TX", 100.0, true)))),
            rates = mapOf("TX" to 0.0),
        )
        assertEquals(0, sheet.jurisdictionsMissingRate)
        assertEquals(BigDecimal("0.00"), sheet.lines.single().tax)

        val credit = IftaCalculator.worksheet(
            quarter = Quarter(2026, 4),
            fuelType = FuelType.SPECIAL_DIESEL,
            stops = listOf(stop(gallons = 100.0)),
            trips = listOf(
                trip(
                    legs = listOf(
                        TripLeg("tx", "TX", 10.0, true),
                        TripLeg("ok", "OK", 90.0, true),
                    ),
                ),
            ),
            rates = mapOf("TX" to 0.25),
        )
        assertTrue(credit.lines.single().tax!!.signum() < 0)
        assertTrue(credit.taxKnown!!.signum() < 0)
    }

    @Test
    fun odometerSpanDoesNotCrossVehicles() {
        val sheet = IftaCalculator.worksheet(
            quarter = Quarter(2026, 4),
            fuelType = FuelType.SPECIAL_DIESEL,
            stops = listOf(
                stop(id = "a", vehicleId = "a", odometer = 100.0, gallons = 10.0),
                stop(id = "b", vehicleId = "a", date = "2026-11-04", odometer = 200.0, gallons = 10.0),
                stop(id = "c", vehicleId = "b", odometer = 5.0, gallons = 10.0),
                stop(id = "d", vehicleId = "b", date = "2026-11-04", odometer = 8.0, gallons = 10.0),
            ),
            trips = emptyList(),
            rates = emptyMap(),
        )
        assertEquals(103.0, sheet.odometerSpanMiles)
    }

    @Test
    fun gallonsWithoutMilesDoNotInventACredit() {
        val sheet = IftaCalculator.worksheet(
            quarter = Quarter(2026, 4),
            fuelType = FuelType.SPECIAL_DIESEL,
            stops = listOf(stop(gallons = 100.0, odometer = null)),
            trips = emptyList(),
            rates = mapOf("TX" to 0.20),
        )
        assertNull(sheet.mpg)
        assertEquals(100L, sheet.lines.single().taxPaidGallons)
        assertNull(sheet.lines.single().taxableGallons)
        assertNull(sheet.lines.single().netGallons)
        assertNull(sheet.lines.single().tax)
    }

    @Test
    fun aSingleReadingDoesNotInventMiles() {
        val sheet = IftaCalculator.worksheet(
            quarter = Quarter(2026, 4),
            fuelType = FuelType.SPECIAL_DIESEL,
            stops = listOf(stop(odometer = 10.0)),
            trips = emptyList(),
            rates = emptyMap(),
        )
        assertNull(sheet.odometerSpanMiles)
    }

    @Test
    fun negativeGallonsAndMilesDoNotReduceTheReturn() {
        val sheet = IftaCalculator.worksheet(
            quarter = Quarter(2026, 4),
            fuelType = FuelType.SPECIAL_DIESEL,
            stops = listOf(stop(gallons = -5.0), stop(id = "b", date = "2026-11-04", gallons = 10.0)),
            trips = listOf(
                trip(legs = listOf(TripLeg("bad", "TX", -20.0, true), TripLeg("ok", "TX", 40.0, true))),
            ),
            rates = emptyMap(),
        )
        assertEquals(10.0, sheet.exactGallons)
        assertEquals(40.0, sheet.exactMiles)
    }

    @Test
    fun csvQuotesCommasAndWorksheetTextNamesACredit() {
        val quoted = stop(seller = "Love's, \"Dallas\"")
        val csv = Csv.fuelStops(listOf(quoted))
        assertTrue(csv.startsWith("\uFEFF"))
        assertTrue(csv.contains("\"Love's, \"\"Dallas\"\"\""))
        val sheet = IftaCalculator.worksheet(
            Quarter(2026, 4),
            FuelType.SPECIAL_DIESEL,
            listOf(stop(gallons = 100.0)),
            listOf(
                trip(
                    legs = listOf(
                        TripLeg("l", "TX", 10.0, true),
                        TripLeg("o", "OK", 90.0, true),
                    ),
                ),
            ),
            mapOf("TX" to 0.25),
        )
        val text = renderWorksheet(sheet, "Ada Haul", "TX-123")
        assertTrue(text.contains("credit"))
        assertTrue(text.contains("Ada Haul"))
        assertTrue(text.contains("does not file"))
    }
}
