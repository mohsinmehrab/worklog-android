package com.worklog.tracker.worker

import android.content.Context
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.Worker
import androidx.work.WorkerParameters
import com.worklog.tracker.WorkLogApp
import com.worklog.tracker.data.BackupManager
import java.util.concurrent.TimeUnit

class DailyBackupWorker(
    appContext: Context,
    params: WorkerParameters
) : Worker(appContext, params) {

    override fun doWork(): Result {
        val app = applicationContext as WorkLogApp
        if (!app.prefs.dailyBackupEnabled || app.prefs.backupTreeUri.isNullOrBlank()) {
            return Result.success()
        }
        return BackupManager.performDailyAutoBackup(app, app.db, app.prefs).fold(
            onSuccess = { Result.success() },
            onFailure = { Result.retry() }
        )
    }

    companion object {
        private const val UNIQUE_WORK_NAME = "worklog_daily_local_backup"

        fun schedule(context: Context) {
            val req = PeriodicWorkRequestBuilder<DailyBackupWorker>(24, TimeUnit.HOURS).build()
            WorkManager.getInstance(context).enqueueUniquePeriodicWork(
                UNIQUE_WORK_NAME,
                ExistingPeriodicWorkPolicy.UPDATE,
                req
            )
        }

        fun cancel(context: Context) {
            WorkManager.getInstance(context).cancelUniqueWork(UNIQUE_WORK_NAME)
        }
    }
}
