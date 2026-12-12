package com.iftalog.core

import java.time.LocalDate
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class DomainTest {
    @Test
    fun quarterBoundariesAndDueDates() {
        assertEquals(Quarter(2026, 1), Quarter.containing(LocalDate.of(2026, 1, 1)))
        assertEquals(Quarter(2026, 1), Quarter.containing(LocalDate.of(2026, 3, 31)))
        assertEquals(Quarter(2026, 2), Quarter.containing(LocalDate.of(2026, 4, 1)))
        assertEquals(Quarter(2026, 4), Quarter.containing(LocalDate.of(2026, 12, 31)))
        assertEquals(LocalDate.of(2026, 4, 30), Quarter(2026, 1).dueDate)
        assertEquals(LocalDate.of(2026, 7, 31), Quarter(2026, 2).dueDate)
        assertEquals(LocalDate.of(2026, 10, 31), Quarter(2026, 3).dueDate)
        assertEquals(LocalDate.of(2027, 1, 31), Quarter(2026, 4).dueDate)
        assertEquals(Quarter(2025, 4), Quarter(2026, 1).previous())
        assertEquals(Quarter(2027, 1), Quarter(2026, 4).next())
        assertEquals("2026Q4", Quarter(2026, 4).key)
        assertEquals(Quarter(2026, 4), Quarter.fromKey("2026Q4"))
        assertNull(Quarter.fromKey("2026Q5"))
    }

    @Test
    fun filingReminderCoversTheMonthAfterTheQuarterAndFortyFiveDaysPastDue() {
        assertEquals(
            Quarter(2026, 3) to FilingWindow.DUE,
            filingReminder(LocalDate.of(2026, 10, 1)),
        )
        assertEquals(
            Quarter(2026, 4) to FilingWindow.DUE,
            filingReminder(LocalDate.of(2027, 1, 31)),
        )
        assertEquals(
            Quarter(2026, 4) to FilingWindow.OVERDUE,
            filingReminder(LocalDate.of(2027, 2, 1)),
        )
        assertNull(filingReminder(LocalDate.of(2027, 3, 18)))
    }

    @Test
    fun iftaMemberListExcludesHawaiiAndTheTerritories() {
        assertEquals(60, Jurisdictions.all.size)
        assertNull(Jurisdictions.find("HI"))
        assertNull(Jurisdictions.find("YT"))
        assertNull(Jurisdictions.find("NT"))
        assertEquals("Texas", Jurisdictions.find("TX")?.name)
        assertEquals("CA", Jurisdictions.find("ON")?.country)
        assertEquals("US", Jurisdictions.find("DC")?.country)
    }

    @Test
    fun unitConversionRoundTrips() {
        val miles = 612.4
        val back = Units.toMiles(Units.fromMiles(miles, DistanceUnit.KILOMETERS), DistanceUnit.KILOMETERS)
        assertEquals(miles, back, 0.000001)
        val gallons = 168.25
        val litersBack = Units.toGallons(Units.fromGallons(gallons, VolumeUnit.LITERS), VolumeUnit.LITERS)
        assertEquals(gallons, litersBack, 0.000001)
        assertEquals(1.609344, Units.KILOMETERS_PER_MILE, 0.0)
        assertEquals(3.785411784, Units.LITERS_PER_GALLON, 0.0)
    }

    @Test
    fun parsesBothDecimalConventions() {
        assertEquals(1234.5, parseUserDecimal("1,234.5"))
        assertEquals(1234.5, parseUserDecimal("1234.5"))
        assertEquals(1234.5, parseUserDecimal("1.234,5"))
        assertEquals(123.4, parseUserDecimal("123,4"))
        assertEquals(1234.0, parseUserDecimal("1,234"))
        assertEquals(12.0, parseUserDecimal(" 12 "))
        assertNull(parseUserDecimal(""))
        assertNull(parseUserDecimal("abc"))
        assertEquals("09:05", normalizeTime("9:05"))
        assertNull(normalizeTime("25:00"))
    }

    @Test
    fun priorOdometerIgnoresLaterSameDayReadingsAndSameDayTrips() {
        val stops = listOf(
            stop(id = "a", date = "2026-11-01", time = "08:00", odometer = 100.0),
            stop(id = "b", date = "2026-11-02", time = "08:00", odometer = 200.0),
            stop(id = "c", date = "2026-11-02", time = "18:00", odometer = 300.0),
        )
        val trips = listOf(
            trip(end = "2026-11-01", beginOdo = 80.0, endOdo = 180.0),
            trip(end = "2026-11-02", beginOdo = 200.0, endOdo = 300.0),
        )
        assertEquals(
            200.0,
            priorOdometerMiles("truck", "2026-11-02", "15:00", stops, trips, excludeStopId = "c"),
        )
        assertEquals(
            180.0,
            priorOdometerMiles("truck", "2026-11-02", "07:00", stops, trips),
        )
    }

    @Test
    fun validatorsRequireTheRecordIftaAsksFor() {
        assertNull(FuelStopValidator.validate(stop()))
        assertTrue(FuelStopValidator.validate(stop(receipt = null, seller = ""))!!.contains("seller"))
        val reversed = trip(beginOdo = 500.0, endOdo = 400.0)
        assertTrue(TripValidator.validate(reversed)!!.contains("odometer"))
        assertNull(TripValidator.validate(trip()))
        assertTrue(VehicleValidator.validate(sampleVehicle().copy(unitNumber = " "))!!.contains("unit"))
    }

    @Test
    fun zipEntryNamesCannotEscapeTheBackupDirectory() {
        assertTrue(isSafeZipEntryName("photos/pump.jpg"))
        assertTrue(isSafeZipEntryName("logbook.json"))
        assertFalse(isSafeZipEntryName("../photos/a.jpg"))
        assertFalse(isSafeZipEntryName("photos/../a.jpg"))
        assertFalse(isSafeZipEntryName("/etc/passwd"))
        assertFalse(isSafeZipEntryName("C:/Windows/notepad.exe"))
        assertFalse(isSafeZipEntryName("photos//a.jpg"))
        assertFalse(isSafeZipEntryName(""))
    }
}

