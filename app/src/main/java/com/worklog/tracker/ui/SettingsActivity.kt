package com.worklog.tracker.ui

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.widget.ImageButton
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.widget.SwitchCompat
import androidx.core.content.ContextCompat
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.worklog.tracker.R
import com.worklog.tracker.WorkLogApp
import com.worklog.tracker.data.AppStateNotifier
import com.worklog.tracker.data.BackupManager
import com.worklog.tracker.data.WorkLogPrefs
import com.worklog.tracker.receiver.ReminderScheduler
import com.worklog.tracker.service.FloatingTimerService
import com.worklog.tracker.util.PermissionHelper
import com.worklog.tracker.util.TimeFormatters
import com.worklog.tracker.worker.DailyBackupWorker
import java.time.LocalDate

class SettingsActivity : AppCompatActivity() {

    private lateinit var app: WorkLogApp
    private lateinit var switchBubble: SwitchCompat
    private lateinit var tvBubbleStatus: TextView
    private lateinit var btnNight: TextView
    private lateinit var btnAuto: TextView
    private lateinit var btnDay: TextView
    private lateinit var tvLastBackup: TextView
    private lateinit var switchAutoBackup: SwitchCompat
    private lateinit var tvAutoFolder: TextView

    private val createBackupLauncher = registerForActivityResult(
        ActivityResultContracts.CreateDocument("application/json")
    ) { uri: Uri? ->
        if (uri == null) return@registerForActivityResult
        BackupManager.writeBackupToUri(this, app.db, uri).fold(
            onSuccess = {
                app.prefs.lastBackupMs = System.currentTimeMillis()
                refreshBackupLabels()
                Toast.makeText(this, "Local backup saved.", Toast.LENGTH_SHORT).show()
            },
            onFailure = { e ->
                Toast.makeText(this, "Backup failed: ${e.message}", Toast.LENGTH_LONG).show()
            }
        )
    }

