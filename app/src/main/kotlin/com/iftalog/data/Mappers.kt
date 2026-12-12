package com.iftalog.data

import com.iftalog.core.Carrier
import com.iftalog.core.DistanceUnit
import com.iftalog.core.FuelStop
import com.iftalog.core.FuelType
import com.iftalog.core.TaxRate
import com.iftalog.core.Trip
import com.iftalog.core.TripLeg
import com.iftalog.core.Vehicle
import com.iftalog.core.VolumeUnit

fun CarrierEntity.toDomain() = Carrier(
    name = name,
    iftaLicense = iftaLicense,
    baseJurisdiction = baseJurisdiction,
    distanceUnit = DistanceUnit.valueOf(distanceUnit),
    volumeUnit = VolumeUnit.valueOf(volumeUnit),
)

fun Carrier.toEntity() = CarrierEntity(
    id = 1,
    name = name,
    iftaLicense = iftaLicense,
    baseJurisdiction = baseJurisdiction,
    distanceUnit = distanceUnit.name,
    volumeUnit = volumeUnit.name,
)

fun VehicleEntity.toDomain() = Vehicle(
    id = id,
    unitNumber = unitNumber,
    vin = vin,
    plate = plate,
    fleetNumber = fleetNumber,
    fuelType = FuelType.valueOf(fuelType),
    active = active,
)

fun Vehicle.toEntity() = VehicleEntity(
    id = id,
    unitNumber = unitNumber.trim(),
    vin = vin.trim(),
    plate = plate.trim(),
    fleetNumber = fleetNumber.trim(),
    fuelType = fuelType.name,
    active = active,
)

fun FuelStopEntity.toDomain() = FuelStop(
    id = id,
    vehicleId = vehicleId,
    unitNumber = unitNumber,
    purchaserName = purchaserName,
    date = date,
    time = time,
    jurisdiction = jurisdiction,
    sellerName = sellerName,
    sellerStreet = sellerStreet,
    sellerCity = sellerCity,
    sellerPostal = sellerPostal,
    fuelType = FuelType.valueOf(fuelType),
    volumeGallons = volumeGallons,
    totalAmount = totalAmount,
    odometerMiles = odometerMiles,
    pumpPhoto = pumpPhoto,
    odometerPhoto = odometerPhoto,
    receiptPhoto = receiptPhoto,
    notes = notes,
)

fun FuelStop.toEntity() = FuelStopEntity(
    id = id,
    vehicleId = vehicleId,
    unitNumber = unitNumber.trim(),
    purchaserName = purchaserName.trim(),
    date = date,
    time = time,
    jurisdiction = jurisdiction,
    sellerName = sellerName.trim(),
    sellerStreet = sellerStreet.trim(),
    sellerCity = sellerCity.trim(),
    sellerPostal = sellerPostal.trim(),
    fuelType = fuelType.name,
    volumeGallons = volumeGallons,
    totalAmount = totalAmount,
    odometerMiles = odometerMiles,
    pumpPhoto = pumpPhoto,
    odometerPhoto = odometerPhoto,
    receiptPhoto = receiptPhoto,
    notes = notes.trim(),
)

fun TripWithLegs.toDomain() = Trip(
    id = trip.id,
    vehicleId = trip.vehicleId,
    unitNumber = trip.unitNumber,
    fuelType = FuelType.valueOf(trip.fuelType),
    startDate = trip.startDate,
    endDate = trip.endDate,
    originCity = trip.originCity,
    originJurisdiction = trip.originJurisdiction,
    destinationCity = trip.destinationCity,
    destinationJurisdiction = trip.destinationJurisdiction,
    route = trip.route,
    beginOdometerMiles = trip.beginOdometerMiles,
    endOdometerMiles = trip.endOdometerMiles,
    notes = trip.notes,
    legs = legs.sortedBy { it.position }.map { leg ->
        TripLeg(
            id = leg.id,
            jurisdiction = leg.jurisdiction,
            miles = leg.miles,
            taxable = leg.taxable,
        )
    },
)

fun Trip.toEntity() = TripEntity(
    id = id,
    vehicleId = vehicleId,
    unitNumber = unitNumber.trim(),
    fuelType = fuelType.name,
    startDate = startDate,
    endDate = endDate,
    originCity = originCity.trim(),
    originJurisdiction = originJurisdiction,
    destinationCity = destinationCity.trim(),
    destinationJurisdiction = destinationJurisdiction,
    route = route.trim(),
    beginOdometerMiles = beginOdometerMiles,
    endOdometerMiles = endOdometerMiles,
    notes = notes.trim(),
)

fun TripLeg.toEntity(tripId: String, position: Int) = TripLegEntity(
    id = id,
    tripId = tripId,
    jurisdiction = jurisdiction,
    miles = miles,
    taxable = taxable,
    position = position,
)

fun TaxRateEntity.toDomain() = TaxRate(
    quarterKey = quarterKey,
    jurisdiction = jurisdiction,
    fuelType = FuelType.valueOf(fuelType),
    ratePerGallon = ratePerGallon,
)

fun TaxRate.toEntity() = TaxRateEntity(
    quarterKey = quarterKey,
    jurisdiction = jurisdiction,
    fuelType = fuelType.name,
    ratePerGallon = ratePerGallon,
)
