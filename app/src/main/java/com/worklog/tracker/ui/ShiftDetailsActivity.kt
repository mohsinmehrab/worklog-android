package com.worklog.tracker.ui

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.LayoutInflater
import android.view.View
import android.widget.ArrayAdapter
import android.widget.FrameLayout
import android.widget.ImageButton
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.Spinner
import android.widget.TextView
import android.widget.Toast
import androidx.activity.OnBackPressedCallback
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.android.material.textfield.TextInputEditText
import com.worklog.tracker.R
import com.worklog.tracker.WorkLogApp
import com.worklog.tracker.data.AppStateNotifier
import com.worklog.tracker.data.Shift
import com.worklog.tracker.data.ShiftBreak
import com.worklog.tracker.data.ShiftStatus
import com.worklog.tracker.ui.dialogs.DateTimeSecondsDialog
import com.worklog.tracker.ui.views.TimelineConnectorView
import com.worklog.tracker.ui.views.WorkTimerDialView
import com.worklog.tracker.util.TimeFormatters
import java.util.Locale

class ShiftDetailsActivity : AppCompatActivity(), AppStateNotifier.Listener {

    private lateinit var app: WorkLogApp
    private var shiftId: Long = -1L
    private var isCreating = false

    private lateinit var btnBack: ImageButton
    private lateinit var tvTitle: TextView
    private lateinit var btnDelete: ImageButton
    private lateinit var btnEdit: ImageButton
    private lateinit var btnSave: ImageButton
    private lateinit var tvRange: TextView
    private lateinit var tvIncome: TextView
    private lateinit var tvJobChip: TextView
    private lateinit var dialView: WorkTimerDialView
    private lateinit var tvEditHint: TextView
    private lateinit var timelineContainer: LinearLayout
    private lateinit var cardMeta: View
    private lateinit var tvMetaRateLine: TextView
    private lateinit var tvMetaIncomeStats: TextView
    private lateinit var tvMetaEditAction: TextView
    private lateinit var tvMetaNote: TextView

    private var savedShift: Shift? = null
    private var savedBreaks: List<ShiftBreak> = emptyList()

    private var isEditing = false
    private var isDirty = false
    private var tempBreakSeq = -1L
    private lateinit var draftShift: Shift
    private var draftBreaks: MutableList<ShiftBreak> = mutableListOf()

    private var liveOngoingDateTv: TextView? = null
    private var liveOngoingTimeTv: TextView? = null
    private var liveOpenBreakDurTv: TextView? = null
    private var liveOpenBreakStartMs: Long? = null