    private val restoreBackupLauncher = registerForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        if (uri == null) return@registerForActivityResult
        MaterialAlertDialogBuilder(this)
            .setTitle("Restore backup?")
            .setMessage("This replaces all current jobs, shifts, notes, and reminders with the selected backup file.")
            .setNegativeButton(R.string.cancel, null)
            .setPositiveButton("Restore") { _, _ ->
                BackupManager.restoreBackupFromUri(this, app.db, uri).fold(
                    onSuccess = { count ->
                        val firstJob = app.db.getAllJobs().firstOrNull()
                        if (firstJob != null) app.prefs.selectedJobId = firstJob.id
                        ReminderScheduler.scheduleAllEnabled(this, app.db)
                        AppStateNotifier.notifyDataChanged()
                        Toast.makeText(this, "Restored ($count shifts).", Toast.LENGTH_SHORT).show()
                    },
                    onFailure = { e ->
                        Toast.makeText(this, "Restore failed: ${e.message}", Toast.LENGTH_LONG).show()
                    }
                )
            }
            .show()
    }

    private val pickAutoBackupFolderLauncher = registerForActivityResult(
        ActivityResultContracts.OpenDocumentTree()
    ) { uri: Uri? ->
        if (uri == null) {
            switchAutoBackup.isChecked = app.prefs.dailyBackupEnabled
            return@registerForActivityResult
        }
        val takeFlags = Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
        try {
            contentResolver.takePersistableUriPermission(uri, takeFlags)
        } catch (_: SecurityException) {
            // Proceed cautiously if OS refuses persistence
        }
        app.prefs.backupTreeUri = uri.toString()
        app.prefs.dailyBackupEnabled = true
        DailyBackupWorker.schedule(this)
        BackupManager.performDailyAutoBackup(this, app.db, app.prefs).fold(
            onSuccess = { name ->
                Toast.makeText(this, "Auto backup enabled ($name).", Toast.LENGTH_SHORT).show()
            },
            onFailure = { e ->
                Toast.makeText(this, "Folder saved, initial backup failed: ${e.message}", Toast.LENGTH_LONG).show()
            }
        )
        refreshBackupLabels()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        app = application as WorkLogApp
        setContentView(R.layout.activity_settings)
        bindRingColorPickers()

        findViewById<ImageButton>(R.id.btn_settings_back).setOnClickListener { finish() }

        switchBubble = findViewById(R.id.switch_floating_bubble)
        tvBubbleStatus = findViewById(R.id.tv_bubble_status)
        btnNight = findViewById(R.id.btn_theme_night)
        btnAuto = findViewById(R.id.btn_theme_auto)
        btnDay = findViewById(R.id.btn_theme_day)
        tvLastBackup = findViewById(R.id.tv_last_backup)
        switchAutoBackup = findViewById(R.id.switch_auto_backup)
        tvAutoFolder = findViewById(R.id.tv_auto_backup_folder)

        findViewById<android.view.View>(R.id.row_manage_jobs).setOnClickListener {
            startActivity(Intent(this, JobsActivity::class.java))
        }
        findViewById<android.view.View>(R.id.row_backup_restore).setOnClickListener {
            showBackupChoiceDialog()
        }
        findViewById<android.view.View>(R.id.row_vivo_tips).setOnClickListener {
            showVivoTipsDialog()
        }

        btnNight.setOnClickListener { selectTheme(WorkLogPrefs.THEME_NIGHT) }
        btnAuto.setOnClickListener { selectTheme(WorkLogPrefs.THEME_AUTO) }
        btnDay.setOnClickListener { selectTheme(WorkLogPrefs.THEME_DAY) }

        refreshThemeSegments()
        refreshBubbleState()
        refreshBackupLabels()
    }

    override fun onResume() {
        super.onResume()
        refreshBubbleState()
        refreshBackupLabels()
    }

    private fun refreshBubbleState() {
        val hasPerm = PermissionHelper.canDrawOverlays(this)
        switchBubble.setOnCheckedChangeListener(null)
        switchBubble.isChecked = app.prefs.floatingEnabled && hasPerm
        tvBubbleStatus.text = if (!hasPerm) {
            "Tap toggle to grant 'Display over other apps'"
        } else if (app.prefs.floatingEnabled) {
            "Active over other apps"
        } else {
            getString(R.string.floating_bubble_sub)
        }
        switchBubble.setOnCheckedChangeListener { _, checked ->
            if (checked) {
                if (!PermissionHelper.canDrawOverlays(this)) {
                    switchBubble.isChecked = false
                    Toast.makeText(this, "Enable 'Display over other apps' for WorkLog", Toast.LENGTH_LONG).show()
                    try {
                        startActivity(PermissionHelper.overlaySettingsIntent(this))
                    } catch (_: Exception) {
                        startActivity(PermissionHelper.appDetailsIntent(this))
                    }
                } else {
                    app.prefs.floatingEnabled = true
                    FloatingTimerService.start(this)
                    refreshBubbleState()
                }
            } else {
                app.prefs.floatingEnabled = false
                FloatingTimerService.stop(this)
                refreshBubbleState()
            }
        }
    }

    private fun selectTheme(mode: String) {
        if (app.prefs.themeMode == mode) return
        app.prefs.themeMode = mode
        refreshThemeSegments()
        WorkLogApp.applySavedTheme(mode)
    }

    private fun refreshThemeSegments() {
        val mode = app.prefs.themeMode
        val activeColor = ContextCompat.getColor(this, R.color.wl_text_primary)
        val inactiveColor = ContextCompat.getColor(this, R.color.wl_text_secondary)

        fun style(tv: TextView, selected: Boolean) {
            tv.setBackgroundResource(if (selected) R.drawable.bg_segment_selected else 0)
            tv.setTextColor(if (selected) activeColor else inactiveColor)
        }

        style(btnNight, mode == WorkLogPrefs.THEME_NIGHT)
        style(btnAuto, mode == WorkLogPrefs.THEME_AUTO)
        style(btnDay, mode == WorkLogPrefs.THEME_DAY)
    }

    private fun refreshBackupLabels() {
        val last = app.prefs.lastBackupMs
        tvLastBackup.text = if (last > 0L) {
            "Last backup: ${TimeFormatters.formatDateHeader(last)}, ${TimeFormatters.formatClock(last)}"
        } else {
            "Local JSON backup on phone storage"
        }

        switchAutoBackup.setOnCheckedChangeListener(null)
        switchAutoBackup.isChecked = app.prefs.dailyBackupEnabled && !app.prefs.backupTreeUri.isNullOrBlank()
        tvAutoFolder.text = if (switchAutoBackup.isChecked) {
            "Enabled • keeps latest 7 daily JSON backups"
        } else {
            "Pick a local folder to save daily JSON backups"
        }
        switchAutoBackup.setOnCheckedChangeListener { _, checked ->
            if (checked) {
                pickAutoBackupFolderLauncher.launch(null)
            } else {
                app.prefs.dailyBackupEnabled = false
                DailyBackupWorker.cancel(this)
                refreshBackupLabels()
            }
        }
    }

    private fun showBackupChoiceDialog() {
        val options = arrayOf("Create local backup (JSON)", "Restore from backup (JSON)")
        MaterialAlertDialogBuilder(this)
            .setTitle(R.string.backup_restore)
            .setItems(options) { _, which ->
                if (which == 0) {
                    val fileName = "worklog_backup_${LocalDate.now()}.json"
                    createBackupLauncher.launch(fileName)
                } else {
                    restoreBackupLauncher.launch(arrayOf("application/json", "*/*"))
                }
            }
            .show()
    }

    private fun showVivoTipsDialog() {
        MaterialAlertDialogBuilder(this)
            .setTitle("Funtouch OS 13 / Android 13 Tips")
            .setMessage(
                "To prevent the floating bubble or reminders from stopping automatically:\n\n" +
                    "1. Display over other apps: Allow WorkLog.\n" +
                    "2. Autostart: Enable WorkLog in iManager → App Manager → Autostart (or Settings → Apps → WorkLog).\n" +
                    "3. Battery: Settings → Battery → Background power consumption management → WorkLog → Don't restrict background power usage.\n" +
                    "4. Recent Apps: Tap the arrow/menu on WorkLog's card and choose Lock."
            )
            .setNeutralButton("Open App Settings") { _, _ ->
                startActivity(PermissionHelper.appDetailsIntent(this))
            }
            .setPositiveButton("Got it", null)
            .show()

}

    // WORKLOG_HSV_PICKERS
    private fun bindRingColorPickers() {
        val rowHr = findViewById<android.view.View?>(
            resources.getIdentifier("row_color_hr", "id", packageName)
        )
        val rowMin = findViewById<android.view.View?>(
            resources.getIdentifier("row_color_min", "id", packageName)
        )
        val rowSec = findViewById<android.view.View?>(
            resources.getIdentifier("row_color_sec", "id", packageName)
        )
        val swatchHr = findViewById<android.view.View?>(
            resources.getIdentifier("swatch_color_hr", "id", packageName)
        )
        val swatchMin = findViewById<android.view.View?>(
            resources.getIdentifier("swatch_color_min", "id", packageName)
        )
        val swatchSec = findViewById<android.view.View?>(
            resources.getIdentifier("swatch_color_sec", "id", packageName)
        )

        fun refreshSwatches() {
            swatchHr?.setBackgroundColor(app.prefs.ringColorHr)
            swatchMin?.setBackgroundColor(app.prefs.ringColorMin)
            swatchSec?.setBackgroundColor(app.prefs.ringColorSec)
        }
        refreshSwatches()

        rowHr?.setOnClickListener {
            com.worklog.tracker.ui.dialogs.ColorPickerDialog.show(
                this, "Hours ring color", app.prefs.ringColorHr
            ) { c ->
                app.prefs.ringColorHr = c
                refreshSwatches()
            }
        }
        rowMin?.setOnClickListener {
            com.worklog.tracker.ui.dialogs.ColorPickerDialog.show(
                this, "Minutes ring color", app.prefs.ringColorMin
            ) { c ->
                app.prefs.ringColorMin = c
                refreshSwatches()
            }
        }
        rowSec?.setOnClickListener {
            com.worklog.tracker.ui.dialogs.ColorPickerDialog.show(
                this, "Seconds ring color", app.prefs.ringColorSec
            ) { c ->
                app.prefs.ringColorSec = c
                refreshSwatches()
            }
        }
    }
}
