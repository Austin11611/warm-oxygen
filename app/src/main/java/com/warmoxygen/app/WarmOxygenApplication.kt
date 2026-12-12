package com.warmoxygen.app

import android.app.Application
import com.warmoxygen.app.data.OxygenRepository
import com.warmoxygen.app.data.WarmOxygenDatabase

class WarmOxygenApplication : Application() {
    val database: WarmOxygenDatabase by lazy {
        WarmOxygenDatabase.getInstance(this)
    }

    val repository: OxygenRepository by lazy {
        OxygenRepository(database.oxygenRecordDao())
    }
}
