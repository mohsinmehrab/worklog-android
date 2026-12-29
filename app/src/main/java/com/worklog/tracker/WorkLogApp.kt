package com.worklog.tracker

import android.app.Application
import android.app.NotificationChannel
import android.app.NotificationManager
import android.os.Build
import androidx.appcompat.app.AppCompatDelegate
import com.worklog.tracker.data.WorkLogDbHelper
import com.worklog.tracker.data.WorkLogPrefs

class WorkLogApp : Application() {

    lateinit var prefs: WorkLogPrefs
        private set
    lateinit var db: WorkLogDbHelper
        private set

    override fun onCreate() {
        super.onCreate()
        prefs = WorkLogPrefs(this)
        db = WorkLogDbHelper(this)
        applySavedTheme(prefs.themeMode)
        createNotificationChannels()
        ensureSeedJob()
    }

    private fun ensureSeedJob() {
        val jobs = db.getAllJobs()
        if (jobs.isEmpty()) {
            val id = db.insertJob("Default Job", 60.0, "INR")
            prefs.selectedJobId = id
        } else if (jobs.none { it.id == prefs.selectedJobId }) {
            prefs.selectedJobId = jobs.first().id
        }
    }

    private fun createNotificationChannels() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val nm = getSystemService(NotificationManager::class.java) ?: return
            val timerChannel = NotificationChannel(
                CHANNEL_TIMER,
                getString(R.string.channel_timer_name),
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = "Shows the live floating work timer controls"
                setShowBadge(false)
            }
            val reminderChannel = NotificationChannel(
                CHANNEL_REMINDERS,
                getString(R.string.channel_reminder_name),
                NotificationManager.IMPORTANCE_HIGH
            ).apply {
                description = "Scheduled work log reminders"
                enableVibration(true)
            }
            nm.createNotificationChannel(timerChannel)
            nm.createNotificationChannel(reminderChannel)
        }
    }

    companion object {
        const val CHANNEL_TIMER = "worklog_timer_channel"
        const val CHANNEL_REMINDERS = "worklog_reminders_channel"

        fun applySavedTheme(mode: String) {
            val nightMode = when (mode) {
                WorkLogPrefs.THEME_DAY -> AppCompatDelegate.MODE_NIGHT_NO
                WorkLogPrefs.THEME_AUTO -> AppCompatDelegate.MODE_NIGHT_FOLLOW_SYSTEM
                else -> AppCompatDelegate.MODE_NIGHT_YES
            }
            AppCompatDelegate.setDefaultNightMode(nightMode)
        }
    }
}
