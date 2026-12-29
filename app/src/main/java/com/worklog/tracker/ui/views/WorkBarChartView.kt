package com.worklog.tracker.ui.views

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.CornerPathEffect
import android.graphics.DashPathEffect
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Shader
import android.util.AttributeSet
import android.view.MotionEvent
import android.view.View
import androidx.core.content.ContextCompat
import com.worklog.tracker.R
import com.worklog.tracker.data.ChartBar
import com.worklog.tracker.data.ChartMetric
import com.worklog.tracker.data.ChartStyle
import com.worklog.tracker.util.TimeFormatters
import kotlin.math.abs

class WorkBarChartView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : View(context, attrs, defStyleAttr) {

    private val density = resources.displayMetrics.density
    private val sp = resources.displayMetrics.scaledDensity

    private val barPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = ContextCompat.getColor(context, R.color.wl_accent_blue)
    }
    private val incomeBarPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = ContextCompat.getColor(context, R.color.wl_bar_income)
    }
    private val selectedBarPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = ContextCompat.getColor(context, R.color.wl_ring_min)
    }
    private val curLinePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 2.2f * density
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
        pathEffect = CornerPathEffect(3f * density)
    }
    private val curFillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
    }
    private val prevLinePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 1.35f * density
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
        color = ContextCompat.getColor(context, R.color.wl_compare_dashed)
        pathEffect = DashPathEffect(floatArrayOf(4f * density, 3.5f * density), 0f)
    }
    private val dotPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
    }
    private val prevDotPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = ContextCompat.getColor(context, R.color.wl_compare_dashed)
    }
    private val dotRingPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 1.5f * density
        color = ContextCompat.getColor(context, R.color.wl_bg)
    }
    private val guidePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 1f * density
        color = ContextCompat.getColor(context, R.color.wl_compare_dashed)
        pathEffect = DashPathEffect(floatArrayOf(3f * density, 3f * density), 0f)
    }
    private val gridPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = ContextCompat.getColor(context, R.color.wl_chart_grid)
        strokeWidth = 1f * density
        pathEffect = DashPathEffect(floatArrayOf(4f * density, 4f * density), 0f)
    }
    private val baseLinePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = ContextCompat.getColor(context, R.color.wl_divider)
        strokeWidth = 1f * density
    }
    private val labelPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = ContextCompat.getColor(context, R.color.wl_text_secondary)
        textSize = 10.5f * sp
        textAlign = Paint.Align.CENTER
    }
    private val rightLabelPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = ContextCompat.getColor(context, R.color.wl_text_secondary)
        textSize = 10f * sp
        textAlign = Paint.Align.LEFT
    }
    private val tooltipBgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = ContextCompat.getColor(context, R.color.wl_surface_elevated)
    }
    private val tooltipTextPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = ContextCompat.getColor(context, R.color.wl_text_primary)
        textSize = 10.5f * sp
        textAlign = Paint.Align.CENTER
    }

    private var bars: List<ChartBar> = emptyList()
    private var prevBars: List<ChartBar> = emptyList()
    private var metric: ChartMetric = ChartMetric.TIME
    private var style: ChartStyle = ChartStyle.BAR
    private var cutoffIndex: Int = -1
    private var selectedIndex: Int = -1

    private val barRect = RectF()
    private val tooltipRect = RectF()
    private val curPath = Path()
    private val fillPath = Path()
    private val prevPath = Path()

    fun setBars(
        newBars: List<ChartBar>,
        newMetric: ChartMetric = ChartMetric.TIME,
        newStyle: ChartStyle = ChartStyle.BAR,
        newPrevBars: List<ChartBar> = emptyList(),
        newCutoffIndex: Int = newBars.lastIndex
    ) {
        bars = newBars
        prevBars = newPrevBars
        metric = newMetric
        style = newStyle
        cutoffIndex = if (newBars.isEmpty()) -1 else newCutoffIndex.coerceIn(0, newBars.lastIndex)
        if (selectedIndex >= bars.size) selectedIndex = -1
        invalidate()
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        if (bars.isEmpty()) return super.onTouchEvent(event)
        if (event.action == MotionEvent.ACTION_UP) {
            val leftPad = 6f * density
            val rightReserve = 48f * density
            val plotW = (width - leftPad - rightReserve).coerceAtLeast(1f)
            val n = bars.size
            val idx = if (style == ChartStyle.LINE && n > 1) {
                val frac = ((event.x - leftPad) / plotW).coerceIn(0f, 1f)
                (frac * (n - 1) + 0.5f).toInt().coerceIn(0, bars.lastIndex)
            } else {
                val step = plotW / n
                val i = ((event.x - leftPad) / step).toInt().coerceIn(0, bars.lastIndex)
                val barCx = leftPad + i * step + step / 2f
                if (abs(event.x - barCx) <= step.coerceAtLeast(24f * density)) i else -1
            }
            if (idx >= 0) {
                selectedIndex = if (selectedIndex == idx) -1 else idx
                invalidate()
            }
            performClick()
            return true
        }
        return true
    }

    override fun performClick(): Boolean {
        super.performClick()
        return true
    }

    private fun metricValue(b: ChartBar): Double =
        if (metric == ChartMetric.INCOME) b.income else b.durationMs.toDouble()

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        if (bars.isEmpty()) return

        val topPad = 24f * density
        val bottomPad = 22f * density
        val leftPad = 6f * density
        val rightLabelSpace = 48f * density
        val plotW = (width - leftPad - rightLabelSpace).coerceAtLeast(1f)
        val plotBottom = height - bottomPad
        val plotH = (plotBottom - topPad).coerceAtLeast(1f)

        val isIncome = metric == ChartMetric.INCOME
        val currency = bars.firstOrNull()?.currency ?: "INR"

        val safeCut = if (cutoffIndex in bars.indices) cutoffIndex else bars.lastIndex
        var rawMax = 0.0
        for (i in 0..safeCut) {
            val v = metricValue(bars[i])
            if (v > rawMax) rawMax = v
        }
        if (style == ChartStyle.LINE) {
            val prevLimit = minOf(prevBars.size, bars.size)
            for (i in 0 until prevLimit) {
                val v = metricValue(prevBars[i])
                if (v > rawMax) rawMax = v
            }
        }
        val scaleMax = if (isIncome) {
            rawMax.coerceAtLeast(10.0)
        } else {
            rawMax.coerceAtLeast((10 * 60_000L).toDouble())
        }

        // Horizontal dashed gridlines at max and midpoint
        val midY = topPad + plotH / 2f
        canvas.drawLine(leftPad, topPad, leftPad + plotW, topPad, gridPaint)
        canvas.drawLine(leftPad, midY, leftPad + plotW, midY, gridPaint)
        canvas.drawLine(leftPad, plotBottom, leftPad + plotW, plotBottom, baseLinePaint)

        // Right-side Y-axis labels
        val displayMax = if (rawMax > 0.0) rawMax else scaleMax
        val maxLines = if (isIncome) {
            TimeFormatters.formatIncomeShort(displayMax, currency).split("\n")
        } else {
            TimeFormatters.formatHrMinLines(displayMax.toLong()).split("\n")
        }
        val midLines = if (isIncome) {
            TimeFormatters.formatIncomeShort(displayMax / 2.0, currency).split("\n")
        } else {
            TimeFormatters.formatHrMinLines((displayMax / 2.0).toLong()).split("\n")
        }
        val lx = leftPad + plotW + 6f * density
        canvas.drawText(maxLines[0], lx, topPad + 2f * density, rightLabelPaint)
        canvas.drawText(maxLines[1], lx, topPad + 14f * density, rightLabelPaint)
        canvas.drawText(midLines[0], lx, midY + 2f * density, rightLabelPaint)
        canvas.drawText(midLines[1], lx, midY + 14f * density, rightLabelPaint)

        val n = bars.size
        var tooltipCenterX = leftPad + plotW / 2f

        if (style == ChartStyle.BAR) {
            val step = plotW / n
            val barWidth = when {
                n <= 7 -> (step * 0.42f).coerceAtMost(24f * density)
                n <= 15 -> (step * 0.50f).coerceAtMost(14f * density)
                else -> (step * 0.52f).coerceAtLeast(2.5f * density).coerceAtMost(8f * density)
            }
            val radius = (barWidth / 2f).coerceAtMost(4f * density)
            val activePaint = if (isIncome) incomeBarPaint else barPaint

            for (i in bars.indices) {
                val b = bars[i]
                val value = metricValue(b)
                val cx = leftPad + i * step + step / 2f
                if (value > 0.0) {
                    val frac = (value / scaleMax).toFloat().coerceIn(0f, 1f)
                    val barH = (frac * plotH).coerceAtLeast(3f * density)
                    barRect.set(cx - barWidth / 2f, plotBottom - barH, cx + barWidth / 2f, plotBottom)
                    canvas.drawRoundRect(
                        barRect,
                        radius,
                        radius,
                        if (i == selectedIndex) selectedBarPaint else activePaint
                    )
                }
                if (i == selectedIndex) tooltipCenterX = cx
                val showLabel = n <= 31 || i % 2 == 0
                if (showLabel) {
                    labelPaint.textAlign = Paint.Align.CENTER
                    labelPaint.textSize = if (n > 20) 8.5f * sp else 10.5f * sp
                    canvas.drawText(b.label, cx, height - 6f * density, labelPaint)
                }
            }
        } else {
            // Zomato-style solid current curve with gradient fill + dashed previous curve
            val padLine = 6f * density
            val lineW = (plotW - padLine * 2f).coerceAtLeast(1f)
            fun xAt(i: Int): Float = if (n <= 1) {
                leftPad + plotW / 2f
            } else {
                leftPad + padLine + (i.toFloat() / (n - 1).toFloat()) * lineW
            }
            fun yAt(v: Double): Float {
                val frac = (v / scaleMax).toFloat().coerceIn(0f, 1f)
                return plotBottom - (frac * plotH)
            }

            // Pick line color matching Zomato comparison semantics
            val curSum = (0..safeCut).sumOf { metricValue(bars[it]) }
            val prevSoFarSum = (0..minOf(safeCut, prevBars.lastIndex)).sumOf { metricValue(prevBars[it]) }
            val lineColor = ContextCompat.getColor(
                context,
                when {
                    prevSoFarSum <= 0.0001 -> if (isIncome) R.color.wl_bar_income else R.color.wl_accent_blue
                    curSum >= prevSoFarSum -> R.color.wl_trend_up
                    else -> R.color.wl_trend_down
                }
            )
            curLinePaint.color = lineColor
            dotPaint.color = lineColor
            val r = Color.red(lineColor)
            val g = Color.green(lineColor)
            val bl = Color.blue(lineColor)
            curFillPaint.shader = LinearGradient(
                0f, topPad, 0f, plotBottom,
                Color.argb(82, r, g, bl),
                Color.argb(0, r, g, bl),
                Shader.TileMode.CLAMP
            )

            // Dashed comparison line (previous period)
            val prevCount = minOf(prevBars.size, n)
            if (prevCount >= 2) {
                prevPath.reset()
                prevPath.moveTo(xAt(0), yAt(metricValue(prevBars[0])))
                for (i in 1 until prevCount) {
                    prevPath.lineTo(xAt(i), yAt(metricValue(prevBars[i])))
                }
                canvas.drawPath(prevPath, prevLinePaint)
            } else if (prevCount == 1) {
                canvas.drawCircle(
                    xAt(0),
                    yAt(metricValue(prevBars[0])),
                    2.5f * density,
                    prevLinePaint
                )
            }

            // Solid current line + soft vertical gradient area fill up to safeCut
            curPath.reset()
            fillPath.reset()
            val startX = xAt(0)
            val startY = yAt(metricValue(bars[0]))
            curPath.moveTo(startX, startY)
            fillPath.moveTo(startX, plotBottom)
            fillPath.lineTo(startX, startY)
            for (i in 1..safeCut) {
                val px = xAt(i)
                val py = yAt(metricValue(bars[i]))
                curPath.lineTo(px, py)
                fillPath.lineTo(px, py)
            }
            val endX = xAt(safeCut)
            val endY = yAt(metricValue(bars[safeCut]))
            fillPath.lineTo(endX, plotBottom)
            fillPath.close()

            if (safeCut > 0 && rawMax > 0.0) {
                canvas.drawPath(fillPath, curFillPaint)
                canvas.drawPath(curPath, curLinePaint)
            } else if (safeCut == 0) {
                canvas.drawCircle(endX, endY, 3.8f * density, dotPaint)
                canvas.drawCircle(endX, endY, 3.8f * density, dotRingPaint)
            } else {
                canvas.drawPath(curPath, curLinePaint)
            }

            if (safeCut > 0 && safeCut < n - 1) {
                canvas.drawCircle(endX, endY, 3.4f * density, dotPaint)
                canvas.drawCircle(endX, endY, 3.4f * density, dotRingPaint)
            }

            // Selection vertical guide & highlighted point(s)
            if (selectedIndex in bars.indices) {
                val sx = xAt(selectedIndex)
                tooltipCenterX = sx
                canvas.drawLine(sx, topPad, sx, plotBottom, guidePaint)
                if (selectedIndex in 0 until prevCount) {
                    val pyPrev = yAt(metricValue(prevBars[selectedIndex]))
                    canvas.drawCircle(sx, pyPrev, 3f * density, prevDotPaint)
                }
                if (selectedIndex <= safeCut) {
                    val pyCur = yAt(metricValue(bars[selectedIndex]))
                    canvas.drawCircle(sx, pyCur, 4.2f * density, dotPaint)
                    canvas.drawCircle(sx, pyCur, 4.2f * density, dotRingPaint)
                }
            }

            // X-axis labels
            labelPaint.textSize = if (n > 20) 8.5f * sp else 10.5f * sp
            for (i in bars.indices) {
                val showLabel = n <= 31 || i % 2 == 0
                if (!showLabel) continue
                labelPaint.textAlign = when {
                    i == 0 -> Paint.Align.LEFT
                    i == n - 1 -> Paint.Align.RIGHT
                    else -> Paint.Align.CENTER
                }
                canvas.drawText(bars[i].label, xAt(i), height - 6f * density, labelPaint)
            }
        }

        // Interactive tap tooltip (works in both BAR and LINE modes!)
        if (selectedIndex in bars.indices) {
            val b = bars[selectedIndex]
            val prev = prevBars.getOrNull(selectedIndex)
            val msg = if (style == ChartStyle.LINE && prev != null) {
                val curTxt = if (isIncome) {
                    TimeFormatters.formatIncome(b.income, b.currency)
                } else {
                    TimeFormatters.formatDurationCompact(b.durationMs)
                }
                val prevTxt = if (isIncome) {
                    TimeFormatters.formatIncome(prev.income, prev.currency)
                } else {
                    TimeFormatters.formatDurationCompact(prev.durationMs)
                }
                if (selectedIndex <= safeCut) {
                    "${b.fullDateLabel}: $curTxt (prev $prevTxt)"
                } else {
                    "Prev ${prev.fullDateLabel}: $prevTxt"
                }
            } else {
                if (isIncome) {
                    "${b.fullDateLabel}: ${TimeFormatters.formatIncome(b.income, b.currency)} • ${TimeFormatters.formatHrMinPlain(b.durationMs)}"
                } else {
                    "${b.fullDateLabel}: ${TimeFormatters.formatHrMinPlain(b.durationMs)} • ${TimeFormatters.formatIncome(b.income, b.currency)}"
                }
            }
            val tw = (tooltipTextPaint.measureText(msg) + 18f * density).coerceAtMost(width - leftPad * 2f)
            val th = 22f * density
            val tx = (tooltipCenterX - tw / 2f).coerceIn(leftPad, (leftPad + plotW - tw).coerceAtLeast(leftPad))
            tooltipRect.set(tx, 0f, tx + tw, th)
            canvas.drawRoundRect(tooltipRect, 11f * density, 11f * density, tooltipBgPaint)
            canvas.drawText(msg, tx + tw / 2f, 14.8f * density, tooltipTextPaint)
        }
    }
}
