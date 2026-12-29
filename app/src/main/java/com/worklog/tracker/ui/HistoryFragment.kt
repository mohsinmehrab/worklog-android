package com.worklog.tracker.ui

import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ImageButton
import android.widget.TextView
import androidx.fragment.app.Fragment
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.google.android.material.floatingactionbutton.FloatingActionButton
import com.google.android.material.tabs.TabLayout
import com.worklog.tracker.R
import com.worklog.tracker.WorkLogApp
import com.worklog.tracker.data.AppStateNotifier
import com.worklog.tracker.data.ChartBar
import com.worklog.tracker.data.ChartMetric
import com.worklog.tracker.data.ChartStyle
import com.worklog.tracker.data.InsightsCalculator
import com.worklog.tracker.data.Job
import com.worklog.tracker.data.Shift
import com.worklog.tracker.data.ShiftBreak
import com.worklog.tracker.ui.adapters.PeriodHeaderData
import com.worklog.tracker.ui.adapters.ShiftAdapter
import com.worklog.tracker.util.TimeFormatters
import java.time.LocalDate
import java.time.YearMonth
import kotlin.math.roundToInt

class HistoryFragment : Fragment(), AppStateNotifier.Listener {

    private lateinit var app: WorkLogApp
    private lateinit var tvJob: TextView
    private lateinit var tabMode: TabLayout
    private lateinit var rvShifts: RecyclerView
    private lateinit var adapter: ShiftAdapter

    private var currentMode = MODE_ALL
    private var selectedWeekMonday: LocalDate = TimeFormatters.startOfWeekMonday(LocalDate.now())
    private var selectedMonth: YearMonth = YearMonth.now()

    private val liveHandler = Handler(Looper.getMainLooper())
    private val liveRefreshRunnable = object : Runnable {
        override fun run() {
            if (!isAdded || isHidden) return
            if (app.db.getAnyActiveShift() != null) {
                refreshUI()
            }
            liveHandler.postDelayed(this, 5000L)
        }
    }

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View = inflater.inflate(R.layout.fragment_history, container, false)

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        app = requireActivity().application as WorkLogApp

        tvJob = view.findViewById(R.id.tv_history_job)
        tabMode = view.findViewById(R.id.tab_history_mode)
        rvShifts = view.findViewById(R.id.rv_shifts)

        adapter = ShiftAdapter(
            onShiftClick = { shift ->
                ShiftDetailsActivity.start(requireContext(), shift.id)
            },
            onPrevPeriod = {
                if (currentMode == MODE_WEEK) selectedWeekMonday = selectedWeekMonday.minusWeeks(1)
                else if (currentMode == MODE_MONTH) selectedMonth = selectedMonth.minusMonths(1)
                refreshUI()
                rvShifts.scrollToPosition(0)
            },
            onNextPeriod = {
                val curMon = TimeFormatters.startOfWeekMonday(LocalDate.now())
                val curYm = YearMonth.now()
                if (currentMode == MODE_WEEK && selectedWeekMonday.isBefore(curMon)) {
                    selectedWeekMonday = selectedWeekMonday.plusWeeks(1)
                } else if (currentMode == MODE_MONTH && selectedMonth.isBefore(curYm)) {
                    selectedMonth = selectedMonth.plusMonths(1)
                }
                refreshUI()
                rvShifts.scrollToPosition(0)
            },
            onChartMetricChanged = { metric ->
                app.prefs.chartMetric = metric.prefKey
                refreshUI()
            },
            onChartStyleChanged = { style ->
                app.prefs.chartStyle = style.prefKey
                refreshUI()
            }
        )
        rvShifts.layoutManager = LinearLayoutManager(requireContext())
        rvShifts.adapter = adapter

        view.findViewById<View>(R.id.btn_history_job_picker).setOnClickListener {
            (activity as? MainActivity)?.showJobPickerMenu(it)
        }
        view.findViewById<ImageButton>(R.id.btn_history_more).setOnClickListener {
            (activity as? MainActivity)?.showOverflowMenu(it)
        }
        view.findViewById<FloatingActionButton>(R.id.fab_add_shift).setOnClickListener {
            val jobId = currentJob()?.id ?: return@setOnClickListener
            ShiftDetailsActivity.startNew(requireContext(), jobId)
        }

        tabMode.addOnTabSelectedListener(object : TabLayout.OnTabSelectedListener {
            override fun onTabSelected(tab: TabLayout.Tab) {
                currentMode = tab.position
                refreshUI()
                rvShifts.scrollToPosition(0)
            }
            override fun onTabUnselected(tab: TabLayout.Tab) {}
            override fun onTabReselected(tab: TabLayout.Tab) {}
        })

