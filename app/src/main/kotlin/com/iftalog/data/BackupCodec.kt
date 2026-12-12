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
import org.json.JSONArray
import org.json.JSONObject
import java.time.Instant

data class BackupSnapshot(
    val carrier: Carrier,
    val vehicles: List<Vehicle>,
    val stops: List<FuelStop>,
    val trips: List<Trip>,
    val rates: List<TaxRate>,
)

private const val SCHEMA = 1

fun encodeBackup(snapshot: BackupSnapshot): String {
    val root = JSONObject()
    root.put("schema", SCHEMA)
    root.put("exportedAt", Instant.now().toString())
    root.put("carrier", carrierJson(snapshot.carrier))
    root.put("vehicles", JSONArray().apply { snapshot.vehicles.forEach { put(vehicleJson(it)) } })
    root.put("fuelStops", JSONArray().apply { snapshot.stops.forEach { put(stopJson(it)) } })
    root.put("trips", JSONArray().apply { snapshot.trips.forEach { put(tripJson(it)) } })
    root.put("taxRates", JSONArray().apply { snapshot.rates.forEach { put(rateJson(it)) } })
    return root.toString()
}

fun decodeBackup(text: String): BackupSnapshot {
    val root = JSONObject(text)
    val schema = root.optInt("schema", -1)
    if (schema != SCHEMA) {
        throw IllegalArgumentException("This backup was made by a different version of IFTA Log.")
    }
    val carrierJson = root.getJSONObject("carrier")
    return BackupSnapshot(
        carrier = Carrier(
            name = carrierJson.getString("name"),
            iftaLicense = carrierJson.getString("iftaLicense"),
            baseJurisdiction = carrierJson.getString("baseJurisdiction"),
            distanceUnit = DistanceUnit.valueOf(carrierJson.getString("distanceUnit")),
            volumeUnit = VolumeUnit.valueOf(carrierJson.getString("volumeUnit")),
        ),
        vehicles = root.getJSONArray("vehicles").objects().map { json ->
            Vehicle(
                id = json.getString("id"),
                unitNumber = json.getString("unitNumber"),
                vin = json.getString("vin"),
                plate = json.getString("plate"),
                fleetNumber = json.getString("fleetNumber"),
                fuelType = FuelType.valueOf(json.getString("fuelType")),
                active = json.getBoolean("active"),
            )
        },
        stops = root.getJSONArray("fuelStops").objects().map { json ->
            FuelStop(
                id = json.getString("id"),
                vehicleId = json.getString("vehicleId"),
                unitNumber = json.getString("unitNumber"),
                purchaserName = json.getString("purchaserName"),
                date = json.getString("date"),
                time = json.getString("time"),
                jurisdiction = json.getString("jurisdiction"),
                sellerName = json.getString("sellerName"),
                sellerStreet = json.getString("sellerStreet"),
                sellerCity = json.getString("sellerCity"),
                sellerPostal = json.getString("sellerPostal"),
                fuelType = FuelType.valueOf(json.getString("fuelType")),
                volumeGallons = json.getDouble("volumeGallons"),
                totalAmount = json.dblOrNull("totalAmount"),
                odometerMiles = json.dblOrNull("odometerMiles"),
                pumpPhoto = json.strOrNull("pumpPhoto"),
                odometerPhoto = json.strOrNull("odometerPhoto"),
                receiptPhoto = json.strOrNull("receiptPhoto"),
                notes = json.getString("notes"),
            )
        },
        trips = root.getJSONArray("trips").objects().map { json ->
            Trip(
                id = json.getString("id"),
                vehicleId = json.getString("vehicleId"),
                unitNumber = json.getString("unitNumber"),
                fuelType = FuelType.valueOf(json.getString("fuelType")),
                startDate = json.getString("startDate"),
                endDate = json.getString("endDate"),
                originCity = json.getString("originCity"),
                originJurisdiction = json.getString("originJurisdiction"),
                destinationCity = json.getString("destinationCity"),
                destinationJurisdiction = json.getString("destinationJurisdiction"),
                route = json.getString("route"),
                beginOdometerMiles = json.dblOrNull("beginOdometerMiles"),
                endOdometerMiles = json.dblOrNull("endOdometerMiles"),
                notes = json.getString("notes"),
                legs = json.getJSONArray("legs").objects().map { leg ->
                    TripLeg(
                        id = leg.getString("id"),
                        jurisdiction = leg.getString("jurisdiction"),
                        miles = leg.getDouble("miles"),
                        taxable = leg.getBoolean("taxable"),
                    )
                },
            )
        },
        rates = root.getJSONArray("taxRates").objects().map { json ->
            TaxRate(
                quarterKey = json.getString("quarterKey"),
                jurisdiction = json.getString("jurisdiction"),
                fuelType = FuelType.valueOf(json.getString("fuelType")),
                ratePerGallon = json.getDouble("ratePerGallon"),
            )
        },
    )
}

