package com.worklog.tracker.data

import android.content.Context
import android.content.SharedPreferences

class WorkLogPrefs(context: Context) {
    private val sp: SharedPreferences =
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    var selectedJobId: Long
        get() = sp.getLong(KEY_SELECTED_JOB_ID, -1L)
        set(value) = sp.edit().putLong(KEY_SELECTED_JOB_ID, value).apply()

    var themeMode: String
        get() = sp.getString(KEY_THEME_MODE, THEME_NIGHT) ?: THEME_NIGHT
        set(value) = sp.edit().putString(KEY_THEME_MODE, value).apply()

    var chartStyle: String
        get() = sp.getString(KEY_CHART_STYLE, "BAR") ?: "BAR"
        set(value) = sp.edit().putString(KEY_CHART_STYLE, value).apply()

    var insightChartStyle: String
        get() = sp.getString(KEY_INSIGHT_CHART_STYLE, "LINE") ?: "LINE"
        set(value) = sp.edit().putString(KEY_INSIGHT_CHART_STYLE, value).apply()

    var chartMetric: String
        get() = sp.getString(KEY_CHART_METRIC, "TIME") ?: "TIME"
        set(value) = sp.edit().putString(KEY_CHART_METRIC, value).apply()

    var chartDays: Int
        get() = sp.getInt(KEY_CHART_DAYS, 30)
        set(value) = sp.edit().putInt(KEY_CHART_DAYS, value).apply()

    var notesGrid: Boolean
        get() = sp.getBoolean(KEY_NOTES_GRID, false)
        set(value) = sp.edit().putBoolean(KEY_NOTES_GRID, value).apply()

    var remindersGrid: Boolean
        get() = sp.getBoolean(KEY_REMINDERS_GRID, false)
        set(value) = sp.edit().putBoolean(KEY_REMINDERS_GRID, value).apply()

    var floatingEnabled: Boolean
        get() = sp.getBoolean(KEY_FLOATING_ENABLED, false)
        set(value) = sp.edit().putBoolean(KEY_FLOATING_ENABLED, value).apply()

    var dailyBackupEnabled: Boolean
        get() = sp.getBoolean(KEY_DAILY_BACKUP, false)
        set(value) = sp.edit().putBoolean(KEY_DAILY_BACKUP, value).apply()

    var backupTreeUri: String?
        get() = sp.getString(KEY_BACKUP_TREE_URI, null)
        set(value) = sp.edit().putString(KEY_BACKUP_TREE_URI, value).apply()

    var lastBackupMs: Long
        get() = sp.getLong(KEY_LAST_BACKUP_MS, 0L)
        set(value) = sp.edit().putLong(KEY_LAST_BACKUP_MS, value).apply()

    var bubbleX: Int
        get() = sp.getInt(KEY_BUBBLE_X, -1)
        set(value) = sp.edit().putInt(KEY_BUBBLE_X, value).apply()

    var insightPeriod: String
        get() = sp.getString(KEY_INSIGHT_PERIOD, "WEEK") ?: "WEEK"
        set(value) = sp.edit().putString(KEY_INSIGHT_PERIOD, value).apply()

    var breakColorInverted: Boolean
        get() = sp.getBoolean(KEY_BREAK_COLOR_INVERTED, true)
        set(value) = sp.edit().putBoolean(KEY_BREAK_COLOR_INVERTED, value).apply()

    var bubbleY: Int
        get() = sp.getInt(KEY_BUBBLE_Y, -1)
        set(value) = sp.edit().putInt(KEY_BUBBLE_Y, value).apply()

    companion object {
        private const val PREFS_NAME = "worklog_prefs"
        private const val KEY_SELECTED_JOB_ID = "selected_job_id"
        private const val KEY_THEME_MODE = "theme_mode"
        private const val KEY_CHART_DAYS = "chart_days"
        private const val KEY_CHART_METRIC = "chart_metric"
        private const val KEY_CHART_STYLE = "chart_style"
        private const val KEY_INSIGHT_CHART_STYLE = "insight_chart_style"
        private const val KEY_NOTES_GRID = "notes_grid"
        private const val KEY_REMINDERS_GRID = "reminders_grid"
        private const val KEY_FLOATING_ENABLED = "floating_enabled"
        private const val KEY_DAILY_BACKUP = "daily_backup_enabled"
        private const val KEY_BACKUP_TREE_URI = "backup_tree_uri"
        private const val KEY_LAST_BACKUP_MS = "last_backup_ms"
        private const val KEY_BUBBLE_X = "bubble_x"
        private const val KEY_BUBBLE_Y = "bubble_y"
        private const val KEY_INSIGHT_PERIOD = "insight_period"
        private const val KEY_BREAK_COLOR_INVERTED = "break_color_inverted"

        const val THEME_NIGHT = "night"
        const val THEME_AUTO = "auto"
        const val THEME_DAY = "day"
    }

    // WORKLOG_RING_COLORS
    var ringColorHr: Int
        get() = prefs.getInt("ring_color_hr", android.graphics.Color.parseColor("#F59E0B"))
        set(value) = prefs.edit().putInt("ring_color_hr", value).apply()

    var ringColorMin: Int
        get() = prefs.getInt("ring_color_min", android.graphics.Color.parseColor("#38BDF8"))
        set(value) = prefs.edit().putInt("ring_color_min", value).apply()

    var ringColorSec: Int
        get() = prefs.getInt("ring_color_sec", android.graphics.Color.parseColor("#2DD4BF"))
        set(value) = prefs.edit().putInt("ring_color_sec", value).apply()
}
