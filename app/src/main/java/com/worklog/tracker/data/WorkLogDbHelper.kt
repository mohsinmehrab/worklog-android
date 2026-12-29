package com.worklog.tracker.data

import android.content.ContentValues
import android.content.Context
import android.database.Cursor
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper

class WorkLogDbHelper(context: Context) :
    SQLiteOpenHelper(context, DB_NAME, null, DB_VERSION) {

    override fun onConfigure(db: SQLiteDatabase) {
        super.onConfigure(db)
        db.setForeignKeyConstraintsEnabled(true)
    }

    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL(
            """
            CREATE TABLE $TBL_JOBS (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                name TEXT NOT NULL,
                hourly_rate REAL NOT NULL,
                currency TEXT NOT NULL DEFAULT 'INR',
                created_at INTEGER NOT NULL
            )
            """.trimIndent()
        )
        db.execSQL(
            """
            CREATE TABLE $TBL_SHIFTS (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                job_id INTEGER NOT NULL,
                start_time_ms INTEGER NOT NULL,
                end_time_ms INTEGER,
                status TEXT NOT NULL,
                accumulated_pause_ms INTEGER NOT NULL DEFAULT 0,
                pause_started_ms INTEGER,
                hourly_rate_snapshot REAL NOT NULL,
                currency_snapshot TEXT NOT NULL DEFAULT 'INR',
                note TEXT NOT NULL DEFAULT '',
                FOREIGN KEY(job_id) REFERENCES $TBL_JOBS(id) ON DELETE CASCADE
            )
            """.trimIndent()
        )
        createShiftBreaksTable(db)
        db.execSQL(
            """
            CREATE TABLE $TBL_NOTES (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                title TEXT NOT NULL,
                body TEXT NOT NULL,
                job_id INTEGER,
                created_at INTEGER NOT NULL,
                updated_at INTEGER NOT NULL,
                FOREIGN KEY(job_id) REFERENCES $TBL_JOBS(id) ON DELETE SET NULL
            )
            """.trimIndent()
        )
        db.execSQL(
            """
            CREATE TABLE $TBL_REMINDERS (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                title TEXT NOT NULL,
                message TEXT NOT NULL,
                hour INTEGER NOT NULL,
                minute INTEGER NOT NULL,
                repeat_days_mask INTEGER NOT NULL DEFAULT 0,
                one_time_epoch_day INTEGER,
                enabled INTEGER NOT NULL DEFAULT 1,
                created_at INTEGER NOT NULL
            )
            """.trimIndent()
        )
        db.execSQL("CREATE INDEX idx_shifts_job_start ON $TBL_SHIFTS(job_id, start_time_ms DESC)")
    }

    private fun createShiftBreaksTable(db: SQLiteDatabase) {
        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS $TBL_SHIFT_BREAKS (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                shift_id INTEGER NOT NULL,
                start_time_ms INTEGER NOT NULL,
                end_time_ms INTEGER,
                FOREIGN KEY(shift_id) REFERENCES $TBL_SHIFTS(id) ON DELETE CASCADE
            )
            """.trimIndent()
        )
        db.execSQL(
            "CREATE INDEX IF NOT EXISTS idx_shift_breaks_shift_start ON $TBL_SHIFT_BREAKS(shift_id, start_time_ms ASC)"
        )
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        if (oldVersion < 2) {
            createShiftBreaksTable(db)
            migrateLegacyShiftPausesToBreaks(db)
        }
    }

    private fun migrateLegacyShiftPausesToBreaks(db: SQLiteDatabase) {
        val toInsert = mutableListOf<Triple<Long, Long, Long?>>()
        db.query(TBL_SHIFTS, null, null, null, null, null, null).use { c ->
            while (c.moveToNext()) {
                val shiftId = c.getLong(c.getColumnIndexOrThrow("id"))
                val startMs = c.getLong(c.getColumnIndexOrThrow("start_time_ms"))
                val endIdx = c.getColumnIndexOrThrow("end_time_ms")
                val endMs = if (c.isNull(endIdx)) null else c.getLong(endIdx)
                val accPause = c.getLong(c.getColumnIndexOrThrow("accumulated_pause_ms"))
                val pauseStartIdx = c.getColumnIndexOrThrow("pause_started_ms")
                val pauseStartedMs = if (c.isNull(pauseStartIdx)) null else c.getLong(pauseStartIdx)

                if (accPause > 0L) {
                    val boundaryEnd = pauseStartedMs ?: endMs ?: (startMs + accPause)
                    val span = (boundaryEnd - startMs).coerceAtLeast(accPause)
                    val bStart = startMs + ((span - accPause) / 2L).coerceAtLeast(0L)
                    val bEnd = (bStart + accPause).coerceAtMost(boundaryEnd.coerceAtLeast(bStart))
                    toInsert.add(Triple(shiftId, bStart, bEnd))
                }
                if (pauseStartedMs != null) {
                    toInsert.add(Triple(shiftId, pauseStartedMs.coerceAtLeast(startMs), null))
                }
            }
        }
        for ((shiftId, bStart, bEnd) in toInsert) {
            val cv = ContentValues().apply {
                put("shift_id", shiftId)
                put("start_time_ms", bStart)
                if (bEnd != null) put("end_time_ms", bEnd) else putNull("end_time_ms")
            }
            db.insert(TBL_SHIFT_BREAKS, null, cv)
        }
    }

    // ---- Jobs ----

    fun insertJob(
        name: String,
        hourlyRate: Double,
        currency: String,
        createdAt: Long = System.currentTimeMillis()
    ): Long {
        val cv = ContentValues().apply {
            put("name", name.trim())
            put("hourly_rate", hourlyRate)
            put("currency", currency.trim().uppercase().ifEmpty { "INR" })
            put("created_at", createdAt)
        }
        return writableDatabase.insert(TBL_JOBS, null, cv)
    }

    fun updateJob(job: Job, applyRateToPastShifts: Boolean) {
        val db = writableDatabase
        db.beginTransaction()
        try {
            val cv = ContentValues().apply {
                put("name", job.name.trim())
                put("hourly_rate", job.hourlyRate)
                put("currency", job.currency.trim().uppercase().ifEmpty { "INR" })
            }
            db.update(TBL_JOBS, cv, "id = ?", arrayOf(job.id.toString()))
            if (applyRateToPastShifts) {
                val scv = ContentValues().apply {
                    put("hourly_rate_snapshot", job.hourlyRate)
                    put("currency_snapshot", job.currency.trim().uppercase().ifEmpty { "INR" })
                }
                db.update(TBL_SHIFTS, scv, "job_id = ?", arrayOf(job.id.toString()))
            }
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
    }

    fun deleteJob(jobId: Long) {
        writableDatabase.delete(TBL_JOBS, "id = ?", arrayOf(jobId.toString()))
    }

    fun getJob(jobId: Long): Job? {
        readableDatabase.query(
            TBL_JOBS, null, "id = ?", arrayOf(jobId.toString()), null, null, null
        ).use { c ->
            return if (c.moveToFirst()) c.toJob() else null
        }
    }

    fun getAllJobs(): List<Job> {
        val list = mutableListOf<Job>()
        readableDatabase.query(TBL_JOBS, null, null, null, null, null, "created_at ASC, id ASC").use { c ->
            while (c.moveToNext()) list.add(c.toJob())
        }
        return list
    }

    // ---- Shifts & Breaks ----

    fun getShift(shiftId: Long): Shift? {
        readableDatabase.query(
            TBL_SHIFTS, null, "id = ?", arrayOf(shiftId.toString()), null, null, null
        ).use { c ->
            return if (c.moveToFirst()) c.toShift() else null
        }
    }

    fun getBreaksForShift(shiftId: Long): List<ShiftBreak> {
        val list = mutableListOf<ShiftBreak>()
        readableDatabase.query(
            TBL_SHIFT_BREAKS,
            null,
            "shift_id = ?",
            arrayOf(shiftId.toString()),
            null,
            null,
            "start_time_ms ASC, id ASC"
        ).use { c ->
            while (c.moveToNext()) list.add(c.toShiftBreak())
        }
        return list
    }

    fun getAllBreaks(): List<ShiftBreak> {
        val list = mutableListOf<ShiftBreak>()
        readableDatabase.query(
            TBL_SHIFT_BREAKS, null, null, null, null, null, "shift_id ASC, start_time_ms ASC, id ASC"
        ).use { c ->
            while (c.moveToNext()) list.add(c.toShiftBreak())
        }
        return list
    }

    fun getBreakCountsByShift(): Map<Long, Int> {
        val map = mutableMapOf<Long, Int>()
        readableDatabase.rawQuery(
            "SELECT shift_id, COUNT(*) FROM $TBL_SHIFT_BREAKS GROUP BY shift_id",
            null
        ).use { c ->
            while (c.moveToNext()) {
                map[c.getLong(0)] = c.getInt(1)
            }
        }
        return map
    }

    fun getActiveShiftForJob(jobId: Long): Shift? {
        readableDatabase.query(
            TBL_SHIFTS,
            null,
            "job_id = ? AND status IN (?, ?)",
            arrayOf(jobId.toString(), ShiftStatus.RUNNING.dbValue, ShiftStatus.PAUSED.dbValue),
            null,
            null,
            "start_time_ms DESC",
            "1"
        ).use { c ->
            return if (c.moveToFirst()) c.toShift() else null
        }
    }

    fun getAnyActiveShift(): Shift? {
        readableDatabase.query(
            TBL_SHIFTS,
            null,
            "status IN (?, ?)",
            arrayOf(ShiftStatus.RUNNING.dbValue, ShiftStatus.PAUSED.dbValue),
            null,
            null,
            "start_time_ms DESC",
            "1"
        ).use { c ->
            return if (c.moveToFirst()) c.toShift() else null
        }
    }

    fun startNewShift(job: Job, nowMs: Long = System.currentTimeMillis()): Long {
        val cv = ContentValues().apply {
            put("job_id", job.id)
            put("start_time_ms", nowMs)
            putNull("end_time_ms")
            put("status", ShiftStatus.RUNNING.dbValue)
            put("accumulated_pause_ms", 0L)
            putNull("pause_started_ms")
            put("hourly_rate_snapshot", job.hourlyRate)
            put("currency_snapshot", job.currency)
            put("note", "")
        }
        return writableDatabase.insert(TBL_SHIFTS, null, cv)
    }

    fun pauseShift(shift: Shift, nowMs: Long = System.currentTimeMillis()) {
        if (shift.status != ShiftStatus.RUNNING) return
        val db = writableDatabase
        db.beginTransaction()
        try {
            val safeStart = nowMs.coerceAtLeast(shift.startTimeMs)
            val bcv = ContentValues().apply {
                put("shift_id", shift.id)
                put("start_time_ms", safeStart)
                putNull("end_time_ms")
            }
            db.insert(TBL_SHIFT_BREAKS, null, bcv)

            val scv = ContentValues().apply {
                put("status", ShiftStatus.PAUSED.dbValue)
                put("pause_started_ms", safeStart)
            }
            db.update(TBL_SHIFTS, scv, "id = ?", arrayOf(shift.id.toString()))
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
    }

    fun resumeShift(shift: Shift, nowMs: Long = System.currentTimeMillis()) {
        if (shift.status != ShiftStatus.PAUSED) return
        val db = writableDatabase
        db.beginTransaction()
        try {
            var closedAny = false
            db.query(
                TBL_SHIFT_BREAKS,
                null,
                "shift_id = ? AND end_time_ms IS NULL",
                arrayOf(shift.id.toString()),
                null,
                null,
                "start_time_ms ASC"
            ).use { c ->
                while (c.moveToNext()) {
                    val bId = c.getLong(c.getColumnIndexOrThrow("id"))
                    val bStart = c.getLong(c.getColumnIndexOrThrow("start_time_ms"))
                    val bcv = ContentValues().apply {
                        put("end_time_ms", nowMs.coerceAtLeast(bStart))
                    }
                    db.update(TBL_SHIFT_BREAKS, bcv, "id = ?", arrayOf(bId.toString()))
                    closedAny = true
                }
            }
            if (!closedAny && shift.pauseStartedMs != null) {
                val bStart = shift.pauseStartedMs.coerceAtLeast(shift.startTimeMs)
                val bcv = ContentValues().apply {
                    put("shift_id", shift.id)
                    put("start_time_ms", bStart)
                    put("end_time_ms", nowMs.coerceAtLeast(bStart))
                }
                db.insert(TBL_SHIFT_BREAKS, null, bcv)
            }
            val totalClosedPause = sumClosedBreaks(db, shift.id)
            val scv = ContentValues().apply {
                put("status", ShiftStatus.RUNNING.dbValue)
                put("accumulated_pause_ms", totalClosedPause)
                putNull("pause_started_ms")
            }
            db.update(TBL_SHIFTS, scv, "id = ?", arrayOf(shift.id.toString()))
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
    }

    fun endShift(shift: Shift, nowMs: Long = System.currentTimeMillis()) {
        val db = writableDatabase
        db.beginTransaction()
        try {
            val safeEnd = nowMs.coerceAtLeast(shift.startTimeMs)
            var closedAny = false
            db.query(
                TBL_SHIFT_BREAKS,
                null,
                "shift_id = ? AND end_time_ms IS NULL",
                arrayOf(shift.id.toString()),
                null,
                null,
                "start_time_ms ASC"
            ).use { c ->
                while (c.moveToNext()) {
                    val bId = c.getLong(c.getColumnIndexOrThrow("id"))
                    val bStart = c.getLong(c.getColumnIndexOrThrow("start_time_ms"))
                    val bcv = ContentValues().apply {
                        put("end_time_ms", safeEnd.coerceAtLeast(bStart))
                    }
                    db.update(TBL_SHIFT_BREAKS, bcv, "id = ?", arrayOf(bId.toString()))
                    closedAny = true
                }
            }
            if (!closedAny && shift.status == ShiftStatus.PAUSED && shift.pauseStartedMs != null) {
                val bStart = shift.pauseStartedMs.coerceAtLeast(shift.startTimeMs)
                val bcv = ContentValues().apply {
                    put("shift_id", shift.id)
                    put("start_time_ms", bStart)
                    put("end_time_ms", safeEnd.coerceAtLeast(bStart))
                }
                db.insert(TBL_SHIFT_BREAKS, null, bcv)
            }
            val totalClosedPause = sumClosedBreaks(db, shift.id)
            val scv = ContentValues().apply {
                put("status", ShiftStatus.COMPLETED.dbValue)
                put("end_time_ms", safeEnd)
                put("accumulated_pause_ms", totalClosedPause)
                putNull("pause_started_ms")
            }
            db.update(TBL_SHIFTS, scv, "id = ?", arrayOf(shift.id.toString()))
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
    }

    fun insertCompletedShift(
        jobId: Long,
        startMs: Long,
        endMs: Long,
        pauseMs: Long,
        hourlyRate: Double,
        currency: String,
        note: String
    ): Long {
        val db = writableDatabase
        val clampedPause = pauseMs.coerceIn(0L, (endMs - startMs).coerceAtLeast(0L))
        db.beginTransaction()
        try {
            val cv = ContentValues().apply {
                put("job_id", jobId)
                put("start_time_ms", startMs)
                put("end_time_ms", endMs)
                put("status", ShiftStatus.COMPLETED.dbValue)
                put("accumulated_pause_ms", clampedPause)
                putNull("pause_started_ms")
                put("hourly_rate_snapshot", hourlyRate)
                put("currency_snapshot", currency)
                put("note", note.trim())
            }
            val shiftId = db.insert(TBL_SHIFTS, null, cv)
            if (shiftId > 0L && clampedPause > 0L) {
                val span = (endMs - startMs).coerceAtLeast(clampedPause)
                val bStart = startMs + (span - clampedPause) / 2L
                val bEnd = (bStart + clampedPause).coerceAtMost(endMs)
                val bcv = ContentValues().apply {
                    put("shift_id", shiftId)
                    put("start_time_ms", bStart)
                    put("end_time_ms", bEnd)
                }
                db.insert(TBL_SHIFT_BREAKS, null, bcv)
            }
            db.setTransactionSuccessful()
            return shiftId
        } finally {
            db.endTransaction()
        }
    }

    fun insertCompletedShiftWithBreaks(shift: Shift, breaks: List<ShiftBreak>): Long {
        val db = writableDatabase
        val safeEnd = (shift.endTimeMs ?: shift.startTimeMs).coerceAtLeast(shift.startTimeMs)
        val sortedBreaks = breaks.sortedBy { it.startTimeMs }
        db.beginTransaction()
        try {
            var accumulatedPause = 0L
            val clampedBreaks = sortedBreaks.map { b ->
                val bs = b.startTimeMs.coerceIn(shift.startTimeMs, safeEnd)
                val be = (b.endTimeMs ?: safeEnd).coerceIn(bs, safeEnd)
                accumulatedPause += (be - bs).coerceAtLeast(0L)
                bs to be
            }
            val scv = ContentValues().apply {
                put("job_id", shift.jobId)
                put("start_time_ms", shift.startTimeMs)
                put("end_time_ms", safeEnd)
                put("status", ShiftStatus.COMPLETED.dbValue)
                put("accumulated_pause_ms", accumulatedPause)
                putNull("pause_started_ms")
                put("hourly_rate_snapshot", shift.hourlyRateSnapshot)
                put("currency_snapshot", shift.currencySnapshot)
                put("note", shift.note.trim())
            }
            val shiftId = db.insert(TBL_SHIFTS, null, scv)
            if (shiftId > 0L) {
                for ((bs, be) in clampedBreaks) {
                    val bcv = ContentValues().apply {
                        put("shift_id", shiftId)
                        put("start_time_ms", bs)
                        put("end_time_ms", be)
                    }
                    db.insert(TBL_SHIFT_BREAKS, null, bcv)
                }
            }
            db.setTransactionSuccessful()
            return shiftId
        } finally {
            db.endTransaction()
        }
    }

    fun saveShiftWithBreaks(shift: Shift, breaks: List<ShiftBreak>) {
        val db = writableDatabase
        db.beginTransaction()
        try {
            val sortedBreaks = breaks.sortedBy { it.startTimeMs }
            db.delete(TBL_SHIFT_BREAKS, "shift_id = ?", arrayOf(shift.id.toString()))

            var accumulatedPause = 0L
            var ongoingBreakStart: Long? = null

            for (b in sortedBreaks) {
                val clampedStart = b.startTimeMs.coerceAtLeast(shift.startTimeMs)
                val isCompletedShift = shift.status == ShiftStatus.COMPLETED && shift.endTimeMs != null
                val rawEnd = if (isCompletedShift) {
                    (b.endTimeMs ?: shift.endTimeMs!!).coerceIn(clampedStart, shift.endTimeMs!!)
                } else {
                    b.endTimeMs?.coerceAtLeast(clampedStart)
                }

                val bcv = ContentValues().apply {
                    put("shift_id", shift.id)
                    put("start_time_ms", clampedStart)
                    if (rawEnd != null) put("end_time_ms", rawEnd) else putNull("end_time_ms")
                }
                db.insert(TBL_SHIFT_BREAKS, null, bcv)

                if (rawEnd != null) {
                    accumulatedPause += (rawEnd - clampedStart).coerceAtLeast(0L)
                } else {
                    ongoingBreakStart = clampedStart
                }
            }

            val finalStatus = if (shift.status == ShiftStatus.COMPLETED) {
                ShiftStatus.COMPLETED
            } else if (ongoingBreakStart != null) {
                ShiftStatus.PAUSED
            } else {
                ShiftStatus.RUNNING
            }

            val scv = ContentValues().apply {
                put("job_id", shift.jobId)
                put("start_time_ms", shift.startTimeMs)
                if (finalStatus == ShiftStatus.COMPLETED && shift.endTimeMs != null) {
                    put("end_time_ms", shift.endTimeMs)
                } else {
                    putNull("end_time_ms")
                }
                put("status", finalStatus.dbValue)
                put("accumulated_pause_ms", accumulatedPause)
                if (finalStatus == ShiftStatus.PAUSED && ongoingBreakStart != null) {
                    put("pause_started_ms", ongoingBreakStart)
                } else {
                    putNull("pause_started_ms")
                }
                put("hourly_rate_snapshot", shift.hourlyRateSnapshot)
                put("currency_snapshot", shift.currencySnapshot)
                put("note", shift.note.trim())
            }
            db.update(TBL_SHIFTS, scv, "id = ?", arrayOf(shift.id.toString()))
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
    }

    fun updateShift(shift: Shift) {
        val cv = ContentValues().apply {
            put("job_id", shift.jobId)
            put("start_time_ms", shift.startTimeMs)
            if (shift.endTimeMs != null) put("end_time_ms", shift.endTimeMs) else putNull("end_time_ms")
            put("status", shift.status.dbValue)
            put("accumulated_pause_ms", shift.accumulatedPauseMs.coerceAtLeast(0L))
            if (shift.pauseStartedMs != null) put("pause_started_ms", shift.pauseStartedMs) else putNull("pause_started_ms")
            put("hourly_rate_snapshot", shift.hourlyRateSnapshot)
            put("currency_snapshot", shift.currencySnapshot)
            put("note", shift.note.trim())
        }
        writableDatabase.update(TBL_SHIFTS, cv, "id = ?", arrayOf(shift.id.toString()))
    }

    fun deleteShift(shiftId: Long) {
        writableDatabase.delete(TBL_SHIFTS, "id = ?", arrayOf(shiftId.toString()))
    }

    fun getShiftsForJob(jobId: Long): List<Shift> {
        val list = mutableListOf<Shift>()
        readableDatabase.query(
            TBL_SHIFTS,
            null,
            "job_id = ?",
            arrayOf(jobId.toString()),
            null,
            null,
            "start_time_ms DESC"
        ).use { c ->
            while (c.moveToNext()) list.add(c.toShift())
        }
        return list
    }

    fun getAllShifts(): List<Shift> {
        val list = mutableListOf<Shift>()
        readableDatabase.query(
            TBL_SHIFTS, null, null, null, null, null, "start_time_ms DESC"
        ).use { c ->
            while (c.moveToNext()) list.add(c.toShift())
        }
        return list
    }

    fun getShiftsForJobInRange(jobId: Long?, startMs: Long, endMsExclusive: Long): List<Shift> {
        val list = mutableListOf<Shift>()
        val sel: String
        val args: Array<String>
        if (jobId != null) {
            sel = "job_id = ? AND start_time_ms >= ? AND start_time_ms < ?"
            args = arrayOf(jobId.toString(), startMs.toString(), endMsExclusive.toString())
        } else {
            sel = "start_time_ms >= ? AND start_time_ms < ?"
            args = arrayOf(startMs.toString(), endMsExclusive.toString())
        }
        readableDatabase.query(
            TBL_SHIFTS, null, sel, args, null, null, "start_time_ms DESC"
        ).use { c ->
            while (c.moveToNext()) list.add(c.toShift())
        }
        return list
    }

    private fun sumClosedBreaks(db: SQLiteDatabase, shiftId: Long): Long {
        db.rawQuery(
            "SELECT COALESCE(SUM(MAX(0, end_time_ms - start_time_ms)), 0) FROM $TBL_SHIFT_BREAKS WHERE shift_id = ? AND end_time_ms IS NOT NULL",
            arrayOf(shiftId.toString())
        ).use { c ->
            return if (c.moveToFirst()) c.getLong(0) else 0L
        }
    }

    // ---- Notes ----

    fun insertNote(title: String, body: String, jobId: Long?): Long {
        val now = System.currentTimeMillis()
        val cv = ContentValues().apply {
            put("title", title.trim())
            put("body", body.trim())
            if (jobId != null) put("job_id", jobId) else putNull("job_id")
            put("created_at", now)
            put("updated_at", now)
        }
        return writableDatabase.insert(TBL_NOTES, null, cv)
    }

    fun updateNote(note: WorkNote) {
        val cv = ContentValues().apply {
            put("title", note.title.trim())
            put("body", note.body.trim())
            if (note.jobId != null) put("job_id", note.jobId) else putNull("job_id")
            put("updated_at", System.currentTimeMillis())
        }
        writableDatabase.update(TBL_NOTES, cv, "id = ?", arrayOf(note.id.toString()))
    }

    fun deleteNote(id: Long) {
        writableDatabase.delete(TBL_NOTES, "id = ?", arrayOf(id.toString()))
    }

    fun getAllNotes(): List<WorkNote> {
        val list = mutableListOf<WorkNote>()
        readableDatabase.query(TBL_NOTES, null, null, null, null, null, "updated_at DESC").use { c ->
            while (c.moveToNext()) list.add(c.toNote())
        }
        return list
    }

    // ---- Reminders ----

    fun insertReminder(
        title: String,
        message: String,
        hour: Int,
        minute: Int,
        repeatMask: Int,
        oneTimeEpochDay: Long?,
        enabled: Boolean
    ): Long {
        val cv = ContentValues().apply {
            put("title", title.trim())
            put("message", message.trim())
            put("hour", hour)
            put("minute", minute)
            put("repeat_days_mask", repeatMask)
            if (oneTimeEpochDay != null) put("one_time_epoch_day", oneTimeEpochDay) else putNull("one_time_epoch_day")
            put("enabled", if (enabled) 1 else 0)
            put("created_at", System.currentTimeMillis())
        }
        return writableDatabase.insert(TBL_REMINDERS, null, cv)
    }

    fun updateReminder(r: Reminder) {
        val cv = ContentValues().apply {
            put("title", r.title.trim())
            put("message", r.message.trim())
            put("hour", r.hour)
            put("minute", r.minute)
            put("repeat_days_mask", r.repeatDaysMask)
            if (r.oneTimeEpochDay != null) put("one_time_epoch_day", r.oneTimeEpochDay) else putNull("one_time_epoch_day")
            put("enabled", if (r.enabled) 1 else 0)
        }
        writableDatabase.update(TBL_REMINDERS, cv, "id = ?", arrayOf(r.id.toString()))
    }

    fun setReminderEnabled(id: Long, enabled: Boolean) {
        val cv = ContentValues().apply { put("enabled", if (enabled) 1 else 0) }
        writableDatabase.update(TBL_REMINDERS, cv, "id = ?", arrayOf(id.toString()))
    }

    fun deleteReminder(id: Long) {
        writableDatabase.delete(TBL_REMINDERS, "id = ?", arrayOf(id.toString()))
    }

    fun getReminder(id: Long): Reminder? {
        readableDatabase.query(TBL_REMINDERS, null, "id = ?", arrayOf(id.toString()), null, null, null).use { c ->
            return if (c.moveToFirst()) c.toReminder() else null
        }
    }

    fun getAllReminders(): List<Reminder> {
        val list = mutableListOf<Reminder>()
        readableDatabase.query(TBL_REMINDERS, null, null, null, null, null, "hour ASC, minute ASC, id ASC").use { c ->
            while (c.moveToNext()) list.add(c.toReminder())
        }
        return list
    }

    // ---- Restore full DB atomically ----

    fun replaceAllData(
        jobs: List<Job>,
        shifts: List<Shift>,
        breaks: List<ShiftBreak>,
        notes: List<WorkNote>,
        reminders: List<Reminder>,
        synthesizeMissingBreaks: Boolean = false
    ) {
        val db = writableDatabase
        db.beginTransaction()
        try {
            db.delete(TBL_SHIFT_BREAKS, null, null)
            db.delete(TBL_SHIFTS, null, null)
            db.delete(TBL_NOTES, null, null)
            db.delete(TBL_REMINDERS, null, null)
            db.delete(TBL_JOBS, null, null)

            for (j in jobs) {
                val cv = ContentValues().apply {
                    put("id", j.id)
                    put("name", j.name)
                    put("hourly_rate", j.hourlyRate)
                    put("currency", j.currency)
                    put("created_at", j.createdAt)
                }
                db.insertOrThrow(TBL_JOBS, null, cv)
            }
            val validJobIds = jobs.map { it.id }.toSet()
            val validShiftIds = mutableSetOf<Long>()
            for (s in shifts) {
                if (s.jobId !in validJobIds) continue
                val cv = ContentValues().apply {
                    put("id", s.id)
                    put("job_id", s.jobId)
                    put("start_time_ms", s.startTimeMs)
                    if (s.endTimeMs != null) put("end_time_ms", s.endTimeMs) else putNull("end_time_ms")
                    put("status", s.status.dbValue)
                    put("accumulated_pause_ms", s.accumulatedPauseMs)
                    if (s.pauseStartedMs != null) put("pause_started_ms", s.pauseStartedMs) else putNull("pause_started_ms")
                    put("hourly_rate_snapshot", s.hourlyRateSnapshot)
                    put("currency_snapshot", s.currencySnapshot)
                    put("note", s.note)
                }
                db.insertOrThrow(TBL_SHIFTS, null, cv)
                validShiftIds.add(s.id)
            }

            if (breaks.isNotEmpty()) {
                for (b in breaks) {
                    if (b.shiftId !in validShiftIds) continue
                    val cv = ContentValues().apply {
                        put("id", b.id)
                        put("shift_id", b.shiftId)
                        put("start_time_ms", b.startTimeMs)
                        if (b.endTimeMs != null) put("end_time_ms", b.endTimeMs) else putNull("end_time_ms")
                    }
                    db.insertOrThrow(TBL_SHIFT_BREAKS, null, cv)
                }
            } else if (synthesizeMissingBreaks) {
                migrateLegacyShiftPausesToBreaks(db)
            }

            for (n in notes) {
                val cv = ContentValues().apply {
                    put("id", n.id)
                    put("title", n.title)
                    put("body", n.body)
                    if (n.jobId != null && n.jobId in validJobIds) put("job_id", n.jobId) else putNull("job_id")
                    put("created_at", n.createdAt)
                    put("updated_at", n.updatedAt)
                }
                db.insertOrThrow(TBL_NOTES, null, cv)
            }
            for (r in reminders) {
                val cv = ContentValues().apply {
                    put("id", r.id)
                    put("title", r.title)
                    put("message", r.message)
                    put("hour", r.hour)
                    put("minute", r.minute)
                    put("repeat_days_mask", r.repeatDaysMask)
                    if (r.oneTimeEpochDay != null) put("one_time_epoch_day", r.oneTimeEpochDay) else putNull("one_time_epoch_day")
                    put("enabled", if (r.enabled) 1 else 0)
                    put("created_at", r.createdAt)
                }
                db.insertOrThrow(TBL_REMINDERS, null, cv)
            }
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
    }

    private fun Cursor.toJob() = Job(
        id = getLong(getColumnIndexOrThrow("id")),
        name = getString(getColumnIndexOrThrow("name")),
        hourlyRate = getDouble(getColumnIndexOrThrow("hourly_rate")),
        currency = getString(getColumnIndexOrThrow("currency")),
        createdAt = getLong(getColumnIndexOrThrow("created_at"))
    )

    private fun Cursor.toShift(): Shift {
        val endIdx = getColumnIndexOrThrow("end_time_ms")
        val pauseStartIdx = getColumnIndexOrThrow("pause_started_ms")
        return Shift(
            id = getLong(getColumnIndexOrThrow("id")),
            jobId = getLong(getColumnIndexOrThrow("job_id")),
            startTimeMs = getLong(getColumnIndexOrThrow("start_time_ms")),
            endTimeMs = if (isNull(endIdx)) null else getLong(endIdx),
            status = ShiftStatus.fromDb(getString(getColumnIndexOrThrow("status"))),
            accumulatedPauseMs = getLong(getColumnIndexOrThrow("accumulated_pause_ms")),
            pauseStartedMs = if (isNull(pauseStartIdx)) null else getLong(pauseStartIdx),
            hourlyRateSnapshot = getDouble(getColumnIndexOrThrow("hourly_rate_snapshot")),
            currencySnapshot = getString(getColumnIndexOrThrow("currency_snapshot")),
            note = getString(getColumnIndexOrThrow("note"))
        )
    }

    private fun Cursor.toShiftBreak(): ShiftBreak {
        val endIdx = getColumnIndexOrThrow("end_time_ms")
        return ShiftBreak(
            id = getLong(getColumnIndexOrThrow("id")),
            shiftId = getLong(getColumnIndexOrThrow("shift_id")),
            startTimeMs = getLong(getColumnIndexOrThrow("start_time_ms")),
            endTimeMs = if (isNull(endIdx)) null else getLong(endIdx)
        )
    }

    private fun Cursor.toNote(): WorkNote {
        val jobIdx = getColumnIndexOrThrow("job_id")
        return WorkNote(
            id = getLong(getColumnIndexOrThrow("id")),
            title = getString(getColumnIndexOrThrow("title")),
            body = getString(getColumnIndexOrThrow("body")),
            jobId = if (isNull(jobIdx)) null else getLong(jobIdx),
            createdAt = getLong(getColumnIndexOrThrow("created_at")),
            updatedAt = getLong(getColumnIndexOrThrow("updated_at"))
        )
    }

    private fun Cursor.toReminder(): Reminder {
        val epochIdx = getColumnIndexOrThrow("one_time_epoch_day")
        return Reminder(
            id = getLong(getColumnIndexOrThrow("id")),
            title = getString(getColumnIndexOrThrow("title")),
            message = getString(getColumnIndexOrThrow("message")),
            hour = getInt(getColumnIndexOrThrow("hour")),
            minute = getInt(getColumnIndexOrThrow("minute")),
            repeatDaysMask = getInt(getColumnIndexOrThrow("repeat_days_mask")),
            oneTimeEpochDay = if (isNull(epochIdx)) null else getLong(epochIdx),
            enabled = getInt(getColumnIndexOrThrow("enabled")) == 1,
            createdAt = getLong(getColumnIndexOrThrow("created_at"))
        )
    }

    companion object {
        private const val DB_NAME = "worklog.db"
        private const val DB_VERSION = 2
        private const val TBL_JOBS = "jobs"
        private const val TBL_SHIFTS = "shifts"
        private const val TBL_SHIFT_BREAKS = "shift_breaks"
        private const val TBL_NOTES = "notes"
        private const val TBL_REMINDERS = "reminders"
    }
}
