package com.iftalog.core

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class FuelExtractionTest {
    @Test
    fun readsPumpOdometerAndReceipt() {
        val pump = """
            GALLONS
            125.480
            PRICE/GAL
            3.899
            TOTAL
            ${'$'}489.25
        """.trimIndent()
        val odometer = """
            482331.6
            mi
        """.trimIndent()
        val receipt = """
            PILOT TRAVEL CENTER #423
            1000 I-35
            DALLAS, TX 75201
            12/13/2026 2:41 PM
            DIESEL
            GALLONS 125.480
            PRICE/GAL 3.899
            SUBTOTAL 100.00
            TAX 0.00
            TOTAL ${'$'}489.25
        """.trimIndent()
        val fields = extractFuelByRules(pump, odometer, receipt)
        assertEquals(125.48, fields.gallons!!, 0.001)
        assertEquals(3.899, fields.pricePerGallon!!, 0.001)
        assertEquals(489.25, fields.totalCost!!, 0.001)
        assertEquals(482331.6, fields.odometerMiles!!, 0.05)
        assertEquals("TX", fields.jurisdiction)
        assertEquals("DALLAS", fields.sellerCity)
        assertEquals("75201", fields.sellerPostal)
        assertEquals("1000 I-35", fields.sellerStreet)
        assertEquals("PILOT TRAVEL CENTER #423", fields.sellerName)
        assertEquals("2026-12-13", fields.date)
        assertEquals("14:41", fields.time)
        assertEquals(FuelType.SPECIAL_DIESEL, fields.fuelType)
    }

    @Test
    fun priceLineIsNotTreatedAsGallonsAndTotalCanBeDerived() {
        val fields = extractFuelByRules("PRICE/GAL\n4.000\nGALLONS\n10.000", "", "")
        assertEquals(10.0, fields.gallons!!, 0.001)
        assertEquals(4.0, fields.pricePerGallon!!, 0.001)
        assertEquals(40.0, fields.totalCost!!, 0.001)
    }

    @Test
    fun prefersTheGrandTotalOverSubtotal() {
        val receipt = """
            SUBTOTAL 100.00
            TOTAL ${'$'}110.50
        """.trimIndent()
        assertEquals(110.50, extractFuelByRules("", "", receipt).totalCost!!, 0.001)
    }

    @Test
    fun convertsLitersAndKilometers() {
        val fields = extractFuelByRules("LITERS\n200.0", "123456 km", "")
        assertEquals(Units.toGallons(200.0, VolumeUnit.LITERS), fields.gallons!!, 0.002)
        assertEquals(Units.toMiles(123456.0, DistanceUnit.KILOMETERS), fields.odometerMiles!!, 0.05)
    }

    @Test
    fun doesNotTreatOrdinaryWordsAsStates() {
        val fields = extractFuelByRules("", "", "PAID IN FULL FOR THE LOAD\nINFORMATION")
        assertNull(fields.jurisdiction)
        assertFalse(fields.hasAnyField())
    }

    @Test
    fun readsACanadianCityLineAndAMonthDate() {
        val receipt = """
            Co-op Cardlock
            12 Ave SW
            Calgary, AB T2P 1J9
            December 2, 2026
            UNLEADED
        """.trimIndent()
        val fields = extractFuelByRules("", "", receipt)
        assertEquals("AB", fields.jurisdiction)
        assertEquals("Calgary", fields.sellerCity)
        assertEquals("T2P 1J9", fields.sellerPostal)
        assertEquals("2026-12-02", fields.date)
        assertEquals(FuelType.GASOLINE, fields.fuelType)
        assertEquals("Co-op Cardlock", fields.sellerName)
    }

    @Test
    fun rejectsAnImpossibleDate() {
        assertNull(extractFuelByRules("", "", "02/31/2026").date)
    }

    @Test
    fun parsesModelJsonWrappedInProse() {
        val raw = """
            Here is the stop.
            ```json
            {
              "gallons": 125.48,
              "pricePerGallon": 3.899,
              "totalCost": 489.25,
              "odometer": 100000,
              "odometerUnit": "km",
              "jurisdiction": "Texas",
              "date": "12/13/2026",
              "time": "2:41 PM",
              "sellerName": "Pilot",
              "sellerStreet": "1000 I-35",
              "sellerCity": "Dallas",
              "sellerPostal": "75201",
              "fuelType": "SPECIAL_DIESEL",
            }
            ```
        """.trimIndent()
        val fields = parseFuelModelJson(raw)
        assertEquals(125.48, fields?.gallons!!, 0.001)
        assertEquals("TX", fields.jurisdiction)
        assertEquals("2026-12-13", fields.date)
        assertEquals("14:41", fields.time)
        assertEquals(FuelType.SPECIAL_DIESEL, fields.fuelType)
        assertEquals("Pilot", fields.sellerName)
        assertEquals(Units.toMiles(100000.0, DistanceUnit.KILOMETERS), fields.odometerMiles!!, 0.05)
    }

    @Test
    fun invalidModelTextDoesNotParse() {
        assertNull(parseFuelModelJson("no json here"))
        assertNull(parseFuelModelJson("{"))
        assertFalse(parseFuelModelJson("{}")!!.hasAnyField())
    }

    @Test
    fun modelValuesWinAndRulesFillGaps() {
        val model = ExtractedFuel(gallons = 20.0, jurisdiction = "OK")
        val rules = ExtractedFuel(gallons = 99.0, sellerCity = "Tulsa", pricePerGallon = 3.0)
        val merged = model.fillGapsFrom(rules)
        assertEquals(20.0, merged.gallons!!, 0.001)
        assertEquals("OK", merged.jurisdiction)
        assertEquals("Tulsa", merged.sellerCity)
        assertEquals(3.0, merged.pricePerGallon!!, 0.001)
        assertEquals(60.0, merged.totalCost!!, 0.001)
    }

    @Test
    fun promptCarriesTheOcrTextAndAsksForJson() {
        val prompt = fuelExtractionPrompt("GALLONS 10", "999999", "ACME TRUCK STOP")
        assertTrue(prompt.contains("JSON"))
        assertTrue(prompt.contains("GALLONS 10"))
        assertTrue(prompt.contains("999999"))
        assertTrue(prompt.contains("ACME TRUCK STOP"))
        assertTrue(prompt.contains("DEF"))
    }
}
