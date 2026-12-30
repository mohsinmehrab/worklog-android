package com.worklog.tracker.ui

import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ImageButton
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.PopupMenu
import android.widget.TextView
import androidx.core.content.ContextCompat
import androidx.fragment.app.Fragment
import com.google.android.material.button.MaterialButton
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.worklog.tracker.R
import com.worklog.tracker.WorkLogApp
import com.worklog.tracker.data.AppStateNotifier
import com.worklog.tracker.data.ChartBar
import com.worklog.tracker.data.ChartMetric
import com.worklog.tracker.data.ChartStyle
import com.worklog.tracker.data.InsightPeriod
import com.worklog.tracker.data.InsightsCalculator
import com.worklog.tracker.data.InsightsSnapshot
import com.worklog.tracker.data.Job
import com.worklog.tracker.data.MetricSeries
import com.worklog.tracker.data.ShiftStatus
import com.worklog.tracker.ui.views.ComparisonSparklineView
import com.worklog.tracker.ui.views.WorkBarChartView
import com.worklog.tracker.ui.views.WorkTimerDialView
import com.worklog.tracker.util.TimeFormatters
import java.time.LocalDate
import java.time.YearMonth
import kotlin.math.abs
import kotlin.math.roundToInt

class TimerFragment : Fragment(), AppStateNotifier.Listener {

    private lateinit var app: WorkLogApp
    private lateinit var tvSelectedJob: TextView
    private lateinit var timerDial: WorkTimerDialView
    private lateinit var layoutStartInfo: LinearLayout
    private lateinit var tvStartInfo: TextView
    private lateinit var btnStartWork: MaterialButton
    private lateinit var layoutActiveButtons: LinearLayout
    private lateinit var btnBreakResume: MaterialButton
    private lateinit var btnEndWork: MaterialButton
    private lateinit var tvChartTitle: TextView
    private lateinit var tvChartTotal: TextView
    private lateinit var chartTimer: WorkBarChartView
    private lateinit var layoutTimerChartLegend: View
    private lateinit var tvTimerLegendCur: TextView
    private lateinit var tvTimerLegendPrev: TextView

    private lateinit var tvTodayTime: TextView
    private lateinit var tvTodayIncome: TextView
    private lateinit var tvWeekTime: TextView
    private lateinit var tvWeekIncome: TextView
    private lateinit var tvMonthTime: TextView
    private lateinit var tvMonthIncome: TextView
    private lateinit var tvLastMonthTime: TextView
    private lateinit var tvLastMonthIncome: TextView

    // Zomato-style Work, Income & Break Insights card views
    private lateinit var tvInsightPeriodTitle: TextView
    private lateinit var tvInsightPeriodSub: TextView
    private lateinit var tvInsightUpdated: TextView
    private lateinit var tvLegendCur: TextView
    private lateinit var tvLegendPrev: TextView
    private lateinit var rowWork: View
    private lateinit var rowIncome: View
    private lateinit var rowAvgIncome: View
    private lateinit var rowBreakTime: View
    private lateinit var rowBreakCount: View
    private lateinit var rowBreakCost: View
    private lateinit var barSplitWork: View
    private lateinit var barSplitBreak: View
    private lateinit var tvSplitWorkPct: TextView
    private lateinit var tvSplitBreakPct: TextView
    private lateinit var tvSplitSummary: TextView
    private lateinit var barSplitEarned: View
    private lateinit var barSplitBreakCost: View
    private lateinit var tvSplitEarnedPct: TextView
    private lateinit var tvSplitBreakCostPct: TextView
    private lateinit var tvIncomeSplitSummary: TextView

    private var lastSnapshot: InsightsSnapshot? = null

    private val handler = Handler(Looper.getMainLooper())
    private var lastSummaryRefreshMs = 0L

    private val tickRunnable = object : Runnable {
        override fun run() {
            if (!isAdded || isHidden) return
            updateLiveDialOnly()
            val now = System.currentTimeMillis()
            if (now - lastSummaryRefreshMs >= 5000L) {
                refreshChartAndSummary()
                lastSummaryRefreshMs = now
            }
            handler.postDelayed(this, 1000L)
        }
    }

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View = inflater.inflate(R.layout.fragment_timer, container, false)

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        app = requireActivity().application as WorkLogApp

