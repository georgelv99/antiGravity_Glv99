package com.twsstock.app.data

import android.content.ContentValues
import android.content.Context
import android.database.Cursor
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import kotlin.math.abs
import kotlin.math.round

class StockDatabaseHelper(context: Context) : SQLiteOpenHelper(
    context,
    DB_NAME,
    null,
    DB_VERSION
) {

    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL(
            """
            CREATE TABLE $TABLE_HOLDINGS (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                code TEXT NOT NULL,
                name TEXT NOT NULL,
                shares REAL NOT NULL,
                cost REAL NOT NULL,
                price REAL NOT NULL,
                change REAL NOT NULL DEFAULT 0,
                change_pct REAL NOT NULL DEFAULT 0,
                volume INTEGER NOT NULL DEFAULT 0,
                bid REAL NOT NULL DEFAULT 0,
                ask REAL NOT NULL DEFAULT 0,
                quote_time TEXT NOT NULL DEFAULT '',
                quote_source TEXT NOT NULL DEFAULT '',
                buy_date TEXT NOT NULL DEFAULT '',
                updated_at INTEGER NOT NULL,
                deleted_at INTEGER
            )
            """.trimIndent()
        )
        db.execSQL("CREATE INDEX idx_holdings_code ON $TABLE_HOLDINGS(code)")
        db.execSQL("CREATE INDEX idx_holdings_deleted ON $TABLE_HOLDINGS(deleted_at)")

        db.execSQL(
            """
            CREATE TABLE $TABLE_TRADES (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                date TEXT NOT NULL,
                code TEXT NOT NULL,
                name TEXT NOT NULL,
                shares REAL NOT NULL,
                cost REAL NOT NULL,
                sell_price REAL NOT NULL,
                profit REAL NOT NULL,
                profit_pct REAL NOT NULL,
                note TEXT NOT NULL DEFAULT '',
                created_at INTEGER NOT NULL,
                deleted_at INTEGER
            )
            """.trimIndent()
        )
        db.execSQL("CREATE INDEX idx_trades_date ON $TABLE_TRADES(date DESC)")
        db.execSQL("CREATE INDEX idx_trades_deleted ON $TABLE_TRADES(deleted_at)")
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        if (oldVersion < 2) {
            runCatching {
                db.execSQL("ALTER TABLE $TABLE_HOLDINGS ADD COLUMN buy_date TEXT NOT NULL DEFAULT ''")
            }
        }
    }

    // ==================== HOLDINGS ====================

    fun getActiveHoldings(): List<HoldingRecord> {
        val list = mutableListOf<HoldingRecord>()
        readableDatabase.rawQuery(
            "SELECT * FROM $TABLE_HOLDINGS WHERE deleted_at IS NULL ORDER BY buy_date ASC, id ASC",
            null
        ).use { c ->
            while (c.moveToNext()) list.add(cursorToHolding(c))
        }
        return list
    }

    fun getDeletedHoldings(): List<HoldingRecord> {
        val list = mutableListOf<HoldingRecord>()
        readableDatabase.rawQuery(
            "SELECT * FROM $TABLE_HOLDINGS WHERE deleted_at IS NOT NULL ORDER BY deleted_at DESC",
            null
        ).use { c ->
            while (c.moveToNext()) list.add(cursorToHolding(c))
        }
        return list
    }

    fun getActiveHoldingsByCodeFifo(code: String): List<HoldingRecord> {
        val list = mutableListOf<HoldingRecord>()
        readableDatabase.rawQuery(
            "SELECT * FROM $TABLE_HOLDINGS WHERE code = ? AND deleted_at IS NULL ORDER BY buy_date ASC, id ASC",
            arrayOf(code.trim().uppercase())
        ).use { c ->
            while (c.moveToNext()) list.add(cursorToHolding(c))
        }
        return list
    }

    /**
     * Adds a new purchase lot for a stock (preserving separate buy batches for FIFO tracking).
     */
    fun addHoldingLot(record: HoldingRecord): Long {
        val cleanCode = StockDataCodec.normalizeTaiwanStockCode(record.code, record.name)
        return insertHolding(record.copy(code = cleanCode, deletedAt = null))
    }

    fun insertHolding(record: HoldingRecord): Long {
        val cv = holdingToValues(record)
        return writableDatabase.insert(TABLE_HOLDINGS, null, cv)
    }

    fun updateHolding(record: HoldingRecord): Int {
        val cv = holdingToValues(record)
        return writableDatabase.update(
            TABLE_HOLDINGS,
            cv,
            "id = ?",
            arrayOf(record.id.toString())
        )
    }

    fun updateHoldingQuotes(quotes: Map<String, StockQuote>) {
        if (quotes.isEmpty()) return
        val db = writableDatabase
        val now = System.currentTimeMillis()
        db.beginTransaction()
        try {
            for ((code, q) in quotes) {
                val cv = ContentValues().apply {
                    if (q.name.isNotBlank()) put("name", q.name)
                    put("price", q.price)
                    put("change", q.change)
                    put("change_pct", q.changePct)
                    put("volume", q.volume)
                    put("bid", q.bid)
                    put("ask", q.ask)
                    put("quote_time", q.quoteTime)
                    put("quote_source", q.source)
                    put("updated_at", now)
                }
                db.update(
                    TABLE_HOLDINGS,
                    cv,
                    "code = ? AND deleted_at IS NULL",
                    arrayOf(code.trim().uppercase())
                )
            }
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
    }

    fun softDeleteHolding(id: Long): Int {
        val cv = ContentValues().apply {
            put("deleted_at", System.currentTimeMillis())
        }
        return writableDatabase.update(TABLE_HOLDINGS, cv, "id = ?", arrayOf(id.toString()))
    }

    fun restoreHolding(id: Long): Boolean {
        val db = writableDatabase
        val cv = ContentValues().apply {
            putNull("deleted_at")
            put("updated_at", System.currentTimeMillis())
        }
        return db.update(TABLE_HOLDINGS, cv, "id = ?", arrayOf(id.toString())) > 0
    }

    fun purgeHolding(id: Long): Int =
        writableDatabase.delete(TABLE_HOLDINGS, "id = ?", arrayOf(id.toString()))

    // ==================== TRADES ====================

    fun getActiveTrades(): List<TradeRecord> {
        val list = mutableListOf<TradeRecord>()
        readableDatabase.rawQuery(
            "SELECT * FROM $TABLE_TRADES WHERE deleted_at IS NULL ORDER BY date DESC, id DESC",
            null
        ).use { c ->
            while (c.moveToNext()) list.add(cursorToTrade(c))
        }
        return list
    }

    fun getDeletedTrades(): List<TradeRecord> {
        val list = mutableListOf<TradeRecord>()
        readableDatabase.rawQuery(
            "SELECT * FROM $TABLE_TRADES WHERE deleted_at IS NOT NULL ORDER BY deleted_at DESC",
            null
        ).use { c ->
            while (c.moveToNext()) list.add(cursorToTrade(c))
        }
        return list
    }

    fun insertTrade(record: TradeRecord): Long {
        val cv = tradeToValues(record)
        return writableDatabase.insert(TABLE_TRADES, null, cv)
    }

    fun updateTrade(record: TradeRecord): Int {
        val cv = tradeToValues(record)
        return writableDatabase.update(TABLE_TRADES, cv, "id = ?", arrayOf(record.id.toString()))
    }

    fun softDeleteTrade(id: Long): Int {
        val cv = ContentValues().apply {
            put("deleted_at", System.currentTimeMillis())
        }
        return writableDatabase.update(TABLE_TRADES, cv, "id = ?", arrayOf(id.toString()))
    }

    fun restoreTrade(id: Long): Boolean {
        val cv = ContentValues().apply {
            putNull("deleted_at")
        }
        return writableDatabase.update(TABLE_TRADES, cv, "id = ?", arrayOf(id.toString())) > 0
    }

    fun purgeTrade(id: Long): Int =
        writableDatabase.delete(TABLE_TRADES, "id = ?", arrayOf(id.toString()))

    fun restoreAllTrash(): Int {
        var count = 0
        getDeletedHoldings().forEach {
            if (restoreHolding(it.id)) count++
        }
        getDeletedTrades().forEach {
            if (restoreTrade(it.id)) count++
        }
        return count
    }

    fun emptyTrash(): Int {
        val db = writableDatabase
        val h = db.delete(TABLE_HOLDINGS, "deleted_at IS NOT NULL", null)
        val t = db.delete(TABLE_TRADES, "deleted_at IS NOT NULL", null)
        return h + t
    }

    /**
     * Repairs Taiwan ETF stock codes that lost leading zeros from spreadsheet imports (e.g. 9816 -> 009816).
     */
    fun repairLeadingZeroStockCodes(): Int {
        var fixed = 0
        val db = writableDatabase
        db.beginTransaction()
        try {
            db.rawQuery("SELECT id, code, name FROM $TABLE_TRADES", null).use { c ->
                while (c.moveToNext()) {
                    val id = c.getLong(0)
                    val code = c.getString(1) ?: continue
                    val name = c.getString(2) ?: ""
                    val repaired = StockDataCodec.normalizeTaiwanStockCode(code, name)
                    if (repaired != code) {
                        val cv = ContentValues().apply { put("code", repaired) }
                        db.update(TABLE_TRADES, cv, "id = ?", arrayOf(id.toString()))
                        fixed++
                    }
                }
            }
            db.rawQuery("SELECT id, code, name FROM $TABLE_HOLDINGS", null).use { c ->
                while (c.moveToNext()) {
                    val id = c.getLong(0)
                    val code = c.getString(1) ?: continue
                    val name = c.getString(2) ?: ""
                    val repaired = StockDataCodec.normalizeTaiwanStockCode(code, name)
                    if (repaired != code) {
                        val cv = ContentValues().apply { put("code", repaired) }
                        db.update(TABLE_HOLDINGS, cv, "id = ?", arrayOf(id.toString()))
                        fixed++
                    }
                }
            }
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
        return fixed
    }

    fun importTradesDeduplicated(incoming: List<TradeRecord>): Pair<Int, Int> {
        val existing = getActiveTrades()
        var imported = 0
        var skipped = 0
        val db = writableDatabase
        db.beginTransaction()
        try {
            val existingPool = existing.toMutableList()
            for (rec in incoming) {
                val duplicate = existingPool.any { ex ->
                    ex.date == rec.date &&
                        ex.code.equals(rec.code, ignoreCase = true) &&
                        abs(ex.shares - rec.shares) < 0.0005 &&
                        abs(ex.cost - rec.cost) < 0.005 &&
                        abs(ex.sellPrice - rec.sellPrice) < 0.005
                }
                if (duplicate) {
                    skipped++
                } else {
                    val clean = rec.copy(code = rec.code.trim().uppercase(), deletedAt = null)
                    val newId = db.insert(TABLE_TRADES, null, tradeToValues(clean))
                    if (newId > 0) {
                        imported++
                        existingPool.add(clean.copy(id = newId))
                    }
                }
            }
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
        return Pair(imported, skipped)
    }

    fun importHoldingsMerged(incoming: List<HoldingRecord>): Pair<Int, Int> {
        var added = 0
        var updated = 0
        val existingPool = getActiveHoldings().toMutableList()
        for (rec in incoming) {
            val cleanCode = StockDataCodec.normalizeTaiwanStockCode(rec.code, rec.name)
            if (cleanCode.isEmpty()) continue
            val exactMatch = existingPool.firstOrNull { ex ->
                ex.code.equals(cleanCode, ignoreCase = true) &&
                    ex.buyDate == rec.buyDate &&
                    abs(ex.shares - rec.shares) < 0.0005 &&
                    abs(ex.cost - rec.cost) < 0.005
            }
            if (exactMatch != null) {
                updateHolding(
                    exactMatch.copy(
                        name = rec.name.ifBlank { exactMatch.name },
                        price = if (rec.price > 0.0) rec.price else exactMatch.price,
                        updatedAt = System.currentTimeMillis()
                    )
                )
                updated++
            } else {
                val cleanRec = rec.copy(code = cleanCode, deletedAt = null)
                val newId = insertHolding(cleanRec)
                if (newId > 0) {
                    added++
                    existingPool.add(cleanRec.copy(id = newId))
                }
            }
        }
        return Pair(added, updated)
    }

    // ==================== MAPPERS ====================

    private fun holdingToValues(r: HoldingRecord): ContentValues = ContentValues().apply {
        put("code", r.code.trim().uppercase())
        put("name", r.name.trim())
        put("shares", r.shares)
        put("cost", r.cost)
        put("price", r.price)
        put("change", r.change)
        put("change_pct", r.changePct)
        put("volume", r.volume)
        put("bid", r.bid)
        put("ask", r.ask)
        put("quote_time", r.quoteTime)
        put("quote_source", r.quoteSource)
        put("buy_date", r.buyDate.trim())
        put("updated_at", r.updatedAt)
        if (r.deletedAt == null) putNull("deleted_at") else put("deleted_at", r.deletedAt)
    }

    private fun cursorToHolding(c: Cursor): HoldingRecord {
        val delIdx = c.getColumnIndexOrThrow("deleted_at")
        val buyDateIdx = c.getColumnIndex("buy_date")
        return HoldingRecord(
            id = c.getLong(c.getColumnIndexOrThrow("id")),
            code = c.getString(c.getColumnIndexOrThrow("code")),
            name = c.getString(c.getColumnIndexOrThrow("name")),
            shares = c.getDouble(c.getColumnIndexOrThrow("shares")),
            cost = c.getDouble(c.getColumnIndexOrThrow("cost")),
            price = c.getDouble(c.getColumnIndexOrThrow("price")),
            change = c.getDouble(c.getColumnIndexOrThrow("change")),
            changePct = c.getDouble(c.getColumnIndexOrThrow("change_pct")),
            volume = c.getLong(c.getColumnIndexOrThrow("volume")),
            bid = c.getDouble(c.getColumnIndexOrThrow("bid")),
            ask = c.getDouble(c.getColumnIndexOrThrow("ask")),
            quoteTime = c.getString(c.getColumnIndexOrThrow("quote_time")) ?: "",
            quoteSource = c.getString(c.getColumnIndexOrThrow("quote_source")) ?: "",
            buyDate = if (buyDateIdx >= 0) c.getString(buyDateIdx) ?: "" else "",
            updatedAt = c.getLong(c.getColumnIndexOrThrow("updated_at")),
            deletedAt = if (c.isNull(delIdx)) null else c.getLong(delIdx)
        )
    }

    private fun tradeToValues(r: TradeRecord): ContentValues = ContentValues().apply {
        put("date", r.date.trim())
        put("code", r.code.trim().uppercase())
        put("name", r.name.trim())
        put("shares", r.shares)
        put("cost", r.cost)
        put("sell_price", r.sellPrice)
        put("profit", r.profit)
        put("profit_pct", r.profitPct)
        put("note", r.note.trim())
        put("created_at", r.createdAt)
        if (r.deletedAt == null) putNull("deleted_at") else put("deleted_at", r.deletedAt)
    }

    private fun cursorToTrade(c: Cursor): TradeRecord {
        val delIdx = c.getColumnIndexOrThrow("deleted_at")
        return TradeRecord(
            id = c.getLong(c.getColumnIndexOrThrow("id")),
            date = c.getString(c.getColumnIndexOrThrow("date")),
            code = c.getString(c.getColumnIndexOrThrow("code")),
            name = c.getString(c.getColumnIndexOrThrow("name")),
            shares = c.getDouble(c.getColumnIndexOrThrow("shares")),
            cost = c.getDouble(c.getColumnIndexOrThrow("cost")),
            sellPrice = c.getDouble(c.getColumnIndexOrThrow("sell_price")),
            profit = c.getDouble(c.getColumnIndexOrThrow("profit")),
            profitPct = c.getDouble(c.getColumnIndexOrThrow("profit_pct")),
            note = c.getString(c.getColumnIndexOrThrow("note")) ?: "",
            createdAt = c.getLong(c.getColumnIndexOrThrow("created_at")),
            deletedAt = if (c.isNull(delIdx)) null else c.getLong(delIdx)
        )
    }

    companion object {
        private const val DB_NAME = "tws_stock.db"
        private const val DB_VERSION = 2
        private const val TABLE_HOLDINGS = "holdings"
        private const val TABLE_TRADES = "trades"

        fun round2(v: Double): Double = round(v * 100.0) / 100.0
        fun round4(v: Double): Double = round(v * 10000.0) / 10000.0
    }
}
