package com.iftalog.data

import android.net.Uri
import androidx.room.withTransaction
import com.iftalog.core.Carrier
import com.iftalog.core.Csv
import com.iftalog.core.FuelStop
import com.iftalog.core.FuelStopValidator
import com.iftalog.core.FuelType
import com.iftalog.core.IftaCalculator
import com.iftalog.core.Quarter
import com.iftalog.core.TaxRate
import com.iftalog.core.Trip
import com.iftalog.core.TripValidator
import com.iftalog.core.Vehicle
import com.iftalog.core.VehicleValidator
import com.iftalog.core.isSafeZipEntryName
import com.iftalog.core.normalizeTime
import com.iftalog.core.renderWorksheet
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import java.io.BufferedInputStream
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

class LogbookRepository(
    private val db: AppDatabase,
    private val photos: PhotoStore,
) {
    fun observeStops(): Flow<List<FuelStop>> = db.fuelDao().observe().map { rows ->
        rows.map { it.toDomain() }.sortedWith(compareByDescending<FuelStop> { it.date }.thenByDescending { it.time })
    }

    fun observeTrips(): Flow<List<Trip>> = db.tripDao().observe().map { rows ->
        rows.map { it.toDomain() }.sortedByDescending { it.startDate }
    }

    fun observeVehicles(): Flow<List<Vehicle>> = db.vehicleDao().observe().map { rows ->
        rows.map { it.toDomain() }.sortedWith(compareByDescending<Vehicle> { it.active }.thenBy { it.unitNumber })
    }

    fun observeCarrier(): Flow<Carrier> = db.carrierDao().observe().map { it?.toDomain() ?: Carrier.EMPTY }

    fun observeRates(): Flow<List<TaxRate>> = db.rateDao().observe().map { rows -> rows.map { it.toDomain() } }

    fun createPhoto(kind: String) = photos.create(kind)

    fun copyPhoto(uri: Uri, kind: String) = photos.copyFrom(uri, kind)

    fun deletePhoto(relative: String?) = photos.delete(relative)

    fun photoFile(relative: String) = photos.file(relative)

    suspend fun saveStop(stop: FuelStop, retiredPhotos: List<String>) = io {
        val stored = stop.copy(time = normalizeTime(stop.time) ?: stop.time)
        FuelStopValidator.validate(stored)?.let { throw IllegalArgumentException(it) }
        db.withTransaction { db.fuelDao().upsert(stored.toEntity()) }
        retiredPhotos.forEach { photos.delete(it) }
    }

    suspend fun deleteStop(stop: FuelStop) = io {
        db.withTransaction { db.fuelDao().delete(stop.id) }
        photos.delete(stop.pumpPhoto)
        photos.delete(stop.odometerPhoto)
        photos.delete(stop.receiptPhoto)
    }

    suspend fun saveTrip(trip: Trip) = io {
        TripValidator.validate(trip)?.let { throw IllegalArgumentException(it) }
        db.withTransaction {
            db.tripDao().upsert(trip.toEntity())
            db.tripDao().deleteLegs(trip.id)
            db.tripDao().insertLegs(trip.legs.mapIndexed { index, leg -> leg.toEntity(trip.id, index) })
        }
    }

    suspend fun deleteTrip(trip: Trip) = io {
        db.withTransaction {
            db.tripDao().deleteLegs(trip.id)
            db.tripDao().delete(trip.id)
        }
    }

    suspend fun saveVehicle(vehicle: Vehicle) = io {
        val stored = vehicle.copy(unitNumber = vehicle.unitNumber.trim())
        VehicleValidator.validate(stored)?.let { throw IllegalArgumentException(it) }
        db.vehicleDao().upsert(stored.toEntity())
    }

    suspend fun setVehicleActive(id: String, active: Boolean) = io {
        db.vehicleDao().setActive(id, active)
    }

    suspend fun saveCarrier(carrier: Carrier) = io {
        db.carrierDao().upsert(carrier.toEntity())
    }

    suspend fun saveRate(rate: TaxRate) = io {
        require(rate.ratePerGallon >= 0.0) { "The rate can't be negative." }
        db.rateDao().upsert(rate.toEntity())
    }

    suspend fun deleteRate(quarterKey: String, jurisdiction: String, fuelType: FuelType) = io {
        db.rateDao().delete(quarterKey, jurisdiction, fuelType.name)
    }

    suspend fun writeQuarterPack(
        quarter: Quarter,
        fuelType: FuelType,
        stops: List<FuelStop>,
        trips: List<Trip>,
        rates: List<TaxRate>,
        carrier: Carrier,
    ): File = io {
        val inQuarterStops = stops.filter { it.fuelType == fuelType && it.date.startsWithQuarter(quarter) }
        val inQuarterTrips = trips.filter { it.fuelType == fuelType && it.startDate.startsWithQuarter(quarter) }
        val rateMap = rates.filter { it.quarterKey == quarter.key && it.fuelType == fuelType }
            .associate { it.jurisdiction to it.ratePerGallon }
        val sheet = IftaCalculator.worksheet(quarter, fuelType, stops, trips, rateMap)
        val summary = renderWorksheet(sheet, carrier.name, carrier.iftaLicense)
        val base = "IFTA-${quarter.key}-${fuelType.name.lowercase()}"
        val zipFile = photos.exportFile("$base.zip")
        ZipOutputStream(zipFile.outputStream().buffered()).use { zip ->
            zip.putText("$base-fuel.csv", Csv.fuelStops(inQuarterStops))
            zip.putText("$base-trips.csv", Csv.trips(inQuarterTrips))
            zip.putText("$base-worksheet.csv", Csv.worksheet(sheet))
            zip.putText("$base-summary.txt", summary)
        }
        zipFile
    }

    fun cacheUri(file: File) = photos.uriForCache(file)

    suspend fun writeBackup(): File = io {
        val snapshot = BackupSnapshot(
            carrier = db.carrierDao().get()?.toDomain() ?: Carrier.EMPTY,
            vehicles = db.vehicleDao().all().map { it.toDomain() },
            stops = db.fuelDao().all().map { it.toDomain() },
            trips = db.tripDao().all().map { it.toDomain() },
            rates = db.rateDao().all().map { it.toDomain() },
        )
        val zipFile = photos.exportFile("ifta-log-backup.zip")
        ZipOutputStream(zipFile.outputStream().buffered()).use { zip ->
            zip.putText("logbook.json", encodeBackup(snapshot))
            val paths = snapshot.stops.flatMap { listOfNotNull(it.pumpPhoto, it.odometerPhoto, it.receiptPhoto) }.toSet()
            for (relative in paths) {
                if (!isSafeZipEntryName(relative)) continue
                val file = photos.file(relative)
                if (!file.isFile) continue
                zip.putNextEntry(ZipEntry(relative))
                file.inputStream().use { it.copyTo(zip) }
                zip.closeEntry()
            }
        }
        zipFile
    }

    suspend fun importBackup(uri: Uri) = io {
        val staging = photos.stagingDir().apply {
            deleteRecursively()
            mkdirs()
        }
        try {
            var jsonText: String? = null
            val staged = mutableListOf<String>()
            val input = photos.openStream(uri) ?: throw IllegalArgumentException("Couldn't open that backup.")
            ZipInputStream(BufferedInputStream(input)).use { zip ->
                var total = 0L
                while (true) {
                    val entry = zip.nextEntry ?: break
                    val name = entry.name.trimStart('/')
                    if (!isSafeZipEntryName(name)) {
                        throw IllegalArgumentException("The backup contains an unsafe file name.")
                    }
                    when {
                        name == "logbook.json" -> {
                            val bytes = readLimited(zip, JSON_LIMIT)
                            total += bytes.size
                            jsonText = bytes.toString(Charsets.UTF_8)
                        }
                        name.startsWith("photos/") && isPhoto(name) -> {
                            val dest = File(staging, name)
                            val stagingRoot = staging.canonicalFile
                            val destFile = dest.canonicalFile
                            if (!destFile.path.startsWith(stagingRoot.path + File.separator)) {
                                throw IllegalArgumentException("The backup contains an unsafe file name.")
                            }
                            dest.parentFile?.mkdirs()
                            dest.outputStream().use { output ->
                                total += copyLimited(zip, output, PHOTO_LIMIT)
                            }
                            if (total > ARCHIVE_LIMIT) {
                                throw IllegalArgumentException("That backup is too large for this device.")
                            }
                            staged += name
                        }
                    }
                    zip.closeEntry()
                }
            }
            val text = jsonText ?: throw IllegalArgumentException("This backup has no logbook.")
            val snapshot = decodeBackup(text)
            db.withTransaction {
                val clear = db.clearDao()
                clear.legs()
                clear.trips()
                clear.stops()
                clear.rates()
                clear.vehicles()
                clear.carrier()
                db.carrierDao().upsert(snapshot.carrier.toEntity())
                snapshot.vehicles.forEach { db.vehicleDao().upsert(it.toEntity()) }
                snapshot.stops.forEach { db.fuelDao().upsert(it.toEntity()) }
                snapshot.trips.forEach { trip ->
                    db.tripDao().upsert(trip.toEntity())
                    db.tripDao().insertLegs(trip.legs.mapIndexed { index, leg -> leg.toEntity(trip.id, index) })
                }
                snapshot.rates.forEach { db.rateDao().upsert(it.toEntity()) }
            }
            val kept = staged.map { File(it).name }.toSet()
            val photoDir = photos.photoDir()
            photoDir.listFiles()?.forEach { existing ->
                if (existing.isFile && existing.name !in kept) existing.delete()
            }
            for (relative in staged) {
                val source = File(staging, relative)
                val dest = photos.file(relative)
                dest.parentFile?.mkdirs()
                source.copyTo(dest, overwrite = true)
            }
        } finally {
            staging.deleteRecursively()
        }
    }

    private suspend fun <T> io(block: suspend () -> T): T = withContext(Dispatchers.IO) { block() }
}

