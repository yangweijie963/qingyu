package com.qingyu.app

import android.app.Application
import com.qingyu.app.data.local.AppDatabase
import com.qingyu.app.data.local.UserPreferencesStore
import com.qingyu.app.data.repo.LocalQingyuRepository
import com.qingyu.app.data.repo.ModeAwareQingyuRepository
import com.qingyu.app.data.repo.QingyuRepository
import com.qingyu.app.data.repo.RemoteQingyuRepository

class QingyuApp : Application() {
    lateinit var repository: QingyuRepository
        private set

    override fun onCreate() {
        super.onCreate()
        val db = AppDatabase.get(this)
        val prefs = UserPreferencesStore(this)
        val local = LocalQingyuRepository(db, prefs)
        val remote = RemoteQingyuRepository(db, prefs)
        repository = ModeAwareQingyuRepository(local, remote)
    }
}
