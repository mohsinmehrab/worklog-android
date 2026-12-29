package com.worklog.tracker.ui.views

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.util.AttributeSet
import android.view.View
import androidx.core.content.ContextCompat
import com.worklog.tracker.R
import kotlin.math.PI
import kotlin.math.sin

class TimelineConnectorView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : View(context, attrs, defStyleAttr) {

    private val density = resources.displayMetrics.density

    private val linePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 1.6f * density
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
        color = ContextCompat.getColor(context, R.color.wl_timeline_line)
    }
    private val wavePath = Path()

    var isBreakWave: Boolean = false
        set(value) {
            if (field != value) {
                field = value
                invalidate()
            }
        }

    var isMuted: Boolean = false
        set(value) {
            if (field != value) {
                field = value
                linePaint.color = ContextCompat.getColor(
                    context,
                    if (value) R.color.wl_text_muted else R.color.wl_timeline_line
                )
                invalidate()
            }
        }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val cx = width / 2f
        val h = height.toFloat()
        if (h <= 0f) return

        if (!isBreakWave) {
            canvas.drawLine(cx, 0f, cx, h, linePaint)
        } else {
            wavePath.reset()
            val amp = 3.6f * density
            val waveLen = 13f * density
            val step = 1.5f * density
            wavePath.moveTo(cx, 0f)
            var y = step
            while (y < h) {
                val x = cx + (sin((y / waveLen) * 2.0 * PI) * amp).toFloat()
                wavePath.lineTo(x, y)
                y += step
            }
            wavePath.lineTo(cx, h)
            canvas.drawPath(wavePath, linePaint)
        }
    }
}
