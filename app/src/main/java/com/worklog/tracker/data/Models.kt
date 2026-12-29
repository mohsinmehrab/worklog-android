package com.worklog.tracker.data

enum class ShiftStatus(val dbValue: String) {
    RUNNING("RUNNING"),
    PAUSED("PAUSED"),
    COMPLETED("COMPLETED");

    companion object {
        fun fromDb(value: String): ShiftStatus {
            return entries.firstOrNull { it.dbValue == value } ?: COMPLETED
        }
    }
}

enum class ChartStyle(val prefKey: String) {
    BAR("BAR"),
    LINE("LINE");

    companion object {
        fun fromPref(key: String): ChartStyle =
            if (key == LINE.prefKey) LINE else BAR
    }
}

enum class ChartMetric(val prefKey: String) {
    TIME("TIME"),
    INCOME("INCOME");

    companion object {
        fun fromPref(key: String): ChartMetric =
            if (key == INCOME.prefKey) INCOME else TIME
    }
}

data class Job(
    val id: Long,
    val name: String,
    val hourlyRate: Double,
    val currency: String,
    val createdAt: Long
) {
    override fun toString(): String = name
}

data class Shift(
    val id: Long,
    val jobId: Long,
    val startTimeMs: Long,
    val endTimeMs: Long?,
    val status: ShiftStatus,
    val accumulatedPauseMs: Long,
    val pauseStartedMs: Long?,
    val hourlyRateSnapshot: Double,
    val currencySnapshot: String,
    val note: String
) {
    fun workedMs(nowMs: Long = System.currentTimeMillis()): Long {
        val raw = when (status) {
            ShiftStatus.RUNNING -> (nowMs - startTimeMs) - accumulatedPauseMs
            ShiftStatus.PAUSED -> ((pauseStartedMs ?: nowMs) - startTimeMs) - accumulatedPauseMs
            ShiftStatus.COMPLETED -> ((endTimeMs ?: nowMs) - startTimeMs) - accumulatedPauseMs
        }
        return if (raw < 0L) 0L else raw
    }

    fun totalBreakMs(nowMs: Long = System.currentTimeMillis()): Long {
        val ongoing = if (status == ShiftStatus.PAUSED && pauseStartedMs != null) {
            (nowMs - pauseStartedMs).coerceAtLeast(0L)
        } else {
            0L
        }
        return (accumulatedPauseMs + ongoing).coerceAtLeast(0L)
    }

    fun income(nowMs: Long = System.currentTimeMillis()): Double {
        return (workedMs(nowMs) / 3_600_000.0) * hourlyRateSnapshot
    }

    fun breakCost(nowMs: Long = System.currentTimeMillis()): Double {
        return (totalBreakMs(nowMs) / 3_600_000.0) * hourlyRateSnapshot
    }

    fun potentialIncome(nowMs: Long = System.currentTimeMillis()): Double {
        return income(nowMs) + breakCost(nowMs)
    }
}

data class ShiftBreak(
    val id: Long,
    val shiftId: Long,
    val startTimeMs: Long,
    val endTimeMs: Long?
) {
    val isOngoing: Boolean get() = endTimeMs == null

    fun durationMs(nowMs: Long = System.currentTimeMillis()): Long {
        return ((endTimeMs ?: nowMs) - startTimeMs).coerceAtLeast(0L)
    }
}

data class WorkNote(
    val id: Long,
    val title: String,
    val body: String,
    val jobId: Long?,
    val createdAt: Long,
    val updatedAt: Long
)

data class Reminder(
    val id: Long,
    val title: String,
    val message: String,
    val hour: Int,
    val minute: Int,
    val repeatDaysMask: Int, // bit 0 = Mon .. bit 6 = Sun; 0 = one-time
    val oneTimeEpochDay: Long?,
    val enabled: Boolean,
    val createdAt: Long
)

data class ChartBar(
    val label: String,
    val fullDateLabel: String,
    val durationMs: Long,
    val income: Double,
    val currency: String
)

data class PeriodStats(
    val totalMs: Long,
    val totalIncome: Double,
    val currency: String,
    val activeDays: Int
)

enum class ExportRange {
    THIS_MONTH,
    LAST_MONTH,
    ALL_TIME,
    CUSTOM
}
