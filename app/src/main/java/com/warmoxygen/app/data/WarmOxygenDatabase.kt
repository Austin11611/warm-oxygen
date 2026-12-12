package com.warmoxygen.app.data

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import java.time.LocalDate

@Database(
    entities = [OxygenRecord::class],
    version = 2,
    exportSchema = false
)
abstract class WarmOxygenDatabase : RoomDatabase() {
    abstract fun oxygenRecordDao(): OxygenRecordDao

    companion object {
        @Volatile
        private var INSTANCE: WarmOxygenDatabase? = null

        fun getInstance(context: Context): WarmOxygenDatabase {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    WarmOxygenDatabase::class.java,
                    "warm_oxygen.db"
                )
                    .fallbackToDestructiveMigration()
                    .build()
                    .also { INSTANCE = it }
            }
        }

        /**
         * Builds 15 days (3 complete 5-day groups) of multi-reading daily sample records
         * with realistic independent timestamps and medication progression so trends
         * and 5-day comparisons are immediately meaningful.
         */
        fun buildGentleSampleData(today: LocalDate = LocalDate.now()): List<OxygenRecord> {
            data class DaySeed(
                val preReadings: List<Triple<Int, Int, Int>>, // hour, min, spo2
                val postReadings: List<Triple<Int, Int, Int>>,
                val medStatus: MedicationStatus,
                val feeling: FeelingTag,
                val note: String
            )

            val seeds = listOf(
                // Group 1 (Days 1-5): Early baseline before / just starting medication
                DaySeed(
                    listOf(Triple(8, 15, 89), Triple(15, 40, 90)),
                    listOf(Triple(10, 30, 94), Triple(20, 10, 94)),
                    MedicationStatus.NONE, FeelingTag.TIRED, "上午静息测得略低，吸氧后舒服些"
                ),
                DaySeed(
                    listOf(Triple(8, 25, 90), Triple(16, 10, 90)),
                    listOf(Triple(11, 0, 95)),
                    MedicationStatus.NONE, FeelingTag.CALM, "午后晒太阳休息，呼吸平稳"
                ),
                DaySeed(
                    listOf(Triple(7, 50, 90), Triple(14, 20, 91)),
                    listOf(Triple(10, 45, 94), Triple(21, 5, 95)),
                    MedicationStatus.TAKEN, FeelingTag.RELIEVED, "开始按时服药，留意这两天血氧变化"
                ),
                DaySeed(
                    listOf(Triple(8, 30, 91)),
                    listOf(Triple(11, 15, 95), Triple(19, 30, 96)),
                    MedicationStatus.TAKEN, FeelingTag.RELIEVED, "今天精神比前两天好一些"
                ),
                DaySeed(
                    listOf(Triple(8, 10, 90), Triple(15, 0, 91)),
                    listOf(Triple(10, 50, 96)),
                    MedicationStatus.TAKEN, FeelingTag.COMFORTABLE, "服药第3天，吸氧后回升挺稳"
                ),

                // Group 2 (Days 6-10): Medication taking steady effect
                DaySeed(
                    listOf(Triple(8, 20, 91), Triple(15, 30, 92)),
                    listOf(Triple(11, 20, 96), Triple(20, 0, 96)),
                    MedicationStatus.ADJUSTED, FeelingTag.RELIEVED, "复诊微调药量，今日开始观察"
                ),
                DaySeed(
                    listOf(Triple(8, 40, 92), Triple(16, 15, 92)),
                    listOf(Triple(11, 10, 96)),
                    MedicationStatus.TAKEN, FeelingTag.CALM, "早上静息血氧稳在92%"
                ),
                DaySeed(
                    listOf(Triple(8, 5, 91), Triple(14, 50, 92)),
                    listOf(Triple(10, 35, 97), Triple(20, 20, 97)),
                    MedicationStatus.TAKEN, FeelingTag.COMFORTABLE, "听着轻音乐休息，胸口轻松不少"
                ),
                DaySeed(
                    listOf(Triple(8, 30, 92), Triple(15, 45, 93)),
                    listOf(Triple(11, 30, 97)),
                    MedicationStatus.TAKEN, FeelingTag.COMFORTABLE, "药效慢慢显现，吸氧前也能到93%"
                ),
                DaySeed(
                    listOf(Triple(8, 15, 92)),
                    listOf(Triple(10, 55, 96), Triple(19, 45, 97)),
                    MedicationStatus.TAKEN, FeelingTag.RELIEVED, "夜里睡得踏实"
                ),

                // Group 3 (Days 11-15, ending today): Clear upward trend
                DaySeed(
                    listOf(Triple(8, 20, 93), Triple(15, 10, 92)),
                    listOf(Triple(11, 0, 97), Triple(20, 15, 98)),
                    MedicationStatus.TAKEN, FeelingTag.COMFORTABLE, "早起测完血氧很安心"
                ),
                DaySeed(
                    listOf(Triple(8, 35, 93), Triple(16, 0, 93)),
                    listOf(Triple(11, 25, 97)),
                    MedicationStatus.TAKEN, FeelingTag.COMFORTABLE, "今天胃口和气色都很好"
                ),
                DaySeed(
                    listOf(Triple(8, 10, 93), Triple(14, 40, 94)),
                    listOf(Triple(10, 50, 98), Triple(20, 30, 98)),
                    MedicationStatus.TAKEN, FeelingTag.COMFORTABLE, "静息状态已经能达到94%啦"
                ),
                DaySeed(
                    listOf(Triple(8, 25, 93), Triple(15, 20, 94)),
                    listOf(Triple(11, 15, 98)),
                    MedicationStatus.TAKEN, FeelingTag.RELIEVED, "午休后测一次，很平稳"
                ),
                DaySeed(
                    listOf(Triple(8, 15, 93), Triple(14, 35, 94)),
                    listOf(Triple(10, 50, 98), Triple(19, 20, 98)),
                    MedicationStatus.TAKEN, FeelingTag.COMFORTABLE, "坚持按时服药与记录，一步步越来越好"
                )
            )

            val result = mutableListOf<OxygenRecord>()
            seeds.forEachIndexed { idx, seed ->
                val date = today.minusDays((seeds.size - 1 - idx).toLong())
                seed.preReadings.forEachIndexed { rIdx, (h, m, v) ->
                    result.add(
                        OxygenRecord(
                            dateEpochDay = date.toEpochDay(),
                            measuredHour = h,
                            measuredMinute = m,
                            timestampMillis = OxygenRecord.computeTimestampMillis(date, h, m),
                            phase = MeasurementPhase.PRE_OXYGEN.name,
                            spo2 = v,
                            feelingTag = seed.feeling.name,
                            medicationStatus = if (rIdx == 0) seed.medStatus.name else MedicationStatus.NONE.name,
                            note = if (rIdx == 0) seed.note else "",
                            isSample = true
                        )
                    )
                }
                seed.postReadings.forEachIndexed { rIdx, (h, m, v) ->
                    result.add(
                        OxygenRecord(
                            dateEpochDay = date.toEpochDay(),
                            measuredHour = h,
                            measuredMinute = m,
                            timestampMillis = OxygenRecord.computeTimestampMillis(date, h, m),
                            phase = MeasurementPhase.POST_OXYGEN.name,
                            spo2 = v,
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
