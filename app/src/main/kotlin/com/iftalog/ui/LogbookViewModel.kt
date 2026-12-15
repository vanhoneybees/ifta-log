package com.iftalog.ui

import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.iftalog.core.Carrier
import com.iftalog.core.FuelStop
import com.iftalog.core.FuelType
import com.iftalog.core.Quarter
import com.iftalog.core.TaxRate
import com.iftalog.core.Trip
import com.iftalog.core.Vehicle
import com.iftalog.data.LogbookRepository
import com.iftalog.data.StoredPhoto
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class TripPrefill(
    val vehicleId: String,
    val date: String,
    val beginMiles: Double?,
    val endMiles: Double?,
    val jurisdiction: String,
)

class LogbookViewModel(private val repository: LogbookRepository) : ViewModel() {
    val stops: StateFlow<List<FuelStop>?> = repository.observeStops().asReady()
    val trips: StateFlow<List<Trip>?> = repository.observeTrips().asReady()
    val vehicles: StateFlow<List<Vehicle>?> = repository.observeVehicles().asReady()
    val carrier: StateFlow<Carrier?> = repository.observeCarrier().asReady()
    val rates: StateFlow<List<TaxRate>?> = repository.observeRates().asReady()

    private val messages = MutableSharedFlow<String>(extraBufferCapacity = 8)
    val userMessages = messages

    var tripPrefill: TripPrefill? = null

    fun createPhoto(kind: String): StoredPhoto = repository.createPhoto(kind)

    fun copyPhoto(uri: Uri, kind: String): String = repository.copyPhoto(uri, kind)

    fun deletePhoto(relative: String?) = repository.deletePhoto(relative)

    fun photoFile(relative: String) = repository.photoFile(relative)

    fun saveStop(stop: FuelStop, retiredPhotos: List<String>, onDone: (String?) -> Unit) {
        viewModelScope.launch {
            runCatching { repository.saveStop(stop, retiredPhotos) }
                .onSuccess {
                    messages.tryEmit("Fuel stop saved.")
                    onDone(null)
                }
                .onFailure { onDone(it.message ?: "Couldn't save the fuel stop.") }
        }
    }

    fun deleteStop(stop: FuelStop, onDone: () -> Unit) {
        viewModelScope.launch {
            runCatching { repository.deleteStop(stop) }
                .onSuccess { onDone() }
                .onFailure { messages.tryEmit(it.message ?: "Couldn't delete that fuel stop.") }
        }
    }

    fun saveTrip(trip: Trip, onDone: (String?) -> Unit) {
        viewModelScope.launch {
            runCatching { repository.saveTrip(trip) }
                .onSuccess {
                    messages.tryEmit("Trip saved.")
                    onDone(null)
                }
                .onFailure { onDone(it.message ?: "Couldn't save the trip.") }
        }
    }

    fun deleteTrip(trip: Trip, onDone: () -> Unit) {
        viewModelScope.launch {
            runCatching { repository.deleteTrip(trip) }
                .onSuccess { onDone() }
                .onFailure { messages.tryEmit(it.message ?: "Couldn't delete that trip.") }
        }
    }

    fun saveVehicle(vehicle: Vehicle, onDone: (String?) -> Unit) {
        viewModelScope.launch {
            runCatching { repository.saveVehicle(vehicle) }
                .onSuccess {
                    messages.tryEmit("Truck saved.")
                    onDone(null)
                }
                .onFailure { onDone(it.message ?: "Couldn't save the truck.") }
        }
    }

    fun setVehicleActive(id: String, active: Boolean) {
        viewModelScope.launch {
            runCatching { repository.setVehicleActive(id, active) }
                .onFailure { messages.tryEmit(it.message ?: "Couldn't update that truck.") }
        }
    }

    fun saveCarrier(carrier: Carrier) {
        viewModelScope.launch {
            runCatching { repository.saveCarrier(carrier) }
                .onSuccess { messages.tryEmit("Settings saved.") }
                .onFailure { messages.tryEmit(it.message ?: "Couldn't save settings.") }
        }
    }

    fun saveRate(rate: TaxRate) {
        viewModelScope.launch {
            runCatching { repository.saveRate(rate) }
                .onFailure { messages.tryEmit(it.message ?: "Couldn't save that rate.") }
        }
    }

    fun deleteRate(quarterKey: String, jurisdiction: String, fuelType: FuelType) {
        viewModelScope.launch {
            runCatching { repository.deleteRate(quarterKey, jurisdiction, fuelType) }
                .onFailure { messages.tryEmit(it.message ?: "Couldn't clear that rate.") }
        }
    }

    fun exportQuarter(quarter: Quarter, fuelType: FuelType, onFile: (Uri) -> Unit) {
        viewModelScope.launch {
            val carrierNow = carrier.value ?: Carrier.EMPTY
            runCatching {
                repository.writeQuarterPack(
                    quarter = quarter,
                    fuelType = fuelType,
                    stops = stops.value.orEmpty(),
                    trips = trips.value.orEmpty(),
                    rates = rates.value.orEmpty(),
                    carrier = carrierNow,
                )
            }.onSuccess { file -> onFile(repository.cacheUri(file)) }
                .onFailure { messages.tryEmit(it.message ?: "Couldn't export the quarter.") }
        }
    }

    fun exportBackup(onFile: (Uri) -> Unit) {
        viewModelScope.launch {
            runCatching { repository.writeBackup() }
                .onSuccess { file -> onFile(repository.cacheUri(file)) }
                .onFailure { messages.tryEmit(it.message ?: "Couldn't make a backup.") }
        }
    }

    fun importBackup(uri: Uri) {
        viewModelScope.launch {
            runCatching { repository.importBackup(uri) }
                .onSuccess { messages.tryEmit("Backup imported.") }
                .onFailure { messages.tryEmit(it.message ?: "Couldn't import that backup.") }
        }
    }

    private fun <T> kotlinx.coroutines.flow.Flow<T>.asReady(): StateFlow<T?> =
        map<T, T?> { it }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    companion object {
        fun factory(repository: LogbookRepository): ViewModelProvider.Factory =
            object : ViewModelProvider.Factory {
                override fun <T : ViewModel> create(modelClass: Class<T>): T {
                    if (modelClass.isAssignableFrom(LogbookViewModel::class.java)) {
                        @Suppress("UNCHECKED_CAST")
                        return LogbookViewModel(repository) as T
                    }
                    error("Unknown ViewModel: ${modelClass.name}")
                }
            }
    }
}
