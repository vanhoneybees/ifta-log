package com.iftalog.data

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase

@Database(
    entities = [
        CarrierEntity::class,
        VehicleEntity::class,
        FuelStopEntity::class,
        TripEntity::class,
        TripLegEntity::class,
        TaxRateEntity::class,
    ],
    version = 1,
    exportSchema = false,
)
abstract class AppDatabase : RoomDatabase() {
    abstract fun carrierDao(): CarrierDao
    abstract fun vehicleDao(): VehicleDao
    abstract fun fuelDao(): FuelDao
    abstract fun tripDao(): TripDao
    abstract fun rateDao(): RateDao
    abstract fun clearDao(): ClearDao

    companion object {
        fun create(context: Context): AppDatabase =
            Room.databaseBuilder(context, AppDatabase::class.java, "ifta-log.db").build()
    }
}
