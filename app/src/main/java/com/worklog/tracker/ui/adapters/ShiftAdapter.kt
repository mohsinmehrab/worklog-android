package com.worklog.tracker.ui.adapters

import android.content.Context
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ImageButton
import android.widget.ImageView
import android.widget.TextView
import androidx.core.content.ContextCompat
import androidx.recyclerview.widget.RecyclerView
import com.worklog.tracker.R
import com.worklog.tracker.data.ChartBar
import com.worklog.tracker.data.ChartMetric
import com.worklog.tracker.data.ChartStyle
import com.worklog.tracker.data.DeltaInfo
import com.worklog.tracker.data.Shift
import com.worklog.tracker.data.ShiftStatus
import com.worklog.tracker.ui.views.MiniShiftRingView
import com.worklog.tracker.ui.views.WorkBarChartView
import com.worklog.tracker.util.TimeFormatters

data class PeriodHeaderData(
    val periodLabel: String,
    val showNextArrow: Boolean,
    val bars: List<ChartBar>,
    val prevBars: List<ChartBar>,
    val cutoffIndex: Int,
    val legendCur: String,
    val legendPrev: String,
    val chartMetric: ChartMetric,
    val chartStyle: ChartStyle,
    val isEmptyRange: Boolean,
    val totalMs: Long,
    val incomeText: String,
    val averageText: String,
    val avgIncomeText: String,
    val breakTimeText: String,
    val breakCostText: String,
    val breaksMetaText: String,
    val avgShiftText: String,
    val workDelta: DeltaInfo,
    val incomeDelta: DeltaInfo,
    val avgIncomeDelta: DeltaInfo,
    val breakDelta: DeltaInfo,
    val breakCostDelta: DeltaInfo,
    val breakColorInverted: Boolean
)

