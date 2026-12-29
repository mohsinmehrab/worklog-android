package com.worklog.tracker.receiver

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import com.worklog.tracker.data.Reminder
import com.worklog.tracker.data.WorkLogDbHelper
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId

object ReminderScheduler {
    const val EXTRA_REMINDER_ID = "extra_reminder_id"

    fun scheduleAllEnabled(context: Context, db: WorkLogDbHelper) {
        for (r in db.getAllReminders()) {
            if (r.enabled) {
                schedule(context, r)
            } else {
                cancel(context, r.id)
            }
        }
    }

    fun schedule(context: Context, reminder: Reminder) {
        cancel(context, reminder.id)
        if (!reminder.enabled) return

        val triggerMs = computeNextTriggerMs(reminder) ?: return
        val am = context.getSystemService(Context.ALARM_SERVICE) as? AlarmManager ?: return
        val pi = buildPendingIntent(context, reminder.id)

        try {
            val canExact = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                am.canScheduleExactAlarms()
            } else {
                true
            }
            if (canExact) {
                am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerMs, pi)
            } else {
                am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerMs, pi)
            }
        } catch (_: SecurityException) {
            am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerMs, pi)
        }
    }

    fun cancel(context: Context, reminderId: Long) {
        val am = context.getSystemService(Context.ALARM_SERVICE) as? AlarmManager ?: return
        val pi = buildPendingIntent(context, reminderId)
        am.cancel(pi)
    }

    private fun buildPendingIntent(context: Context, reminderId: Long): PendingIntent {
        val intent = Intent(context, ReminderReceiver::class.java).apply {
            action = "com.worklog.tracker.ACTION_FIRE_REMINDER"
            putExtra(EXTRA_REMINDER_ID, reminderId)
        }
        return PendingIntent.getBroadcast(
            context,
            reminderId.toInt(),
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    private fun computeNextTriggerMs(r: Reminder): Long? {
        val zone = ZoneId.systemDefault()
        val now = LocalDateTime.now(zone)
        val time = LocalTime.of(r.hour.coerceIn(0, 23), r.minute.coerceIn(0, 59))

        return if (r.repeatDaysMask == 0) {
            val targetDate = r.oneTimeEpochDay?.let { LocalDate.ofEpochDay(it) } ?: run {
                val todayCandidate = LocalDateTime.of(now.toLocalDate(), time)
                if (todayCandidate.isAfter(now)) now.toLocalDate() else now.toLocalDate().plusDays(1)
            }
            val dt = LocalDateTime.of(targetDate, time)
            if (!dt.isAfter(now)) null else dt.atZone(zone).toInstant().toEpochMilli()
        } else {
            for (offset in 0..7) {
                val date = now.toLocalDate().plusDays(offset.toLong())
                val dayIndex = date.dayOfWeek.value - 1 // Mon=0 .. Sun=6
                if ((r.repeatDaysMask and (1 shl dayIndex)) != 0) {
                    val dt = LocalDateTime.of(date, time)
                    if (dt.isAfter(now)) {
                        return dt.atZone(zone).toInstant().toEpochMilli()
                    }
                }
            }
            null
        }
    }
}
