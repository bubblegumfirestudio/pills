package com.daydose.app

import android.content.Context
import com.daydose.app.data.AppDatabase
import com.daydose.app.data.DoseRepository
import com.daydose.app.reminders.ReminderScheduler

/** Simple manual dependency container; the app is small enough not to need a DI framework. */
class AppContainer(context: Context) {
    val db: AppDatabase = AppDatabase.get(context)
    val doses = DoseRepository(db)
    val scheduler = ReminderScheduler(context.applicationContext, db, doses)
}
