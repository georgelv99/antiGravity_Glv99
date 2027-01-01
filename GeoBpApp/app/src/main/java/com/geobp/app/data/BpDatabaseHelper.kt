package com.geobp.app.data

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper

class BpDatabaseHelper(context: Context) : SQLiteOpenHelper(context, DB_NAME, null, DB_VERSION) {

    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL(
            """
            CREATE TABLE $TABLE_RECORDS (
                id TEXT PRIMARY KEY,
                timestamp TEXT NOT NULL,
                date TEXT NOT NULL,
                time TEXT NOT NULL,
                sys INTEGER NOT NULL,
                dia INTEGER NOT NULL,
                hr INTEGER NOT NULL,
                med_status TEXT NOT NULL DEFAULT 'NONE',
                temperature REAL,
                location_name TEXT NOT NULL DEFAULT '',
                note TEXT NOT NULL DEFAULT ''
            )
            """.trimIndent()
        )
        db.execSQL("CREATE INDEX idx_records_timestamp ON $TABLE_RECORDS(timestamp)")
        db.execSQL("CREATE INDEX idx_records_date ON $TABLE_RECORDS(date)")
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        // Future schema migrations go here
    }

    fun getAllRecords(): List<BpRecord> {
        val list = mutableListOf<BpRecord>()
        readableDatabase.query(
            TABLE_RECORDS,
            null,
            null,
            null,
            null,
            null,
            "timestamp ASC, id ASC"
        ).use { cursor ->
            val idIdx = cursor.getColumnIndexOrThrow("id")
            val tsIdx = cursor.getColumnIndexOrThrow("timestamp")
            val dateIdx = cursor.getColumnIndexOrThrow("date")
            val timeIdx = cursor.getColumnIndexOrThrow("time")
            val sysIdx = cursor.getColumnIndexOrThrow("sys")
            val diaIdx = cursor.getColumnIndexOrThrow("dia")
            val hrIdx = cursor.getColumnIndexOrThrow("hr")
            val medIdx = cursor.getColumnIndexOrThrow("med_status")
            val tempIdx = cursor.getColumnIndexOrThrow("temperature")
            val locIdx = cursor.getColumnIndexOrThrow("location_name")
            val noteIdx = cursor.getColumnIndexOrThrow("note")

            while (cursor.moveToNext()) {
                list.add(
                    BpRecord(
                        id = cursor.getString(idIdx),
                        timestamp = cursor.getString(tsIdx),
                        date = cursor.getString(dateIdx),
                        time = cursor.getString(timeIdx),
                        sys = cursor.getInt(sysIdx),
                        dia = cursor.getInt(diaIdx),
                        hr = cursor.getInt(hrIdx),
                        medStatus = MedStatus.fromString(cursor.getString(medIdx)),
                        temperature = if (cursor.isNull(tempIdx)) null else cursor.getDouble(tempIdx),
                        locationName = cursor.getString(locIdx).orEmpty(),
                        note = cursor.getString(noteIdx).orEmpty()
                    )
                )
            }
        }
        return list
    }

    fun insertRecord(record: BpRecord) {
        writableDatabase.insertWithOnConflict(
            TABLE_RECORDS,
            null,
            record.toContentValues(),
            SQLiteDatabase.CONFLICT_REPLACE
        )
    }

    fun updateRecord(record: BpRecord) {
        writableDatabase.update(
            TABLE_RECORDS,
            record.toContentValues(),
            "id = ?",
            arrayOf(record.id)
        )
    }

    fun deleteRecord(id: String) {
        writableDatabase.delete(TABLE_RECORDS, "id = ?", arrayOf(id))
    }

    fun importRecords(incoming: List<BpRecord>): ImportResult {
        val existing = getAllRecords()
        val existingIds = existing.map { it.id }.toHashSet()
        val existingSignatures = existing.map { signatureOf(it) }.toHashSet()

        var imported = 0
        var skipped = 0
        val db = writableDatabase
        db.beginTransaction()
        try {
            for (rec in incoming) {
                val sig = signatureOf(rec)
                if (existingIds.contains(rec.id) || existingSignatures.contains(sig)) {
                    skipped++
                    continue
                }
                db.insertWithOnConflict(
                    TABLE_RECORDS,
                    null,
                    rec.toContentValues(),
                    SQLiteDatabase.CONFLICT_IGNORE
                )
                existingIds.add(rec.id)
                existingSignatures.add(sig)
                imported++
            }
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
        return ImportResult(
            importedCount = imported,
            skippedCount = skipped,
            totalRead = incoming.size
        )
    }

    private fun signatureOf(r: BpRecord): String {
        return "${r.date}|${r.time}|${r.sys}|${r.dia}|${r.hr}"
    }

    private fun BpRecord.toContentValues(): ContentValues = ContentValues().apply {
        put("id", id)
        put("timestamp", timestamp)
        put("date", date)
        put("time", time)
        put("sys", sys)
        put("dia", dia)
        put("hr", hr)
        put("med_status", medStatus.code)
        if (temperature != null) {
            put("temperature", temperature)
        } else {
            putNull("temperature")
        }
        put("location_name", locationName)
        put("note", note)
    }

    companion object {
        private const val DB_NAME = "geobp.db"
        private const val DB_VERSION = 1
        private const val TABLE_RECORDS = "bp_records"
    }
}
