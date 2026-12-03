package com.daydose.app.data

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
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
}

@Dao
interface BpDao {
    @Query("SELECT * FROM bp_readings ORDER BY takenAt DESC")
    fun observeAll(): Flow<List<BpReading>>

    @Query("SELECT * FROM bp_readings WHERE takenAt >= :from ORDER BY takenAt")
    suspend fun getSince(from: Long): List<BpReading>

    @Insert
    suspend fun insert(r: BpReading): Long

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
}
