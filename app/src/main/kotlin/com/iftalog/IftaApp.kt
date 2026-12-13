package com.iftalog

import android.app.Application
import com.iftalog.data.AppDatabase
import com.iftalog.data.LogbookRepository
import com.iftalog.data.PhotoStore
import com.iftalog.extract.FuelAssist

class IftaApp : Application() {
    lateinit var repository: LogbookRepository
        private set

    lateinit var fuelAssist: FuelAssist
        private set

    override fun onCreate() {
        super.onCreate()
        repository = LogbookRepository(AppDatabase.create(this), PhotoStore(this))
        fuelAssist = FuelAssist(this)
    }
}
