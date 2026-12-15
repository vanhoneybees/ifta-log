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
        assertTrue(prompt.contains("larger number"))
    }

    @Test
    fun prefersTheLargerOdometerWhenSeveralLargeNumbersArePresent() {
        val text = """
            18432.6
            482331.6
        """.trimIndent()
        assertEquals(482331.6, extractFuelByRules("", text, "").odometerMiles!!, 0.05)
        val choices = odometerCandidates(text)
        assertEquals(listOf(482331.6, 18432.6), choices.map { it.printed })
        assertEquals(listOf(482331.6, 18432.6), choices.map { it.miles })
        assertFalse(choices.first().kilometers)
    }

    @Test
    fun prefersTheLargerNumberOverASmallerLabeledOdometer() {
        val text = "ODOMETER 18432\n482331"
        assertEquals(482331.0, extractFuelByRules("", text, "").odometerMiles!!, 0.05)
        assertEquals(2, odometerCandidates(text).size)
    }

    @Test
    fun singleOrSmallReadingsStillUseTheRuleFallback() {
        assertEquals(48210.0, extractFuelByRules("", "ODOMETER 48210", "").odometerMiles!!, 0.05)
        assertEquals(856.0, extractFuelByRules("", "856", "").odometerMiles!!, 0.05)
        assertNull(extractFuelByRules("", "120\n340", "").odometerMiles)
        assertTrue(odometerCandidates("856").isEmpty())
        assertTrue(odometerCandidates("120\n340").isEmpty())
    }

    @Test
    fun aShortTripReadingIsNotAnOdometerCandidate() {
        val text = "482331\n345.2"
        assertEquals(482331.0, extractFuelByRules("", text, "").odometerMiles!!, 0.05)
        assertEquals(listOf(482331.0), odometerCandidates(text).map { it.printed })
    }

    @Test
    fun yearsAreNotOdometerCandidates() {
        val text = "482331\n2026"
        assertEquals(listOf(482331.0), odometerCandidates(text).map { it.printed })
        assertEquals(482331.0, extractFuelByRules("", text, "").odometerMiles!!, 0.05)
    }

    @Test
    fun commaFormattedOdometersPreferTheLarger() {
        val text = "18,432\n482,331"
        assertEquals(listOf(482331.0, 18432.0), odometerCandidates(text).map { it.printed })
        assertEquals(482331.0, extractFuelByRules("", text, "").odometerMiles!!, 0.05)
    }

    @Test
    fun prefersTheLargerKilometerReading() {
        val text = "15234\n845221 km"
        val choices = odometerCandidates(text)
        assertEquals(845221.0, choices.first().printed, 0.05)
        assertTrue(choices.first().kilometers)
        assertEquals(Units.toMiles(845221.0, DistanceUnit.KILOMETERS), choices.first().miles, 0.05)
        assertEquals(choices.first().miles, extractFuelByRules("", text, "").odometerMiles)
    }

    @Test
    fun twoOdometerReadingsDoNotDisturbFuelCostOrReceiptFields() {
        val fields = extractFuelByRules(
            "GALLONS\n125.480\nPRICE/GAL\n3.899\nTOTAL\n${'$'}489.25",
            "18432.6\n482331.6",
            """
                PILOT TRAVEL CENTER
                DALLAS, TX 75201
                12/13/2026 2:41 PM
                DIESEL
                TOTAL ${'$'}489.25
            """.trimIndent(),
        )
        assertEquals(125.48, fields.gallons!!, 0.001)
        assertEquals(3.899, fields.pricePerGallon!!, 0.001)
        assertEquals(489.25, fields.totalCost!!, 0.001)
        assertEquals("TX", fields.jurisdiction)
        assertEquals("2026-12-13", fields.date)
        assertEquals("14:41", fields.time)
        assertEquals(FuelType.SPECIAL_DIESEL, fields.fuelType)
        assertEquals(482331.6, fields.odometerMiles!!, 0.05)
    }

    @Test
    fun receiptLabeledOdometerIgnoresALaterUnrelatedNumber() {
        val receipt = "ODOMETER 48210\n" + " ".repeat(80) + "999999"
        assertEquals(48210.0, extractFuelByRules("", "", receipt).odometerMiles!!, 0.05)
    }

    @Test
    fun modelOdometerYieldsToTheLargerReadingWhenSeveralRemain() {
        val model = ExtractedFuel(gallons = 10.0, odometerMiles = 18432.6, totalCost = 40.0, jurisdiction = "TX")
        val resolution = model.withLargerOdometer("18432.6\n482331.6")
        assertEquals(482331.6, resolution.fields.odometerMiles!!, 0.05)
        assertEquals(10.0, resolution.fields.gallons!!, 0.001)
        assertEquals(40.0, resolution.fields.totalCost!!, 0.001)
        assertEquals("TX", resolution.fields.jurisdiction)
        assertEquals(listOf(482331.6, 18432.6), resolution.candidates.map { it.printed })
    }

    @Test
    fun aSingleCandidateDoesNotReplaceTheModelOdometer() {
        val model = ExtractedFuel(odometerMiles = 111.0, gallons = 5.0)
        val resolution = model.withLargerOdometer("482331")
        assertEquals(111.0, resolution.fields.odometerMiles!!, 0.05)
        assertEquals(5.0, resolution.fields.gallons!!, 0.001)
        assertTrue(resolution.candidates.isEmpty())
    }

    @Test
    fun aTripPrintedBesideOneLargeReadingYieldsToThatReading() {
        val model = ExtractedFuel(gallons = 12.0, odometerMiles = 345.2, jurisdiction = "OK")
        val resolution = model.withLargerOdometer("482331\n345.2")
        assertEquals(482331.0, resolution.fields.odometerMiles!!, 0.05)
        assertEquals(12.0, resolution.fields.gallons!!, 0.001)
        assertEquals("OK", resolution.fields.jurisdiction)
        assertTrue(resolution.candidates.isEmpty())
        assertEquals(482331.0, extractFuelByRules("", "ODOMETER 345.2\n482331", "").odometerMiles!!, 0.05)
    }

    @Test
    fun aLargerModelReadingIsKeptWhenThePhotoHasOneSmallerCandidate() {
        val model = ExtractedFuel(odometerMiles = 482331.0, gallons = 8.0)
        val resolution = model.withLargerOdometer("18432")
        assertEquals(482331.0, resolution.fields.odometerMiles!!, 0.05)
        assertEquals(8.0, resolution.fields.gallons!!, 0.001)
        assertTrue(resolution.candidates.isEmpty())
    }
}