        tvSelectedJob = view.findViewById(R.id.tv_selected_job)
        timerDial = view.findViewById(R.id.timer_dial)
        layoutStartInfo = view.findViewById(R.id.layout_start_info)
        tvStartInfo = view.findViewById(R.id.tv_start_info)
        btnStartWork = view.findViewById(R.id.btn_start_work)
        layoutActiveButtons = view.findViewById(R.id.layout_active_buttons)
        btnBreakResume = view.findViewById(R.id.btn_break_resume)
        btnEndWork = view.findViewById(R.id.btn_end_work)
        tvChartTitle = view.findViewById(R.id.tv_chart_title)
        tvChartTotal = view.findViewById(R.id.tv_chart_total)
        chartTimer = view.findViewById(R.id.chart_timer)
        layoutTimerChartLegend = view.findViewById(R.id.layout_timer_chart_legend)
        tvTimerLegendCur = view.findViewById(R.id.tv_timer_legend_cur)
        tvTimerLegendPrev = view.findViewById(R.id.tv_timer_legend_prev)

        tvTodayTime = view.findViewById(R.id.tv_sum_today_time)
        tvTodayIncome = view.findViewById(R.id.tv_sum_today_income)
        tvWeekTime = view.findViewById(R.id.tv_sum_week_time)
        tvWeekIncome = view.findViewById(R.id.tv_sum_week_income)
        tvMonthTime = view.findViewById(R.id.tv_sum_month_time)
        tvMonthIncome = view.findViewById(R.id.tv_sum_month_income)
        tvLastMonthTime = view.findViewById(R.id.tv_sum_last_month_time)
        tvLastMonthIncome = view.findViewById(R.id.tv_sum_last_month_income)

        tvInsightPeriodTitle = view.findViewById(R.id.tv_insight_period_title)
        tvInsightPeriodSub = view.findViewById(R.id.tv_insight_period_sub)
        tvInsightUpdated = view.findViewById(R.id.tv_insight_updated)
        tvLegendCur = view.findViewById(R.id.tv_insight_legend_cur)
        tvLegendPrev = view.findViewById(R.id.tv_insight_legend_prev)
        rowWork = view.findViewById(R.id.row_insight_work)
        rowIncome = view.findViewById(R.id.row_insight_income)
        rowAvgIncome = view.findViewById(R.id.row_insight_avg_income)
        rowBreakTime = view.findViewById(R.id.row_insight_break_time)
        rowBreakCount = view.findViewById(R.id.row_insight_break_count)
        rowBreakCost = view.findViewById(R.id.row_insight_break_cost)
        barSplitWork = view.findViewById(R.id.bar_split_work)
        barSplitBreak = view.findViewById(R.id.bar_split_break)
        tvSplitWorkPct = view.findViewById(R.id.tv_split_work_pct)
        tvSplitBreakPct = view.findViewById(R.id.tv_split_break_pct)
        tvSplitSummary = view.findViewById(R.id.tv_split_summary)
        barSplitEarned = view.findViewById(R.id.bar_split_earned)
        barSplitBreakCost = view.findViewById(R.id.bar_split_break_cost)
        tvSplitEarnedPct = view.findViewById(R.id.tv_split_earned_pct)
        tvSplitBreakCostPct = view.findViewById(R.id.tv_split_break_cost_pct)
        tvIncomeSplitSummary = view.findViewById(R.id.tv_income_split_summary)

        view.findViewById<View>(R.id.btn_job_picker).setOnClickListener {
            (activity as? MainActivity)?.showJobPickerMenu(it)
        }
        view.findViewById<ImageButton>(R.id.btn_more).setOnClickListener {
            (activity as? MainActivity)?.showOverflowMenu(it)
        }
        view.findViewById<ImageButton>(R.id.btn_chart_menu).setOnClickListener { anchor ->
            val menu = PopupMenu(requireContext(), anchor)
            menu.menuInflater.inflate(R.menu.menu_chart_range, menu.menu)
            menu.setOnMenuItemClickListener { item ->
                when (item.itemId) {
                    R.id.range_7 -> app.prefs.chartDays = 7
                    R.id.range_30 -> app.prefs.chartDays = 30
                    R.id.metric_time -> app.prefs.chartMetric = ChartMetric.TIME.prefKey
                    R.id.metric_income -> app.prefs.chartMetric = ChartMetric.INCOME.prefKey
                    R.id.style_bar -> app.prefs.chartStyle = ChartStyle.BAR.prefKey
                    R.id.style_line -> app.prefs.chartStyle = ChartStyle.LINE.prefKey
                }
                refreshChartAndSummary()
                true
            }
            menu.show()
        }
        view.findViewById<View>(R.id.btn_insight_period).setOnClickListener { showInsightPeriodMenu(it) }
        view.findViewById<ImageButton>(R.id.btn_insight_options).setOnClickListener { showInsightOptionsMenu(it) }

