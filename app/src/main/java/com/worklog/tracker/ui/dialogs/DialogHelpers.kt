package com.worklog.tracker.ui.dialogs

import android.app.DatePickerDialog
import android.app.TimePickerDialog
import android.content.Context
import android.view.LayoutInflater
import android.view.View
import android.widget.ArrayAdapter
import android.widget.CheckBox
import android.widget.LinearLayout
import android.widget.Spinner
import android.widget.Toast
import com.google.android.material.button.MaterialButton
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.android.material.textfield.TextInputEditText
import com.worklog.tracker.R
import com.worklog.tracker.WorkLogApp
import com.worklog.tracker.data.AppStateNotifier
import com.worklog.tracker.data.Job
import com.worklog.tracker.data.Reminder
import com.worklog.tracker.data.Shift
import com.worklog.tracker.data.ShiftStatus
import com.worklog.tracker.data.WorkNote
import com.worklog.tracker.receiver.ReminderScheduler
import com.worklog.tracker.util.TimeFormatters
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId
import java.util.Locale

object DialogHelpers {

    fun showJobDialog(context: Context, app: WorkLogApp, existing: Job?) {
        val view = LayoutInflater.from(context).inflate(R.layout.dialog_edit_job, null)
        val etName = view.findViewById<TextInputEditText>(R.id.et_job_name)
        val etRate = view.findViewById<TextInputEditText>(R.id.et_job_rate)
        val etCurrency = view.findViewById<TextInputEditText>(R.id.et_job_currency)
        val cbPast = view.findViewById<CheckBox>(R.id.cb_update_past_shifts)

        if (existing != null) {
            etName.setText(existing.name)
            etRate.setText(String.format(Locale.US, "%.2f", existing.hourlyRate))
            etCurrency.setText(existing.currency)
            cbPast.visibility = View.VISIBLE
        } else {
            etRate.setText("60")
            etCurrency.setText("INR")
            cbPast.visibility = View.GONE
        }

        val builder = MaterialAlertDialogBuilder(context)
            .setTitle(if (existing == null) "Add job" else "Edit job")
            .setView(view)
            .setNegativeButton(R.string.cancel, null)
            .setPositiveButton(R.string.save) { _, _ ->
                val name = etName.text?.toString()?.trim().orEmpty()
                if (name.isEmpty()) {
                    Toast.makeText(context, "Job name cannot be empty", Toast.LENGTH_SHORT).show()
                    return@setPositiveButton
                }
                val rate = etRate.text?.toString()?.toDoubleOrNull() ?: 0.0
                val curr = etCurrency.text?.toString()?.trim()?.uppercase().orEmpty().ifEmpty { "INR" }
                if (existing == null) {
                    val newId = app.db.insertJob(name, rate.coerceAtLeast(0.0), curr)
                    if (app.prefs.selectedJobId <= 0L) app.prefs.selectedJobId = newId
                } else {
                    app.db.updateJob(
                        existing.copy(name = name, hourlyRate = rate.coerceAtLeast(0.0), currency = curr),
                        cbPast.isChecked
                    )
                }
                AppStateNotifier.notifyDataChanged()
            }

        if (existing != null) {
            builder.setNeutralButton(R.string.delete) { _, _ ->
                val allJobs = app.db.getAllJobs()
                if (allJobs.size <= 1) {
                    Toast.makeText(context, "At least one job must remain.", Toast.LENGTH_SHORT).show()
                    return@setNeutralButton
                }
                MaterialAlertDialogBuilder(context)
                    .setTitle("Delete ${existing.name}?")
                    .setMessage("All shifts recorded under this job will also be deleted.")
                    .setNegativeButton(R.string.cancel, null)
                    .setPositiveButton(R.string.delete) { _, _ ->
                        app.db.deleteJob(existing.id)
                        if (app.prefs.selectedJobId == existing.id) {
                            app.prefs.selectedJobId = app.db.getAllJobs().first().id
                        }
                        AppStateNotifier.notifyDataChanged()
                    }
                    .show()
            }
        }
        builder.show()
    }

