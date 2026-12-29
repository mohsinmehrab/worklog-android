package com.worklog.tracker.ui.views

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.util.AttributeSet
import android.view.View
import androidx.core.content.ContextCompat
import com.worklog.tracker.R
import kotlin.math.min

class MiniShiftRingView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : View(context, attrs, defStyleAttr) {

    private val density = resources.displayMetrics.density
    private val sp = resources.displayMetrics.scaledDensity

    private val trackPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 3f * density
        color = ContextCompat.getColor(context, R.color.wl_ring_track)
    }
    private val arcPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 3f * density
        strokeCap = Paint.Cap.ROUND
        color = ContextCompat.getColor(context, R.color.wl_text_primary)
    }
    private val topTextPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = ContextCompat.getColor(context, R.color.wl_text_primary)
        textSize = 11.5f * sp
        textAlign = Paint.Align.CENTER
    }
    private val bottomTextPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = ContextCompat.getColor(context, R.color.wl_text_primary)
        textSize = 11f * sp
        textAlign = Paint.Align.CENTER
    }
    private val rect = RectF()
    private var durationMs = 0L

    fun setDuration(ms: Long, ongoing: Boolean = false) {
        durationMs = ms.coerceAtLeast(0L)
        arcPaint.color = ContextCompat.getColor(
            context,
            if (ongoing) R.color.wl_ring_sec else R.color.wl_text_primary
        )
        invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val cx = width / 2f
        val cy = height / 2f
        val r = min(width, height) / 2f - 4f * density
        rect.set(cx - r, cy - r, cx + r, cy + r)

        canvas.drawOval(rect, trackPaint)
        // Progress relative to an 24-hour day capped cleanly at 360 deg (minimum visible sliver when > 0)
        val frac = (durationMs / (24f * 3_600_000f)).coerceIn(0f, 1f)
        val sweep = if (durationMs > 0L && frac < 0.04f) 14f else frac * 360f
        if (sweep > 0f) canvas.drawArc(rect, -90f, sweep, false, arcPaint)

        val totalMin = durationMs / 60_000L
        val h = totalMin / 60L
        val m = totalMin % 60L
        canvas.drawText("$h hr", cx, cy - 2f * density, topTextPaint)
        canvas.drawText("$m min", cx, cy + 12f * density, bottomTextPaint)
    }
}
