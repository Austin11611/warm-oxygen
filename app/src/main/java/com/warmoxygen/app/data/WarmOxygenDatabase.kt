package com.warmoxygen.app.data

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import java.time.LocalDate

@Database(
    entities = [OxygenRecord::class],
    version = 3,
    exportSchema = false
)
abstract class WarmOxygenDatabase : RoomDatabase() {
    abstract fun oxygenRecordDao(): OxygenRecordDao

    companion object {
        @Volatile
        private var INSTANCE: WarmOxygenDatabase? = null

        /**
         * Lossless schema upgrade from v2 -> v3: adds nullable `pulseBpm` column
         * while preserving 100% of existing patient blood oxygen records.
         */
        val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE oxygen_records ADD COLUMN pulseBpm INTEGER DEFAULT NULL")
            }
        }

        fun getInstance(context: Context): WarmOxygenDatabase {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    WarmOxygenDatabase::class.java,
                    "warm_oxygen.db"
                )
                    .addMigrations(MIGRATION_2_3)
                    .fallbackToDestructiveMigrationFrom(1)
                    .build()
                    .also { INSTANCE = it }
            }
        }

        /**
         * Builds 15 days (3 complete 5-day groups) of multi-reading daily sample records
         * with realistic SpO2 + heart rate values for first-time empty installs.
         */
        fun buildGentleSampleData(today: LocalDate = LocalDate.now()): List<OxygenRecord> {
            data class ReadingSeed(val h: Int, val m: Int, val spo2: Int, val pulse: Int)
            data class DaySeed(
                val preReadings: List<ReadingSeed>,
                val postReadings: List<ReadingSeed>,
                val medStatus: MedicationStatus,
                val feeling: FeelingTag,
                val note: String
            )

            val seeds = listOf(
                // Group 1 (Days 1-5)
                DaySeed(
                    listOf(ReadingSeed(8, 15, 89, 108), ReadingSeed(15, 40, 90, 104)),
                    listOf(ReadingSeed(10, 30, 94, 96), ReadingSeed(20, 10, 94, 94)),
                    MedicationStatus.NONE, FeelingTag.TIRED, "上午静息测得略低，吸氧后舒服些"
                ),
                DaySeed(
                    listOf(ReadingSeed(8, 25, 90, 105), ReadingSeed(16, 10, 90, 102)),
                    listOf(ReadingSeed(11, 0, 95, 92)),
                    MedicationStatus.NONE, FeelingTag.CALM, "午后晒太阳休息，呼吸平稳"
                ),
                DaySeed(
                    listOf(ReadingSeed(7, 50, 90, 102), ReadingSeed(14, 20, 91, 98)),
                    listOf(ReadingSeed(10, 45, 94, 91), ReadingSeed(21, 5, 95, 89)),
                    MedicationStatus.TAKEN, FeelingTag.RELIEVED, "开始按时服药，留意这两天血氧和心率"
                ),
                DaySeed(
                    listOf(ReadingSeed(8, 30, 91, 99)),
                    listOf(ReadingSeed(11, 15, 95, 88), ReadingSeed(19, 30, 96, 86)),
                    MedicationStatus.TAKEN, FeelingTag.RELIEVED, "今天精神比前两天好一些"
                ),
                DaySeed(
                    listOf(ReadingSeed(8, 10, 90, 98), ReadingSeed(15, 0, 91, 96)),
                    listOf(ReadingSeed(10, 50, 96, 87)),
                    MedicationStatus.TAKEN, FeelingTag.COMFORTABLE, "服药第3天，吸氧后心率也平缓下来"
                ),

                // Group 2 (Days 6-10)
                DaySeed(
                    listOf(ReadingSeed(8, 20, 91, 96), ReadingSeed(15, 30, 92, 94)),
                    listOf(ReadingSeed(11, 20, 96, 86), ReadingSeed(20, 0, 96, 84)),
                    MedicationStatus.ADJUSTED, FeelingTag.RELIEVED, "复诊微调药量，今日开始观察"
                ),
                DaySeed(
                    listOf(ReadingSeed(8, 40, 92, 93), ReadingSeed(16, 15, 92, 92)),
                    listOf(ReadingSeed(11, 10, 96, 84)),
                    MedicationStatus.TAKEN, FeelingTag.CALM, "早上静息血氧稳在92%"
                ),
                DaySeed(
                    listOf(ReadingSeed(8, 5, 91, 92), ReadingSeed(14, 50, 92, 90)),
                    listOf(ReadingSeed(10, 35, 97, 83), ReadingSeed(20, 20, 97, 82)),
                    MedicationStatus.TAKEN, FeelingTag.COMFORTABLE, "听着轻音乐休息，胸口轻松不少"
                ),
                DaySeed(
                    listOf(ReadingSeed(8, 30, 92, 90), ReadingSeed(15, 45, 93, 88)),
                    listOf(ReadingSeed(11, 30, 97, 81)),
                    MedicationStatus.TAKEN, FeelingTag.COMFORTABLE, "药效慢慢显现，吸氧前也能到93%"
                ),
                DaySeed(
                    listOf(ReadingSeed(8, 15, 92, 89)),
                    listOf(ReadingSeed(10, 55, 96, 82), ReadingSeed(19, 45, 97, 80)),
                    MedicationStatus.TAKEN, FeelingTag.RELIEVED, "夜里睡得踏实"
                ),

                // Group 3 (Days 11-15)
                DaySeed(
                    listOf(ReadingSeed(8, 20, 93, 88), ReadingSeed(15, 10, 92, 87)),
                    listOf(ReadingSeed(11, 0, 97, 79), ReadingSeed(20, 15, 98, 78)),
                    MedicationStatus.TAKEN, FeelingTag.COMFORTABLE, "早起测完血氧和心率都很安心"
                ),
                DaySeed(
                    listOf(ReadingSeed(8, 35, 93, 86), ReadingSeed(16, 0, 93, 85)),
                    listOf(ReadingSeed(11, 25, 97, 78)),
                    MedicationStatus.TAKEN, FeelingTag.COMFORTABLE, "今天胃口和气色都很好"
                ),
                DaySeed(
                    listOf(ReadingSeed(8, 10, 93, 85), ReadingSeed(14, 40, 94, 84)),
                    listOf(ReadingSeed(10, 50, 98, 77), ReadingSeed(20, 30, 98, 76)),
                    MedicationStatus.TAKEN, FeelingTag.COMFORTABLE, "静息状态已经能达到94%啦"
                ),
                DaySeed(
                    listOf(ReadingSeed(8, 25, 93, 84), ReadingSeed(15, 20, 94, 83)),
                    listOf(ReadingSeed(11, 15, 98, 76)),
                    MedicationStatus.TAKEN, FeelingTag.RELIEVED, "午休后测一次，很平稳"
                ),
                DaySeed(
                    listOf(ReadingSeed(8, 15, 93, 83), ReadingSeed(14, 35, 94, 82)),
                    listOf(ReadingSeed(10, 50, 98, 76), ReadingSeed(19, 20, 98, 75)),
                    MedicationStatus.TAKEN, FeelingTag.COMFORTABLE, "坚持按时服药与记录，一步步越来越好"
                )
            )

            val result = mutableListOf<OxygenRecord>()
            seeds.forEachIndexed { idx, seed ->
                val date = today.minusDays((seeds.size - 1 - idx).toLong())
                seed.preReadings.forEachIndexed { rIdx, r ->
                    result.add(
                        OxygenRecord(
                            dateEpochDay = date.toEpochDay(),
                            measuredHour = r.h,
                            measuredMinute = r.m,
                            timestampMillis = OxygenRecord.computeTimestampMillis(date, r.h, r.m),
                            phase = MeasurementPhase.PRE_OXYGEN.name,
                            spo2 = r.spo2,
                            pulseBpm = r.pulse,
                            feelingTag = seed.feeling.name,
                            medicationStatus = if (rIdx == 0) seed.medStatus.name else MedicationStatus.NONE.name,
                            note = if (rIdx == 0) seed.note else "",
                            isSample = true
                        )
                    )
                }
                seed.postReadings.forEachIndexed { rIdx, r ->
                    result.add(
                        OxygenRecord(
                            dateEpochDay = date.toEpochDay(),
                            measuredHour = r.h,
                            measuredMinute = r.m,
                            timestampMillis = OxygenRecord.computeTimestampMillis(date, r.h, r.m),
                            phase = MeasurementPhase.POST_OXYGEN.name,
                            spo2 = r.spo2,
                            pulseBpm = r.pulse,
                            feelingTag = seed.feeling.name,
                            medicationStatus = if (rIdx == 0 && seed.medStatus == MedicationStatus.TAKEN) MedicationStatus.TAKEN.name else MedicationStatus.NONE.name,
                            note = "",
                            isSample = true
                        )
                    )
                }
            }
            return result
        }
    }
}
