package com.worklog.tracker.util

import android.text.SpannableStringBuilder
import android.text.Spanned
import android.text.style.RelativeSizeSpan
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.YearMonth
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.temporal.TemporalAdjusters
import java.util.Locale
import kotlin.math.abs

object TimeFormatters {
    private val zone: ZoneId get() = ZoneId.systemDefault()
    private val clockFmt = DateTimeFormatter.ofPattern("h:mm a", Locale.US)
    private val clockSecFmt = DateTimeFormatter.ofPattern("hh:mm:ss a", Locale.US)
    private val dateHeaderFmt = DateTimeFormatter.ofPattern("EEE, MMM d", Locale.US)
    private val dateHeaderYearFmt = DateTimeFormatter.ofPattern("EEE, MMM d - yyyy", Locale.US)
    private val fullDateFmt = DateTimeFormatter.ofPattern("EEE, MMM d, yyyy", Locale.US)
    private val isoDateFmt = DateTimeFormatter.ofPattern("yyyy-MM-dd", Locale.US)
    private val monthYearFmt = DateTimeFormatter.ofPattern("MMMM yyyy", Locale.US)
    private val weekEdgeFmt = DateTimeFormatter.ofPattern("MMMM d", Locale.US)
    private val shortDayFmt = DateTimeFormatter.ofPattern("d MMM", Locale.US)
    private val shortDayYrFmt = DateTimeFormatter.ofPattern("d MMM yy", Locale.US)
    private val shortMonthFmt = DateTimeFormatter.ofPattern("MMM yy", Locale.US)

    fun toLocalDate(ms: Long): LocalDate = Instant.ofEpochMilli(ms).atZone(zone).toLocalDate()

    fun startOfDayMs(date: LocalDate): Long = date.atStartOfDay(zone).toInstant().toEpochMilli()