internal fun sampleVehicle() = Vehicle(
    id = "truck",
    unitNumber = "18",
    vin = "1FUJGLDR0CLBP1234",
    plate = "TX1234",
    fleetNumber = "1",
    fuelType = FuelType.SPECIAL_DIESEL,
    active = true,
)

internal fun stop(
    id: String = "s1",
    date: String = "2026-11-02",
    time: String = "14:05",
    jurisdiction: String = "TX",
    gallons: Double = 100.0,
    receipt: String? = "photos/receipt.jpg",
    fuelType: FuelType = FuelType.SPECIAL_DIESEL,
    odometer: Double? = 1000.0,
    seller: String = "Love's",
    vehicleId: String = "truck",
) = FuelStop(
    id = id,
    vehicleId = vehicleId,
    unitNumber = "18",
    purchaserName = "Ada Haul",
    date = date,
    time = time,
    jurisdiction = jurisdiction,
    sellerName = seller,
    sellerStreet = "100 Travel Plaza",
    sellerCity = "Dallas",
    sellerPostal = "75201",
    fuelType = fuelType,
    volumeGallons = gallons,
    totalAmount = 499.0,
    odometerMiles = odometer,
    pumpPhoto = "photos/pump.jpg",
    odometerPhoto = "photos/odo.jpg",
    receiptPhoto = receipt,
    notes = "",
)

internal fun trip(
    start: String = "2026-11-01",
    end: String = "2026-11-02",
    fuelType: FuelType = FuelType.SPECIAL_DIESEL,
    beginOdo: Double? = 1000.0,
    endOdo: Double? = 2300.6,
    vehicleId: String = "truck",
    legs: List<TripLeg> = listOf(
        TripLeg("l1", "TX", 1000.4, taxable = true),
        TripLeg("l2", "TX", 50.2, taxable = false),
        TripLeg("l3", "OK", 200.5, taxable = true),
    ),
) = Trip(
    id = "t1",
    vehicleId = vehicleId,
    unitNumber = "18",
    fuelType = fuelType,
    startDate = start,
    endDate = end,
    originCity = "Dallas",
    originJurisdiction = "TX",
    destinationCity = "Oklahoma City",
    destinationJurisdiction = "OK",
    route = "I-35",
    beginOdometerMiles = beginOdo,
    endOdometerMiles = endOdo,
    notes = "",
    legs = legs,
)
