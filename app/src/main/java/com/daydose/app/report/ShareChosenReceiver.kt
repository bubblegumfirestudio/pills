package com.daydose.app.report

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.daydose.app.container

/** The person picked an app in the share sheet for a report, so the export went through. */
class ShareChosenReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        context.container.fullScreenAds.onReportExported()
    }
}
