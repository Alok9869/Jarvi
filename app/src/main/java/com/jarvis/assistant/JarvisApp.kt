package com.jarvis.assistant

import android.app.Application
import androidx.hilt.work.HiltWorkerFactory
import androidx.work.Configuration
import com.jarvis.assistant.data.repo.FinanceRepository
import com.jarvis.assistant.data.repo.FocusRepository
import com.jarvis.assistant.data.repo.TaskRepository
import com.jarvis.assistant.system.BriefingScheduler
import com.jarvis.assistant.system.Notifications
import dagger.hilt.android.HiltAndroidApp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltAndroidApp
class JarvisApp : Application(), Configuration.Provider {
    @Inject lateinit var workerFactory: HiltWorkerFactory
    @Inject lateinit var finance: FinanceRepository
    @Inject lateinit var tasks: TaskRepository
    @Inject lateinit var focus: FocusRepository
    @Inject lateinit var briefings: BriefingScheduler

    val appScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override val workManagerConfiguration: Configuration
        get() = Configuration.Builder().setWorkerFactory(workerFactory).build()

    override fun onCreate() {
        super.onCreate()
        Notifications.createChannels(this)
        appScope.launch {
            finance.seedCategoriesIfEmpty()
            tasks.rescheduleAll()
            focus.restoreAlarm()
            briefings.reschedule()
        }
    }
}
