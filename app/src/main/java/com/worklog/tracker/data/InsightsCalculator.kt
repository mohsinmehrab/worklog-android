package com.worklog.tracker.data

import com.worklog.tracker.util.TimeFormatters
import java.time.Instant
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

enum class InsightPeriod(val prefKey: String, val menuLabel: String) {
    TODAY_SO_FAR("TODAY", "Today so far"),
    THIS_WEEK_SO_FAR("WEEK", "This week so far"),
    THIS_MONTH_SO_FAR("MONTH", "This month so far"),
    LAST_WEEK("LAST_WEEK", "Last week"),
    LAST_MONTH("LAST_MONTH", "Last month");

    companion object {
        fun fromPref(key: String): InsightPeriod =
            entries.firstOrNull { it.prefKey == key } ?: THIS_WEEK_SO_FAR
    }
}

data class DeltaInfo(
    val direction: Int, // 1 = up, -1 = down, 0 = flat
    val label: String,  // e.g. "18%", "New", "0%"
    val isNew: Boolean
)

data class MetricSeries(
    val title: String,
    val curTotal: Double,
    val prevSoFarTotal: Double,
    val prevFullTotal: Double,
    val curPoints: List<Float>,
    val prevPoints: List<Float>,
    val cutoffIndex: Int,
    val xLabels: List<Pair<Int, String>>,
    val delta: DeltaInfo
)

data class InsightsSnapshot(
    val period: InsightPeriod,
    val periodTitle: String,
    val compareSubtitle: String,
    val legendCur: String,
    val legendPrev: String,
    val currency: String,
    val work: MetricSeries,
    val income: MetricSeries,
    val avgIncome: MetricSeries,
    val breakTime: MetricSeries,
    val breakCount: MetricSeries,
    val breakCost: MetricSeries,
    val avgBreakMs: Long,
    val prevAvgBreakMs: Long,
    val avgIncomePerShift: Double,
    val effectiveHourlyRate: Double,
    val potentialIncome: Double,
    val prevPotentialIncome: Double,
    val shiftCount: Int,
    val workSharePct: Int,
    val breakSharePct: Int,
    val prevBreakSharePct: Int,
    val earnedSharePct: Int,
    val breakCostSharePct: Int,
    val prevEarnedSharePct: Int
)

object InsightsCalculator {

    fun computeDelta(current: Double, previous: Double): DeltaInfo {
        if (current <= 0.0001 && previous <= 0.0001) {
            return DeltaInfo(0, "0%", false)
        }
        if (previous <= 0.0001 && current > 0.0001) {
            return DeltaInfo(1, "New", true)
        }
        val diff = current - previous
        val pct = ((abs(diff) / previous) * 100.0).roundToInt()
        return when {
            pct == 0 -> DeltaInfo(0, "0%", false)
            diff > 0.0 -> DeltaInfo(1, "$pct%", false)
            else -> DeltaInfo(-1, "$pct%", false)
        }
    }

    fun calculate(
        shifts: List<Shift>,
        allBreaks: List<ShiftBreak>,
        period: InsightPeriod,
        currency: String,
        nowMs: Long = System.currentTimeMillis()
    ): InsightsSnapshot {
        val zone = ZoneId.systemDefault()
        val today = Instant.ofEpochMilli(nowMs).atZone(zone).toLocalDate()
        val breaksByShift = allBreaks.groupBy { it.shiftId }

        return when (period) {
            InsightPeriod.TODAY_SO_FAR -> buildTodaySnapshot(shifts, breaksByShift, today, currency, nowMs, zone)
            InsightPeriod.THIS_WEEK_SO_FAR -> buildWeekSnapshot(shifts, breaksByShift, today, currency, nowMs, isCurrentWeek = true)
            InsightPeriod.LAST_WEEK -> buildWeekSnapshot(shifts, breaksByShift, today, currency, nowMs, isCurrentWeek = false)
            InsightPeriod.THIS_MONTH_SO_FAR -> buildMonthSnapshot(shifts, breaksByShift, today, currency, nowMs, isCurrentMonth = true)
            InsightPeriod.LAST_MONTH -> buildMonthSnapshot(shifts, breaksByShift, today, currency, nowMs, isCurrentMonth = false)
        }
    }