    fun showShiftDialog(context: Context, app: WorkLogApp, existing: Shift?, defaultJobId: Long) {
        val jobs = app.db.getAllJobs()
        if (jobs.isEmpty()) return

        val view = LayoutInflater.from(context).inflate(R.layout.dialog_edit_shift, null)
        val spJob = view.findViewById<Spinner>(R.id.sp_shift_job)
        val btnStartDate = view.findViewById<MaterialButton>(R.id.btn_shift_start_date)
        val btnStartTime = view.findViewById<MaterialButton>(R.id.btn_shift_start_time)
        val layoutEndRow = view.findViewById<LinearLayout>(R.id.layout_shift_end_row)
        val btnEndDate = view.findViewById<MaterialButton>(R.id.btn_shift_end_date)
        val btnEndTime = view.findViewById<MaterialButton>(R.id.btn_shift_end_time)
        val etBreak = view.findViewById<TextInputEditText>(R.id.et_shift_break_min)
        val etRate = view.findViewById<TextInputEditText>(R.id.et_shift_rate)
        val etNote = view.findViewById<TextInputEditText>(R.id.et_shift_note)

        val adapter = ArrayAdapter(context, android.R.layout.simple_spinner_dropdown_item, jobs)
        spJob.adapter = adapter

        val targetJobId = existing?.jobId ?: defaultJobId
        val selectedIdx = jobs.indexOfFirst { it.id == targetJobId }.coerceAtLeast(0)
        spJob.setSelection(selectedIdx)

        val zone = ZoneId.systemDefault()
        val nowDt = LocalDateTime.now(zone)
        var startDt = if (existing != null) {
            Instant.ofEpochMilli(existing.startTimeMs).atZone(zone).toLocalDateTime()
        } else {
            nowDt.minusHours(1)
        }
        val isOngoing = existing != null && existing.status != ShiftStatus.COMPLETED
        var endDt = if (existing?.endTimeMs != null) {
            Instant.ofEpochMilli(existing.endTimeMs).atZone(zone).toLocalDateTime()
        } else {
            nowDt
        }

        if (isOngoing) {
            layoutEndRow.visibility = View.GONE
        }

        fun refreshDateTimeButtons() {
            btnStartDate.text = TimeFormatters.formatShortDate(startDt.toLocalDate())
            btnStartTime.text = TimeFormatters.formatLocalTime(startDt.hour, startDt.minute)
            btnEndDate.text = TimeFormatters.formatShortDate(endDt.toLocalDate())
            btnEndTime.text = TimeFormatters.formatLocalTime(endDt.hour, endDt.minute)
        }
        refreshDateTimeButtons()

        btnStartDate.setOnClickListener {
            DatePickerDialog(context, { _, y, m, d ->
                startDt = LocalDateTime.of(LocalDate.of(y, m + 1, d), startDt.toLocalTime())
                refreshDateTimeButtons()
            }, startDt.year, startDt.monthValue - 1, startDt.dayOfMonth).show()
        }
        btnStartTime.setOnClickListener {
            TimePickerDialog(context, { _, h, min ->
                startDt = LocalDateTime.of(startDt.toLocalDate(), LocalTime.of(h, min))
                refreshDateTimeButtons()
            }, startDt.hour, startDt.minute, false).show()
        }
        btnEndDate.setOnClickListener {
            DatePickerDialog(context, { _, y, m, d ->
                endDt = LocalDateTime.of(LocalDate.of(y, m + 1, d), endDt.toLocalTime())
                refreshDateTimeButtons()
            }, endDt.year, endDt.monthValue - 1, endDt.dayOfMonth).show()
        }
        btnEndTime.setOnClickListener {
            TimePickerDialog(context, { _, h, min ->
                endDt = LocalDateTime.of(endDt.toLocalDate(), LocalTime.of(h, min))
                refreshDateTimeButtons()
            }, endDt.hour, endDt.minute, false).show()
        }

        val initialRate = existing?.hourlyRateSnapshot ?: jobs[selectedIdx].hourlyRate
        etRate.setText(String.format(Locale.US, "%.2f", initialRate))
        etBreak.setText(((existing?.accumulatedPauseMs ?: 0L) / 60_000L).toString())
        etNote.setText(existing?.note.orEmpty())

        val builder = MaterialAlertDialogBuilder(context)
            .setTitle(if (existing == null) "Add work log" else "Edit work log")
            .setView(view)
            .setNegativeButton(R.string.cancel, null)
            .setPositiveButton(R.string.save) { _, _ ->
                val chosenJob = jobs[spJob.selectedItemPosition]
                val startMs = startDt.atZone(zone).toInstant().toEpochMilli()
                val breakMs = (etBreak.text?.toString()?.toLongOrNull() ?: 0L).coerceAtLeast(0L) * 60_000L
                val rate = (etRate.text?.toString()?.toDoubleOrNull() ?: chosenJob.hourlyRate).coerceAtLeast(0.0)
                val note = etNote.text?.toString()?.trim().orEmpty()

                if (isOngoing && existing != null) {
                    app.db.updateShift(
                        existing.copy(
                            jobId = chosenJob.id,
                            startTimeMs = startMs,
                            accumulatedPauseMs = breakMs,
                            hourlyRateSnapshot = rate,
                            currencySnapshot = chosenJob.currency,
                            note = note
                        )
                    )
                } else {
                    val endMs = endDt.atZone(zone).toInstant().toEpochMilli()
                    if (endMs <= startMs) {
                        Toast.makeText(context, "End time must be after start time.", Toast.LENGTH_SHORT).show()
                        return@setPositiveButton
                    }
                    if (existing == null) {
                        app.db.insertCompletedShift(chosenJob.id, startMs, endMs, breakMs, rate, chosenJob.currency, note)
                    } else {
                        app.db.updateShift(
                            existing.copy(
                                jobId = chosenJob.id,
                                startTimeMs = startMs,
                                endTimeMs = endMs,
                                status = ShiftStatus.COMPLETED,
                                accumulatedPauseMs = breakMs,
                                pauseStartedMs = null,
                                hourlyRateSnapshot = rate,
                                currencySnapshot = chosenJob.currency,
                                note = note
                            )
                        )
                    }
                }
                AppStateNotifier.notifyDataChanged()
            }

        if (existing != null) {
            builder.setNeutralButton(R.string.delete) { _, _ ->
                app.db.deleteShift(existing.id)
                AppStateNotifier.notifyDataChanged()
            }
        }
        builder.show()
    }