        rowWork.setOnClickListener { lastSnapshot?.let { showMetricBreakdown(it, it.work, isDuration = true, isCurrency = false) } }
        rowIncome.setOnClickListener { lastSnapshot?.let { showMetricBreakdown(it, it.income, isDuration = false, isCurrency = true) } }
        rowAvgIncome.setOnClickListener { lastSnapshot?.let { showMetricBreakdown(it, it.avgIncome, isDuration = false, isCurrency = true) } }
        rowBreakTime.setOnClickListener { lastSnapshot?.let { showMetricBreakdown(it, it.breakTime, isDuration = true, isCurrency = false) } }
        rowBreakCount.setOnClickListener { lastSnapshot?.let { showMetricBreakdown(it, it.breakCount, isDuration = false, isCurrency = false) } }
        rowBreakCost.setOnClickListener { lastSnapshot?.let { showMetricBreakdown(it, it.breakCost, isDuration = false, isCurrency = true) } }

        btnStartWork.setOnClickListener { onStartClicked() }
        btnBreakResume.setOnClickListener { onBreakResumeClicked() }
        btnEndWork.setOnClickListener { onEndClicked() }

        AppStateNotifier.register(this)
        refreshAll()
    }

    override fun onResume() {
        super.onResume()
        applyRingColorsAndLegend()
        val prefs = (requireActivity().application as WorkLogApp).prefs
        timerDial.setRingColors(prefs.ringColorHr, prefs.ringColorMin, prefs.ringColorSec)
        view?.let { root ->
            val map = mapOf(
                R.id.iv_dot_hr to prefs.ringColorHr,
                R.id.iv_dot_min to prefs.ringColorMin,
                R.id.iv_dot_sec to prefs.ringColorSec
            )
            map.forEach { (id, color) ->
                root.findViewById<android.widget.ImageView>(id)?.imageTintList =
                    android.content.res.ColorStateList.valueOf(color)
            }
        }
        val viewRoot = view
        if (viewRoot != null) {
            val res = resources
            val pkg = requireContext().packageName
            listOf("dot_ring_hr" to prefs.ringColorHr, "dot_ring_min" to prefs.ringColorMin, "dot_ring_sec" to prefs.ringColorSec).forEach { (name, color) ->
                val id = res.getIdentifier(name, "id", pkg)
                val dot = if (id != 0) viewRoot.findViewById<android.view.View>(id) else null
                dot?.background?.mutate()?.setTint(color)
            }
        }
        refreshAll()
        startTicker()
    }

    override fun onHiddenChanged(hidden: Boolean) {
        super.onHiddenChanged(hidden)
        if (!hidden && isAdded) {
            refreshAll()
            startTicker()
        } else {
            handler.removeCallbacks(tickRunnable)
        }
    }

    override fun onPause() {
        super.onPause()
        handler.removeCallbacks(tickRunnable)
    }

    override fun onDestroyView() {
        AppStateNotifier.unregister(this)
        handler.removeCallbacks(tickRunnable)
        super.onDestroyView()
    }

    override fun onDataChanged() {
        if (isAdded) refreshAll()
    }

    private fun startTicker() {
        handler.removeCallbacks(tickRunnable)
        handler.postDelayed(tickRunnable, 1000L)
    }

    private fun currentJob(): Job? {
        return app.db.getJob(app.prefs.selectedJobId) ?: app.db.getAllJobs().firstOrNull()?.also {
            app.prefs.selectedJobId = it.id
        }
    }

    private fun showInsightPeriodMenu(anchor: View) {
        val menu = PopupMenu(requireContext(), anchor)
        InsightPeriod.entries.forEachIndexed { idx, p ->
            menu.menu.add(0, idx + 1, idx, p.menuLabel)
        }
        menu.setOnMenuItemClickListener { item ->
            val picked = InsightPeriod.entries.getOrNull(item.itemId - 1) ?: return@setOnMenuItemClickListener false
            app.prefs.insightPeriod = picked.prefKey
            refreshChartAndSummary()
            true
        }
        menu.show()
    }

    private fun showInsightOptionsMenu(anchor: View) {
        val menu = PopupMenu(requireContext(), anchor)
        val inverted = app.prefs.breakColorInverted
        val curInsightStyle = ChartStyle.fromPref(app.prefs.insightChartStyle)
        menu.menu.add(
            0,
            1,
            0,
            if (inverted) "Break & break-cost color: Warning (switch to Neutral)"
            else "Break & break-cost color: Neutral (switch to Warning)"
        )
        menu.menu.add(
            0,
            2,
            1,
            if (curInsightStyle == ChartStyle.LINE) "Insights chart: Line (switch to Bar)"
            else "Insights chart: Bar (switch to Line)"
        )
        menu.setOnMenuItemClickListener { item ->
            when (item.itemId) {
                1 -> {
                    app.prefs.breakColorInverted = !inverted
                    refreshChartAndSummary()
                }
                2 -> {
                    val next = if (curInsightStyle == ChartStyle.LINE) ChartStyle.BAR else ChartStyle.LINE
                    app.prefs.insightChartStyle = next.prefKey
                    refreshChartAndSummary()
                }
            }
            true
        }
        menu.show()
    }

    private fun onStartClicked() {
        val job = currentJob() ?: return
        val otherActive = app.db.getAnyActiveShift()
        if (otherActive != null && otherActive.jobId != job.id) {
            val otherName = app.db.getJob(otherActive.jobId)?.name ?: "another job"
            MaterialAlertDialogBuilder(requireContext())
                .setTitle("Active shift running")
                .setMessage("A shift is currently active on \"$otherName\". End it and start \"${job.name}\"?")
                .setNegativeButton(R.string.cancel, null)
                .setPositiveButton("End & start") { _, _ ->
                    app.db.endShift(otherActive)
                    app.db.startNewShift(job)
                    AppStateNotifier.notifyDataChanged()
                }
                .show()
            return
        }
        if (otherActive == null) {
            app.db.startNewShift(job)
            AppStateNotifier.notifyDataChanged()
        }
    }

    private fun onBreakResumeClicked() {
        val job = currentJob() ?: return
        val active = app.db.getActiveShiftForJob(job.id) ?: return
        if (active.status == ShiftStatus.RUNNING) {
            app.db.pauseShift(active)
        } else if (active.status == ShiftStatus.PAUSED) {
            app.db.resumeShift(active)
        }
        AppStateNotifier.notifyDataChanged()
    }

    private fun onEndClicked() {
        val job = currentJob() ?: return
        val active = app.db.getActiveShiftForJob(job.id) ?: return
        app.db.endShift(active)
        AppStateNotifier.notifyDataChanged()
    }

    private fun refreshAll() {
        val job = currentJob()
        tvSelectedJob.text = "Job: ${job?.name ?: "None"}"
        updateLiveDialOnly()
        refreshChartAndSummary()
        lastSummaryRefreshMs = System.currentTimeMillis()
    }

    private fun updateLiveDialOnly() {
        val job = currentJob()
        if (job == null) {
            timerDial.setState(0L, null)
            updateRunnerAnim(
            view?.findViewById<android.widget.TextView>(
                resources.getIdentifier("tv_status", "id", requireContext().packageName)
            )?.text?.toString()?.contains("BREAK", ignoreCase = true) != true
        )
            layoutStartInfo.visibility = View.GONE
            btnStartWork.visibility = View.VISIBLE
            layoutActiveButtons.visibility = View.GONE
            return
        }

        val active = app.db.getActiveShiftForJob(job.id)
        if (active == null) {
            timerDial.setState(0L, null)
            updateRunnerAnim(
            view?.findViewById<android.widget.TextView>(
                resources.getIdentifier("tv_status", "id", requireContext().packageName)
            )?.text?.toString()?.contains("BREAK", ignoreCase = true) != true
        )
            layoutStartInfo.visibility = View.VISIBLE
            tvStartInfo.text = "Rate: ${TimeFormatters.formatIncome(job.hourlyRate, job.currency)} / hr"
            btnStartWork.visibility = View.VISIBLE
            layoutActiveButtons.visibility = View.GONE
        } else {
            val now = System.currentTimeMillis()
            timerDial.setState(active.workedMs(now), active.status)
            updateRunnerAnim(
            view?.findViewById<android.widget.TextView>(
                resources.getIdentifier("tv_status", "id", requireContext().packageName)
            )?.text?.toString()?.contains("BREAK", ignoreCase = true) != true
        )
            layoutStartInfo.visibility = View.VISIBLE
            tvStartInfo.text = "Work started at ${TimeFormatters.formatClock(active.startTimeMs)}"
            btnStartWork.visibility = View.GONE
            layoutActiveButtons.visibility = View.VISIBLE
            if (active.status == ShiftStatus.PAUSED) {
                btnBreakResume.text = getString(R.string.resume_work)
                btnBreakResume.icon = ContextCompat.getDrawable(requireContext(), R.drawable.ic_play)
            } else {
                btnBreakResume.text = getString(R.string.take_break)
                btnBreakResume.icon = ContextCompat.getDrawable(requireContext(), R.drawable.ic_pause)
            }
        }
    }

    private fun refreshChartAndSummary() {
        val job = currentJob() ?: return
        val nowMs = System.currentTimeMillis()
        val shifts = app.db.getShiftsForJob(job.id)
        val currency = job.currency

        val days = if (app.prefs.chartDays == 7) 7 else 30
        val chartMetric = ChartMetric.fromPref(app.prefs.chartMetric)
        val chartStyle = ChartStyle.fromPref(app.prefs.chartStyle)
        tvChartTitle.text = if (days == 7) getString(R.string.menu_last_7_days) else getString(R.string.menu_last_30_days)

        val today = LocalDate.now()
        val byDate = HashMap<LocalDate, Pair<Long, Double>>()
        for (s in shifts) {
            val d = TimeFormatters.toLocalDate(s.startTimeMs)
            val prev = byDate[d] ?: (0L to 0.0)
            byDate[d] = (prev.first + s.workedMs(nowMs)) to (prev.second + s.income(nowMs))
        }

        val bars = mutableListOf<ChartBar>()
        val prevBars = mutableListOf<ChartBar>()
        var chartTotalMs = 0L
        var chartTotalIncome = 0.0
        for (i in (days - 1) downTo 0) {
            val d = today.minusDays(i.toLong())
            val pair = byDate[d] ?: (0L to 0.0)
            chartTotalMs += pair.first
            chartTotalIncome += pair.second
            val label = if (days == 7) TimeFormatters.dayShortName(d) else TimeFormatters.dayLetter(d)
            bars.add(
                ChartBar(
                    label = label,
                    fullDateLabel = TimeFormatters.formatShortDate(d),
                    durationMs = pair.first,
                    income = pair.second,
                    currency = currency
                )
            )
            val pd = d.minusDays(days.toLong())
            val pp = byDate[pd] ?: (0L to 0.0)
            prevBars.add(
                ChartBar(
                    label = if (days == 7) TimeFormatters.dayShortName(pd) else TimeFormatters.dayLetter(pd),
                    fullDateLabel = TimeFormatters.formatShortDate(pd),
                    durationMs = pp.first,
                    income = pp.second,
                    currency = currency
                )
            )
        }
        tvChartTotal.text = if (chartMetric == ChartMetric.INCOME) {
            TimeFormatters.formatIncome(chartTotalIncome, currency)
        } else {
            TimeFormatters.formatHrMinPlain(chartTotalMs)
        }
        chartTimer.setBars(
            newBars = bars,
            newMetric = chartMetric,
            newStyle = chartStyle,
            newPrevBars = prevBars,
            newCutoffIndex = bars.lastIndex
        )
        layoutTimerChartLegend.visibility = if (chartStyle == ChartStyle.LINE) View.VISIBLE else View.GONE
        tvTimerLegendCur.text = "Last $days days"
        tvTimerLegendPrev.text = "Previous $days days"

        // Summary grid: Today, This week (Mon-Sun), This month, Last month
        val weekStart = TimeFormatters.startOfWeekMonday(today)
        val weekEnd = weekStart.plusDays(6)
        val thisYm = YearMonth.from(today)
        val lastYm = thisYm.minusMonths(1)

        var todayMs = 0L; var todayInc = 0.0
        var weekMs = 0L; var weekInc = 0.0
        var monthMs = 0L; var monthInc = 0.0
        var lastMonthMs = 0L; var lastMonthInc = 0.0

        for (s in shifts) {
            val d = TimeFormatters.toLocalDate(s.startTimeMs)
            val w = s.workedMs(nowMs)
            val inc = s.income(nowMs)
            if (d == today) { todayMs += w; todayInc += inc }
            if (!d.isBefore(weekStart) && !d.isAfter(weekEnd)) { weekMs += w; weekInc += inc }
            val ym = YearMonth.from(d)
            if (ym == thisYm) { monthMs += w; monthInc += inc }
            if (ym == lastYm) { lastMonthMs += w; lastMonthInc += inc }
        }

        tvTodayTime.text = TimeFormatters.formatStyledHrMin(todayMs)
        tvTodayIncome.text = "Income  ${TimeFormatters.formatIncome(todayInc, currency)}"
        tvWeekTime.text = TimeFormatters.formatStyledHrMin(weekMs)
        tvWeekIncome.text = "Income  ${TimeFormatters.formatIncome(weekInc, currency)}"
        tvMonthTime.text = TimeFormatters.formatStyledHrMin(monthMs)
        tvMonthIncome.text = "Income  ${TimeFormatters.formatIncome(monthInc, currency)}"
        tvLastMonthTime.text = TimeFormatters.formatStyledHrMin(lastMonthMs)
        tvLastMonthIncome.text = "Income  ${TimeFormatters.formatIncome(lastMonthInc, currency)}"

        // Zomato-style Work, Income & Break Comparison Insights Card
        val period = InsightPeriod.fromPref(app.prefs.insightPeriod)
        val allBreaks = app.db.getAllBreaks()
        val snap = InsightsCalculator.calculate(shifts, allBreaks, period, currency, nowMs)
        lastSnapshot = snap

        tvInsightPeriodTitle.text = snap.periodTitle
        tvInsightPeriodSub.text = snap.compareSubtitle
        tvInsightUpdated.text = "Updated at ${TimeFormatters.formatClock(nowMs)} • Tap any row for details"
        tvLegendCur.text = snap.legendCur
        tvLegendPrev.text = snap.legendPrev

        val invertBreaks = app.prefs.breakColorInverted
        bindInsightRow(
            row = rowWork,
            valueText = TimeFormatters.formatDurationCompact(snap.work.curTotal.toLong()),
            series = snap.work,
            invertColors = false,
            neutralOnly = false
        )
        bindInsightRow(
            row = rowIncome,
            valueText = TimeFormatters.formatIncome(snap.income.curTotal, currency),
            series = snap.income,
            invertColors = false,
            neutralOnly = false
        )
        bindInsightRow(
            row = rowAvgIncome,
            valueText = TimeFormatters.formatIncome(snap.avgIncome.curTotal, currency),
            series = snap.avgIncome,
            invertColors = false,
            neutralOnly = false
        )
        bindInsightRow(
            row = rowBreakTime,
            valueText = TimeFormatters.formatDurationCompact(snap.breakTime.curTotal.toLong()),
            series = snap.breakTime,
            invertColors = invertBreaks,
            neutralOnly = !invertBreaks
        )
        bindInsightRow(
            row = rowBreakCount,
            valueText = snap.breakCount.curTotal.roundToInt().toString(),
            series = snap.breakCount,
            invertColors = invertBreaks,
            neutralOnly = !invertBreaks
        )
        bindInsightRow(
            row = rowBreakCost,
            valueText = TimeFormatters.formatIncome(snap.breakCost.curTotal, currency),
            series = snap.breakCost,
            invertColors = invertBreaks,
            neutralOnly = !invertBreaks
        )

        // Work vs Break Time Split proportional horizontal bars
        tvSplitWorkPct.text = "${snap.workSharePct}%"
        tvSplitBreakPct.text = "${snap.breakSharePct}%"
        setBarPct(barSplitWork, snap.workSharePct)
        setBarPct(barSplitBreak, snap.breakSharePct)

        val totalSpanMs = (snap.work.curTotal + snap.breakTime.curTotal).toLong()
        val avgBrkTxt = if (snap.breakCount.curTotal > 0.5) TimeFormatters.formatDurationCompact(snap.avgBreakMs) else "0m"
        val shareDiff = snap.breakSharePct - snap.prevBreakSharePct
        val shareCompareTxt = when {
            snap.prevBreakSharePct == 0 && snap.breakSharePct == 0 -> ""
            shareDiff > 0 -> " • Break share +${shareDiff}pp vs prev"
            shareDiff < 0 -> " • Break share ${shareDiff}pp vs prev"
            else -> " • Break share unchanged"
        }
        tvSplitSummary.text = "Total span: ${TimeFormatters.formatDurationCompact(totalSpanMs)} • Avg break: $avgBrkTxt$shareCompareTxt"

        // Income Split proportional horizontal bars (Earned vs Break cost)
        tvSplitEarnedPct.text = "${snap.earnedSharePct}%"
        tvSplitBreakCostPct.text = "${snap.breakCostSharePct}%"
        setBarPct(barSplitEarned, snap.earnedSharePct)
        setBarPct(barSplitBreakCost, snap.breakCostSharePct)

        val earnedDiff = snap.earnedSharePct - snap.prevEarnedSharePct
        val earnedCompareTxt = when {
            snap.prevEarnedSharePct == 0 && snap.earnedSharePct == 0 -> ""
            earnedDiff > 0 -> " • Earned share +${earnedDiff}pp vs prev"
            earnedDiff < 0 -> " • Earned share ${earnedDiff}pp vs prev"
            else -> " • Earned share unchanged"
        }
        val avgShiftTxt = TimeFormatters.formatIncome(snap.avgIncomePerShift, currency)
        val effRateTxt = TimeFormatters.formatIncome(snap.effectiveHourlyRate, currency)
        tvIncomeSplitSummary.text = "Potential: ${TimeFormatters.formatIncome(snap.potentialIncome, currency)} • Avg/shift: $avgShiftTxt • Rate: $effRateTxt/hr$earnedCompareTxt"
    }

    private fun setBarPct(bar: View, pct: Int) {
        bar.post {
            val parentW = (bar.parent as? View)?.width ?: 0
            if (parentW > 0) {
                val targetW = ((parentW * pct) / 100f).toInt()
                val lp = bar.layoutParams
                if (lp.width != targetW) {
                    lp.width = targetW
                    bar.layoutParams = lp
                }
            }
        }
    }

    private fun bindInsightRow(
        row: View,
        valueText: String,
        series: MetricSeries,
        invertColors: Boolean,
        neutralOnly: Boolean
    ) {
        val ctx = requireContext()
        val tvLabel = row.findViewById<TextView>(R.id.tv_insight_label)
        val tvVal = row.findViewById<TextView>(R.id.tv_insight_value)
        val ivArrow = row.findViewById<ImageView>(R.id.iv_insight_arrow)
        val tvDelta = row.findViewById<TextView>(R.id.tv_insight_delta)
        val spark = row.findViewById<ComparisonSparklineView>(R.id.spark_insight)

        tvLabel.text = series.title
        tvVal.text = valueText
        tvDelta.text = series.delta.label

        val arrowRes = when {
            series.delta.direction > 0 -> R.drawable.ic_trend_up
            series.delta.direction < 0 -> R.drawable.ic_trend_down
            else -> R.drawable.ic_trend_flat
        }
        ivArrow.setImageResource(arrowRes)

        val accentRes = when {
            series.delta.direction == 0 -> R.color.wl_trend_flat
            neutralOnly -> R.color.wl_accent_blue
            series.delta.direction > 0 -> if (invertColors) R.color.wl_trend_down else R.color.wl_trend_up
            else -> if (invertColors) R.color.wl_trend_up else R.color.wl_trend_down
        }
        val accentColor = ContextCompat.getColor(ctx, accentRes)
        ivArrow.setColorFilter(accentColor)
        tvDelta.setTextColor(accentColor)

        val insightStyle = ChartStyle.fromPref(app.prefs.insightChartStyle)
        spark.setData(
            curPoints = series.curPoints,
            prevPoints = series.prevPoints,
            cutoffIndex = series.cutoffIndex,
            xLabels = series.xLabels,
            accentColor = accentColor,
            style = insightStyle
        )
    }

    private fun showMetricBreakdown(
        snap: InsightsSnapshot,
        series: MetricSeries,
        isDuration: Boolean,
        isCurrency: Boolean
    ) {
        fun fmt(v: Double): String = when {
            isDuration -> TimeFormatters.formatHrMinPlain(v.toLong())
            isCurrency -> TimeFormatters.formatIncome(v, snap.currency)
            else -> v.roundToInt().toString()
        }
        val diff = series.curTotal - series.prevSoFarTotal
        val sign = if (diff > 0.0) "+" else if (diff < 0.0) "-" else ""
        val diffStr = if (abs(diff) < 0.0001) "No change" else "$sign${fmt(abs(diff))}"
        val dirWord = when {
            series.delta.isNew -> "New vs 0 previously"
            series.delta.direction > 0 -> "Up ${series.delta.label}"
            series.delta.direction < 0 -> "Down ${series.delta.label}"
            else -> "No change (0%)"
        }
        val msg = StringBuilder()
            .append("${snap.legendCur}: ${fmt(series.curTotal)}\n")
            .append("${snap.legendPrev} (same window): ${fmt(series.prevSoFarTotal)}\n")
            .append("Difference: $diffStr ($dirWord)")
        if (series.prevFullTotal > series.prevSoFarTotal + 0.0001 && !series.title.startsWith("Avg.")) {
            msg.append("\n${snap.legendPrev} (full period): ${fmt(series.prevFullTotal)}")
        }
        when (series.title) {
            "Income" -> {
                msg.append("\nPotential (incl. breaks): ${TimeFormatters.formatIncome(snap.potentialIncome, snap.currency)}")
                msg.append("\nEarned share: ${snap.earnedSharePct}% (Break cost: ${TimeFormatters.formatIncome(snap.breakCost.curTotal, snap.currency)})")
            }
            "Avg. income / day", "Avg. income / shift" -> {
                msg.append("\nAvg. income / shift: ${TimeFormatters.formatIncome(snap.avgIncomePerShift, snap.currency)}")
                msg.append("\nEffective hourly rate: ${TimeFormatters.formatIncome(snap.effectiveHourlyRate, snap.currency)}/hr")
                msg.append("\nTotal shifts in window: ${snap.shiftCount}")
            }
            "Break time" -> {
                if (snap.breakCount.curTotal > 0.5) {
                    msg.append("\nAvg break length: ${TimeFormatters.formatDurationCompact(snap.avgBreakMs)}")
                }
            }
            "Break cost" -> {
                msg.append("\nPotential income: ${TimeFormatters.formatIncome(snap.potentialIncome, snap.currency)}")
                msg.append("\nBreak share of potential: ${snap.breakCostSharePct}%")
            }
        }
        MaterialAlertDialogBuilder(requireContext())
            .setTitle("${series.title} • ${snap.period.menuLabel}")
            .setMessage(msg.toString())
            .setPositiveButton("OK", null)
            .show()
    }

    private fun applyRingColorsAndLegend() {
        val v = view ?: return
        val prefs = (requireActivity().application as WorkLogApp).prefs
        timerDial.setRingColors(prefs.ringColorHr, prefs.ringColorMin, prefs.ringColorSec)
        val pkg = requireContext().packageName
        listOf(
            "iv_dot_hr" to prefs.ringColorHr,
            "iv_dot_min" to prefs.ringColorMin,
            "iv_dot_sec" to prefs.ringColorSec
        ).forEach { (name, color) ->
            val id = resources.getIdentifier(name, "id", pkg)
            if (id != 0) {
                v.findViewById<android.widget.ImageView>(id)?.imageTintList =
                    android.content.res.ColorStateList.valueOf(color)
            }
        }
    }

        private var runnerAnim: android.animation.AnimatorSet? = null

    private fun updateRunnerAnim(isRunning: Boolean) {
        val v = view ?: return
        val density = resources.displayMetrics.density
        val id = resources.getIdentifier("iv_work_runner", "id", requireContext().packageName)
        val startInfoId = resources.getIdentifier("layout_start_info", "id", requireContext().packageName)
        val startInfo = if (startInfoId != 0) v.findViewById<android.view.ViewGroup>(startInfoId) else null
        val icon = (if (id != 0) v.findViewById<android.view.View>(id) else null)
            ?: (0 until (startInfo?.childCount ?: 0))
                .mapNotNull { startInfo?.getChildAt(it) }
                .firstOrNull { it is android.widget.ImageView }
            ?: return

        if (!isRunning) {
            runnerAnim?.cancel()
            runnerAnim = null
            icon.animate().cancel()
            icon.translationX = 0f
            icon.translationY = 0f
            icon.rotation = 0f
            return
        }

        if (runnerAnim?.isRunning == true) return

        val dx = 4f * density
        val dy = 2.5f * density
        val moveX = android.animation.ObjectAnimator.ofFloat(icon, android.view.View.TRANSLATION_X, -dx, dx).apply {
            duration = 450L
            repeatCount = android.animation.ValueAnimator.INFINITE
            repeatMode = android.animation.ValueAnimator.REVERSE
            interpolator = android.view.animation.AccelerateDecelerateInterpolator()
        }
        val hopY = android.animation.ObjectAnimator.ofFloat(icon, android.view.View.TRANSLATION_Y, 0f, -dy).apply {
            duration = 225L
            repeatCount = android.animation.ValueAnimator.INFINITE
            repeatMode = android.animation.ValueAnimator.REVERSE
            interpolator = android.view.animation.AccelerateDecelerateInterpolator()
        }
        val tilt = android.animation.ObjectAnimator.ofFloat(icon, android.view.View.ROTATION, -10f, 10f).apply {
            duration = 450L
            repeatCount = android.animation.ValueAnimator.INFINITE
            repeatMode = android.animation.ValueAnimator.REVERSE
            interpolator = android.view.animation.AccelerateDecelerateInterpolator()
        }
        runnerAnim = android.animation.AnimatorSet().apply {
            playTogether(moveX, hopY, tilt)
            start()
        }
    }
}
