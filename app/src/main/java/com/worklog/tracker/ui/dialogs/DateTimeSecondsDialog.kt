package com.worklog.tracker.ui.dialogs

import android.app.Dialog
import android.content.Context
import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.os.Build
import android.util.TypedValue
import android.view.Gravity
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.view.Window
import android.widget.ImageButton
import android.widget.LinearLayout
import android.widget.NumberPicker
import android.widget.TextView
import androidx.core.content.ContextCompat
import com.worklog.tracker.R
import com.worklog.tracker.util.TimeFormatters
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.YearMonth
import java.time.ZoneId
import java.util.Locale

object DateTimeSecondsDialog {

    fun show(
        context: Context,
        initialMs: Long,
        minMs: Long? = null,
        maxMs: Long? = null,
        onPicked: (Long) -> Unit
    ) {
        val zone = ZoneId.systemDefault()
        val initialDt = Instant.ofEpochMilli(initialMs).atZone(zone).toLocalDateTime()
        var selectedDate: LocalDate = initialDt.toLocalDate()
        var displayedMonth: YearMonth = YearMonth.from(selectedDate)

        val dialog = Dialog(context)
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE)
        val view = LayoutInflater.from(context).inflate(R.layout.dialog_date_time_seconds, null)
        dialog.setContentView(view)
        dialog.window?.apply {
            setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
            val widthPx = (context.resources.displayMetrics.widthPixels * 0.90f).toInt()
                .coerceAtMost((360 * context.resources.displayMetrics.density).toInt())
            setLayout(widthPx, ViewGroup.LayoutParams.WRAP_CONTENT)
        }

        val btnPrev = view.findViewById<ImageButton>(R.id.btn_cal_prev)
        val btnNext = view.findViewById<ImageButton>(R.id.btn_cal_next)
        val tvMonth = view.findViewById<TextView>(R.id.tv_cal_month)
        val calGrid = view.findViewById<LinearLayout>(R.id.cal_grid_container)
        val npHour = view.findViewById<NumberPicker>(R.id.np_hour)
        val npMin = view.findViewById<NumberPicker>(R.id.np_minute)
        val npSec = view.findViewById<NumberPicker>(R.id.np_second)
        val tvError = view.findViewById<TextView>(R.id.tv_picker_error)
        val btnCancel = view.findViewById<TextView>(R.id.btn_picker_cancel)
        val btnOk = view.findViewById<TextView>(R.id.btn_picker_ok)

        val density = context.resources.displayMetrics.density
        val textPrimary = ContextCompat.getColor(context, R.color.wl_text_primary)
        val calSelectedText = ContextCompat.getColor(context, R.color.wl_cal_selected_text)
        val today = LocalDate.now(zone)

        fun setupWheel(picker: NumberPicker, min: Int, max: Int, value: Int) {
            picker.minValue = min
            picker.maxValue = max
            picker.value = value.coerceIn(min, max)
            picker.wrapSelectorWheel = true
            picker.descendantFocusability = NumberPicker.FOCUS_BLOCK_DESCENDANTS
            picker.setFormatter { v -> String.format(Locale.US, "%02d", v) }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                picker.textColor = textPrimary
                picker.textSize = 18f * density
                picker.selectionDividerHeight = (1f * density).toInt().coerceAtLeast(1)
            }
            picker.setOnValueChangedListener { _, _, _ ->
                tvError.visibility = View.GONE
            }
        }

        setupWheel(npHour, 0, 23, initialDt.hour)
        setupWheel(npMin, 0, 59, initialDt.minute)
        setupWheel(npSec, 0, 59, initialDt.second)

        fun renderCalendar() {
            tvMonth.text = TimeFormatters.formatMonthYear(displayedMonth)
            calGrid.removeAllViews()

            val firstOfMonth = displayedMonth.atDay(1)
            // Sunday = 0 .. Saturday = 6
            val startCol = firstOfMonth.dayOfWeek.value % 7
            val daysInMonth = displayedMonth.lengthOfMonth()
            val totalCells = startCol + daysInMonth
            val rows = ((totalCells + 6) / 7).coerceAtLeast(5)
            val cellH = (36 * density).toInt()
            val badgeSize = (32 * density).toInt()

            for (r in 0 until rows) {
                val row = LinearLayout(context).apply {
                    layoutParams = LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.MATCH_PARENT,
                        cellH
                    )
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                }
                for (c in 0 until 7) {
                    val idx = r * 7 + c
                    val dayNum = idx - startCol + 1
                    val cell = LinearLayout(context).apply {
                        layoutParams = LinearLayout.LayoutParams(0, cellH, 1f)
                        gravity = Gravity.CENTER
                    }
                    if (dayNum in 1..daysInMonth) {
                        val date = displayedMonth.atDay(dayNum)
                        val isSelected = date == selectedDate
                        val isToday = date == today
                        val badge = TextView(context).apply {
                            layoutParams = LinearLayout.LayoutParams(badgeSize, badgeSize)
                            gravity = Gravity.CENTER
                            text = dayNum.toString()
                            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13.5f)
                            when {
                                isSelected -> {
                                    setBackgroundResource(R.drawable.bg_calendar_day_selected)
                                    setTextColor(calSelectedText)
                                }
                                isToday -> {
                                    setBackgroundResource(R.drawable.bg_calendar_day_today)
                                    setTextColor(textPrimary)
                                }
                                else -> {
                                    background = null
                                    setTextColor(textPrimary)
                                }
                            }
                            setOnClickListener {
                                selectedDate = date
                                tvError.visibility = View.GONE
                                renderCalendar()
                            }
                        }
                        cell.addView(badge)
                    }
                    row.addView(cell)
                }
                calGrid.addView(row)
            }
        }

        btnPrev.setOnClickListener {
            displayedMonth = displayedMonth.minusMonths(1)
            renderCalendar()
        }
        btnNext.setOnClickListener {
            displayedMonth = displayedMonth.plusMonths(1)
            renderCalendar()
        }
        btnCancel.setOnClickListener { dialog.dismiss() }
        btnOk.setOnClickListener {
            val pickedDt = LocalDateTime.of(
                selectedDate,
                LocalTime.of(npHour.value, npMin.value, npSec.value)
            )
            val pickedMs = pickedDt.atZone(zone).toInstant().toEpochMilli()
            if (minMs != null && pickedMs < minMs) {
                tvError.text = "Cannot be earlier than ${TimeFormatters.formatDateHeader(minMs)}, ${TimeFormatters.formatClockWithSeconds(minMs)}"
                tvError.visibility = View.VISIBLE
                return@setOnClickListener
            }
            if (maxMs != null && pickedMs > maxMs) {
                tvError.text = "Cannot be later than ${TimeFormatters.formatDateHeader(maxMs)}, ${TimeFormatters.formatClockWithSeconds(maxMs)}"
                tvError.visibility = View.VISIBLE
                return@setOnClickListener
            }
            dialog.dismiss()
            onPicked(pickedMs)
        }

        renderCalendar()
        dialog.show()
    }
}