    fun showNoteDialog(context: Context, app: WorkLogApp, existing: WorkNote?) {
        val jobs = app.db.getAllJobs()
        val jobLabels = mutableListOf("No specific job")
        jobLabels.addAll(jobs.map { it.name })

        val view = LayoutInflater.from(context).inflate(R.layout.dialog_edit_note, null)
        val etTitle = view.findViewById<TextInputEditText>(R.id.et_note_title)
        val etBody = view.findViewById<TextInputEditText>(R.id.et_note_body)
        val spJob = view.findViewById<Spinner>(R.id.sp_note_job)

        spJob.adapter = ArrayAdapter(context, android.R.layout.simple_spinner_dropdown_item, jobLabels)
        if (existing != null) {
            etTitle.setText(existing.title)
            etBody.setText(existing.body)
            val idx = existing.jobId?.let { id -> jobs.indexOfFirst { it.id == id } + 1 } ?: 0
            spJob.setSelection(idx.coerceIn(0, jobLabels.lastIndex))
        }

        val builder = MaterialAlertDialogBuilder(context)
            .setTitle(if (existing == null) "New note" else "Edit note")
            .setView(view)
            .setNegativeButton(R.string.cancel, null)
            .setPositiveButton(R.string.save) { _, _ ->
                val title = etTitle.text?.toString()?.trim().orEmpty()
                val body = etBody.text?.toString()?.trim().orEmpty()
                if (title.isEmpty() && body.isEmpty()) return@setPositiveButton
                val pos = spJob.selectedItemPosition
                val jobId = if (pos > 0) jobs[pos - 1].id else null
                if (existing == null) {
                    app.db.insertNote(title, body, jobId)
                } else {
                    app.db.updateNote(existing.copy(title = title, body = body, jobId = jobId))
                }
                AppStateNotifier.notifyDataChanged()
            }

        if (existing != null) {
            builder.setNeutralButton(R.string.delete) { _, _ ->
                app.db.deleteNote(existing.id)
                AppStateNotifier.notifyDataChanged()
            }
        }
        builder.show()
    }

