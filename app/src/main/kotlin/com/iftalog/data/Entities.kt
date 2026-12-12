package com.iftalog.data

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(tableName = "carrier")
data class CarrierEntity(
    @PrimaryKey val id: Int = 1,
    val name: String,
    val iftaLicense: String,
    val baseJurisdiction: String,
    val distanceUnit: String,
    val volumeUnit: String,
)

@Entity(tableName = "vehicles")
data class VehicleEntity(
    @PrimaryKey val id: String,
    val unitNumber: String,
    val vin: String,
    val plate: String,
    val fleetNumber: String,
    val fuelType: String,
    val active: Boolean,
)

@Entity(
    tableName = "fuel_stops",
    indices = [Index("date"), Index("vehicleId")],
)
data class FuelStopEntity(
    @PrimaryKey val id: String,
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
    val fuelType: String,
    val volumeGallons: Double,
    val totalAmount: Double?,
    val odometerMiles: Double?,
    val pumpPhoto: String?,
    val odometerPhoto: String?,
    val receiptPhoto: String?,
    val notes: String,
)

@Entity(
    tableName = "trips",
    indices = [Index("startDate"), Index("vehicleId")],
)
data class TripEntity(
    @PrimaryKey val id: String,
    val vehicleId: String,
    val unitNumber: String,
    val fuelType: String,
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
)

@Entity(
    tableName = "trip_legs",
    indices = [Index("tripId")],
)
data class TripLegEntity(
    @PrimaryKey val id: String,
    val tripId: String,
    val jurisdiction: String,
    val miles: Double,
    val taxable: Boolean,
    val position: Int,
)

@Entity(
    tableName = "tax_rates",
    primaryKeys = ["quarterKey", "jurisdiction", "fuelType"],
)
data class TaxRateEntity(
    val quarterKey: String,
    val jurisdiction: String,
    val fuelType: String,
    val ratePerGallon: Double,
)
