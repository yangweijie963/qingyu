package com.qingyu.app

import android.app.Application
import com.qingyu.app.data.QingyuRepository
import com.qingyu.app.data.local.AppDatabase
import com.qingyu.app.data.local.UserPreferencesStore

class QingyuApp : Application() {
    lateinit var repository: QingyuRepository
        private set

    override fun onCreate() {
        super.onCreate()
        val db = AppDatabase.get(this)
        val prefs = UserPreferencesStore(this)
        repository = QingyuRepository(db, prefs)
    }
}
