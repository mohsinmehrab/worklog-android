package com.worklog.tracker.receiver

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.worklog.tracker.WorkLogApp

class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val action = intent.action ?: return
        if (
            action == Intent.ACTION_BOOT_COMPLETED ||
            action == Intent.ACTION_TIME_CHANGED ||
            action == Intent.ACTION_TIMEZONE_CHANGED
        ) {
            val app = context.applicationContext as WorkLogApp
            ReminderScheduler.scheduleAllEnabled(context, app.db)
        }
    }
}
