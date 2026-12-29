package com.worklog.tracker.ui.views

import android.content.Context
import android.graphics.Canvas
import android.graphics.DashPathEffect
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.util.AttributeSet
import android.view.View
import androidx.core.content.ContextCompat
import com.worklog.tracker.R
import com.worklog.tracker.data.ShiftStatus
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin

class WorkTimerDialView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : View(context, attrs, defStyleAttr) {

    private val density = resources.displayMetrics.density

    private val tickPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = ContextCompat.getColor(context, R.color.wl_tick_color)
        strokeCap = Paint.Cap.ROUND
    }
    private val trackPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        color = ContextCompat.getColor(context, R.color.wl_ring_track)
        strokeCap = Paint.Cap.ROUND
    }
    private val hrArcPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        color = android.graphics.Color.parseColor("#F59E0B")
        strokeCap = Paint.Cap.ROUND
    }
    private val secArcPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        color = android.graphics.Color.parseColor("#2DD4BF")
        strokeCap = Paint.Cap.ROUND
    }
    private val minArcPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        color = android.graphics.Color.parseColor("#2DD4BF")
        strokeCap = Paint.Cap.ROUND
    }
    private val hrNumPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = android.graphics.Color.parseColor("#2DD4BF")
        typeface = Typeface.create(Typeface.DEFAULT, Typeface.NORMAL)
    }
    private val unitBigPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = android.graphics.Color.parseColor("#2DD4BF")
    }
    private val subNumPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = android.graphics.Color.parseColor("#2DD4BF")
    }
    private val subUnitPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = android.graphics.Color.parseColor("#2DD4BF")
    }
    private val statusPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = android.graphics.Color.parseColor("#2DD4BF")
        letterSpacing = 0.08f
        textAlign = Paint.Align.CENTER
        typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
    }

    private val rectHr = RectF()
    private val rectSec = RectF()
    private val rectMin = RectF()

    private val dottedEffect = DashPathEffect(floatArrayOf(3.5f * density, 4.5f * density), 0f)
    private var elapsedMs: Long = 0L
    private var statusText: String = context.getString(R.string.status_idle)
    private var currentStatus: ShiftStatus? = null

    fun setRingColors(hrColor: Int, minColor: Int, secColor: Int) {
        hrArcPaint.color = hrColor
        minArcPaint.color = minColor
        secArcPaint.color = secColor
        hrNumPaint.color = hrColor
        unitBigPaint.color = hrColor
        subNumPaint.color = minColor
        subUnitPaint.color = minColor
        statusPaint.color = secColor
        invalidate()
    }

    fun setState(elapsedMs: Long, status: ShiftStatus?) {
        this.elapsedMs = elapsedMs.coerceAtLeast(0L)
        this.currentStatus = status
        this.statusText = when (status) {
            ShiftStatus.RUNNING -> context.getString(R.string.status_started)
            ShiftStatus.PAUSED -> context.getString(R.string.status_break)
            ShiftStatus.COMPLETED -> context.getString(R.string.status_completed)
            null -> context.getString(R.string.status_idle)
        }
        invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val cx = width / 2f
        val cy = height / 2f
        val maxR = min(width, height) / 2f - 6f * density
        if (maxR <= 0f) return

        // Scale strokes & typography smoothly relative to the 284dp Timer-tab dial (radius ~136dp)
        val s = (maxR / (136f * density)).coerceIn(0.60f, 1.35f)

        // Outer 60-tick dashed ring
        val tickOuter = maxR
        val tickInnerNormal = maxR - 6f * density * s
        val tickInnerMajor = maxR - 9f * density * s
        for (i in 0 until 60) {
            val angleDeg = i * 6.0 - 90.0
            val rad = Math.toRadians(angleDeg)
            val isMajor = i % 5 == 0
            tickPaint.strokeWidth = (if (isMajor) 1.9f else 1.1f) * density * s
            tickPaint.alpha = if (isMajor) 210 else 135
            val rIn = if (isMajor) tickInnerMajor else tickInnerNormal
            val sx = cx + (rIn * cos(rad)).toFloat()
            val sy = cy + (rIn * sin(rad)).toFloat()
            val ex = cx + (tickOuter * cos(rad)).toFloat()
            val ey = cy + (tickOuter * sin(rad)).toFloat()
            canvas.drawLine(sx, sy, ex, ey, tickPaint)
        }

        // 3 Concentric rings: Hours (24h, coral), Seconds (60s, blue), Minutes (60m, amber)
        val hrStroke = 6.5f * density * s
        val secStroke = 11f * density * s
        val minStroke = 11f * density * s
        val gap = 4.5f * density * s

        val rHr = tickInnerMajor - 8f * density * s - hrStroke / 2f
        val rMin = rHr - hrStroke / 2f - gap - minStroke / 2f
        val rSec = rMin - minStroke / 2f - gap - secStroke / 2f

        rectHr.set(cx - rHr, cy - rHr, cx + rHr, cy + rHr)
        rectSec.set(cx - rSec, cy - rSec, cx + rSec, cy + rSec)
        rectMin.set(cx - rMin, cy - rMin, cx + rMin, cy + rMin)

        if (elapsedMs == 0L) {
            trackPaint.pathEffect = dottedEffect
            trackPaint.strokeWidth = 2.2f * density * s
            canvas.drawOval(rectHr, trackPaint)
            canvas.drawOval(rectSec, trackPaint)
            canvas.drawOval(rectMin, trackPaint)
            trackPaint.pathEffect = null
        } else {
            trackPaint.pathEffect = null
            trackPaint.strokeWidth = hrStroke
            canvas.drawOval(rectHr, trackPaint)
            trackPaint.strokeWidth = secStroke
            canvas.drawOval(rectSec, trackPaint)
            trackPaint.strokeWidth = minStroke
            canvas.drawOval(rectMin, trackPaint)
        }

        // All three rings sweep clockwise from 12 o'clock (-90 deg)
        val hrSweep = ((elapsedMs % 86_400_000L) / 86_400_000f) * 360f
        val minSweep = ((elapsedMs % 3_600_000L) / 3_600_000f) * 360f
        val secSweep = ((elapsedMs % 60_000L) / 60_000f) * 360f

        hrArcPaint.strokeWidth = hrStroke
        secArcPaint.strokeWidth = secStroke
        minArcPaint.strokeWidth = minStroke

        if (elapsedMs > 0L) {
            if (hrSweep > 0.2f) canvas.drawArc(rectHr, -90f, hrSweep, false, hrArcPaint)
            else if (elapsedMs >= 86_400_000L) canvas.drawArc(rectHr, -90f, 360f, false, hrArcPaint)

            if (secSweep > 0.2f) canvas.drawArc(rectSec, -90f, secSweep, false, secArcPaint)
            else canvas.drawArc(rectSec, -90f, 360f, false, secArcPaint)

            if (minSweep > 0.2f) canvas.drawArc(rectMin, -90f, minSweep, false, minArcPaint)
            else if (elapsedMs >= 3_600_000L) canvas.drawArc(rectMin, -90f, 360f, false, minArcPaint)
        }

        // Scaled digital readout inside inner ring
        hrNumPaint.textSize = 48f * density * s
        unitBigPaint.textSize = 18f * density * s
        subNumPaint.textSize = 23f * density * s
        subUnitPaint.textSize = 13f * density * s
        statusPaint.textSize = 11f * density * s

        val totalSec = elapsedMs / 1000L
        val hours = totalSec / 3600L
        val mins = (totalSec % 3600L) / 60L
        val secs = totalSec % 60L

        val hrStr = hours.toString()
        val hrUnit = " hr"
        val hrW = hrNumPaint.measureText(hrStr)
        val hrUnitW = unitBigPaint.measureText(hrUnit)
        val hrStartX = cx - (hrW + hrUnitW) / 2f
        val hrBaseline = cy + 2f * density * s
        canvas.drawText(hrStr, hrStartX, hrBaseline, hrNumPaint)
        canvas.drawText(hrUnit, hrStartX + hrW, hrBaseline, unitBigPaint)

        val mStr = String.format("%02d", mins)
        val mUnit = " min  "
        val sStr = String.format("%02d", secs)
        val sUnit = " sec"
        val subTotalW = subNumPaint.measureText(mStr) + subUnitPaint.measureText(mUnit) +
            subNumPaint.measureText(sStr) + subUnitPaint.measureText(sUnit)
        var sx = cx - subTotalW / 2f
        val subBaseline = cy + 34f * density * s
        canvas.drawText(mStr, sx, subBaseline, subNumPaint); sx += subNumPaint.measureText(mStr)
        canvas.drawText(mUnit, sx, subBaseline, subUnitPaint); sx += subUnitPaint.measureText(mUnit)
        canvas.drawText(sStr, sx, subBaseline, subNumPaint); sx += subNumPaint.measureText(sStr)
        canvas.drawText(sUnit, sx, subBaseline, subUnitPaint)

        statusPaint.color = when (currentStatus) {
            ShiftStatus.PAUSED -> ContextCompat.getColor(context, R.color.wl_ring_min)
            ShiftStatus.RUNNING -> ContextCompat.getColor(context, R.color.wl_text_primary)
            ShiftStatus.COMPLETED -> ContextCompat.getColor(context, R.color.wl_accent_blue)
            null -> ContextCompat.getColor(context, R.color.wl_text_secondary)
        }
        canvas.drawText(statusText, cx, cy + 56f * density * s, statusPaint)
    }
}
