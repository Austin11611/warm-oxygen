package com.warmoxygen.app.data

import kotlinx.coroutines.flow.Flow

class OxygenRepository(private val dao: OxygenRecordDao) {
    val allRecords: Flow<List<OxygenRecord>> = dao.observeAll()

    suspend fun ensureSeededOnFirstLaunch() {
        if (dao.countAll() == 0) {
            dao.insertAll(WarmOxygenDatabase.buildGentleSampleData())
        }
    }

    suspend fun saveRecord(record: OxygenRecord): Long = dao.insert(record)

    suspend fun saveAll(records: List<OxygenRecord>) = dao.insertAll(records)

    suspend fun updateRecord(record: OxygenRecord) = dao.update(record)

    suspend fun deleteRecord(record: OxygenRecord) = dao.delete(record)

    suspend fun clearSampleData() = dao.clearSampleData()
}
