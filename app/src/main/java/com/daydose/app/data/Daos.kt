package com.daydose.app.data

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

@Dao
interface MedicationDao {
    @Query("SELECT * FROM medications ORDER BY active DESC, name COLLATE NOCASE")
    fun observeAll(): Flow<List<Medication>>

    @Query("SELECT * FROM medications WHERE active = 1 ORDER BY name COLLATE NOCASE")
    fun observeActive(): Flow<List<Medication>>

    @Query("SELECT * FROM medications WHERE active = 1")
    suspend fun getActive(): List<Medication>

    @Query("SELECT * FROM medications WHERE id = :id")
    suspend fun get(id: Long): Medication?

    @Query("SELECT * FROM medications WHERE id = :id")
    fun observe(id: Long): Flow<Medication?>

    @Query("SELECT * FROM medications")
    suspend fun getAllMeds(): List<Medication>

    @Query("SELECT * FROM medications WHERE id IN (:ids)")
    suspend fun getAll(ids: List<Long>): List<Medication>

    @Insert
    suspend fun insert(med: Medication): Long

    @Update
    suspend fun update(med: Medication)

    @Delete
    suspend fun delete(med: Medication)

    @Query("UPDATE medications SET stock = MAX(stock + :delta, 0) WHERE id = :id AND trackRefills = 1")
    suspend fun adjustStock(id: Long, delta: Int)
}

@Dao
interface DoseLogDao {
    @Query("SELECT * FROM dose_logs WHERE scheduledAt >= :from AND scheduledAt < :to")
    fun observeBetween(from: Long, to: Long): Flow<List<DoseLog>>

    @Query("SELECT * FROM dose_logs WHERE scheduledAt >= :from AND scheduledAt < :to")
    suspend fun getBetween(from: Long, to: Long): List<DoseLog>

    @Query("SELECT * FROM dose_logs WHERE medicationId = :medId AND scheduledAt = :at LIMIT 1")
    suspend fun find(medId: Long, at: Long): DoseLog?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(log: DoseLog): Long

    @Query("DELETE FROM dose_logs WHERE medicationId = :medId AND scheduledAt = :at")
    suspend fun delete(medId: Long, at: Long)

    @Query("SELECT * FROM dose_logs")
    suspend fun getAll(): List<DoseLog>

    @Query("SELECT * FROM dose_logs WHERE medicationId = :medId")
    suspend fun getForMed(medId: Long): List<DoseLog>

    /** Adds rows that don't exist yet and leaves existing records untouched. */
    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertIfMissing(list: List<DoseLog>)

    @Query("DELETE FROM dose_logs WHERE medicationId = :medId AND status = 'UNCONFIRMED' AND scheduledAt > :after")
    suspend fun deleteUnconfirmedAfter(medId: Long, after: Long)
}

@Dao
interface BpDao {
    /** Newest measurement first; readings with the same time keep the order they were entered. */
    @Query("SELECT * FROM bp_readings ORDER BY takenAt DESC, id DESC")
    fun observeAll(): Flow<List<BpReading>>

    @Query("SELECT * FROM bp_readings ORDER BY takenAt DESC, id DESC")
    suspend fun getAll(): List<BpReading>

    @Query("SELECT * FROM bp_readings WHERE takenAt >= :from ORDER BY takenAt, id")
    suspend fun getSince(from: Long): List<BpReading>

    @Query("SELECT * FROM bp_readings WHERE takenAt >= :from AND takenAt < :to ORDER BY takenAt, id")
    suspend fun getBetween(from: Long, to: Long): List<BpReading>

    @Query("SELECT * FROM bp_readings WHERE id = :id")
    suspend fun get(id: Long): BpReading?

    @Insert
    suspend fun insert(r: BpReading): Long

    @Update
    suspend fun update(r: BpReading)

    @Delete
    suspend fun delete(r: BpReading)
}

@Dao
interface BackupDao {
    @Query("SELECT * FROM medications") suspend fun allMedications(): List<Medication>
    @Query("SELECT * FROM dose_logs") suspend fun allDoses(): List<DoseLog>
    @Query("SELECT * FROM bp_readings") suspend fun allReadings(): List<BpReading>
    @Query("DELETE FROM medications") suspend fun clearMedications()
    @Query("DELETE FROM dose_logs") suspend fun clearDoses()
    @Query("DELETE FROM bp_readings") suspend fun clearReadings()
    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun insertMedications(list: List<Medication>)
    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun insertDoses(list: List<DoseLog>)
    @Insert suspend fun insertReadings(list: List<BpReading>)
    @Query("SELECT * FROM contacts") suspend fun allContacts(): List<Contact>
    @Query("SELECT * FROM appointments") suspend fun allAppointments(): List<Appointment>
    @Query("DELETE FROM contacts") suspend fun clearContacts()
    @Query("DELETE FROM appointments") suspend fun clearAppointments()
    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun insertContacts(list: List<Contact>)
    @Insert suspend fun insertAppointments(list: List<Appointment>)
}

@Dao
interface CareDao {
    @Query("SELECT * FROM contacts ORDER BY kind, name COLLATE NOCASE")
    fun observeContacts(): Flow<List<Contact>>

    @Query("SELECT * FROM contacts WHERE id = :id")
    suspend fun contact(id: Long): Contact?

    @Insert suspend fun insertContact(c: Contact): Long
    @Update suspend fun updateContact(c: Contact)

    @Query("DELETE FROM contacts WHERE id = :id") suspend fun deleteContactRow(id: Long)
    @Query("UPDATE medications SET pharmacyId = NULL WHERE pharmacyId = :id") suspend fun unlinkPharmacy(id: Long)
    @Query("UPDATE medications SET doctorId = NULL WHERE doctorId = :id") suspend fun unlinkDoctor(id: Long)
    @Query("UPDATE appointments SET doctorId = NULL WHERE doctorId = :id") suspend fun unlinkAppointments(id: Long)

    @Transaction
    suspend fun deleteContact(id: Long) {
        unlinkPharmacy(id); unlinkDoctor(id); unlinkAppointments(id)
        deleteContactRow(id)
    }

    @Query("SELECT * FROM appointments WHERE startsAt >= :from ORDER BY startsAt")
    fun observeAppointmentsFrom(from: Long): Flow<List<Appointment>>

    @Query("SELECT * FROM appointments WHERE startsAt >= :from AND startsAt < :to ORDER BY startsAt")
    fun observeAppointmentsBetween(from: Long, to: Long): Flow<List<Appointment>>

    @Query("SELECT * FROM appointments WHERE startsAt >= :from ORDER BY startsAt")
    suspend fun appointmentsFrom(from: Long): List<Appointment>

    @Query("SELECT * FROM appointments WHERE id = :id")
    suspend fun appointment(id: Long): Appointment?

    @Insert suspend fun insertAppointment(a: Appointment): Long
    @Update suspend fun updateAppointment(a: Appointment)
    @Delete suspend fun deleteAppointment(a: Appointment)
}