    fun showReminderDialog(context: Context, app: WorkLogApp, existing: Reminder?) {
        val view = LayoutInflater.from(context).inflate(R.layout.dialog_edit_reminder, null)
        val etTitle = view.findViewById<TextInputEditText>(R.id.et_reminder_title)
        val etMsg = view.findViewById<TextInputEditText>(R.id.et_reminder_msg)
        val btnTime = view.findViewById<MaterialButton>(R.id.btn_reminder_time)
        val btnDate = view.findViewById<MaterialButton>(R.id.btn_reminder_date)

        val dayChecks = listOf<CheckBox>(
            view.findViewById(R.id.cb_mon),
            view.findViewById(R.id.cb_tue),
            view.findViewById(R.id.cb_wed),
            view.findViewById(R.id.cb_thu),
            view.findViewById(R.id.cb_fri),
            view.findViewById(R.id.cb_sat),
            view.findViewById(R.id.cb_sun)
        )

        var chosenHour = existing?.hour ?: 9
        var chosenMinute = existing?.minute ?: 0
        var chosenDate = existing?.oneTimeEpochDay?.let { LocalDate.ofEpochDay(it) } ?: LocalDate.now()

        if (existing != null) {
            etTitle.setText(existing.title)
            etMsg.setText(existing.message)
            for (i in 0..6) {
                dayChecks[i].isChecked = (existing.repeatDaysMask and (1 shl i)) != 0
            }
        }

        fun updateDateVisibility() {
            val anyRepeat = dayChecks.any { it.isChecked }
            btnDate.visibility = if (anyRepeat) View.GONE else View.VISIBLE
            btnDate.text = "Date: ${TimeFormatters.formatFullDate(chosenDate)}"
        }
        fun updateDayChipStyle() {
            dayChecks.forEach { cb ->
                cb.setBackgroundResource(
                    if (cb.isChecked) R.drawable.bg_segment_selected else R.drawable.bg_chip_status
                )
            }
            updateDateVisibility()
        }

        dayChecks.forEach { cb ->
            cb.setOnCheckedChangeListener { _, _ -> updateDayChipStyle() }
        }
        updateDayChipStyle()

        btnTime.text = TimeFormatters.formatLocalTime(chosenHour, chosenMinute)
        btnTime.setOnClickListener {
            TimePickerDialog(context, { _, h, m ->
                chosenHour = h
                chosenMinute = m
                btnTime.text = TimeFormatters.formatLocalTime(chosenHour, chosenMinute)
            }, chosenHour, chosenMinute, false).show()
        }

        btnDate.setOnClickListener {
            DatePickerDialog(context, { _, y, m, d ->
                chosenDate = LocalDate.of(y, m + 1, d)
                updateDateVisibility()
            }, chosenDate.year, chosenDate.monthValue - 1, chosenDate.dayOfMonth).show()
        }

        val builder = MaterialAlertDialogBuilder(context)
            .setTitle(if (existing == null) "Add reminder" else "Edit reminder")
            .setView(view)
            .setNegativeButton(R.string.cancel, null)
            .setPositiveButton(R.string.save) { _, _ ->
                val title = etTitle.text?.toString()?.trim().orEmpty().ifEmpty { "Work reminder" }
                val msg = etMsg.text?.toString()?.trim().orEmpty()
                var mask = 0
                for (i in 0..6) {
                    if (dayChecks[i].isChecked) mask = mask or (1 shl i)
                }
                val epochDay = if (mask == 0) chosenDate.toEpochDay() else null
                if (existing == null) {
                    val id = app.db.insertReminder(title, msg, chosenHour, chosenMinute, mask, epochDay, true)
                    app.db.getReminder(id)?.let { ReminderScheduler.schedule(context, it) }
                } else {
                    val updated = existing.copy(
                        title = title,
                        message = msg,
                        hour = chosenHour,
                        minute = chosenMinute,
                        repeatDaysMask = mask,
                        oneTimeEpochDay = epochDay,
                        enabled = true
                    )
                    app.db.updateReminder(updated)
                    ReminderScheduler.schedule(context, updated)
                }
                AppStateNotifier.notifyDataChanged()
            }

        if (existing != null) {
            builder.setNeutralButton(R.string.delete) { _, _ ->
                ReminderScheduler.cancel(context, existing.id)
                app.db.deleteReminder(existing.id)
                AppStateNotifier.notifyDataChanged()
            }
        }
        builder.show()
    }
}
