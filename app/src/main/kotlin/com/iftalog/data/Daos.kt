package com.iftalog.data

import androidx.room.Dao
import androidx.room.Embedded
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Relation
import androidx.room.Transaction
import kotlinx.coroutines.flow.Flow

data class TripWithLegs(
    @Embedded val trip: TripEntity,
    @Relation(parentColumn = "id", entityColumn = "tripId")
    val legs: List<TripLegEntity>,
)

@Dao
interface CarrierDao {
    @Query("SELECT * FROM carrier WHERE id = 1")
    fun observe(): Flow<CarrierEntity?>

    @Query("SELECT * FROM carrier WHERE id = 1")
    suspend fun get(): CarrierEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(entity: CarrierEntity)
}

@Dao
interface VehicleDao {
    @Query("SELECT * FROM vehicles")
    fun observe(): Flow<List<VehicleEntity>>

    @Query("SELECT * FROM vehicles")
    suspend fun all(): List<VehicleEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(entity: VehicleEntity)

    @Query("UPDATE vehicles SET active = :active WHERE id = :id")
    suspend fun setActive(id: String, active: Boolean)
}

@Dao
interface FuelDao {
    @Query("SELECT * FROM fuel_stops")
    fun observe(): Flow<List<FuelStopEntity>>

    @Query("SELECT * FROM fuel_stops")
    suspend fun all(): List<FuelStopEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(entity: FuelStopEntity)

    @Query("DELETE FROM fuel_stops WHERE id = :id")
    suspend fun delete(id: String)
}

@Dao
interface TripDao {
    @Transaction
    @Query("SELECT * FROM trips")
    fun observe(): Flow<List<TripWithLegs>>

    @Transaction
    @Query("SELECT * FROM trips")
    suspend fun all(): List<TripWithLegs>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(entity: TripEntity)

    @Query("DELETE FROM trips WHERE id = :id")
    suspend fun delete(id: String)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertLegs(legs: List<TripLegEntity>)

    @Query("DELETE FROM trip_legs WHERE tripId = :tripId")
    suspend fun deleteLegs(tripId: String)

    @Query("DELETE FROM trip_legs")
    suspend fun deleteAllLegs()
}

@Dao
interface RateDao {
    @Query("SELECT * FROM tax_rates")
    fun observe(): Flow<List<TaxRateEntity>>

    @Query("SELECT * FROM tax_rates")
    suspend fun all(): List<TaxRateEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(entity: TaxRateEntity)

    @Query(
        "DELETE FROM tax_rates WHERE quarterKey = :quarterKey AND jurisdiction = :jurisdiction AND fuelType = :fuelType",
    )
    suspend fun delete(quarterKey: String, jurisdiction: String, fuelType: String)

    @Query("DELETE FROM tax_rates")
    suspend fun deleteAll()
}

@Dao
interface ClearDao {
    @Query("DELETE FROM trip_legs")
    suspend fun legs()

    @Query("DELETE FROM trips")
    suspend fun trips()

    @Query("DELETE FROM fuel_stops")
    suspend fun stops()

    @Query("DELETE FROM tax_rates")
    suspend fun rates()

    @Query("DELETE FROM vehicles")
    suspend fun vehicles()

    @Query("DELETE FROM carrier")
    suspend fun carrier()
}