    private fun overlapMs(aStart: Long, aEnd: Long, bStart: Long, bEnd: Long): Long {
        val s = maxOf(aStart, bStart)
        val e = minOf(aEnd, bEnd)
        return (e - s).coerceAtLeast(0L)
    }

    private fun buildTodaySnapshot(
        shifts: List<Shift>,
        breaksByShift: Map<Long, List<ShiftBreak>>,
        today: LocalDate,
        currency: String,
        nowMs: Long,
        zone: ZoneId
    ): InsightsSnapshot {
        val curDayStart = TimeFormatters.startOfDayMs(today)
        val curHour = Instant.ofEpochMilli(nowMs).atZone(zone).hour.coerceIn(0, 23)
        val sameDayLastWeek = today.minusDays(7)
        val prevDayStart = TimeFormatters.startOfDayMs(sameDayLastWeek)
        val elapsedTodayMs = (nowMs - curDayStart).coerceIn(0L, 86_400_000L)
        val prevCutoffMs = prevDayStart + elapsedTodayMs

        val curWork = DoubleArray(24)
        val curInc = DoubleArray(24)
        val curShiftHits = IntArray(24)
        val curBrk = DoubleArray(24)
        val curBrkCnt = DoubleArray(24)
        val curBrkCost = DoubleArray(24)

        val prevWork = DoubleArray(24)
        val prevInc = DoubleArray(24)
        val prevShiftHits = IntArray(24)
        val prevBrk = DoubleArray(24)
        val prevBrkCnt = DoubleArray(24)
        val prevBrkCost = DoubleArray(24)

        var prevWorkSoFar = 0.0
        var prevIncSoFar = 0.0
        var prevBrkSoFar = 0.0
        var prevBrkCntSoFar = 0
        var prevBrkCostSoFar = 0.0

        val curShiftIds = mutableSetOf<Long>()
        val prevShiftIdsSoFar = mutableSetOf<Long>()
        val prevShiftIdsFull = mutableSetOf<Long>()

        for (s in shifts) {
            val sEnd = if (s.status == ShiftStatus.COMPLETED && s.endTimeMs != null) s.endTimeMs else nowMs
            val sBreaks = breaksByShift[s.id].orEmpty()

            // Today hourly overlap
            val todayEnd = curDayStart + 86_400_000L
            if (sEnd > curDayStart && s.startTimeMs < todayEnd) {
                var touchedToday = false
                for (h in 0..curHour) {
                    val hStart = curDayStart + h * 3_600_000L
                    val hEnd = minOf(hStart + 3_600_000L, nowMs)
                    if (hEnd <= hStart) continue
                    val span = overlapMs(s.startTimeMs, sEnd, hStart, hEnd)
                    if (span <= 0L) continue
                    touchedToday = true
                    var brkOv = 0L
                    for (b in sBreaks) {
                        val bEnd = b.endTimeMs ?: nowMs
                        brkOv += overlapMs(b.startTimeMs, bEnd, hStart, hEnd)
                        if (b.startTimeMs in hStart until hEnd) {
                            curBrkCnt[h] += 1.0
                        }
                    }
                    val active = (span - brkOv).coerceAtLeast(0L)
                    curWork[h] += active.toDouble()
                    curInc[h] += (active / 3_600_000.0) * s.hourlyRateSnapshot
                    curShiftHits[h] += 1
                    curBrk[h] += brkOv.toDouble()
                    curBrkCost[h] += (brkOv / 3_600_000.0) * s.hourlyRateSnapshot
                }
                if (touchedToday) curShiftIds.add(s.id)
            }

            // Same day last week hourly overlap
            val prevEnd = prevDayStart + 86_400_000L
            if (sEnd > prevDayStart && s.startTimeMs < prevEnd) {
                prevShiftIdsFull.add(s.id)
                var touchedPrevSoFar = false
                for (h in 0..23) {
                    val hStart = prevDayStart + h * 3_600_000L
                    val hEnd = hStart + 3_600_000L
                    val span = overlapMs(s.startTimeMs, sEnd, hStart, hEnd)
                    if (span <= 0L) continue
                    var brkOv = 0L
                    for (b in sBreaks) {
                        val bEnd = b.endTimeMs ?: nowMs
                        brkOv += overlapMs(b.startTimeMs, bEnd, hStart, hEnd)
                        if (b.startTimeMs in hStart until hEnd) {
                            prevBrkCnt[h] += 1.0
                            if (b.startTimeMs < prevCutoffMs) prevBrkCntSoFar += 1
                        }
                    }
                    val active = (span - brkOv).coerceAtLeast(0L)
                    prevWork[h] += active.toDouble()
                    prevInc[h] += (active / 3_600_000.0) * s.hourlyRateSnapshot
                    prevShiftHits[h] += 1
                    prevBrk[h] += brkOv.toDouble()
                    prevBrkCost[h] += (brkOv / 3_600_000.0) * s.hourlyRateSnapshot

                    if (hEnd <= prevCutoffMs) {
                        touchedPrevSoFar = true
                        prevWorkSoFar += active.toDouble()
                        prevIncSoFar += (active / 3_600_000.0) * s.hourlyRateSnapshot
                        prevBrkSoFar += brkOv.toDouble()
                        prevBrkCostSoFar += (brkOv / 3_600_000.0) * s.hourlyRateSnapshot
                    } else if (hStart < prevCutoffMs) {
                        val partSpan = overlapMs(s.startTimeMs, sEnd, hStart, prevCutoffMs)
                        if (partSpan > 0L) {
                            touchedPrevSoFar = true
                            var partBrk = 0L
                            for (b in sBreaks) {
                                partBrk += overlapMs(b.startTimeMs, b.endTimeMs ?: nowMs, hStart, prevCutoffMs)
                            }
                            val partAct = (partSpan - partBrk).coerceAtLeast(0L)
                            prevWorkSoFar += partAct.toDouble()
                            prevIncSoFar += (partAct / 3_600_000.0) * s.hourlyRateSnapshot
                            prevBrkSoFar += partBrk.toDouble()
                            prevBrkCostSoFar += (partBrk / 3_600_000.0) * s.hourlyRateSnapshot
                        }
                    }
                }
                if (touchedPrevSoFar) prevShiftIdsSoFar.add(s.id)
            }
        }

        val curAvgIncPts = DoubleArray(24) { h ->
            if (curShiftHits[h] > 0) curInc[h] / curShiftHits[h] else 0.0
        }
        val prevAvgIncPts = DoubleArray(24) { h ->
            if (prevShiftHits[h] > 0) prevInc[h] / prevShiftHits[h] else 0.0
        }

        val curIncTotal = curInc.sum()
        val curAvgIncTotal = if (curShiftIds.isNotEmpty()) curIncTotal / curShiftIds.size else 0.0
        val prevAvgIncSoFar = if (prevShiftIdsSoFar.isNotEmpty()) prevIncSoFar / prevShiftIdsSoFar.size else 0.0
        val prevAvgIncFull = if (prevShiftIdsFull.isNotEmpty()) prevInc.sum() / prevShiftIdsFull.size else 0.0

        val labels = listOf(
            0 to "12am",
            4 to "4am",
            8 to "8am",
            12 to "12pm",
            16 to "4pm",
            20 to "8pm"
        )
        return packageSnapshot(
            period = InsightPeriod.TODAY_SO_FAR,
            periodTitle = "Today so far • ${TimeFormatters.formatShortDateYear(today)}",
            compareSubtitle = "Compared against: ${TimeFormatters.formatShortDateYear(sameDayLastWeek)}",
            legendCur = "Today",
            legendPrev = "Same day last week",
            currency = currency,
            cutoffIndex = curHour,
            xLabels = labels,
            curWork = curWork,
            prevWork = prevWork,
            prevWorkSoFar = prevWorkSoFar,
            curInc = curInc,
            prevInc = prevInc,
            prevIncSoFar = prevIncSoFar,
            avgIncomeTitle = "Avg. income / shift",
            curAvgIncTotal = curAvgIncTotal,
            prevAvgIncSoFar = prevAvgIncSoFar,
            prevAvgIncFull = prevAvgIncFull,
            curAvgIncPts = curAvgIncPts,
            prevAvgIncPts = prevAvgIncPts,
            curBrk = curBrk,
            prevBrk = prevBrk,
            prevBrkSoFar = prevBrkSoFar,
            curBrkCnt = curBrkCnt,
            prevBrkCnt = prevBrkCnt,
            prevBrkCntSoFar = prevBrkCntSoFar.toDouble(),
            curBrkCost = curBrkCost,
            prevBrkCost = prevBrkCost,
            prevBrkCostSoFar = prevBrkCostSoFar,
            curShiftCount = curShiftIds.size
        )
    }