private fun String.startsWithQuarter(quarter: Quarter): Boolean {
    val date = runCatching { java.time.LocalDate.parse(this) }.getOrNull() ?: return false
    return quarter.contains(date)
}

private fun ZipOutputStream.putText(name: String, text: String) {
    putNextEntry(ZipEntry(name))
    write(text.toByteArray(Charsets.UTF_8))
    closeEntry()
}

private fun isPhoto(name: String): Boolean {
    val lower = name.lowercase()
    return lower.endsWith(".jpg") || lower.endsWith(".jpeg") || lower.endsWith(".png") || lower.endsWith(".webp")
}

private fun readLimited(zip: ZipInputStream, limit: Int): ByteArray {
    val buffer = ByteArray(8192)
    val output = java.io.ByteArrayOutputStream()
    var total = 0
    while (true) {
        val read = zip.read(buffer)
        if (read < 0) break
        total += read
        if (total > limit) throw IllegalArgumentException("The logbook file in that backup is too large.")
        output.write(buffer, 0, read)
    }
    return output.toByteArray()
}

private fun copyLimited(zip: ZipInputStream, output: java.io.OutputStream, limit: Int): Long {
    val buffer = ByteArray(8192)
    var total = 0L
    while (true) {
        val read = zip.read(buffer)
        if (read < 0) break
        total += read
        if (total > limit) throw IllegalArgumentException("A photo in that backup is larger than 40 MB.")
        output.write(buffer, 0, read)
    }
    return total
}

private const val JSON_LIMIT = 20 * 1024 * 1024
private const val PHOTO_LIMIT = 40 * 1024 * 1024
private const val ARCHIVE_LIMIT = 2L * 1024 * 1024 * 1024