    private val handler = Handler(Looper.getMainLooper())
    private val tickRunnable = object : Runnable {
        override fun run() {
            updateLiveTickValues()
            handler.postDelayed(this, 1000L)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        app = application as WorkLogApp
        isCreating = intent.getBooleanExtra(EXTRA_CREATE_NEW, false)
        shiftId = intent.getLongExtra(EXTRA_SHIFT_ID, -1L)

        if (!isCreating && shiftId <= 0L) {
            finish()
            return
        }

        setContentView(R.layout.activity_shift_details)

        btnBack = findViewById(R.id.btn_details_back)
        tvTitle = findViewById(R.id.tv_details_title)
        btnDelete = findViewById(R.id.btn_details_delete)
        btnEdit = findViewById(R.id.btn_details_edit)
        btnSave = findViewById(R.id.btn_details_save)
        tvRange = findViewById(R.id.tv_details_range)
        tvIncome = findViewById(R.id.tv_details_income)
        tvJobChip = findViewById(R.id.tv_details_job_chip)
        dialView = findViewById(R.id.details_dial)
        tvEditHint = findViewById(R.id.tv_edit_hint)
        timelineContainer = findViewById(R.id.timeline_container)
        cardMeta = findViewById(R.id.card_shift_meta)
        tvMetaRateLine = findViewById(R.id.tv_meta_rate_line)
        tvMetaIncomeStats = findViewById(R.id.tv_meta_income_stats)
        tvMetaEditAction = findViewById(R.id.tv_meta_edit_action)
        tvMetaNote = findViewById(R.id.tv_meta_note)

        btnBack.setOnClickListener { handleBack() }
        btnDelete.setOnClickListener { confirmDeleteShift() }
        btnEdit.setOnClickListener { enterEditMode() }
        btnSave.setOnClickListener { saveDraftAndExitEdit() }
        cardMeta.setOnClickListener {
            if (isEditing) showMetadataEditDialog()
        }

        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                handleBack()
            }
        })

        if (isCreating) {
            val defaultJobId = intent.getLongExtra(EXTRA_DEFAULT_JOB_ID, app.prefs.selectedJobId)
            val job = app.db.getJob(defaultJobId) ?: app.db.getAllJobs().firstOrNull()
            if (job == null) {
                finish()
                return
            }
            val nowMs = System.currentTimeMillis()
            draftShift = Shift(
                id = 0L,
                jobId = job.id,
                startTimeMs = nowMs,
                endTimeMs = nowMs,
                status = ShiftStatus.COMPLETED,
                accumulatedPauseMs = 0L,
                pauseStartedMs = null,
                hourlyRateSnapshot = job.hourlyRate,
                currencySnapshot = job.currency,
                note = ""
            )
            draftBreaks = mutableListOf()
            isEditing = true
            isDirty = false
            renderFullUI()
        } else {
            AppStateNotifier.register(this)
            if (!reloadFromDb()) {
                finish()
                return
            }
            renderFullUI()
        }
    }

    override fun onResume() {
        super.onResume()
        applyRingColorsAndLegend()
        val prefs = (application as WorkLogApp).prefs
        dialView.setRingColors(prefs.ringColorHr, prefs.ringColorMin, prefs.ringColorSec)
        val actMap = mapOf(
            R.id.iv_dot_hr to prefs.ringColorHr,
            R.id.iv_dot_min to prefs.ringColorMin,
            R.id.iv_dot_sec to prefs.ringColorSec
        )
        actMap.forEach { (id, color) ->
            findViewById<android.widget.ImageView>(id)?.imageTintList =
                android.content.res.ColorStateList.valueOf(color)
        }
        val res = resources
        listOf("dot_ring_hr" to prefs.ringColorHr, "dot_ring_min" to prefs.ringColorMin, "dot_ring_sec" to prefs.ringColorSec).forEach { (name, color) ->
            val id = res.getIdentifier(name, "id", packageName)
            val dot = if (id != 0) findViewById<android.view.View>(id) else null
            dot?.background?.mutate()?.setTint(color)
        }
        if (!isCreating && !isEditing) {
            if (!reloadFromDb()) {
                finish()
                return
            }
            renderFullUI()
        }
        handler.removeCallbacks(tickRunnable)
        handler.postDelayed(tickRunnable, 1000L)
    }

    override fun onPause() {
        super.onPause()
        handler.removeCallbacks(tickRunnable)
    }

    override fun onDestroy() {
        if (!isCreating) {
            AppStateNotifier.unregister(this)
        }
        handler.removeCallbacks(tickRunnable)
        super.onDestroy()
    }

    override fun onDataChanged() {
        if (!isCreating && !isEditing) {
            if (!reloadFromDb()) {
                finish()
                return
            }
            renderFullUI()
        }
    }

    private fun reloadFromDb(): Boolean {
        val s = app.db.getShift(shiftId) ?: return false
        savedShift = s
        savedBreaks = app.db.getBreaksForShift(shiftId)
        draftShift = s
        draftBreaks = savedBreaks.toMutableList()
        return true
    }

    private fun handleBack() {
        if (isCreating) {
            if (isDirty) {
                MaterialAlertDialogBuilder(this)
                    .setTitle("Discard new work log?")
                    .setMessage("Your entry has not been saved yet.")
                    .setNegativeButton("Keep editing", null)
                    .setPositiveButton("Discard") { _, _ -> finish() }
                    .show()
            } else {
                finish()
            }
            return
        }
        if (isEditing) {
            if (isDirty) {
                MaterialAlertDialogBuilder(this)
                    .setTitle("Discard changes?")
                    .setMessage("Your timeline edits have not been saved yet.")
                    .setNegativeButton("Keep editing", null)
                    .setPositiveButton("Discard") { _, _ ->
                        exitEditModeWithoutSaving()
                    }
                    .show()
            } else {
                exitEditModeWithoutSaving()
            }
        } else {
            finish()
        }
    }

    private fun enterEditMode() {
        val s = savedShift ?: return
        draftShift = s
        draftBreaks = savedBreaks.toMutableList()
        isEditing = true
        isDirty = false
        renderFullUI()
    }

    private fun exitEditModeWithoutSaving() {
        val s = savedShift ?: return
        draftShift = s
        draftBreaks = savedBreaks.toMutableList()
        isEditing = false
        isDirty = false
        renderFullUI()
    }

    private fun recomputeDraftDerivedFields() {
        val sorted = draftBreaks.sortedBy { it.startTimeMs }.toMutableList()
        draftBreaks = sorted
        var accPause = 0L
        var openBreakStart: Long? = null
        for (b in sorted) {
            if (b.endTimeMs != null) {
                accPause += (b.endTimeMs - b.startTimeMs).coerceAtLeast(0L)
            } else {
                openBreakStart = b.startTimeMs
            }
        }
        val status = if (draftShift.status == ShiftStatus.COMPLETED) {
            ShiftStatus.COMPLETED
        } else if (openBreakStart != null) {
            ShiftStatus.PAUSED
        } else {
            ShiftStatus.RUNNING
        }
        draftShift = draftShift.copy(
            status = status,
            accumulatedPauseMs = accPause,
            pauseStartedMs = if (status == ShiftStatus.PAUSED) openBreakStart else null
        )
    }

    private fun saveDraftAndExitEdit() {
        recomputeDraftDerivedFields()
        val endMs = draftShift.endTimeMs
        if (draftShift.status == ShiftStatus.COMPLETED && endMs != null && endMs < draftShift.startTimeMs) {
            Toast.makeText(this, "End time cannot be earlier than start time.", Toast.LENGTH_SHORT).show()
            return
        }
        if (isCreating) {
            if (endMs == null || endMs <= draftShift.startTimeMs) {
                Toast.makeText(this, "Set an End time after Start time before saving.", Toast.LENGTH_SHORT).show()
                return
            }
            app.db.insertCompletedShiftWithBreaks(draftShift, draftBreaks)
            AppStateNotifier.notifyDataChanged()
            Toast.makeText(this, "Work log added", Toast.LENGTH_SHORT).show()
            finish()
            return
        }
        app.db.saveShiftWithBreaks(draftShift, draftBreaks)
        isEditing = false
        isDirty = false
        reloadFromDb()
        AppStateNotifier.notifyDataChanged()
        Toast.makeText(this, "Shift updated", Toast.LENGTH_SHORT).show()
        renderFullUI()
    }

    private fun confirmDeleteShift() {
        val s = savedShift ?: return
        MaterialAlertDialogBuilder(this)
            .setTitle("Delete this work log?")
            .setMessage("This removes the shift and all its break entries permanently.")
            .setNegativeButton(R.string.cancel, null)
            .setPositiveButton(R.string.delete) { _, _ ->
                app.db.deleteShift(s.id)
                AppStateNotifier.notifyDataChanged()
                finish()
            }
            .show()
    }

    private fun activeShiftModel(): Shift = if (isEditing || isCreating) draftShift else (savedShift ?: draftShift)
    private fun activeBreaksList(): List<ShiftBreak> = if (isEditing || isCreating) draftBreaks else savedBreaks

    private fun renderFullUI() {
        if (isEditing || isCreating) recomputeDraftDerivedFields()
        val shift = activeShiftModel()
        val breaks = activeBreaksList().sortedBy { it.startTimeMs }
        val nowMs = System.currentTimeMillis()

        // Top bar chrome
        if (isEditing || isCreating) {
            tvTitle.text = "Edit ${TimeFormatters.formatDateHeader(shift.startTimeMs)}"
            btnBack.setImageResource(if (isCreating) R.drawable.ic_close else R.drawable.ic_back)
            btnBack.contentDescription = getString(if (isCreating) R.string.cd_close else R.string.cd_back)
            btnDelete.visibility = View.GONE
            btnEdit.visibility = View.GONE
            btnSave.visibility = View.VISIBLE
            tvEditHint.visibility = View.VISIBLE
            tvMetaEditAction.visibility = View.VISIBLE
        } else {
            tvTitle.text = getString(R.string.details_title)
            btnBack.setImageResource(R.drawable.ic_back)
            btnBack.contentDescription = getString(R.string.cd_back)
            btnDelete.visibility = View.VISIBLE
            btnEdit.visibility = View.VISIBLE
            btnSave.visibility = View.GONE
            tvEditHint.visibility = View.GONE
            tvMetaEditAction.visibility = View.GONE
        }

        val jobName = app.db.getJob(shift.jobId)?.name ?: "Unknown job"
        tvJobChip.text = jobName
        updateSummaryAndDial(shift, nowMs)

        // Metadata card
        val totalBreakMs = if (breaks.isNotEmpty()) breaks.sumOf { it.durationMs(nowMs) } else shift.accumulatedPauseMs
        val brkSummary = if (breaks.isNotEmpty()) {
            " • Breaks: ${breaks.size} (${TimeFormatters.formatDurationCompact(totalBreakMs)})"
        } else {
            " • Breaks: 0"
        }
        tvMetaRateLine.text = "Rate: ${TimeFormatters.formatIncome(shift.hourlyRateSnapshot, shift.currencySnapshot)} / hr$brkSummary"
        updateMetaIncomeStats(shift, totalBreakMs, nowMs)
        if (shift.note.isNotBlank()) {
            tvMetaNote.text = shift.note
            tvMetaNote.setTextColor(ContextCompat.getColor(this, R.color.wl_text_primary))
        } else {
            tvMetaNote.text = if (isEditing || isCreating) "Tap to change job, rate, or add a note" else "No note added"
            tvMetaNote.setTextColor(ContextCompat.getColor(this, R.color.wl_text_muted))
        }

        // Rebuild chronological timeline
        timelineContainer.removeAllViews()
        liveOngoingDateTv = null
        liveOngoingTimeTv = null
        liveOpenBreakDurTv = null
        liveOpenBreakStartMs = null

        val inflater = LayoutInflater.from(this)
        val isOngoingShift = shift.status != ShiftStatus.COMPLETED
        val shiftEndBoundary = if (isOngoingShift) nowMs else (shift.endTimeMs ?: nowMs)

        // Node 0: Shift Start ("Started")
        val firstBreak = breaks.firstOrNull()
        val shiftStartMax = firstBreak?.startTimeMs ?: shiftEndBoundary
        addNodeRow(
            inflater = inflater,
            label = getString(R.string.started_label),
            iconRes = R.drawable.ic_play,
            timeMs = shift.startTimeMs,
            muted = false,
            showTopStub = false,
            topIsWave = false,
            showBottomStub = true,
            bottomIsWave = false,
            onTimeClick = if (isEditing || isCreating) {
                {
                    DateTimeSecondsDialog.show(
                        context = this,
                        initialMs = draftShift.startTimeMs,
                        minMs = null,
                        maxMs = if (isCreating && draftBreaks.isEmpty()) null else shiftStartMax
                    ) { newMs ->
                        val curEnd = draftShift.endTimeMs
                        draftShift = if (isCreating && draftBreaks.isEmpty() && curEnd != null && newMs > curEnd) {
                            draftShift.copy(startTimeMs = newMs, endTimeMs = newMs)
                        } else {
                            draftShift.copy(startTimeMs = newMs)
                        }
                        isDirty = true
                        renderFullUI()
                    }
                }
            } else null
        )

        var currentSegStart = shift.startTimeMs

        for (i in breaks.indices) {
            val brk = breaks[i]
            val segStartSnapshot = currentSegStart
            val segEndSnapshot = brk.startTimeMs

            addWorkSegment(inflater) {
                insertMidpointBreak(segStartSnapshot, segEndSnapshot)
            }

            val brkStartMin = currentSegStart
            val brkStartMax = brk.endTimeMs ?: nowMs
            addNodeRow(
                inflater = inflater,
                label = getString(R.string.break_label),
                iconRes = R.drawable.ic_pause,
                timeMs = brk.startTimeMs,
                muted = false,
                showTopStub = true,
                topIsWave = false,
                showBottomStub = true,
                bottomIsWave = true,
                onTimeClick = if (isEditing || isCreating) {
                    {
                        DateTimeSecondsDialog.show(
                            context = this,
                            initialMs = brk.startTimeMs,
                            minMs = brkStartMin,
                            maxMs = brkStartMax
                        ) { newMs ->
                            updateDraftBreak(brk.id) { it.copy(startTimeMs = newMs) }
                        }
                    }
                } else null
            )

            val isOpenBreak = brk.endTimeMs == null
            addBreakSegment(
                inflater = inflater,
                brk = brk,
                nowMs = nowMs,
                trackLive = isOpenBreak,
                onRemove = { removeDraftBreak(brk.id) }
            )

            if (brk.endTimeMs != null) {
                val nextStartMin = brk.startTimeMs
                val nextStartMax = breaks.getOrNull(i + 1)?.startTimeMs ?: shiftEndBoundary
                addNodeRow(
                    inflater = inflater,
                    label = getString(R.string.started_label),
                    iconRes = R.drawable.ic_play,
                    timeMs = brk.endTimeMs,
                    muted = false,
                    showTopStub = true,
                    topIsWave = true,
                    showBottomStub = true,
                    bottomIsWave = false,
                    onTimeClick = if (isEditing || isCreating) {
                        {
                            DateTimeSecondsDialog.show(
                                context = this,
                                initialMs = brk.endTimeMs,
                                minMs = nextStartMin,
                                maxMs = nextStartMax
                            ) { newMs ->
                                updateDraftBreak(brk.id) { it.copy(endTimeMs = newMs) }
                            }
                        }
                    } else null
                )
                currentSegStart = brk.endTimeMs
            }
        }

        val lastBreakIsOpen = breaks.lastOrNull()?.isOngoing == true
        if (!lastBreakIsOpen) {
            val finalSegStart = currentSegStart
            val finalSegEnd = if (isOngoingShift) System.currentTimeMillis() else (shift.endTimeMs ?: currentSegStart)
            addWorkSegment(inflater) {
                val currentEnd = if (isOngoingShift) System.currentTimeMillis() else (draftShift.endTimeMs ?: finalSegEnd)
                insertMidpointBreak(finalSegStart, currentEnd)
            }
        }

        if (isOngoingShift) {
            val views = addNodeRow(
                inflater = inflater,
                label = getString(R.string.ongoing_label),
                iconRes = R.drawable.ic_dots_horiz,
                timeMs = nowMs,
                muted = true,
                showTopStub = true,
                topIsWave = lastBreakIsOpen,
                showBottomStub = false,
                bottomIsWave = false,
                onTimeClick = null
            )
            liveOngoingDateTv = views.first
            liveOngoingTimeTv = views.second
        } else {
            val minEndMs = breaks.lastOrNull()?.let { it.endTimeMs ?: it.startTimeMs } ?: shift.startTimeMs
            addNodeRow(
                inflater = inflater,
                label = getString(R.string.ended_label),
                iconRes = R.drawable.ic_stop,
                timeMs = shift.endTimeMs ?: nowMs,
                muted = false,
                showTopStub = true,
                topIsWave = false,
                showBottomStub = false,
                bottomIsWave = false,
                onTimeClick = if (isEditing || isCreating) {
                    {
                        DateTimeSecondsDialog.show(
                            context = this,
                            initialMs = draftShift.endTimeMs ?: nowMs,
                            minMs = minEndMs,
                            maxMs = null
                        ) { newMs ->
                            draftShift = draftShift.copy(endTimeMs = newMs)
                            isDirty = true
                            renderFullUI()
                        }
                    }
                } else null
            )
        }
    }

    private fun addNodeRow(
        inflater: LayoutInflater,
        label: String,
        iconRes: Int,
        timeMs: Long,
        muted: Boolean,
        showTopStub: Boolean,
        topIsWave: Boolean,
        showBottomStub: Boolean,
        bottomIsWave: Boolean,
        onTimeClick: (() -> Unit)?
    ): Pair<TextView, TextView> {
        val row = inflater.inflate(R.layout.item_timeline_node, timelineContainer, false)
        val tvLabel = row.findViewById<TextView>(R.id.tv_node_label)
        val stubTop = row.findViewById<TimelineConnectorView>(R.id.node_stub_top)
        val stubBottom = row.findViewById<TimelineConnectorView>(R.id.node_stub_bottom)
        val circleBg = row.findViewById<FrameLayout>(R.id.node_circle_bg)
        val ivIcon = row.findViewById<ImageView>(R.id.iv_node_icon)
        val timeContainer = row.findViewById<View>(R.id.node_time_container)
        val tvDate = row.findViewById<TextView>(R.id.tv_node_date)
        val tvTime = row.findViewById<TextView>(R.id.tv_node_time)

        tvLabel.text = label
        tvLabel.setTextColor(
            ContextCompat.getColor(this, if (muted) R.color.wl_text_muted else R.color.wl_text_primary)
        )
        ivIcon.setImageResource(iconRes)
        ivIcon.setColorFilter(
            ContextCompat.getColor(this, if (muted) R.color.wl_text_muted else R.color.wl_text_primary)
        )
        circleBg.setBackgroundResource(
            if (muted) R.drawable.bg_timeline_node_muted else R.drawable.bg_timeline_node
        )

        stubTop.visibility = if (showTopStub) View.VISIBLE else View.INVISIBLE
        stubTop.isBreakWave = topIsWave
        stubTop.isMuted = false

        stubBottom.visibility = if (showBottomStub) View.VISIBLE else View.INVISIBLE
        stubBottom.isBreakWave = bottomIsWave

        tvDate.text = TimeFormatters.formatDateHeader(timeMs)
        tvTime.text = TimeFormatters.formatClockWithSeconds(timeMs)
        tvTime.setTextColor(
            ContextCompat.getColor(this, if (muted) R.color.wl_text_muted else R.color.wl_text_primary)
        )

        if (onTimeClick != null) {
            timeContainer.setBackgroundResource(R.drawable.bg_chip_status)
            timeContainer.isClickable = true
            timeContainer.isFocusable = true
            timeContainer.setOnClickListener { onTimeClick() }
        } else {
            timeContainer.background = null
            timeContainer.isClickable = false
            timeContainer.isFocusable = false
        }

        timelineContainer.addView(row)
        return tvDate to tvTime
    }

    private fun addWorkSegment(inflater: LayoutInflater, onAddBreakClick: () -> Unit) {
        val row = inflater.inflate(R.layout.item_timeline_segment_work, timelineContainer, false)
        val btnAdd = row.findViewById<TextView>(R.id.btn_add_break)
        val connector = row.findViewById<TimelineConnectorView>(R.id.work_connector)
        connector.isBreakWave = false
        val hPx = if (isEditing || isCreating) dp(48) else dp(38)
        row.layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, hPx)
        if (isEditing || isCreating) {
            btnAdd.visibility = View.VISIBLE
            btnAdd.setOnClickListener { onAddBreakClick() }
        } else {
            btnAdd.visibility = View.GONE
        }
        timelineContainer.addView(row)
    }

    private fun addBreakSegment(
        inflater: LayoutInflater,
        brk: ShiftBreak,
        nowMs: Long,
        trackLive: Boolean,
        onRemove: () -> Unit
    ) {
        val row = inflater.inflate(R.layout.item_timeline_segment_break, timelineContainer, false)
        val tvDur = row.findViewById<TextView>(R.id.tv_break_duration)
        val btnRemove = row.findViewById<View>(R.id.btn_remove_break)
        val connector = row.findViewById<TimelineConnectorView>(R.id.break_connector)
        connector.isBreakWave = true

        tvDur.text = TimeFormatters.formatBreakDurationStyled(brk.durationMs(nowMs))
        if (trackLive) {
            liveOpenBreakDurTv = tvDur
            liveOpenBreakStartMs = brk.startTimeMs
        }

        if (isEditing || isCreating) {
            btnRemove.visibility = View.VISIBLE
            btnRemove.setOnClickListener { onRemove() }
        } else {
            btnRemove.visibility = View.GONE
        }

        timelineContainer.addView(row)
    }

    private fun insertMidpointBreak(segStartMs: Long, segEndMs: Long) {
        val safeEnd = segEndMs.coerceAtLeast(segStartMs)
        val midMs = segStartMs + ((safeEnd - segStartMs) / 2L)
        val newBreak = ShiftBreak(
            id = tempBreakSeq--,
            shiftId = draftShift.id,
            startTimeMs = midMs,
            endTimeMs = midMs
        )
        draftBreaks.add(newBreak)
        draftBreaks.sortBy { it.startTimeMs }
        isDirty = true
        renderFullUI()
    }

    private fun updateDraftBreak(breakId: Long, transform: (ShiftBreak) -> ShiftBreak) {
        val idx = draftBreaks.indexOfFirst { it.id == breakId }
        if (idx < 0) return
        draftBreaks[idx] = transform(draftBreaks[idx])
        isDirty = true
        renderFullUI()
    }

    private fun removeDraftBreak(breakId: Long) {
        draftBreaks.removeAll { it.id == breakId }
        isDirty = true
        renderFullUI()
    }

    private fun showMetadataEditDialog() {
        val jobs = app.db.getAllJobs()
        if (jobs.isEmpty()) return
        val view = LayoutInflater.from(this).inflate(R.layout.dialog_shift_meta, null)
        val spJob = view.findViewById<Spinner>(R.id.sp_meta_job)
        val etRate = view.findViewById<TextInputEditText>(R.id.et_meta_rate)
        val etNote = view.findViewById<TextInputEditText>(R.id.et_meta_note)

        spJob.adapter = ArrayAdapter(this, android.R.layout.simple_spinner_dropdown_item, jobs)
        val selIdx = jobs.indexOfFirst { it.id == draftShift.jobId }.coerceAtLeast(0)
        spJob.setSelection(selIdx)
        etRate.setText(String.format(Locale.US, "%.2f", draftShift.hourlyRateSnapshot))
        etNote.setText(draftShift.note)

        MaterialAlertDialogBuilder(this)
            .setTitle("Job, rate & note")
            .setView(view)
            .setNegativeButton(R.string.cancel, null)
            .setPositiveButton(R.string.save) { _, _ ->
                val chosenJob = jobs[spJob.selectedItemPosition]
                val rate = (etRate.text?.toString()?.toDoubleOrNull() ?: chosenJob.hourlyRate).coerceAtLeast(0.0)
                val note = etNote.text?.toString()?.trim().orEmpty()
                draftShift = draftShift.copy(
                    jobId = chosenJob.id,
                    hourlyRateSnapshot = rate,
                    currencySnapshot = chosenJob.currency,
                    note = note
                )
                isDirty = true
                renderFullUI()
            }
            .show()
    }

    private fun updateMetaIncomeStats(shift: Shift, totalBreakMs: Long, nowMs: Long) {
        val earned = shift.income(nowMs)
        val brkCost = (totalBreakMs / 3_600_000.0) * shift.hourlyRateSnapshot
        val potential = earned + brkCost
        val c = shift.currencySnapshot
        tvMetaIncomeStats.text = "Earned: ${TimeFormatters.formatIncome(earned, c)} • Break cost: ${TimeFormatters.formatIncome(brkCost, c)} • Potential: ${TimeFormatters.formatIncome(potential, c)}"
    }

    private fun updateSummaryAndDial(shift: Shift, nowMs: Long) {
        val startTxt = TimeFormatters.formatClock(shift.startTimeMs)
        val endTxt = if (shift.status == ShiftStatus.COMPLETED && shift.endTimeMs != null) {
            TimeFormatters.formatClock(shift.endTimeMs)
        } else {
            "Ongoing"
        }
        tvRange.text = "$startTxt – $endTxt"
        tvIncome.text = "Income: ${TimeFormatters.formatIncome(shift.income(nowMs), shift.currencySnapshot)}"
        dialView.setState(shift.workedMs(nowMs), shift.status)
    }

    private fun updateLiveTickValues() {
        val shift = activeShiftModel()
        val nowMs = System.currentTimeMillis()
        if (shift.status != ShiftStatus.COMPLETED) {
            updateSummaryAndDial(shift, nowMs)
            liveOngoingDateTv?.text = TimeFormatters.formatDateHeader(nowMs)
            liveOngoingTimeTv?.text = TimeFormatters.formatClockWithSeconds(nowMs)
            val openStart = liveOpenBreakStartMs
            val breaksNow = activeBreaksList()
            val totalBrkNow = if (breaksNow.isNotEmpty()) {
                breaksNow.sumOf { it.durationMs(nowMs) }
            } else {
                shift.totalBreakMs(nowMs)
            }
            updateMetaIncomeStats(shift, totalBrkNow, nowMs)
            if (openStart != null) {
                liveOpenBreakDurTv?.text = TimeFormatters.formatBreakDurationStyled((nowMs - openStart).coerceAtLeast(0L))
            }
        }
    }

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()

    companion object {
        const val EXTRA_SHIFT_ID = "extra_shift_id"
        const val EXTRA_CREATE_NEW = "extra_create_new"
        const val EXTRA_DEFAULT_JOB_ID = "extra_default_job_id"

        fun start(context: Context, shiftId: Long) {
            val intent = Intent(context, ShiftDetailsActivity::class.java).apply {
                putExtra(EXTRA_SHIFT_ID, shiftId)
            }
            context.startActivity(intent)
        }

        fun startNew(context: Context, defaultJobId: Long) {
            val intent = Intent(context, ShiftDetailsActivity::class.java).apply {
                putExtra(EXTRA_CREATE_NEW, true)
                putExtra(EXTRA_DEFAULT_JOB_ID, defaultJobId)
            }
            context.startActivity(intent)
        }
    }

    private fun applyRingColorsAndLegend() {
        val prefs = (application as WorkLogApp).prefs
        dialView.setRingColors(prefs.ringColorHr, prefs.ringColorMin, prefs.ringColorSec)
        listOf(
            "iv_dot_hr" to prefs.ringColorHr,
            "iv_dot_min" to prefs.ringColorMin,
            "iv_dot_sec" to prefs.ringColorSec
        ).forEach { (name, color) ->
            val id = resources.getIdentifier(name, "id", packageName)
            if (id != 0) {
                findViewById<android.widget.ImageView>(id)?.imageTintList =
                    android.content.res.ColorStateList.valueOf(color)
            }
        }
    }
}
