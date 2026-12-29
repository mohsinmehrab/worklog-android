package com.worklog.tracker.receiver

import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationCompat
import com.worklog.tracker.R
import com.worklog.tracker.WorkLogApp
import com.worklog.tracker.data.AppStateNotifier
import com.worklog.tracker.ui.MainActivity
import com.worklog.tracker.util.PermissionHelper

class ReminderReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val reminderId = intent.getLongExtra(ReminderScheduler.EXTRA_REMINDER_ID, -1L)
        if (reminderId <= 0L) return

        val app = context.applicationContext as WorkLogApp
        val reminder = app.db.getReminder(reminderId) ?: return
        if (!reminder.enabled) return

        if (PermissionHelper.hasNotificationPermission(context)) {
            val openIntent = Intent(context, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
                putExtra(MainActivity.EXTRA_OPEN_TAB, R.id.nav_notifications)
            }
            val openPi = PendingIntent.getActivity(
                context,
                reminderId.toInt() + 10_000,
                openIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )

            val nm = context.getSystemService(NotificationManager::class.java)
            val body = reminder.message.ifBlank { "Tap to open WorkLog" }
            val notif = NotificationCompat.Builder(context, WorkLogApp.CHANNEL_REMINDERS)
                .setSmallIcon(R.drawable.ic_notif_timer)
                .setContentTitle(reminder.title.ifBlank { "WorkLog Reminder" })
                .setContentText(body)
                .setPriority(NotificationCompat.PRIORITY_HIGH)
                .setAutoCancel(true)
                .setContentIntent(openPi)
                .build()
            nm?.notify(20_000 + reminderId.toInt(), notif)
        }

        if (reminder.repeatDaysMask == 0) {
            app.db.setReminderEnabled(reminder.id, false)
            AppStateNotifier.notifyDataChanged()
        } else {
            ReminderScheduler.schedule(context, reminder)
        }
    }
}
