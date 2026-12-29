package com.worklog.tracker.ui

import android.app.DatePickerDialog
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.view.View
import android.widget.ImageButton
import android.widget.LinearLayout
import android.widget.PopupMenu
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.widget.SwitchCompat
import androidx.core.content.FileProvider
import com.google.android.material.button.MaterialButton
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.android.material.floatingactionbutton.FloatingActionButton
import com.worklog.tracker.R
import com.worklog.tracker.WorkLogApp
import com.worklog.tracker.data.CsvExporter
import com.worklog.tracker.data.ExportRange
import com.worklog.tracker.data.Shift
import com.worklog.tracker.util.TimeFormatters
import java.io.File
import java.time.LocalDate
import java.time.YearMonth

class ExportActivity : AppCompatActivity() {

    private lateinit var app: WorkLogApp
    private lateinit var tvRange: TextView
    private lateinit var layoutCustomDates: LinearLayout
    private lateinit var btnFrom: MaterialButton
    private lateinit var btnTo: MaterialButton
    private lateinit var tvJob: TextView
    private lateinit var switchIncome: SwitchCompat
    private lateinit var switchJobTitle: SwitchCompat
    private lateinit var tvPreview: TextView

    private var selectedRange = ExportRange.THIS_MONTH
    private var customFrom: LocalDate = LocalDate.now().withDayOfMonth(1)
    private var customTo: LocalDate = LocalDate.now()
    private var selectedJobId: Long? = null // null = All jobs
    private var pendingCsvContent: String = ""