private fun carrierJson(carrier: Carrier) = JSONObject()
    .put("name", carrier.name)
    .put("iftaLicense", carrier.iftaLicense)
    .put("baseJurisdiction", carrier.baseJurisdiction)
    .put("distanceUnit", carrier.distanceUnit.name)
    .put("volumeUnit", carrier.volumeUnit.name)

private fun vehicleJson(vehicle: Vehicle) = JSONObject()
    .put("id", vehicle.id)
    .put("unitNumber", vehicle.unitNumber)
    .put("vin", vehicle.vin)
    .put("plate", vehicle.plate)
    .put("fleetNumber", vehicle.fleetNumber)
    .put("fuelType", vehicle.fuelType.name)
    .put("active", vehicle.active)

private fun stopJson(stop: FuelStop) = JSONObject()
    .put("id", stop.id)
    .put("vehicleId", stop.vehicleId)
    .put("unitNumber", stop.unitNumber)
    .put("purchaserName", stop.purchaserName)
    .put("date", stop.date)
    .put("time", stop.time)
    .put("jurisdiction", stop.jurisdiction)
    .put("sellerName", stop.sellerName)
    .put("sellerStreet", stop.sellerStreet)
    .put("sellerCity", stop.sellerCity)
    .put("sellerPostal", stop.sellerPostal)
    .put("fuelType", stop.fuelType.name)
    .put("volumeGallons", stop.volumeGallons)
    .putNullable("totalAmount", stop.totalAmount)
    .putNullable("odometerMiles", stop.odometerMiles)
    .putNullable("pumpPhoto", stop.pumpPhoto)
    .putNullable("odometerPhoto", stop.odometerPhoto)
    .putNullable("receiptPhoto", stop.receiptPhoto)
    .put("notes", stop.notes)

private fun tripJson(trip: Trip) = JSONObject()
    .put("id", trip.id)
    .put("vehicleId", trip.vehicleId)
    .put("unitNumber", trip.unitNumber)
    .put("fuelType", trip.fuelType.name)
    .put("startDate", trip.startDate)
    .put("endDate", trip.endDate)
    .put("originCity", trip.originCity)
    .put("originJurisdiction", trip.originJurisdiction)
    .put("destinationCity", trip.destinationCity)
    .put("destinationJurisdiction", trip.destinationJurisdiction)
    .put("route", trip.route)
    .putNullable("beginOdometerMiles", trip.beginOdometerMiles)
    .putNullable("endOdometerMiles", trip.endOdometerMiles)
    .put("notes", trip.notes)
    .put("legs", JSONArray().apply {
        trip.legs.forEach { leg ->
            put(
                JSONObject()
                    .put("id", leg.id)
                    .put("jurisdiction", leg.jurisdiction)
                    .put("miles", leg.miles)
                    .put("taxable", leg.taxable),
            )
        }
    })

private fun rateJson(rate: TaxRate) = JSONObject()
    .put("quarterKey", rate.quarterKey)
    .put("jurisdiction", rate.jurisdiction)
    .put("fuelType", rate.fuelType.name)
    .put("ratePerGallon", rate.ratePerGallon)

private fun JSONObject.putNullable(key: String, value: Double?): JSONObject {
    if (value == null) put(key, JSONObject.NULL) else put(key, value)
    return this
}

private fun JSONObject.putNullable(key: String, value: String?): JSONObject {
    if (value == null) put(key, JSONObject.NULL) else put(key, value)
    return this
}

private fun JSONObject.dblOrNull(key: String): Double? = if (isNull(key)) null else getDouble(key)

private fun JSONObject.strOrNull(key: String): String? = if (isNull(key)) null else getString(key)

private fun JSONArray.objects(): List<JSONObject> = List(length()) { index -> getJSONObject(index) }