    private fun buildWeekSnapshot(
        shifts: List<Shift>,
        breaksByShift: Map<Long, List<ShiftBreak>>,
        today: LocalDate,
        currency: String,
        nowMs: Long,
        isCurrentWeek: Boolean
    ): InsightsSnapshot {
        val thisMon = TimeFormatters.startOfWeekMonday(today)
        val curMon = if (isCurrentWeek) thisMon else thisMon.minusWeeks(1)
        val prevMon = curMon.minusWeeks(1)
        val cutoffIdx = if (isCurrentWeek) (today.dayOfWeek.value - 1).coerceIn(0, 6) else 6

        val curWork = DoubleArray(7)
        val curInc = DoubleArray(7)
        val curBrk = DoubleArray(7)
        val curBrkCnt = DoubleArray(7)
        val curBrkCost = DoubleArray(7)
        val curDayActive = BooleanArray(7)
        var curShiftCount = 0

        val prevWork = DoubleArray(7)
        val prevInc = DoubleArray(7)
        val prevBrk = DoubleArray(7)
        val prevBrkCnt = DoubleArray(7)
        val prevBrkCost = DoubleArray(7)
        val prevDayActive = BooleanArray(7)

        for (s in shifts) {
            val d = TimeFormatters.toLocalDate(s.startTimeMs)
            val sBreaks = breaksByShift[s.id].orEmpty()
            val w = s.workedMs(nowMs).toDouble()
            val inc = s.income(nowMs)
            val brkDur = if (sBreaks.isNotEmpty()) {
                sBreaks.sumOf { it.durationMs(nowMs) }.toDouble()
            } else {
                s.totalBreakMs(nowMs).toDouble()
            }
            val brkCnt = sBreaks.size.toDouble()
            val brkCost = (brkDur / 3_600_000.0) * s.hourlyRateSnapshot

            if (!d.isBefore(curMon) && d.isBefore(curMon.plusDays(7))) {
                val idx = (d.toEpochDay() - curMon.toEpochDay()).toInt()
                if (idx in 0..cutoffIdx) {
                    curWork[idx] += w
                    curInc[idx] += inc
                    curBrk[idx] += brkDur
                    curBrkCnt[idx] += brkCnt
                    curBrkCost[idx] += brkCost
                    curDayActive[idx] = true
                    curShiftCount += 1
                }
            }
            if (!d.isBefore(prevMon) && d.isBefore(prevMon.plusDays(7))) {
                val idx = (d.toEpochDay() - prevMon.toEpochDay()).toInt()
                if (idx in 0..6) {
                    prevWork[idx] += w
                    prevInc[idx] += inc
                    prevBrk[idx] += brkDur
                    prevBrkCnt[idx] += brkCnt
                    prevBrkCost[idx] += brkCost
                    prevDayActive[idx] = true
                }
            }
        }

        val curActiveDays = curDayActive.count { it }
        val prevActiveDaysSoFar = (0..cutoffIdx).count { prevDayActive[it] }
        val prevActiveDaysFull = prevDayActive.count { it }

        val curIncTotal = curInc.sum()
        val prevIncSoFar = (0..cutoffIdx).sumOf { prevInc[it] }
        val curAvgInc = if (curActiveDays > 0) curIncTotal / curActiveDays else 0.0
        val prevAvgIncSoFar = if (prevActiveDaysSoFar > 0) prevIncSoFar / prevActiveDaysSoFar else 0.0
        val prevAvgIncFull = if (prevActiveDaysFull > 0) prevInc.sum() / prevActiveDaysFull else 0.0

        val curEnd = curMon.plusDays(cutoffIdx.toLong())
        val prevEnd = prevMon.plusDays(cutoffIdx.toLong())
        val dayLabels = (0..6).map { i -> i to TimeFormatters.dayLetter(curMon.plusDays(i.toLong())) }

        val title = if (isCurrentWeek) {
            "This week so far • ${fmtRangeCompact(curMon, curEnd)}"
        } else {
            "Last week • ${fmtRangeCompact(curMon, curEnd)}"
        }
        return packageSnapshot(
            period = if (isCurrentWeek) InsightPeriod.THIS_WEEK_SO_FAR else InsightPeriod.LAST_WEEK,
            periodTitle = title,
            compareSubtitle = "Compared against: ${fmtRangeCompact(prevMon, prevEnd)}",
            legendCur = if (isCurrentWeek) "This week" else "Last week",
            legendPrev = if (isCurrentWeek) "Last week" else "Week before",
            currency = currency,
            cutoffIndex = cutoffIdx,
            xLabels = dayLabels,
            curWork = curWork,
            prevWork = prevWork,
            prevWorkSoFar = (0..cutoffIdx).sumOf { prevWork[it] },
            curInc = curInc,
            prevInc = prevInc,
            prevIncSoFar = prevIncSoFar,
            avgIncomeTitle = "Avg. income / day",
            curAvgIncTotal = curAvgInc,
            prevAvgIncSoFar = prevAvgIncSoFar,
            prevAvgIncFull = prevAvgIncFull,
            curAvgIncPts = curInc.copyOf(),
            prevAvgIncPts = prevInc.copyOf(),
            curBrk = curBrk,
            prevBrk = prevBrk,
            prevBrkSoFar = (0..cutoffIdx).sumOf { prevBrk[it] },
            curBrkCnt = curBrkCnt,
            prevBrkCnt = prevBrkCnt,
            prevBrkCntSoFar = (0..cutoffIdx).sumOf { prevBrkCnt[it] },
            curBrkCost = curBrkCost,
            prevBrkCost = prevBrkCost,
            prevBrkCostSoFar = (0..cutoffIdx).sumOf { prevBrkCost[it] },
            curShiftCount = curShiftCount
        )
    }

