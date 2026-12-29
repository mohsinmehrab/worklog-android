package com.worklog.tracker.ui.views

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.util.AttributeSet
import android.view.View
import androidx.core.content.ContextCompat
import com.worklog.tracker.R
import com.worklog.tracker.data.ShiftStatus
import com.worklog.tracker.util.TimeFormatters
import kotlin.math.min

class FloatingBubbleRingView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : View(context, attrs, defStyleAttr) {

    private val density = resources.displayMetrics.density
    private val sp = resources.displayMetrics.scaledDensity

    private val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = ContextCompat.getColor(context, R.color.wl_popup_bg)
    }
    private val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 1f * density
        color = ContextCompat.getColor(context, R.color.wl_popup_border)
    }
    private val trackPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 3.5f * density
        color = ContextCompat.getColor(context, R.color.wl_ring_track)
    }
    private val arcPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 3.5f * density
        strokeCap = Paint.Cap.ROUND
        color = ContextCompat.getColor(context, R.color.wl_ring_sec)
    }
    private val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = ContextCompat.getColor(context, R.color.wl_text_primary)
        textSize = 11f * sp
        textAlign = Paint.Align.CENTER
        typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
    }
    private val subPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = ContextCompat.getColor(context, R.color.wl_text_secondary)
        textSize = 8f * sp
        textAlign = Paint.Align.CENTER
    }
    private val rect = RectF()
    private var elapsedMs = 0L
    private var status: ShiftStatus? = null

    fun setState(elapsedMs: Long, status: ShiftStatus?) {
        this.elapsedMs = elapsedMs.coerceAtLeast(0L)
        this.status = status
        invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val cx = width / 2f
        val cy = height / 2f
        val outerR = min(width, height) / 2f - 2f * density

        canvas.drawCircle(cx, cy, outerR, bgPaint)
        canvas.drawCircle(cx, cy, outerR, borderPaint)

        val ringR = outerR - 4.5f * density
        rect.set(cx - ringR, cy - ringR, cx + ringR, cy + ringR)
        canvas.drawOval(rect, trackPaint)

        arcPaint.color = when (status) {
            ShiftStatus.RUNNING -> customSecColor ?: ContextCompat.getColor(context, R.color.wl_ring_sec)
            ShiftStatus.PAUSED -> customMinColor ?: ContextCompat.getColor(context, R.color.wl_ring_min)
            else -> ContextCompat.getColor(context, R.color.wl_status_idle)
        }
        val sweep = if (status != null) ((elapsedMs % 60_000L) / 60_000f) * 360f else 0f
        if (sweep > 0.5f) canvas.drawArc(rect, -90f, sweep, false, arcPaint)
        else if (status == ShiftStatus.RUNNING) canvas.drawArc(rect, -90f, 360f, false, arcPaint)

        if (status == null) {
            canvas.drawText("WL", cx, cy + 4f * density, textPaint)
        } else {
            val main = TimeFormatters.formatBubbleCompact(elapsedMs)
            val label = if (status == ShiftStatus.PAUSED) "BRK" else if (elapsedMs >= 3_600_000L) "HM" else "MS"
            canvas.drawText(main, cx, cy + 2f * density, textPaint)
            canvas.drawText(label, cx, cy + 12f * density, subPaint)
        }
    }

    // WORKLOG_BUBBLE_COLORS
    private var customSecColor: Int? = null
    private var customMinColor: Int? = null
    private var customHrColor: Int? = null

    fun setRingColors(secColor: Int, minColor: Int, hrColor: Int) {
        customSecColor = secColor
        customMinColor = minColor
        customHrColor = hrColor
        invalidate()
    }
}
