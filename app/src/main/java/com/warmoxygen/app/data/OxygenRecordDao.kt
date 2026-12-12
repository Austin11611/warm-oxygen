package com.warmoxygen.app.data

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

@Dao
interface OxygenRecordDao {
    @Query("SELECT * FROM oxygen_records ORDER BY dateEpochDay DESC, timestampMillis DESC")
    fun observeAll(): Flow<List<OxygenRecord>>

    @Query("SELECT COUNT(*) FROM oxygen_records")
    suspend fun countAll(): Int

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(record: OxygenRecord): Long

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAll(records: List<OxygenRecord>)

    @Update
    suspend fun update(record: OxygenRecord)

    @Delete
    suspend fun delete(record: OxygenRecord)

    @Query("DELETE FROM oxygen_records WHERE isSample = 1")
    suspend fun clearSampleData()
}