    private fun buildMonthSnapshot(
        shifts: List<Shift>,
        breaksByShift: Map<Long, List<ShiftBreak>>,
        today: LocalDate,
        currency: String,
        nowMs: Long,
        isCurrentMonth: Boolean
    ): InsightsSnapshot {
        val thisYm = YearMonth.from(today)
        val curYm = if (isCurrentMonth) thisYm else thisYm.minusMonths(1)
        val prevYm = curYm.minusMonths(1)

        val curLen = curYm.lengthOfMonth()
        val prevLen = prevYm.lengthOfMonth()
        val slots = maxOf(curLen, prevLen)
        val cutoffDay = if (isCurrentMonth) today.dayOfMonth.coerceIn(1, curLen) else curLen
        val cutoffIdx = cutoffDay - 1
        val prevCutoffDay = minOf(cutoffDay, prevLen)

        val curWork = DoubleArray(slots)
        val curInc = DoubleArray(slots)
        val curBrk = DoubleArray(slots)
        val curBrkCnt = DoubleArray(slots)
        val curBrkCost = DoubleArray(slots)
        val curDayActive = BooleanArray(slots)
        var curShiftCount = 0

        val prevWork = DoubleArray(slots)
        val prevInc = DoubleArray(slots)
        val prevBrk = DoubleArray(slots)
        val prevBrkCnt = DoubleArray(slots)
        val prevBrkCost = DoubleArray(slots)
        val prevDayActive = BooleanArray(slots)

        for (s in shifts) {
            val d = TimeFormatters.toLocalDate(s.startTimeMs)
            val ym = YearMonth.from(d)
            val sBreaks = breaksByShift[s.id].orEmpty()
            val w = s.workedMs(nowMs).toDouble()
            val inc = s.income(nowMs)
            val brkDur = if (sBreaks.isNotEmpty()) {
                sBreaks.sumOf { it.durationMs(nowMs) }.toDouble()
            } else {
                s.totalBreakMs(nowMs).toDouble()
            }
            val brkCnt = sBreaks.size.toDouble()
            val brkCost = (brkDur / 3_600_000.0) * s.hourlyRateSnapshot

            if (ym == curYm) {
                val idx = d.dayOfMonth - 1
                if (idx in 0..cutoffIdx) {
                    curWork[idx] += w
                    curInc[idx] += inc
                    curBrk[idx] += brkDur
                    curBrkCnt[idx] += brkCnt
                    curBrkCost[idx] += brkCost
                    curDayActive[idx] = true
                    curShiftCount += 1
                }
            } else if (ym == prevYm) {
                val idx = d.dayOfMonth - 1
                if (idx in 0 until prevLen) {
                    prevWork[idx] += w
                    prevInc[idx] += inc
                    prevBrk[idx] += brkDur
                    prevBrkCnt[idx] += brkCnt
                    prevBrkCost[idx] += brkCost
                    prevDayActive[idx] = true
                }
            }
        }

        val curActiveDays = curDayActive.count { it }
        val prevActiveDaysSoFar = (0 until prevCutoffDay).count { prevDayActive[it] }
        val prevActiveDaysFull = prevDayActive.count { it }

        val curIncTotal = curInc.sum()
        val prevIncSoFar = (0 until prevCutoffDay).sumOf { prevInc[it] }
        val curAvgInc = if (curActiveDays > 0) curIncTotal / curActiveDays else 0.0
        val prevAvgIncSoFar = if (prevActiveDaysSoFar > 0) prevIncSoFar / prevActiveDaysSoFar else 0.0
        val prevAvgIncFull = if (prevActiveDaysFull > 0) prevInc.sum() / prevActiveDaysFull else 0.0

        val xLabels = listOf(1, 6, 11, 16, 21, 26)
            .filter { it <= slots }
            .map { (it - 1) to it.toString() }

        val curRangeStr = fmtRangeCompact(curYm.atDay(1), curYm.atDay(cutoffDay))
        val prevRangeStr = fmtRangeCompact(prevYm.atDay(1), prevYm.atDay(prevCutoffDay))

        return packageSnapshot(
            period = if (isCurrentMonth) InsightPeriod.THIS_MONTH_SO_FAR else InsightPeriod.LAST_MONTH,
            periodTitle = if (isCurrentMonth) "This month so far • $curRangeStr" else "Last month • ${TimeFormatters.formatMonthYear(curYm)}",
            compareSubtitle = "Compared against: $prevRangeStr",
            legendCur = if (isCurrentMonth) "This month" else TimeFormatters.formatShortMonthYear(curYm),
            legendPrev = if (isCurrentMonth) "Last month" else TimeFormatters.formatShortMonthYear(prevYm),
            currency = currency,
            cutoffIndex = cutoffIdx,
            xLabels = xLabels,
            curWork = curWork,
            prevWork = prevWork,
            prevWorkSoFar = (0 until prevCutoffDay).sumOf { prevWork[it] },
            curInc = curInc,
            prevInc = prevInc,
            prevIncSoFar = prevIncSoFar,
            avgIncomeTitle = "Avg. income / day",
            curAvgIncTotal = curAvgInc,
            prevAvgIncSoFar = prevAvgIncSoFar,
            prevAvgIncFull = prevAvgIncFull,
            curAvgIncPts = curInc.copyOf(),
            prevAvgIncPts = prevInc.copyOf(),
            curBrk = curBrk,
            prevBrk = prevBrk,
            prevBrkSoFar = (0 until prevCutoffDay).sumOf { prevBrk[it] },
            curBrkCnt = curBrkCnt,
            prevBrkCnt = prevBrkCnt,
            prevBrkCntSoFar = (0 until prevCutoffDay).sumOf { prevBrkCnt[it] },
            curBrkCost = curBrkCost,
            prevBrkCost = prevBrkCost,
            prevBrkCostSoFar = (0 until prevCutoffDay).sumOf { prevBrkCost[it] },
            curShiftCount = curShiftCount
        )
    }

