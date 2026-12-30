package com.qingyu.app

import android.app.Application
import com.qingyu.app.data.local.AppDatabase
import com.qingyu.app.data.local.UserPreferencesStore
import com.qingyu.app.data.repo.LocalQingyuRepository
import com.qingyu.app.data.repo.ModeAwareQingyuRepository
import com.qingyu.app.data.repo.QingyuRepository
import com.qingyu.app.data.repo.RemoteQingyuRepository
import com.qingyu.app.notify.QingyuNotifier

class QingyuApp : Application() {
    lateinit var repository: QingyuRepository
        private set
    lateinit var notifier: QingyuNotifier
        private set

    override fun onCreate() {
        super.onCreate()
        notifier = QingyuNotifier(this).also { it.ensureChannel() }
        val db = AppDatabase.get(this)
        val prefs = UserPreferencesStore(this)
        val local = LocalQingyuRepository(db, prefs, appContext = this)
        val remote = RemoteQingyuRepository(db, prefs, appContext = this, notifier = notifier)
        repository = ModeAwareQingyuRepository(local, remote)
    }
}
