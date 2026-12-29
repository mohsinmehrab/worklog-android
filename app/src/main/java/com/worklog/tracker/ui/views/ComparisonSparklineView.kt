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
import android.view.View
import androidx.core.content.ContextCompat
import com.worklog.tracker.R
import com.worklog.tracker.data.ChartStyle

class ComparisonSparklineView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : View(context, attrs, defStyleAttr) {

    private val density = resources.displayMetrics.density
    private val sp = resources.displayMetrics.scaledDensity

    private val curLinePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 2.1f * density
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
        pathEffect = CornerPathEffect(2.5f * density)
        color = ContextCompat.getColor(context, R.color.wl_trend_up)
    }
    private val curFillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
    }
    private val prevLinePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 1.25f * density
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
        color = ContextCompat.getColor(context, R.color.wl_compare_dashed)
        pathEffect = DashPathEffect(floatArrayOf(3.5f * density, 3.5f * density), 0f)
    }
    private val prevBarPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = ContextCompat.getColor(context, R.color.wl_compare_dashed)
        alpha = 140
    }
    private val curBarPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
    }
    private val basePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 1f * density
        color = ContextCompat.getColor(context, R.color.wl_divider)
    }
    private val dotPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
    }
    private val labelPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = ContextCompat.getColor(context, R.color.wl_text_muted)
        textSize = 9.5f * sp
        textAlign = Paint.Align.CENTER
    }

    private val prevPath = Path()
    private val curPath = Path()
    private val fillPath = Path()
    private val barRect = RectF()

    private var curPoints: List<Float> = emptyList()
    private var prevPoints: List<Float> = emptyList()
    private var cutoffIndex: Int = -1
    private var xLabels: List<Pair<Int, String>> = emptyList()
    private var lineColor: Int = ContextCompat.getColor(context, R.color.wl_trend_flat)
    private var chartStyle: ChartStyle = ChartStyle.LINE

    fun setData(
        curPoints: List<Float>,
        prevPoints: List<Float>,
        cutoffIndex: Int,
        xLabels: List<Pair<Int, String>>,
        accentColor: Int,
        style: ChartStyle = ChartStyle.LINE
    ) {
        this.curPoints = curPoints
        this.prevPoints = prevPoints
        this.cutoffIndex = cutoffIndex
        this.xLabels = xLabels
        this.lineColor = accentColor
        this.chartStyle = style
        invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val n = maxOf(curPoints.size, prevPoints.size)
        if (n < 2) return

        val padLeft = 8f * density
        val padRight = 8f * density
        val padTop = 8f * density
        val padBottom = 18f * density
        val plotW = (width - padLeft - padRight).coerceAtLeast(1f)
        val plotBottom = (height - padBottom).coerceAtLeast(padTop + 1f)
        val plotH = (plotBottom - padTop).coerceAtLeast(1f)

        var maxVal = 0f
        val safeCut = cutoffIndex.coerceIn(0, (curPoints.size - 1).coerceAtLeast(0))
        for (i in 0..minOf(safeCut, curPoints.lastIndex)) {
            if (curPoints[i] > maxVal) maxVal = curPoints[i]
        }
        for (v in prevPoints) {
            if (v > maxVal) maxVal = v
        }
        val scaleMax = if (maxVal <= 0f) 1f else maxVal

        canvas.drawLine(padLeft, plotBottom, padLeft + plotW, plotBottom, basePaint)

        if (chartStyle == ChartStyle.BAR) {
            // Grouped comparison mini-bars: prev muted grey (left), cur colored (right)
            val step = plotW / n
            val gap = (step * 0.08f).coerceAtLeast(0.5f * density).coerceAtMost(2f * density)
            val bw = ((step * 0.66f - gap) / 2f).coerceAtLeast(1.2f * density).coerceAtMost(6.5f * density)
            val rad = (bw / 2f).coerceAtMost(2f * density)
            curBarPaint.color = lineColor

            for (i in 0 until n) {
                val groupCx = padLeft + i * step + step / 2f
                val prevV = prevPoints.getOrNull(i) ?: 0f
                if (prevV > 0f) {
                    val h = ((prevV / scaleMax) * plotH).coerceAtLeast(2f * density)
                    barRect.set(groupCx - gap / 2f - bw, plotBottom - h, groupCx - gap / 2f, plotBottom)
                    canvas.drawRoundRect(barRect, rad, rad, prevBarPaint)
                }
                if (i <= safeCut && i < curPoints.size) {
                    val curV = curPoints[i]
                    if (curV > 0f) {
                        val h = ((curV / scaleMax) * plotH).coerceAtLeast(2f * density)
                        barRect.set(groupCx + gap / 2f, plotBottom - h, groupCx + gap / 2f + bw, plotBottom)
                        canvas.drawRoundRect(barRect, rad, rad, curBarPaint)
                    }
                }
            }

            for ((idx, text) in xLabels) {
                if (idx !in 0 until n) continue
                val lx = padLeft + idx * step + step / 2f
                labelPaint.textAlign = when {
                    idx == 0 -> Paint.Align.LEFT
                    idx == n - 1 -> Paint.Align.RIGHT
                    else -> Paint.Align.CENTER
                }
                canvas.drawText(text, lx, height - 4f * density, labelPaint)
            }
            return
        }

        fun xAt(i: Int): Float = padLeft + (i.toFloat() / (n - 1).toFloat()) * plotW
        fun yAt(v: Float): Float = plotBottom - ((v.coerceAtLeast(0f) / scaleMax) * plotH)

        // Dashed comparison line (full period)
        if (prevPoints.size >= 2) {
            prevPath.reset()
            prevPath.moveTo(xAt(0), yAt(prevPoints[0]))
            for (i in 1 until prevPoints.size) {
                prevPath.lineTo(xAt(i), yAt(prevPoints[i]))
            }
            canvas.drawPath(prevPath, prevLinePaint)
        }

        // Solid current line + soft vertical gradient area fill up to cutoffIndex
        if (curPoints.isNotEmpty()) {
            val endIdx = safeCut.coerceIn(0, curPoints.lastIndex)
            curPath.reset()
            fillPath.reset()
            val startX = xAt(0)
            val startY = yAt(curPoints[0])
            curPath.moveTo(startX, startY)
            fillPath.moveTo(startX, plotBottom)
            fillPath.lineTo(startX, startY)

            for (i in 1..endIdx) {
                val px = xAt(i)
                val py = yAt(curPoints[i])
                curPath.lineTo(px, py)
                fillPath.lineTo(px, py)
            }
            val endX = xAt(endIdx)
            val endY = yAt(curPoints[endIdx])
            fillPath.lineTo(endX, plotBottom)
            fillPath.close()

            val r = Color.red(lineColor)
            val g = Color.green(lineColor)
            val b = Color.blue(lineColor)
            curFillPaint.shader = LinearGradient(
                0f, padTop, 0f, plotBottom,
                Color.argb(82, r, g, b),
                Color.argb(0, r, g, b),
                Shader.TileMode.CLAMP
            )
            curLinePaint.color = lineColor
            dotPaint.color = lineColor

            if (endIdx > 0 && maxVal > 0f) {
                canvas.drawPath(fillPath, curFillPaint)
                canvas.drawPath(curPath, curLinePaint)
            } else if (endIdx == 0) {
                canvas.drawCircle(endX, endY, 3f * density, dotPaint)
            } else {
                canvas.drawPath(curPath, curLinePaint)
            }

            if (endIdx > 0 && endIdx < n - 1) {
                canvas.drawCircle(endX, endY, 2.7f * density, dotPaint)
            }
        }

        // Crisp sparse X-axis labels matching Zomato style
        for ((idx, text) in xLabels) {
            if (idx !in 0 until n) continue
            val lx = xAt(idx)
            labelPaint.textAlign = when {
                idx == 0 -> Paint.Align.LEFT
                idx == n - 1 -> Paint.Align.RIGHT
                else -> Paint.Align.CENTER
            }
            canvas.drawText(text, lx, height - 4f * density, labelPaint)
        }
    }
}