    private fun fmtRangeCompact(start: LocalDate, end: LocalDate): String {
        return if (start == end) {
            TimeFormatters.formatShortDateYear(start)
        } else if (start.month == end.month && start.year == end.year) {
            val d1 = String.format(Locale.US, "%02d", start.dayOfMonth)
            "$d1 - ${TimeFormatters.formatShortDateYear(end)}"
        } else {
            "${TimeFormatters.formatShortDate(start)} - ${TimeFormatters.formatShortDateYear(end)}"
        }
    }

    private fun packageSnapshot(
        period: InsightPeriod,
        periodTitle: String,
        compareSubtitle: String,
        legendCur: String,
        legendPrev: String,
        currency: String,
        cutoffIndex: Int,
        xLabels: List<Pair<Int, String>>,
        curWork: DoubleArray,
        prevWork: DoubleArray,
        prevWorkSoFar: Double,
        curInc: DoubleArray,
        prevInc: DoubleArray,
        prevIncSoFar: Double,
        avgIncomeTitle: String,
        curAvgIncTotal: Double,
        prevAvgIncSoFar: Double,
        prevAvgIncFull: Double,
        curAvgIncPts: DoubleArray,
        prevAvgIncPts: DoubleArray,
        curBrk: DoubleArray,
        prevBrk: DoubleArray,
        prevBrkSoFar: Double,
        curBrkCnt: DoubleArray,
        prevBrkCnt: DoubleArray,
        prevBrkCntSoFar: Double,
        curBrkCost: DoubleArray,
        prevBrkCost: DoubleArray,
        prevBrkCostSoFar: Double,
        curShiftCount: Int
    ): InsightsSnapshot {
        val wCurTotal = curWork.sum()
        val iCurTotal = curInc.sum()
        val bCurTotal = curBrk.sum()
        val bcCurTotal = curBrkCnt.sum()
        val bCostCurTotal = curBrkCost.sum()

        val wPrevFull = prevWork.sum()
        val iPrevFull = prevInc.sum()
        val bPrevFull = prevBrk.sum()
        val bcPrevFull = prevBrkCnt.sum()
        val bCostPrevFull = prevBrkCost.sum()

        val totalCurSpan = wCurTotal + bCurTotal
        val workShare = if (totalCurSpan > 0.0) ((wCurTotal / totalCurSpan) * 100.0).roundToInt().coerceIn(0, 100) else 0
        val brkShare = if (totalCurSpan > 0.0) (100 - workShare).coerceIn(0, 100) else 0

        val totalPrevSpan = prevWorkSoFar + prevBrkSoFar
        val prevBrkShare = if (totalPrevSpan > 0.0) ((prevBrkSoFar / totalPrevSpan) * 100.0).roundToInt().coerceIn(0, 100) else 0

        val curPotential = iCurTotal + bCostCurTotal
        val prevPotential = prevIncSoFar + prevBrkCostSoFar
        val earnedShare = if (curPotential > 0.0) ((iCurTotal / curPotential) * 100.0).roundToInt().coerceIn(0, 100) else 0
        val brkCostShare = if (curPotential > 0.0) (100 - earnedShare).coerceIn(0, 100) else 0
        val prevEarnedShare = if (prevPotential > 0.0) ((prevIncSoFar / prevPotential) * 100.0).roundToInt().coerceIn(0, 100) else 0

        val avgBrkMs = if (bcCurTotal > 0.0) (bCurTotal / bcCurTotal).toLong() else 0L
        val prevAvgBrkMs = if (prevBrkCntSoFar > 0.0) (prevBrkSoFar / prevBrkCntSoFar).toLong() else 0L
        val avgIncPerShift = if (curShiftCount > 0) iCurTotal / curShiftCount else 0.0
        val effRate = if (wCurTotal > 0.0) iCurTotal / (wCurTotal / 3_600_000.0) else 0.0

        return InsightsSnapshot(
            period = period,
            periodTitle = periodTitle,
            compareSubtitle = compareSubtitle,
            legendCur = legendCur,
            legendPrev = legendPrev,
            currency = currency,
            work = MetricSeries(
                title = "Work time",
                curTotal = wCurTotal,
                prevSoFarTotal = prevWorkSoFar,
                prevFullTotal = wPrevFull,
                curPoints = curWork.map { it.toFloat() },
                prevPoints = prevWork.map { it.toFloat() },
                cutoffIndex = cutoffIndex,
                xLabels = xLabels,
                delta = computeDelta(wCurTotal, prevWorkSoFar)
            ),
            income = MetricSeries(
                title = "Income",
                curTotal = iCurTotal,
                prevSoFarTotal = prevIncSoFar,
                prevFullTotal = iPrevFull,
                curPoints = curInc.map { it.toFloat() },
                prevPoints = prevInc.map { it.toFloat() },
                cutoffIndex = cutoffIndex,
                xLabels = xLabels,
                delta = computeDelta(iCurTotal, prevIncSoFar)
            ),
            avgIncome = MetricSeries(
                title = avgIncomeTitle,
                curTotal = curAvgIncTotal,
                prevSoFarTotal = prevAvgIncSoFar,
                prevFullTotal = prevAvgIncFull,
                curPoints = curAvgIncPts.map { it.toFloat() },
                prevPoints = prevAvgIncPts.map { it.toFloat() },
                cutoffIndex = cutoffIndex,
                xLabels = xLabels,
                delta = computeDelta(curAvgIncTotal, prevAvgIncSoFar)
            ),
            breakTime = MetricSeries(
                title = "Break time",
                curTotal = bCurTotal,
                prevSoFarTotal = prevBrkSoFar,
                prevFullTotal = bPrevFull,
                curPoints = curBrk.map { it.toFloat() },
                prevPoints = prevBrk.map { it.toFloat() },
                cutoffIndex = cutoffIndex,
                xLabels = xLabels,
                delta = computeDelta(bCurTotal, prevBrkSoFar)
            ),
            breakCount = MetricSeries(
                title = "Break count",
                curTotal = bcCurTotal,
                prevSoFarTotal = prevBrkCntSoFar,
                prevFullTotal = bcPrevFull,
                curPoints = curBrkCnt.map { it.toFloat() },
                prevPoints = prevBrkCnt.map { it.toFloat() },
                cutoffIndex = cutoffIndex,
                xLabels = xLabels,
                delta = computeDelta(bcCurTotal, prevBrkCntSoFar)
            ),
            breakCost = MetricSeries(
                title = "Break cost",
                curTotal = bCostCurTotal,
                prevSoFarTotal = prevBrkCostSoFar,
                prevFullTotal = bCostPrevFull,
                curPoints = curBrkCost.map { it.toFloat() },
                prevPoints = prevBrkCost.map { it.toFloat() },
                cutoffIndex = cutoffIndex,
                xLabels = xLabels,
                delta = computeDelta(bCostCurTotal, prevBrkCostSoFar)
            ),
            avgBreakMs = avgBrkMs,
            prevAvgBreakMs = prevAvgBrkMs,
            avgIncomePerShift = avgIncPerShift,
            effectiveHourlyRate = effRate,
            potentialIncome = curPotential,
            prevPotentialIncome = prevPotential,
            shiftCount = curShiftCount,
            workSharePct = workShare,
            breakSharePct = brkShare,
            prevBreakSharePct = prevBrkShare,
            earnedSharePct = earnedShare,
            breakCostSharePct = brkCostShare,
            prevEarnedSharePct = prevEarnedShare
        )
    }
}
