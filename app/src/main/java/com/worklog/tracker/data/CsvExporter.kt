package com.worklog.tracker.data

import com.worklog.tracker.util.TimeFormatters
import java.util.Locale

object CsvExporter {

    fun generateCsv(
        shifts: List<Shift>,
        jobsById: Map<Long, Job>,
        includeIncome: Boolean,
        includeJobTitle: Boolean,
        breakCountsByShiftId: Map<Long, Int> = emptyMap(),
        nowMs: Long = System.currentTimeMillis()
    ): String {
        val sb = StringBuilder()
        // UTF-8 BOM so Microsoft Excel opens currency symbols & Unicode properly.
        sb.append('\uFEFF')

        val headers = mutableListOf(
            "Date",
            "Start Time",
            "End Time",
            "Status",
            "Duration (min)",
            "Duration",
            "Break (min)",
            "Breaks"
        )
        if (includeJobTitle) headers.add("Job Title")
        if (includeIncome) {
            headers.add("Hourly Rate")
            headers.add("Income")
            headers.add("Break Cost")
            headers.add("Potential Income")
            headers.add("Currency")
        }
        headers.add("Note")
        sb.append(headers.joinToString(",") { escape(it) }).append("\r\n")

        val ordered = shifts.sortedBy { it.startTimeMs }
        for (s in ordered) {
            val dateStr = TimeFormatters.formatIsoDate(s.startTimeMs)
            val startStr = TimeFormatters.formatClock(s.startTimeMs)
            val endStr = if (s.status == ShiftStatus.COMPLETED && s.endTimeMs != null) {
                TimeFormatters.formatClock(s.endTimeMs)
            } else {
                "Ongoing"
            }
            val worked = s.workedMs(nowMs)
            val workedMin = String.format(Locale.US, "%.2f", worked / 60_000.0)
            val durPretty = TimeFormatters.formatHrMinPlain(worked)
            val breakMin = String.format(Locale.US, "%.1f", s.totalBreakMs(nowMs) / 60_000.0)
            val breakCount = (breakCountsByShiftId[s.id] ?: 0).toString()

            val cols = mutableListOf(dateStr, startStr, endStr, s.status.dbValue, workedMin, durPretty, breakMin, breakCount)
            if (includeJobTitle) {
                cols.add(jobsById[s.jobId]?.name ?: "Unknown")
            }
            if (includeIncome) {
                cols.add(String.format(Locale.US, "%.2f", s.hourlyRateSnapshot))
                cols.add(String.format(Locale.US, "%.2f", s.income(nowMs)))
                cols.add(String.format(Locale.US, "%.2f", s.breakCost(nowMs)))
                cols.add(String.format(Locale.US, "%.2f", s.potentialIncome(nowMs)))
                cols.add(s.currencySnapshot)
            }
            cols.add(s.note)
            sb.append(cols.joinToString(",") { escape(it) }).append("\r\n")
        }
        return sb.toString()
    }

    private fun escape(value: String): String {
        val needsQuotes = value.contains(',') || value.contains('"') || value.contains('\n') || value.contains('\r')
        return if (needsQuotes) {
            "\"" + value.replace("\"", "\"\"") + "\""
        } else {
            value
        }
    }
}