        AppStateNotifier.register(this)
        refreshUI()
    }

    override fun onResume() {
        super.onResume()
        refreshUI()
        liveHandler.removeCallbacks(liveRefreshRunnable)
        liveHandler.postDelayed(liveRefreshRunnable, 5000L)
    }

    override fun onPause() {
        super.onPause()
        liveHandler.removeCallbacks(liveRefreshRunnable)
    }

    override fun onHiddenChanged(hidden: Boolean) {
        super.onHiddenChanged(hidden)
        if (!hidden && isAdded) {
            refreshUI()
            liveHandler.removeCallbacks(liveRefreshRunnable)
            liveHandler.postDelayed(liveRefreshRunnable, 5000L)
        } else {
            liveHandler.removeCallbacks(liveRefreshRunnable)
        }
    }

    override fun onDestroyView() {
        liveHandler.removeCallbacks(liveRefreshRunnable)
        AppStateNotifier.unregister(this)
        super.onDestroyView()
    }

    override fun onDataChanged() {
        if (isAdded) refreshUI()
    }

    private fun currentJob(): Job? =
        app.db.getJob(app.prefs.selectedJobId) ?: app.db.getAllJobs().firstOrNull()

    private fun periodBreakTotals(
        shifts: List<Shift>,
        breaksByShift: Map<Long, List<ShiftBreak>>,
        nowMs: Long
    ): Triple<Long, Int, Double> {
        var brkMs = 0L
        var brkCount = 0
        var brkCost = 0.0
        for (s in shifts) {
            val sBreaks = breaksByShift[s.id].orEmpty()
            val shiftBrkMs = if (sBreaks.isNotEmpty()) {
                brkCount += sBreaks.size
                sBreaks.sumOf { it.durationMs(nowMs) }
            } else {
                s.totalBreakMs(nowMs)
            }
            brkMs += shiftBrkMs
            brkCost += (shiftBrkMs / 3_600_000.0) * s.hourlyRateSnapshot
        }
        return Triple(brkMs, brkCount, brkCost)
    }

    private fun refreshUI() {
        val job = currentJob()
        tvJob.text = "Job: ${job?.name ?: "None"}"
        if (job == null) {
            adapter.submit(null, emptyList())
            return
        }

        val nowMs = System.currentTimeMillis()
        val today = LocalDate.now()
        val breaksByShift = app.db.getAllBreaks().groupBy { it.shiftId }
        val chartMetric = ChartMetric.fromPref(app.prefs.chartMetric)
        val chartStyle = ChartStyle.fromPref(app.prefs.chartStyle)

        when (currentMode) {
            MODE_ALL -> {
                val list = app.db.getShiftsForJob(job.id)
                adapter.submit(null, list)
            }
            MODE_WEEK -> {
                val curMon = TimeFormatters.startOfWeekMonday(today)
                val showNext = selectedWeekMonday.isBefore(curMon)
                val startMs = TimeFormatters.startOfDayMs(selectedWeekMonday)
                val endMs = TimeFormatters.startOfDayMs(selectedWeekMonday.plusDays(7))
                val list = app.db.getShiftsForJobInRange(job.id, startMs, endMs)

                val prevMon = selectedWeekMonday.minusWeeks(1)
                val cutoffDays = if (selectedWeekMonday == curMon) {
                    (today.dayOfWeek.value).toLong().coerceIn(1L, 7L)
                } else 7L
                val prevList = app.db.getShiftsForJobInRange(
                    job.id,
                    TimeFormatters.startOfDayMs(prevMon),
                    TimeFormatters.startOfDayMs(prevMon.plusDays(cutoffDays))
                )
                val prevFullList = app.db.getShiftsForJobInRange(
                    job.id,
                    TimeFormatters.startOfDayMs(prevMon),
                    TimeFormatters.startOfDayMs(prevMon.plusDays(7))
                )

                val byDate = list.groupBy { TimeFormatters.toLocalDate(it.startTimeMs) }
                val prevByDate = prevFullList.groupBy { TimeFormatters.toLocalDate(it.startTimeMs) }
                val prevActiveDays = prevList.map { TimeFormatters.toLocalDate(it.startTimeMs) }.distinct().size
                val bars = (0..6).map { offset ->
                    val d = selectedWeekMonday.plusDays(offset.toLong())
                    val dayShifts = byDate[d].orEmpty()
                    ChartBar(
                        label = TimeFormatters.dayShortName(d),
                        fullDateLabel = TimeFormatters.formatShortDate(d),
                        durationMs = dayShifts.sumOf { it.workedMs(nowMs) },
                        income = dayShifts.sumOf { it.income(nowMs) },
                        currency = job.currency
                    )
                }
                val prevBars = (0..6).map { offset ->
                    val d = prevMon.plusDays(offset.toLong())
                    val dayShifts = prevByDate[d].orEmpty()
                    ChartBar(
                        label = TimeFormatters.dayShortName(d),
                        fullDateLabel = TimeFormatters.formatShortDate(d),
                        durationMs = dayShifts.sumOf { it.workedMs(nowMs) },
                        income = dayShifts.sumOf { it.income(nowMs) },
                        currency = job.currency
                    )
                }
                val cutoffIdx = (cutoffDays - 1L).toInt().coerceIn(0, 6)
                val isCurWeek = selectedWeekMonday == curMon
                val header = buildHeader(
                    label = TimeFormatters.formatWeekRange(selectedWeekMonday),
                    showNext = showNext,
                    bars = bars,
                    prevBars = prevBars,
                    cutoffIndex = cutoffIdx,
                    legendCur = if (isCurWeek) "This week" else "Selected week",
                    legendPrev = if (isCurWeek) "Last week" else "Previous week",
                    chartMetric = chartMetric,
                    chartStyle = chartStyle,
                    curList = list,
                    prevList = prevList,
                    activeDays = byDate.keys.size,
                    prevActiveDays = prevActiveDays,
                    breaksByShift = breaksByShift,
                    currency = job.currency,
                    nowMs = nowMs
                )
                adapter.submit(header, list)
            }
            MODE_MONTH -> {
                val curYm = YearMonth.now()
                val showNext = selectedMonth.isBefore(curYm)
                val firstDay = selectedMonth.atDay(1)
                val nextMonthFirst = selectedMonth.plusMonths(1).atDay(1)
                val list = app.db.getShiftsForJobInRange(
                    job.id,
                    TimeFormatters.startOfDayMs(firstDay),
                    TimeFormatters.startOfDayMs(nextMonthFirst)
                )

                val prevYm = selectedMonth.minusMonths(1)
                val cutoffDay = if (selectedMonth == curYm) {
                    minOf(today.dayOfMonth, prevYm.lengthOfMonth())
                } else {
                    prevYm.lengthOfMonth()
                }
                val prevList = app.db.getShiftsForJobInRange(
                    job.id,
                    TimeFormatters.startOfDayMs(prevYm.atDay(1)),
                    TimeFormatters.startOfDayMs(prevYm.atDay(cutoffDay).plusDays(1))
                )
                val prevFullList = app.db.getShiftsForJobInRange(
                    job.id,
                    TimeFormatters.startOfDayMs(prevYm.atDay(1)),
                    TimeFormatters.startOfDayMs(selectedMonth.atDay(1))
                )

                val byDate = list.groupBy { TimeFormatters.toLocalDate(it.startTimeMs) }
                val prevByDate = prevFullList.groupBy { TimeFormatters.toLocalDate(it.startTimeMs) }
                val prevActiveDays = prevList.map { TimeFormatters.toLocalDate(it.startTimeMs) }.distinct().size
                val bars = (1..selectedMonth.lengthOfMonth()).map { day ->
                    val d = selectedMonth.atDay(day)
                    val dayShifts = byDate[d].orEmpty()
                    ChartBar(
                        label = TimeFormatters.dayLetter(d),
                        fullDateLabel = TimeFormatters.formatShortDate(d),
                        durationMs = dayShifts.sumOf { it.workedMs(nowMs) },
                        income = dayShifts.sumOf { it.income(nowMs) },
                        currency = job.currency
                    )
                }
                val prevLen = minOf(prevYm.lengthOfMonth(), selectedMonth.lengthOfMonth())
                val prevBars = (1..prevLen).map { day ->
                    val d = prevYm.atDay(day)
                    val dayShifts = prevByDate[d].orEmpty()
                    ChartBar(
                        label = TimeFormatters.dayLetter(d),
                        fullDateLabel = TimeFormatters.formatShortDate(d),
                        durationMs = dayShifts.sumOf { it.workedMs(nowMs) },
                        income = dayShifts.sumOf { it.income(nowMs) },
                        currency = job.currency
                    )
                }
                val isCurMonth = selectedMonth == curYm
                val cutoffIdx = if (isCurMonth) {
                    (today.dayOfMonth - 1).coerceIn(0, bars.lastIndex)
                } else {
                    bars.lastIndex
                }
                val header = buildHeader(
                    label = TimeFormatters.formatMonthYear(selectedMonth),
                    showNext = showNext,
                    bars = bars,
                    prevBars = prevBars,
                    cutoffIndex = cutoffIdx,
                    legendCur = if (isCurMonth) "This month" else TimeFormatters.formatShortMonthYear(selectedMonth),
                    legendPrev = if (isCurMonth) "Last month" else TimeFormatters.formatShortMonthYear(prevYm),
                    chartMetric = chartMetric,
                    chartStyle = chartStyle,
                    curList = list,
                    prevList = prevList,
                    activeDays = byDate.keys.size,
                    prevActiveDays = prevActiveDays,
                    breaksByShift = breaksByShift,
                    currency = job.currency,
                    nowMs = nowMs
                )
                adapter.submit(header, list)
            }
        }
    }

    private fun buildHeader(
        label: String,
        showNext: Boolean,
        bars: List<ChartBar>,
        prevBars: List<ChartBar>,
        cutoffIndex: Int,
        legendCur: String,
        legendPrev: String,
        chartMetric: ChartMetric,
        chartStyle: ChartStyle,
        curList: List<Shift>,
        prevList: List<Shift>,
        activeDays: Int,
        prevActiveDays: Int,
        breaksByShift: Map<Long, List<ShiftBreak>>,
        currency: String,
        nowMs: Long
    ): PeriodHeaderData {
        val totalMs = curList.sumOf { it.workedMs(nowMs) }
        val totalInc = curList.sumOf { it.income(nowMs) }
        val (brkMs, brkCnt, brkCost) = periodBreakTotals(curList, breaksByShift, nowMs)

        val prevTotalMs = prevList.sumOf { it.workedMs(nowMs) }
        val prevTotalInc = prevList.sumOf { it.income(nowMs) }
        val (prevBrkMs, _, prevBrkCost) = periodBreakTotals(prevList, breaksByShift, nowMs)

        val avgInc = if (activeDays > 0) totalInc / activeDays else 0.0
        val prevAvgInc = if (prevActiveDays > 0) prevTotalInc / prevActiveDays else 0.0

        val spanMs = totalMs + brkMs
        val brkPct = if (spanMs > 0L) ((brkMs.toDouble() / spanMs.toDouble()) * 100.0).roundToInt() else 0
        val avgBreakMs = if (brkCnt > 0) brkMs / brkCnt else 0L

        val potentialInc = totalInc + brkCost
        val brkCostPct = if (potentialInc > 0.0) ((brkCost / potentialInc) * 100.0).roundToInt() else 0

        val breakTimeStr = if (brkMs > 0L) {
            "${TimeFormatters.formatDurationCompact(brkMs)} ($brkPct%)"
        } else {
            "0 min"
        }
        val breakCostStr = if (brkCost >= 0.005) {
            "${TimeFormatters.formatIncome(brkCost, currency)} ($brkCostPct%)"
        } else {
            TimeFormatters.formatIncome(0.0, currency)
        }
        val breaksMetaStr = when {
            brkCnt == 0 -> "0 breaks"
            brkCnt == 1 -> "1 break • avg ${TimeFormatters.formatDurationCompact(avgBreakMs)}"
            else -> "$brkCnt breaks • avg ${TimeFormatters.formatDurationCompact(avgBreakMs)}"
        }
        val avgShiftStr = if (curList.isEmpty()) {
            "-"
        } else {
            val avgShiftMs = totalMs / curList.size
            val avgShiftInc = totalInc / curList.size
            "${TimeFormatters.formatDurationCompact(avgShiftMs)} • ${TimeFormatters.formatIncome(avgShiftInc, currency)}"
        }

        return PeriodHeaderData(
            periodLabel = label,
            showNextArrow = showNext,
            bars = bars,
            prevBars = prevBars,
            cutoffIndex = cutoffIndex,
            legendCur = legendCur,
            legendPrev = legendPrev,
            chartMetric = chartMetric,
            chartStyle = chartStyle,
            isEmptyRange = curList.isEmpty(),
            totalMs = totalMs,
            incomeText = TimeFormatters.formatIncome(totalInc, currency),
            averageText = if (curList.isEmpty() || activeDays == 0) "-" else TimeFormatters.formatHrMinPlain(totalMs / activeDays),
            avgIncomeText = if (curList.isEmpty() || activeDays == 0) "-" else TimeFormatters.formatIncome(avgInc, currency),
            breakTimeText = breakTimeStr,
            breakCostText = breakCostStr,
            breaksMetaText = breaksMetaStr,
            avgShiftText = avgShiftStr,
            workDelta = InsightsCalculator.computeDelta(totalMs.toDouble(), prevTotalMs.toDouble()),
            incomeDelta = InsightsCalculator.computeDelta(totalInc, prevTotalInc),
            avgIncomeDelta = InsightsCalculator.computeDelta(avgInc, prevAvgInc),
            breakDelta = InsightsCalculator.computeDelta(brkMs.toDouble(), prevBrkMs.toDouble()),
            breakCostDelta = InsightsCalculator.computeDelta(brkCost, prevBrkCost),
            breakColorInverted = app.prefs.breakColorInverted
        )
    }

    companion object {
        private const val MODE_ALL = 0
        private const val MODE_WEEK = 1
        private const val MODE_MONTH = 2
    }
}
