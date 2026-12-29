// WORKLOG_BACKUP_GUARD
package com.worklog.tracker.data

import android.content.Context
import android.net.Uri
import androidx.documentfile.provider.DocumentFile
import org.json.JSONArray
import org.json.JSONObject
import java.time.LocalDate

object BackupManager {

    private const val BACKUP_VERSION = 2
    private const val AUTO_PREFIX = "worklog_auto_backup_"
    private const val MAX_AUTO_FILES = 7

    fun buildBackupJson(db: WorkLogDbHelper): String {
        val root = JSONObject()
        root.put("version", BACKUP_VERSION)
        root.put("exportedAtMs", System.currentTimeMillis())

        val jobsArr = JSONArray()
        for (j in db.getAllJobs()) {
            jobsArr.put(JSONObject().apply {
                put("id", j.id)
                put("name", j.name)
                put("hourlyRate", j.hourlyRate)
                put("currency", j.currency)
                put("createdAt", j.createdAt)
            })
        }
        root.put("jobs", jobsArr)

        val shiftsArr = JSONArray()
        for (s in db.getAllShifts()) {
            shiftsArr.put(JSONObject().apply {
                put("id", s.id)
                put("jobId", s.jobId)
                put("startTimeMs", s.startTimeMs)
                if (s.endTimeMs != null) put("endTimeMs", s.endTimeMs) else put("endTimeMs", JSONObject.NULL)
                put("status", s.status.dbValue)
                put("accumulatedPauseMs", s.accumulatedPauseMs)
                if (s.pauseStartedMs != null) put("pauseStartedMs", s.pauseStartedMs) else put("pauseStartedMs", JSONObject.NULL)
                put("hourlyRateSnapshot", s.hourlyRateSnapshot)
                put("currencySnapshot", s.currencySnapshot)
                put("note", s.note)
            })
        }
        root.put("shifts", shiftsArr)

        val breaksArr = JSONArray()
        for (b in db.getAllBreaks()) {
            breaksArr.put(JSONObject().apply {
                put("id", b.id)
                put("shiftId", b.shiftId)
                put("startTimeMs", b.startTimeMs)
                if (b.endTimeMs != null) put("endTimeMs", b.endTimeMs) else put("endTimeMs", JSONObject.NULL)
            })
        }
        root.put("breaks", breaksArr)

        val notesArr = JSONArray()
        for (n in db.getAllNotes()) {
            notesArr.put(JSONObject().apply {
                put("id", n.id)
                put("title", n.title)
                put("body", n.body)
                if (n.jobId != null) put("jobId", n.jobId) else put("jobId", JSONObject.NULL)
                put("createdAt", n.createdAt)
                put("updatedAt", n.updatedAt)
            })
        }
        root.put("notes", notesArr)

        val remArr = JSONArray()
        for (r in db.getAllReminders()) {
            remArr.put(JSONObject().apply {
                put("id", r.id)
                put("title", r.title)
                put("message", r.message)
                put("hour", r.hour)
                put("minute", r.minute)
                put("repeatDaysMask", r.repeatDaysMask)
                if (r.oneTimeEpochDay != null) put("oneTimeEpochDay", r.oneTimeEpochDay) else put("oneTimeEpochDay", JSONObject.NULL)
                put("enabled", r.enabled)
                put("createdAt", r.createdAt)
            })
        }
        root.put("reminders", remArr)

        return root.toString(2)
    }

    fun writeBackupToUri(context: Context, db: WorkLogDbHelper, uri: Uri): Result<Unit> = runCatching {
        val json = buildBackupJson(db)
        context.contentResolver.openOutputStream(uri, "wt")?.use { out ->
            out.write(json.toByteArray(Charsets.UTF_8))
            out.flush()
        } ?: error("Unable to open destination file.")
    }