class ShiftAdapter(
    private val onShiftClick: (Shift) -> Unit,
    private val onPrevPeriod: () -> Unit,
    private val onNextPeriod: () -> Unit,
    private val onChartMetricChanged: (ChartMetric) -> Unit,
    private val onChartStyleChanged: (ChartStyle) -> Unit
) : RecyclerView.Adapter<RecyclerView.ViewHolder>() {

    private var headerData: PeriodHeaderData? = null
    private var items: List<Shift> = emptyList()
    private var showEmptyRow: Boolean = false

    fun submit(newHeader: PeriodHeaderData?, newItems: List<Shift>) {
        headerData = newHeader
        items = newItems
        showEmptyRow = newItems.isEmpty()
        notifyDataSetChanged()
    }

    override fun getItemCount(): Int {
        val headerCount = if (headerData != null) 1 else 0
        val bodyCount = if (showEmptyRow) 1 else items.size
        return headerCount + bodyCount
    }

    override fun getItemViewType(position: Int): Int {
        val hasHeader = headerData != null
        return when {
            hasHeader && position == 0 -> TYPE_HEADER
            showEmptyRow -> TYPE_EMPTY
            else -> TYPE_SHIFT
        }
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): RecyclerView.ViewHolder {
        val inf = LayoutInflater.from(parent.context)
        return when (viewType) {
            TYPE_HEADER -> HeaderVH(inf.inflate(R.layout.item_history_period_header, parent, false))
            TYPE_EMPTY -> EmptyVH(inf.inflate(R.layout.item_history_empty, parent, false))
            else -> ShiftVH(inf.inflate(R.layout.item_shift, parent, false))
        }
    }

    override fun onBindViewHolder(holder: RecyclerView.ViewHolder, position: Int) {
        when (holder) {
            is HeaderVH -> headerData?.let { bindHeader(holder, it) }
            is EmptyVH -> { /* Static helpful copy in layout */ }
            is ShiftVH -> {
                val shiftIdx = if (headerData != null) position - 1 else position
                if (shiftIdx in items.indices) bindShift(holder, shiftIdx)
            }
        }
    }

    private fun bindHeader(h: HeaderVH, data: PeriodHeaderData) {
        val ctx = h.itemView.context
        h.tvPeriodLabel.text = data.periodLabel
        h.btnNext.visibility = if (data.showNextArrow) View.VISIBLE else View.INVISIBLE
        h.btnPrev.setOnClickListener { onPrevPeriod() }
        h.btnNext.setOnClickListener { if (data.showNextArrow) onNextPeriod() }

        val activeText = ContextCompat.getColor(ctx, R.color.wl_text_primary)
        val inactiveText = ContextCompat.getColor(ctx, R.color.wl_text_secondary)
        val isIncomeChart = data.chartMetric == ChartMetric.INCOME
        val isLineChart = data.chartStyle == ChartStyle.LINE

        h.btnChartBar.setBackgroundResource(if (!isLineChart) R.drawable.bg_segment_selected else 0)
        h.btnChartBar.setTextColor(if (!isLineChart) activeText else inactiveText)
        h.btnChartLine.setBackgroundResource(if (isLineChart) R.drawable.bg_segment_selected else 0)
        h.btnChartLine.setTextColor(if (isLineChart) activeText else inactiveText)

        h.btnChartBar.setOnClickListener {
            if (data.chartStyle != ChartStyle.BAR) onChartStyleChanged(ChartStyle.BAR)
        }
        h.btnChartLine.setOnClickListener {
            if (data.chartStyle != ChartStyle.LINE) onChartStyleChanged(ChartStyle.LINE)
        }

        h.btnChartTime.setBackgroundResource(if (!isIncomeChart) R.drawable.bg_segment_selected else 0)
        h.btnChartTime.setTextColor(if (!isIncomeChart) activeText else inactiveText)
        h.btnChartIncome.setBackgroundResource(if (isIncomeChart) R.drawable.bg_segment_selected else 0)
        h.btnChartIncome.setTextColor(if (isIncomeChart) activeText else inactiveText)

        h.btnChartTime.setOnClickListener {
            if (data.chartMetric != ChartMetric.TIME) onChartMetricChanged(ChartMetric.TIME)
        }
        h.btnChartIncome.setOnClickListener {
            if (data.chartMetric != ChartMetric.INCOME) onChartMetricChanged(ChartMetric.INCOME)
        }

        if (data.isEmptyRange) {
            h.metricToggleLayout.visibility = View.GONE
            h.chart.visibility = View.GONE
            h.legendLayout.visibility = View.GONE
            h.tvChartEmpty.visibility = View.VISIBLE
        } else {
            h.metricToggleLayout.visibility = View.VISIBLE
            h.chart.visibility = View.VISIBLE
            h.tvChartEmpty.visibility = View.GONE
            h.legendLayout.visibility = if (isLineChart) View.VISIBLE else View.GONE
            h.tvLegendCur.text = data.legendCur
            h.tvLegendPrev.text = data.legendPrev
            h.chart.setBars(
                newBars = data.bars,
                newMetric = data.chartMetric,
                newStyle = data.chartStyle,
                newPrevBars = data.prevBars,
                newCutoffIndex = data.cutoffIndex
            )
        }

        h.tvTotal.text = TimeFormatters.formatHrMinPlain(data.totalMs)
        h.tvIncome.text = data.incomeText
        h.tvAverage.text = data.averageText
        h.tvAvgIncome.text = data.avgIncomeText
        h.tvBreakTime.text = data.breakTimeText
        h.tvBreakCost.text = data.breakCostText
        h.tvBreaksMeta.text = data.breaksMetaText
        h.tvAvgShift.text = data.avgShiftText

        bindDelta(ctx, h.ivWorkArrow, h.tvWorkDelta, data.workDelta, invertColors = false, neutralOnly = false)
        bindDelta(ctx, h.ivIncomeArrow, h.tvIncomeDelta, data.incomeDelta, invertColors = false, neutralOnly = false)
        bindDelta(ctx, h.ivAvgIncomeArrow, h.tvAvgIncomeDelta, data.avgIncomeDelta, invertColors = false, neutralOnly = false)
        bindDelta(
            ctx,
            h.ivBreakArrow,
            h.tvBreakDelta,
            data.breakDelta,
            invertColors = data.breakColorInverted,
            neutralOnly = !data.breakColorInverted
        )
        bindDelta(
            ctx,
            h.ivBreakCostArrow,
            h.tvBreakCostDelta,
            data.breakCostDelta,
            invertColors = data.breakColorInverted,
            neutralOnly = !data.breakColorInverted
        )
    }

    private fun bindDelta(
        ctx: Context,
        arrow: ImageView,
        label: TextView,
        delta: DeltaInfo,
        invertColors: Boolean,
        neutralOnly: Boolean
    ) {
        if (delta.direction == 0) {
            arrow.visibility = View.GONE
            label.visibility = View.GONE
            return
        }
        arrow.visibility = View.VISIBLE
        label.visibility = View.VISIBLE
        label.text = delta.label

        val arrowRes = if (delta.direction > 0) R.drawable.ic_trend_up else R.drawable.ic_trend_down
        arrow.setImageResource(arrowRes)

        val colorRes = when {
            neutralOnly -> R.color.wl_accent_blue
            delta.direction > 0 -> if (invertColors) R.color.wl_trend_down else R.color.wl_trend_up
            else -> if (invertColors) R.color.wl_trend_up else R.color.wl_trend_down
        }
        val color = ContextCompat.getColor(ctx, colorRes)
        arrow.setColorFilter(color)
        label.setTextColor(color)
    }

    private fun bindShift(holder: ShiftVH, shiftIdx: Int) {
        val shift = items[shiftIdx]
        val now = System.currentTimeMillis()
        val ongoing = shift.status != ShiftStatus.COMPLETED
        val dateStr = TimeFormatters.formatDateHeader(shift.startTimeMs)
        val prevDate = if (shiftIdx > 0) TimeFormatters.formatDateHeader(items[shiftIdx - 1].startTimeMs) else null

        if (dateStr != prevDate) {
            holder.dateHeader.visibility = View.VISIBLE
            holder.dateHeader.text = dateStr
        } else {
            holder.dateHeader.visibility = View.GONE
        }

        holder.miniRing.setDuration(shift.workedMs(now), ongoing)
        val startClock = TimeFormatters.formatClock(shift.startTimeMs)
        val endText = if (ongoing) {
            if (shift.status == ShiftStatus.PAUSED) "On break" else "Ongoing"
        } else {
            shift.endTimeMs?.let { TimeFormatters.formatClock(it) } ?: "Ended"
        }
        holder.timeRange.text = "$startClock – $endText"
        val earnedStr = TimeFormatters.formatIncome(shift.income(now), shift.currencySnapshot)
        val brkCost = shift.breakCost(now)
        holder.income.text = if (brkCost >= 0.01) {
            "Income: $earnedStr • Break cost: ${TimeFormatters.formatIncome(brkCost, shift.currencySnapshot)}"
        } else {
            "Income: $earnedStr"
        }

        if (shift.note.isNotBlank()) {
            holder.note.visibility = View.VISIBLE
            holder.note.text = shift.note
        } else {
            holder.note.visibility = View.GONE
        }

        holder.itemView.setOnClickListener { onShiftClick(shift) }
    }

    class HeaderVH(v: View) : RecyclerView.ViewHolder(v) {
        val btnPrev: ImageButton = v.findViewById(R.id.btn_prev_period)
        val tvPeriodLabel: TextView = v.findViewById(R.id.tv_period_label)
        val btnNext: ImageButton = v.findViewById(R.id.btn_next_period)
        val metricToggleLayout: View = v.findViewById(R.id.layout_chart_metric_toggle)
        val btnChartBar: TextView = v.findViewById(R.id.btn_hist_chart_bar)
        val btnChartLine: TextView = v.findViewById(R.id.btn_hist_chart_line)
        val btnChartTime: TextView = v.findViewById(R.id.btn_hist_chart_time)
        val btnChartIncome: TextView = v.findViewById(R.id.btn_hist_chart_income)
        val chart: WorkBarChartView = v.findViewById(R.id.chart_history)
        val legendLayout: View = v.findViewById(R.id.layout_hist_chart_legend)
        val tvLegendCur: TextView = v.findViewById(R.id.tv_hist_legend_cur)
        val tvLegendPrev: TextView = v.findViewById(R.id.tv_hist_legend_prev)
        val tvChartEmpty: TextView = v.findViewById(R.id.tv_chart_empty)
        val ivWorkArrow: ImageView = v.findViewById(R.id.iv_hist_work_arrow)
        val tvWorkDelta: TextView = v.findViewById(R.id.tv_hist_work_delta)
        val tvTotal: TextView = v.findViewById(R.id.tv_period_total)
        val ivIncomeArrow: ImageView = v.findViewById(R.id.iv_hist_income_arrow)
        val tvIncomeDelta: TextView = v.findViewById(R.id.tv_hist_income_delta)
        val tvIncome: TextView = v.findViewById(R.id.tv_period_income)
        val tvAverage: TextView = v.findViewById(R.id.tv_period_average)
        val ivAvgIncomeArrow: ImageView = v.findViewById(R.id.iv_hist_avg_income_arrow)
        val tvAvgIncomeDelta: TextView = v.findViewById(R.id.tv_hist_avg_income_delta)
        val tvAvgIncome: TextView = v.findViewById(R.id.tv_period_avg_income)
        val ivBreakArrow: ImageView = v.findViewById(R.id.iv_hist_break_arrow)
        val tvBreakDelta: TextView = v.findViewById(R.id.tv_hist_break_delta)
        val tvBreakTime: TextView = v.findViewById(R.id.tv_period_break_time)
        val ivBreakCostArrow: ImageView = v.findViewById(R.id.iv_hist_break_cost_arrow)
        val tvBreakCostDelta: TextView = v.findViewById(R.id.tv_hist_break_cost_delta)
        val tvBreakCost: TextView = v.findViewById(R.id.tv_period_break_cost)
        val tvBreaksMeta: TextView = v.findViewById(R.id.tv_period_breaks_meta)
        val tvAvgShift: TextView = v.findViewById(R.id.tv_period_avg_shift)
    }

    class EmptyVH(v: View) : RecyclerView.ViewHolder(v)

    class ShiftVH(v: View) : RecyclerView.ViewHolder(v) {
        val dateHeader: TextView = v.findViewById(R.id.tv_shift_date_header)
        val miniRing: MiniShiftRingView = v.findViewById(R.id.mini_shift_ring)
        val timeRange: TextView = v.findViewById(R.id.tv_shift_time_range)
        val income: TextView = v.findViewById(R.id.tv_shift_income)
        val note: TextView = v.findViewById(R.id.tv_shift_note)
    }

    companion object {
        private const val TYPE_HEADER = 0
        private const val TYPE_EMPTY = 1
        private const val TYPE_SHIFT = 2
    }
}