    private val saveCsvLauncher = registerForActivityResult(
        ActivityResultContracts.CreateDocument("text/csv")
    ) { uri: Uri? ->
        if (uri == null) return@registerForActivityResult
        try {
            contentResolver.openOutputStream(uri, "wt")?.use { out ->
                out.write(pendingCsvContent.toByteArray(Charsets.UTF_8))
                out.flush()
            } ?: error("Cannot open destination.")
            Toast.makeText(this, "CSV saved.", Toast.LENGTH_SHORT).show()
        } catch (e: Exception) {
            Toast.makeText(this, "Save failed: ${e.message}", Toast.LENGTH_LONG).show()
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        app = application as WorkLogApp
        setContentView(R.layout.activity_export)

        findViewById<ImageButton>(R.id.btn_export_back).setOnClickListener { finish() }
        tvRange = findViewById(R.id.tv_export_range)
        layoutCustomDates = findViewById(R.id.layout_custom_dates)
        btnFrom = findViewById(R.id.btn_custom_from)
        btnTo = findViewById(R.id.btn_custom_to)
        tvJob = findViewById(R.id.tv_export_job)
        switchIncome = findViewById(R.id.switch_export_income)
        switchJobTitle = findViewById(R.id.switch_export_job_title)
        tvPreview = findViewById(R.id.tv_export_preview)

        // Default to currently active job in dropdown
        val cur = app.prefs.selectedJobId
        selectedJobId = if (app.db.getJob(cur) != null) cur else null

        findViewById<View>(R.id.btn_export_range).setOnClickListener { showRangeMenu(it) }
        findViewById<View>(R.id.btn_export_job).setOnClickListener { showJobMenu(it) }

        btnFrom.setOnClickListener {
            DatePickerDialog(this, { _, y, m, d ->
                customFrom = LocalDate.of(y, m + 1, d)
                if (customTo.isBefore(customFrom)) customTo = customFrom
                refreshSummary()
            }, customFrom.year, customFrom.monthValue - 1, customFrom.dayOfMonth).show()
        }
        btnTo.setOnClickListener {
            DatePickerDialog(this, { _, y, m, d ->
                customTo = LocalDate.of(y, m + 1, d)
                if (customFrom.isAfter(customTo)) customFrom = customTo
                refreshSummary()
            }, customTo.year, customTo.monthValue - 1, customTo.dayOfMonth).show()
        }

        switchIncome.setOnCheckedChangeListener { _, _ -> refreshSummary() }
        switchJobTitle.setOnCheckedChangeListener { _, _ -> refreshSummary() }

        findViewById<FloatingActionButton>(R.id.fab_export_csv).setOnClickListener {
            onExportClicked()
        }

        refreshSummary()
    }

    private fun showRangeMenu(anchor: View) {
        val menu = PopupMenu(this, anchor)
        menu.menu.add(0, 1, 0, "This month")
        menu.menu.add(0, 2, 1, "Last month")
        menu.menu.add(0, 3, 2, "All time")
        menu.menu.add(0, 4, 3, "Custom")
        menu.setOnMenuItemClickListener { item ->
            selectedRange = when (item.itemId) {
                1 -> ExportRange.THIS_MONTH
                2 -> ExportRange.LAST_MONTH
                3 -> ExportRange.ALL_TIME
                else -> ExportRange.CUSTOM
            }
            refreshSummary()
            true
        }
        menu.show()
    }

    private fun showJobMenu(anchor: View) {
        val jobs = app.db.getAllJobs()
        val menu = PopupMenu(this, anchor)
        menu.menu.add(0, 0, 0, "All jobs")
        jobs.forEachIndexed { idx, job ->
            menu.menu.add(0, idx + 1, idx + 1, job.name)
        }
        menu.setOnMenuItemClickListener { item ->
            selectedJobId = if (item.itemId == 0) null else jobs.getOrNull(item.itemId - 1)?.id
            refreshSummary()
            true
        }
        menu.show()
    }

    private fun queryMatchingShifts(): List<Shift> {
        val today = LocalDate.now()
        return when (selectedRange) {
            ExportRange.THIS_MONTH -> {
                val ym = YearMonth.from(today)
                app.db.getShiftsForJobInRange(
                    selectedJobId,
                    TimeFormatters.startOfDayMs(ym.atDay(1)),
                    TimeFormatters.startOfDayMs(ym.plusMonths(1).atDay(1))
                )
            }
            ExportRange.LAST_MONTH -> {
                val ym = YearMonth.from(today).minusMonths(1)
                app.db.getShiftsForJobInRange(
                    selectedJobId,
                    TimeFormatters.startOfDayMs(ym.atDay(1)),
                    TimeFormatters.startOfDayMs(ym.plusMonths(1).atDay(1))
                )
            }
            ExportRange.CUSTOM -> {
                app.db.getShiftsForJobInRange(
                    selectedJobId,
                    TimeFormatters.startOfDayMs(customFrom),
                    TimeFormatters.startOfDayMs(customTo.plusDays(1))
                )
            }
            ExportRange.ALL_TIME -> {
                if (selectedJobId != null) app.db.getShiftsForJob(selectedJobId!!)
                else app.db.getAllShifts()
            }
        }
    }

    private fun refreshSummary() {
        val today = LocalDate.now()
        tvRange.text = when (selectedRange) {
            ExportRange.THIS_MONTH -> {
                val ym = YearMonth.from(today)
                "This month (${TimeFormatters.formatDateHeader(TimeFormatters.startOfDayMs(ym.atDay(1)))} – ${TimeFormatters.formatDateHeader(TimeFormatters.startOfDayMs(ym.atEndOfMonth()))})"
            }
            ExportRange.LAST_MONTH -> {
                val ym = YearMonth.from(today).minusMonths(1)
                "Last month (${TimeFormatters.formatDateHeader(TimeFormatters.startOfDayMs(ym.atDay(1)))} – ${TimeFormatters.formatDateHeader(TimeFormatters.startOfDayMs(ym.atEndOfMonth()))})"
            }
            ExportRange.ALL_TIME -> "All time"
            ExportRange.CUSTOM -> "Custom (${TimeFormatters.formatShortDate(customFrom)} – ${TimeFormatters.formatShortDate(customTo)})"
        }
        layoutCustomDates.visibility = if (selectedRange == ExportRange.CUSTOM) View.VISIBLE else View.GONE
        btnFrom.text = "From: ${TimeFormatters.formatShortDate(customFrom)}"
        btnTo.text = "To: ${TimeFormatters.formatShortDate(customTo)}"

        tvJob.text = selectedJobId?.let { app.db.getJob(it)?.name } ?: "All jobs"

        val shifts = queryMatchingShifts()
        val totalMs = shifts.sumOf { it.workedMs() }
        tvPreview.text = "Matching shifts: ${shifts.size}\nTotal duration: ${TimeFormatters.formatHrMinPlain(totalMs)}\nFormat: CSV (UTF-8 with BOM, opens cleanly in Excel)"
    }

    private fun onExportClicked() {
        val shifts = queryMatchingShifts()
        if (shifts.isEmpty()) {
            Toast.makeText(this, "No shifts match the selected filters.", Toast.LENGTH_SHORT).show()
            return
        }
        val jobsMap = app.db.getAllJobs().associateBy { it.id }
        val csv = CsvExporter.generateCsv(
            shifts = shifts,
            jobsById = jobsMap,
            includeIncome = switchIncome.isChecked,
            includeJobTitle = switchJobTitle.isChecked,
            breakCountsByShiftId = app.db.getBreakCountsByShift()
        )
        pendingCsvContent = csv
        val jobSlug = (selectedJobId?.let { jobsMap[it]?.name } ?: "all_jobs")
            .lowercase().replace(Regex("[^a-z0-9]+"), "_").trim('_').ifEmpty { "worklog" }
        val fileName = "worklog_${jobSlug}_${LocalDate.now()}.csv"

        MaterialAlertDialogBuilder(this)
            .setTitle("Export CSV")
            .setItems(arrayOf("Share CSV", "Save CSV to phone")) { _, which ->
                if (which == 0) {
                    shareCsv(fileName, csv)
                } else {
                    saveCsvLauncher.launch(fileName)
                }
            }
            .show()
    }

    private fun shareCsv(fileName: String, content: String) {
        try {
            val dir = File(cacheDir, "exports").apply { mkdirs() }
            val file = File(dir, fileName)
            file.writeText(content, Charsets.UTF_8)
            val uri = FileProvider.getUriForFile(this, "$packageName.fileprovider", file)
            val intent = Intent(Intent.ACTION_SEND).apply {
                type = "text/csv"
                putExtra(Intent.EXTRA_STREAM, uri)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            startActivity(Intent.createChooser(intent, "Share CSV"))
        } catch (e: Exception) {
            Toast.makeText(this, "Share failed: ${e.message}", Toast.LENGTH_LONG).show()
        }
    }
}