    fun restoreBackupFromUri(context: Context, db: WorkLogDbHelper, uri: Uri): Result<Int> = runCatching {
        val jsonText = context.contentResolver.openInputStream(uri)?.use { input ->
            input.bufferedReader(Charsets.UTF_8).readText()
        } ?: error("Unable to read backup file.")

        val root = JSONObject(jsonText)
        val jobs = mutableListOf<Job>()
        val jobsArr = root.optJSONArray("jobs") ?: JSONArray()
        for (i in 0 until jobsArr.length()) {
            val o = jobsArr.optJSONObject(i) ?: continue
            jobs.add(
                Job(
                    id = o.getLong("id"),
                    name = o.getString("name"),
                    hourlyRate = o.optDouble("hourlyRate", 0.0),
                    currency = o.optString("currency", "INR"),
                    createdAt = o.optLong("createdAt", System.currentTimeMillis())
                )
            )
        }
        if (jobs.isEmpty()) error("Backup file contains no jobs.")

        val shifts = mutableListOf<Shift>()
        val shiftsArr = root.optJSONArray("shifts") ?: JSONArray()
        for (i in 0 until shiftsArr.length()) {
            val o = shiftsArr.optJSONObject(i) ?: continue
            shifts.add(
                Shift(
                    id = o.getLong("id"),
                    jobId = o.getLong("jobId"),
                    startTimeMs = o.getLong("startTimeMs"),
                    endTimeMs = if (o.isNull("endTimeMs")) null else o.getLong("endTimeMs"),
                    status = ShiftStatus.fromDb(o.optString("status", "COMPLETED")),
                    accumulatedPauseMs = o.optLong("accumulatedPauseMs", 0L),
                    pauseStartedMs = if (o.isNull("pauseStartedMs")) null else o.getLong("pauseStartedMs"),
                    hourlyRateSnapshot = o.optDouble("hourlyRateSnapshot", 0.0),
                    currencySnapshot = o.optString("currencySnapshot", "INR"),
                    note = o.optString("note", "")
                )
            )
        }

        val hasBreaksKey = root.has("breaks") && !root.isNull("breaks")
        val breaks = mutableListOf<ShiftBreak>()
        if (hasBreaksKey) {
            val breaksArr = root.getJSONArray("breaks")
            for (i in 0 until breaksArr.length()) {
                val o = breaksArr.optJSONObject(i) ?: continue
                breaks.add(
                    ShiftBreak(
                        id = o.getLong("id"),
                        shiftId = o.getLong("shiftId"),
                        startTimeMs = o.getLong("startTimeMs"),
                        endTimeMs = if (o.isNull("endTimeMs")) null else o.getLong("endTimeMs")
                    )
                )
            }
        }

        val notes = mutableListOf<WorkNote>()
        val notesArr = root.optJSONArray("notes") ?: JSONArray()
        for (i in 0 until notesArr.length()) {
            val o = notesArr.optJSONObject(i) ?: continue
            notes.add(
                WorkNote(
                    id = o.getLong("id"),
                    title = o.optString("title", ""),
                    body = o.optString("body", ""),
                    jobId = if (o.isNull("jobId")) null else o.getLong("jobId"),
                    createdAt = o.optLong("createdAt", System.currentTimeMillis()),
                    updatedAt = o.optLong("updatedAt", System.currentTimeMillis())
                )
            )
        }

        val reminders = mutableListOf<Reminder>()
        val remArr = root.optJSONArray("reminders") ?: JSONArray()
        for (i in 0 until remArr.length()) {
            val o = remArr.optJSONObject(i) ?: continue
            reminders.add(
                Reminder(
                    id = o.getLong("id"),
                    title = o.optString("title", ""),
                    message = o.optString("message", ""),
                    hour = o.optInt("hour", 9),
                    minute = o.optInt("minute", 0),
                    repeatDaysMask = o.optInt("repeatDaysMask", 0),
                    oneTimeEpochDay = if (o.isNull("oneTimeEpochDay")) null else o.getLong("oneTimeEpochDay"),
                    enabled = o.optBoolean("enabled", true),
                    createdAt = o.optLong("createdAt", System.currentTimeMillis())
                )
            )
        }

        db.replaceAllData(
            jobs = jobs,
            shifts = shifts,
            breaks = breaks,
            notes = notes,
            reminders = reminders,
            synthesizeMissingBreaks = !hasBreaksKey
        )
        shifts.size
    }

    fun performDailyAutoBackup(context: Context, db: WorkLogDbHelper, prefs: WorkLogPrefs): Result<String> = runCatching {
        val treeUriStr = prefs.backupTreeUri ?: error("No backup folder selected.")
        val tree = DocumentFile.fromTreeUri(context, Uri.parse(treeUriStr))
            ?: error("Backup folder is inaccessible.")
        if (!tree.canWrite()) error("No write permission to backup folder.")

        val fileName = "${AUTO_PREFIX}${LocalDate.now()}.json"
        val existing = tree.findFile(fileName)
        existing?.delete()

        val target = tree.createFile("application/json", fileName)
            ?: error("Failed to create daily backup file.")
        val json = buildBackupJson(db)
        context.contentResolver.openOutputStream(target.uri, "wt")?.use { out ->
            out.write(json.toByteArray(Charsets.UTF_8))
            out.flush()
        } ?: error("Failed to write daily backup file.")

        val autoFiles = tree.listFiles()
            .filter { it.isFile && (it.name ?: "").startsWith(AUTO_PREFIX) && (it.name ?: "").endsWith(".json") }
            .sortedByDescending { it.name ?: "" }
        if (autoFiles.size > MAX_AUTO_FILES) {
            autoFiles.drop(MAX_AUTO_FILES).forEach { it.delete() }
        }

        prefs.lastBackupMs = System.currentTimeMillis()
        fileName
    }

    private fun parseDateMillis(obj: JSONObject, key: String, fallback: Long = 0L): Long {
        val raw = obj.opt(key) ?: return fallback
        if (raw is Number) return raw.toLong()
        if (raw is JSONObject) return raw.optLong("time", fallback)
        val txt = raw.toString().trim()
        txt.toLongOrNull()?.let { return it }
        return try {
            java.time.Instant.parse(txt).toEpochMilli()
        } catch (_: Exception) {
            try {
                java.time.LocalDate.parse(txt).atStartOfDay(java.time.ZoneId.systemDefault()).toInstant().toEpochMilli()
            } catch (_: Exception) {
                fallback
            }
        }
    }
}
