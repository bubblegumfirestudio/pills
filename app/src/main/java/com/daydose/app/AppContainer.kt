package com.daydose.app

import android.content.Context
import com.daydose.app.ads.AdsManager
import com.daydose.app.ads.BillingManager
import com.daydose.app.ads.FullScreenAds
import com.daydose.app.data.AppDatabase
import com.daydose.app.data.DoseRepository
import com.daydose.app.data.SettingsStore
import com.daydose.app.reminders.ReminderScheduler

/** Simple manual dependency container; the app is small enough not to need a DI framework. */
class AppContainer(context: Context) {
    val db: AppDatabase = AppDatabase.get(context)
    val settings = SettingsStore(context)
    val doses = DoseRepository(db)
    val scheduler = ReminderScheduler(context.applicationContext, db, doses, settings)
    val billing = BillingManager(context.applicationContext, settings)
    val ads = AdsManager(context.applicationContext, settings)
    val fullScreenAds = FullScreenAds(context.applicationContext, settings, ads)
}
