package com.daydose.app

import android.app.Application
import android.content.Context
import com.daydose.app.data.PhotoStore
import com.daydose.app.reminders.Notifications
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

class DaydoseApp : Application() {
    lateinit var container: AppContainer
        private set

    /** App-lifetime scope for work that must outlive a screen, like rescheduling alarms. */
    val appScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)
        Notifications.createChannels(this)
        appScope.launch { container.scheduler.rescheduleAll() }
        appScope.launch {
            // Clear out photos left behind by a cancelled camera shot or an unsaved form.
            val keep = container.db.backupDao().allMedications().flatMap { listOf(it.pillPhoto, it.boxPhoto) }.filter { it.isNotBlank() }.toSet()
            PhotoStore.cleanUp(this@DaydoseApp, keep)
        }
        container.billing.start()
    }
}

val Context.container: AppContainer
    get() = (applicationContext as DaydoseApp).container

val Context.appScope: CoroutineScope
    get() = (applicationContext as DaydoseApp).appScope