    fun startOfWeekMonday(date: LocalDate): LocalDate =
        date.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))

    fun formatClock(ms: Long): String =
        Instant.ofEpochMilli(ms).atZone(zone).toLocalTime().format(clockFmt)

    fun formatClockWithSeconds(ms: Long): String =
        Instant.ofEpochMilli(ms).atZone(zone).toLocalTime().format(clockSecFmt)

    fun formatLocalTime(hour: Int, minute: Int): String =
        LocalTime.of(hour, minute).format(clockFmt)

    // Shows "- yyyy" for past/other years (matches History recording), omits year for current year.
    fun formatDateHeader(ms: Long): String {
        val d = toLocalDate(ms)
        val currentYear = LocalDate.now(zone).year
        return if (d.year == currentYear) d.format(dateHeaderFmt) else d.format(dateHeaderYearFmt)
    }

    fun formatShortDate(date: LocalDate): String = date.format(shortDayFmt)

    fun formatShortDateYear(date: LocalDate): String = date.format(shortDayYrFmt)

    fun formatShortMonthYear(ym: YearMonth): String = ym.atDay(1).format(shortMonthFmt)

    fun formatFullDate(date: LocalDate): String = date.format(fullDateFmt)

    fun formatIsoDate(ms: Long): String = toLocalDate(ms).format(isoDateFmt)

    fun formatMonthYear(ym: YearMonth): String = ym.atDay(1).format(monthYearFmt)

    fun formatWeekRange(monday: LocalDate): String {
        val sunday = monday.plusDays(6)
        return "${monday.format(weekEdgeFmt)} - ${sunday.format(weekEdgeFmt)}"
    }

    fun formatHrMinPlain(ms: Long): String {
        val totalMin = (ms / 60_000L).coerceAtLeast(0L)
        val h = totalMin / 60
        val m = totalMin % 60
        return "${h} hr ${m} min"
    }

    fun formatDurationCompact(ms: Long): String {
        val safe = ms.coerceAtLeast(0L)
        val totalSec = safe / 1000L
        val h = totalSec / 3600L
        val m = (totalSec % 3600L) / 60L
        val s = totalSec % 60L
        return when {
            h > 0L -> "${h}h ${m}m"
            m > 0L -> "${m}m"
            s > 0L -> "${s}s"
            else -> "0m"
        }
    }

    fun formatHrMinLines(ms: Long): String {
        val totalMin = (ms / 60_000L).coerceAtLeast(0L)
        val h = totalMin / 60
        val m = totalMin % 60
        return "${h} hr\n${m} min"
    }

    fun formatStyledHrMin(ms: Long): CharSequence {
        val totalMin = (ms / 60_000L).coerceAtLeast(0L)
        val h = totalMin / 60
        val m = totalMin % 60
        val sb = SpannableStringBuilder()
        sb.append(h.toString())
        val u1 = sb.length
        sb.append(" hr  ")
        sb.setSpan(RelativeSizeSpan(0.58f), u1, sb.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        sb.append(m.toString())
        val u2 = sb.length
        sb.append(" min")
        sb.setSpan(RelativeSizeSpan(0.58f), u2, sb.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        return sb
    }

    fun formatHms(ms: Long): String {
        val totalSec = (ms / 1000L).coerceAtLeast(0L)
        val h = totalSec / 3600
        val m = (totalSec % 3600) / 60
        val s = totalSec % 60
        return String.format(Locale.US, "%02d:%02d:%02d", h, m, s)
    }

    fun formatBubbleCompact(ms: Long): String {
        val totalSec = (ms / 1000L).coerceAtLeast(0L)
        val h = totalSec / 3600
        val m = (totalSec % 3600) / 60
        val s = totalSec % 60
        return if (h > 0) {
            String.format(Locale.US, "%d:%02d", h, m)
        } else {
            String.format(Locale.US, "%02d:%02d", m, s)
        }
    }

    // Trims trailing zeros (e.g. 0.00 -> "0 INR", 51.90 -> "51.9 INR", 24.28 -> "24.28 INR").
    fun formatIncome(amount: Double, currency: String): String {
        val rounded = String.format(Locale.US, "%.2f", if (abs(amount) < 0.005) 0.0 else amount)
        val trimmed = if (rounded.contains('.')) {
            rounded.trimEnd('0').trimEnd('.')
        } else {
            rounded
        }
        return "$trimmed $currency"
    }

    fun formatIncomeShort(amount: Double, currency: String): String {
        val safe = if (abs(amount) < 0.005) 0.0 else amount
        val numStr = when {
            safe >= 100_000.0 -> String.format(Locale.US, "%.0fk", safe / 1000.0)
            safe >= 1_000.0 -> {
                val k = String.format(Locale.US, "%.1f", safe / 1000.0).trimEnd('0').trimEnd('.')
                "${k}k"
            }
            safe >= 10.0 -> String.format(Locale.US, "%.0f", safe)
            else -> String.format(Locale.US, "%.1f", safe).trimEnd('0').trimEnd('.')
        }
        return "$numStr\n$currency"
    }

    fun formatBreakDurationPlain(ms: Long): String {
        val totalSec = (ms / 1000L).coerceAtLeast(0L)
        val h = totalSec / 3600L
        val m = (totalSec % 3600L) / 60L
        val s = totalSec % 60L
        return when {
            h > 0L -> "$h hr $m min $s sec Break"
            m > 0L -> "$m min $s sec Break"
            else -> "$s sec Break"
        }
    }

    fun formatBreakDurationStyled(ms: Long): CharSequence {
        val totalSec = (ms / 1000L).coerceAtLeast(0L)
        val h = totalSec / 3600L
        val m = (totalSec % 3600L) / 60L
        val s = totalSec % 60L
        val sb = SpannableStringBuilder()
        fun appendPart(num: Long, unit: String) {
            sb.append(num.toString())
            val start = sb.length
            sb.append(unit)
            sb.setSpan(RelativeSizeSpan(0.76f), start, sb.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        }
        if (h > 0L) {
            appendPart(h, "hr ")
            appendPart(m, "min ")
            appendPart(s, "sec ")
        } else if (m > 0L) {
            appendPart(m, "min ")
            appendPart(s, "sec ")
        } else {
            appendPart(s, "sec ")
        }
        sb.append("Break")
        return sb
    }

    fun dayLetter(date: LocalDate): String = when (date.dayOfWeek) {
        DayOfWeek.MONDAY -> "M"
        DayOfWeek.TUESDAY -> "T"
        DayOfWeek.WEDNESDAY -> "W"
        DayOfWeek.THURSDAY -> "T"
        DayOfWeek.FRIDAY -> "F"
        DayOfWeek.SATURDAY -> "S"
        DayOfWeek.SUNDAY -> "S"
    }

    fun dayShortName(date: LocalDate): String = when (date.dayOfWeek) {
        DayOfWeek.MONDAY -> "Mon"
        DayOfWeek.TUESDAY -> "Tue"
        DayOfWeek.WEDNESDAY -> "Wed"
        DayOfWeek.THURSDAY -> "Thu"
        DayOfWeek.FRIDAY -> "Fri"
        DayOfWeek.SATURDAY -> "Sat"
        DayOfWeek.SUNDAY -> "Sun"
    }

    fun formatRepeatMask(mask: Int, oneTimeEpochDay: Long?): String {
        if (mask == 0) {
            val d = oneTimeEpochDay?.let { LocalDate.ofEpochDay(it) }
            return if (d != null) "Once • ${formatShortDate(d)}" else "One-time"
        }
        if (mask == 0b1111111) return "Every day"
        if (mask == 0b0011111) return "Weekdays"
        val names = listOf("Mon", "Tue", "Wed", "Thu", "Fri", "Sat", "Sun")
        val selected = names.filterIndexed { idx, _ -> (mask and (1 shl idx)) != 0 }
        return selected.joinToString(", ")
    }
}
