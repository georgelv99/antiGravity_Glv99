package com.twsstock.app.data

import org.json.JSONArray
import org.json.JSONObject
import org.w3c.dom.Element
import java.io.ByteArrayInputStream
import java.io.OutputStream
import java.nio.charset.Charset
import java.nio.charset.StandardCharsets
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream
import javax.xml.parsers.DocumentBuilderFactory
import kotlin.math.floor
import kotlin.math.round

/**
 * Pure Kotlin multi-format codec supporting:
 * - Export: Standard 3-sheet .xlsx workbook, full lossless .json backup, UTF-8 BOM .csv
 * - Import: Auto-detects .xlsx (Google Sheets / Excel / this app), .csv / .tsv (UTF-8 / Big5),
 *           and .json (this app backup, legacy TWS HTML localStorage JSON, legacy GAS history JSON).
 */
object StockDataCodec {

    private val EXCEL_EPOCH: LocalDate = LocalDate.of(1899, 12, 30)
    private val DATE_FMT: DateTimeFormatter = DateTimeFormatter.ofPattern("yyyy-MM-dd")

    private val TRADE_HEADERS = listOf(
        "賣出日期", "股號", "股名", "張數", "買進成本", "賣出價格", "已實現損益", "報酬率(%)", "備註"
    )
    private val HOLDING_HEADERS = listOf(
        "股號", "股名", "持股張數", "成本", "現價", "投入成本", "目前市值", "未實現損益", "報酬率(%)", "買進日期"
    )
    private val META_HEADERS = listOf("項目", "內容")

    // ==================== EXPORT ====================

    fun writeXlsx(
        trades: List<TradeRecord>,
        holdings: List<HoldingRecord>,
        totalCapital: Double,
        strategyNotes: String,
        out: OutputStream
    ) {
        val sharedStrings = LinkedHashMap<String, Int>()
        fun sstIndex(value: String): Int = sharedStrings.getOrPut(value) { sharedStrings.size }

        val tradeSheetXml = buildTradeSheetXml(trades, ::sstIndex)
        val holdingSheetXml = buildHoldingSheetXml(holdings, ::sstIndex)
        val metaSheetXml = buildMetaSheetXml(totalCapital, strategyNotes, ::sstIndex)

        val sstXml = StringBuilder(4096).apply {
            append("""<?xml version="1.0" encoding="UTF-8" standalone="yes"?>""")
            append(
                """<sst xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main" """ +
                    """count="${sharedStrings.size}" uniqueCount="${sharedStrings.size}">"""
            )
            for (str in sharedStrings.keys) {
                append("""<si><t xml:space="preserve">${escapeXml(str)}</t></si>""")
            }
            append("</sst>")
        }.toString()

        ZipOutputStream(out).use { zos ->
            putZipEntry(zos, "[Content_Types].xml", CONTENT_TYPES_XML)
            putZipEntry(zos, "_rels/.rels", ROOT_RELS_XML)
            putZipEntry(zos, "xl/workbook.xml", WORKBOOK_XML)
            putZipEntry(zos, "xl/_rels/workbook.xml.rels", WORKBOOK_RELS_XML)
            putZipEntry(zos, "xl/styles.xml", STYLES_XML)
            putZipEntry(zos, "xl/sharedStrings.xml", sstXml)
            putZipEntry(zos, "xl/worksheets/sheet1.xml", tradeSheetXml)
            putZipEntry(zos, "xl/worksheets/sheet2.xml", holdingSheetXml)
            putZipEntry(zos, "xl/worksheets/sheet3.xml", metaSheetXml)
        }
    }

    fun writeJsonBackup(
        trades: List<TradeRecord>,
        holdings: List<HoldingRecord>,
        totalCapital: Double,
        strategyNotes: String,
        out: OutputStream
    ) {
        val root = JSONObject().apply {
            put("app", "TwsStockApp")
            put("version", 2)
            put("exportedAt", System.currentTimeMillis())
            put("totalCapital", totalCapital)
            put("notes", strategyNotes)

            val hArr = JSONArray()
            holdings.forEach { h ->
                hArr.put(JSONObject().apply {
                    put("code", h.code)
                    put("name", h.name)
                    put("shares", h.shares)
                    put("cost", h.cost)
                    put("price", h.price)
                    put("change", h.change)
                    put("changePct", h.changePct)
                    put("volume", h.volume)
                    put("buyDate", h.buyDate)
                })
            }
            put("holdings", hArr)

            val tArr = JSONArray()
            trades.forEach { t ->
                tArr.put(JSONObject().apply {
                    put("date", t.date)
                    put("code", t.code)
                    put("name", t.name)
                    put("shares", t.shares)
                    put("cost", t.cost)
                    put("sellPrice", t.sellPrice)
                    put("profit", t.profit)
                    put("profitPct", round2(t.profitPct))
                    put("note", t.note)
                })
            }
            put("trades", tArr)
        }
        out.write(root.toString(2).toByteArray(StandardCharsets.UTF_8))
    }

    fun writeCsvTrades(trades: List<TradeRecord>, out: OutputStream) {
        // UTF-8 BOM for seamless Chinese display in Excel
        out.write(byteArrayOf(0xEF.toByte(), 0xBB.toByte(), 0xBF.toByte()))
        val sb = StringBuilder()
        sb.appendLine(TRADE_HEADERS.joinToString(",") { csvEscape(it) })
        trades.sortedByDescending { it.date }.forEach { t ->
            sb.appendLine(
                listOf(
                    t.date,
                    t.code,
                    t.name,
                    formatDecimal(t.shares),
                    formatDecimal(t.cost),
                    formatDecimal(t.sellPrice),
                    t.profitRounded.toString(),
                    String.format(Locale.US, "%.2f", t.profitPct),
                    t.note
                ).joinToString(",") { csvEscape(it) }
            )
        }
        out.write(sb.toString().toByteArray(StandardCharsets.UTF_8))
    }

    // ==================== IMPORT (AUTO-DETECT) ====================

    fun parseAnyBytes(bytes: ByteArray): ParsedImportPayload {
        if (bytes.isEmpty()) throw IllegalArgumentException("檔案內容為空")

        // 1. ZIP / XLSX magic header "PK"
        if (bytes.size >= 4 && bytes[0] == 0x50.toByte() && bytes[1] == 0x4B.toByte()) {
            return readXlsx(bytes)
        }

        // Decode text (strip UTF-8 BOM if present, fallback to Big5 if invalid UTF-8)
        val text = decodeTextSmart(bytes).trim()
        if (text.isEmpty()) throw IllegalArgumentException("檔案內容為空")

        // 2. JSON
        if (text.startsWith("{") || text.startsWith("[")) {
            return readJson(text)
        }

        // 3. CSV / TSV
        return readDelimitedText(text)
    }

    fun parsePastedText(rawText: String): ParsedImportPayload {
        val text = rawText.trim()
        if (text.isEmpty()) throw IllegalArgumentException("貼上的內容為空")
        return if (text.startsWith("{") || text.startsWith("[")) {
            readJson(text)
        } else {
            readDelimitedText(text)
        }
    }

    internal fun readJson(text: String): ParsedImportPayload {
        val trades = mutableListOf<TradeRecord>()
        val holdings = mutableListOf<HoldingRecord>()
        var capital: Double? = null
        var notes: String? = null
        var formatLabel = "JSON 備份"

        if (text.startsWith("[")) {
            val arr = JSONArray(text)
            formatLabel = "JSON 陣列（舊版紀錄）"
            parseJsonArraySmart(arr, trades, holdings)
            return ParsedImportPayload(trades, holdings, capital, notes, formatLabel)
        }

        val root = JSONObject(text)

        if (root.has("totalCapital") && !root.isNull("totalCapital")) {
            root.optDouble("totalCapital").takeIf { !it.isNaN() && it > 0 }?.let { capital = it }
        }
        val rawNotes = root.optString("notes", root.optString("strategyNotes", ""))
        if (rawNotes.isNotBlank()) notes = rawNotes

        // New app format or legacy localStorage["tw_stock_tracker_v1"]
        root.optJSONArray("holdings")?.let { arr ->
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                parseHoldingJsonObject(obj)?.let { holdings.add(it) }
            }
            if (!root.has("trades") && !root.has("data")) {
                formatLabel = "舊版網頁本機設定 (JSON)"
            }
        }

        val tradeArray = root.optJSONArray("trades")
            ?: root.optJSONArray("history")
            ?: root.optJSONArray("records")
            ?: root.optJSONArray("data")
        if (tradeArray != null) {
            if (root.has("status") && root.has("data")) {
                formatLabel = "舊版試算表 API (JSON)"
            }
            parseJsonArraySmart(tradeArray, trades, holdings)
        }

        return ParsedImportPayload(trades, holdings, capital, notes, formatLabel)
    }

    private fun parseJsonArraySmart(
        arr: JSONArray,
        tradesOut: MutableList<TradeRecord>,
        holdingsOut: MutableList<HoldingRecord>
    ) {
        for (i in 0 until arr.length()) {
            val obj = arr.optJSONObject(i) ?: continue
            val hasSell = obj.has("sellPrice") || obj.has("sell_price") || obj.has("賣出價格") || obj.has("date") || obj.has("賣出日期")
            if (hasSell) {
                parseTradeJsonObject(obj)?.let { tradesOut.add(it) }
            } else {
                parseHoldingJsonObject(obj)?.let { holdingsOut.add(it) }
            }
        }
    }

    private fun parseTradeJsonObject(obj: JSONObject): TradeRecord? {
        val rawCode = obj.optString("code", obj.optString("股號", "")).trim().uppercase()
        val rawName = obj.optString("name", obj.optString("股名", "")).trim()
        val (code, name) = splitCodeAndName(rawCode, rawName)
        if (code.isEmpty()) return null

        val date = parseDate(
            obj.optString("date", obj.optString("sellDate", obj.optString("賣出日期", obj.optString("日期", ""))))
        ).ifEmpty { LocalDate.now().format(DATE_FMT) }

        val shares = parseDoubleLoose(obj.opt("shares")?.toString() ?: obj.opt("張數")?.toString()) ?: return null
        val cost = parseDoubleLoose(obj.opt("cost")?.toString() ?: obj.opt("買進成本")?.toString()) ?: return null
        val sellPrice = parseDoubleLoose(
            obj.opt("sellPrice")?.toString()
                ?: obj.opt("sell_price")?.toString()
                ?: obj.opt("賣出價格")?.toString()
        ) ?: return null
        if (shares <= 0.0 || sellPrice <= 0.0) return null

        val profit = parseDoubleLoose(obj.opt("profit")?.toString() ?: obj.opt("已實現損益")?.toString())
            ?: TradeRecord.computeProfit(cost, sellPrice, shares)
        val profitPct = parseDoubleLoose(obj.opt("profitPct")?.toString() ?: obj.opt("報酬率")?.toString())
            ?: TradeRecord.computeProfitPct(cost, sellPrice)
        val note = obj.optString("note", obj.optString("備註", "")).trim()

        return TradeRecord(
            date = date,
            code = code,
            name = name.ifEmpty { code },
            shares = shares,
            cost = cost,
            sellPrice = sellPrice,
            profit = profit,
            profitPct = profitPct,
            note = note
        )
    }

    private fun parseHoldingJsonObject(obj: JSONObject): HoldingRecord? {
        val rawCode = obj.optString("code", obj.optString("股號", "")).trim().uppercase()
        val rawName = obj.optString("name", obj.optString("股名", "")).trim()
        val (code, name) = splitCodeAndName(rawCode, rawName)
        if (code.isEmpty()) return null

        val shares = parseDoubleLoose(obj.opt("shares")?.toString() ?: obj.opt("持股張數")?.toString()) ?: 0.0
        val cost = parseDoubleLoose(obj.opt("cost")?.toString() ?: obj.opt("成本")?.toString()) ?: 0.0
        val price = parseDoubleLoose(obj.opt("price")?.toString() ?: obj.opt("現價")?.toString()) ?: cost
        val change = parseDoubleLoose(obj.opt("change")?.toString()) ?: 0.0
        val changePct = parseDoubleLoose(obj.opt("changePct")?.toString()) ?: 0.0
        val volume = parseDoubleLoose(obj.opt("volume")?.toString())?.toLong() ?: 0L
        val buyDate = parseDate(obj.optString("buyDate", obj.optString("買進日期", "")))

        return HoldingRecord(
            code = code,
            name = name.ifEmpty { code },
            shares = shares,
            cost = cost,
            price = price,
            change = change,
            changePct = changePct,
            volume = volume,
            buyDate = buyDate
        )
    }

    internal fun readXlsx(bytes: ByteArray): ParsedImportPayload {
        val entries = HashMap<String, ByteArray>()
        ZipInputStream(ByteArrayInputStream(bytes)).use { zis ->
            var entry = zis.nextEntry
            while (entry != null) {
                if (!entry.isDirectory) {
                    entries[entry.name.trimStart('/')] = zis.readBytes()
                }
                zis.closeEntry()
                entry = zis.nextEntry
            }
        }

        val sharedStrings = entries["xl/sharedStrings.xml"]?.let { parseSharedStrings(it) } ?: emptyList()
        val zeroPadWidths = entries["xl/styles.xml"]?.let { parseZeroPadWidthsByStyle(it) } ?: emptyMap()
        val sheetPaths = resolveOrderedSheetPaths(entries)
        if (sheetPaths.isEmpty()) {
            throw IllegalArgumentException("找不到有效的試算表工作表（sheet）")
        }

        val allTrades = mutableListOf<TradeRecord>()
        val allHoldings = mutableListOf<HoldingRecord>()
        var capital: Double? = null
        var notes: String? = null

        for (path in sheetPaths) {
            val sheetBytes = entries[path] ?: continue
            val rows = parseSheetRows(sheetBytes, sharedStrings, zeroPadWidths)
            if (rows.isEmpty()) continue
            classifyAndParseRows(rows, allTrades, allHoldings) { cap, noteText ->
                if (cap != null) capital = cap
                if (!noteText.isNullOrBlank()) notes = noteText
            }
        }

        return ParsedImportPayload(
            trades = allTrades,
            holdings = allHoldings,
            totalCapital = capital,
            strategyNotes = notes,
            formatLabel = "Excel / Google 試算表 (.xlsx)"
        )
    }

    internal fun readDelimitedText(text: String): ParsedImportPayload {
        val lines = text.replace("\r\n", "\n").replace("\r", "\n").split("\n").filter { it.isNotBlank() }
        if (lines.isEmpty()) return ParsedImportPayload(formatLabel = "CSV / 文字")

        // Detect delimiter: tab vs comma
        val firstLine = lines.first()
        val delimiter = if (firstLine.count { it == '\t' } >= firstLine.count { it == ',' } && firstLine.contains('\t')) '\t' else ','

        val rows = lines.map { line ->
            val fields = splitDelimitedLine(line, delimiter)
            val map = LinkedHashMap<Int, String>()
            fields.forEachIndexed { idx, v ->
                val trimmed = v.trim()
                if (trimmed.isNotEmpty()) map[idx] = trimmed
            }
            map
        }.filter { it.isNotEmpty() }

        val trades = mutableListOf<TradeRecord>()
        val holdings = mutableListOf<HoldingRecord>()
        var capital: Double? = null
        var notes: String? = null

        classifyAndParseRows(rows, trades, holdings) { cap, noteText ->
            if (cap != null) capital = cap
            if (!noteText.isNullOrBlank()) notes = noteText
        }

        val label = if (delimiter == '\t') "試算表貼上文字 (TSV)" else "CSV 試算表"
        return ParsedImportPayload(trades, holdings, capital, notes, label)
    }

    private data class SheetColumnMap(
        val date: Int? = null,
        val code: Int? = null,
        val name: Int? = null,
        val codeNameCombined: Int? = null,
        val shares: Int? = null,
        val cost: Int? = null,
        val sellPrice: Int? = null,
        val currentPrice: Int? = null,
        val profit: Int? = null,
        val profitPct: Int? = null,
        val note: Int? = null
    )

    private fun classifyAndParseRows(
        rows: List<Map<Int, String>>,
        tradesOut: MutableList<TradeRecord>,
        holdingsOut: MutableList<HoldingRecord>,
        onMeta: (Double?, String?) -> Unit
    ) {
        val firstRow = rows.first()

        // Check if this is the Settings & Strategy meta sheet
        val firstVals = firstRow.values.map { normalizeHeader(it) }
        if (firstVals.contains("項目") && firstVals.contains("內容")) {
            var cap: Double? = null
            var noteStr: String? = null
            for (i in 1 until rows.size) {
                val key = rows[i][0].orEmpty().trim()
                val value = rows[i][1].orEmpty().trim()
                when {
                    key.contains("總資金") || key.equals("totalCapital", ignoreCase = true) ->
                        cap = parseDoubleLoose(value)
                    key.contains("戰法") || key.contains("筆記") || key.equals("notes", ignoreCase = true) ->
                        if (value.isNotBlank()) noteStr = value
                }
            }
            onMeta(cap, noteStr)
            return
        }

        val colMap = detectSheetHeaders(firstRow)
        val hasTradeHeaders = colMap.sellPrice != null && (colMap.code != null || colMap.codeNameCombined != null)
        val hasHoldingHeaders = !hasTradeHeaders &&
            (colMap.code != null || colMap.codeNameCombined != null) &&
            colMap.shares != null &&
            colMap.cost != null

        when {
            hasTradeHeaders -> parseTradeRows(rows, startIdx = 1, colMap = colMap, out = tradesOut)
            hasHoldingHeaders -> parseHoldingRows(rows, startIdx = 1, colMap = colMap, out = holdingsOut)
            else -> {
                // Legacy positional fallback for original TWS Google Sheet!
                // Typical TWS GAS sheet columns:
                // Layout A (8 cols): 日期, 股號, 股名, 張數, 買進成本, 賣出價格, 已實現損益, 報酬率
                // Layout B (7 cols): 日期, 股號/股名, 張數, 買進成本, 賣出價格, 已實現損益, 報酬率
                val row0LooksLikeHeader = parseDate(firstRow[0].orEmpty()).isEmpty() &&
                    parseDoubleLoose(firstRow[3]) == null &&
                    parseDoubleLoose(firstRow[4]) == null
                val startIdx = if (row0LooksLikeHeader) 1 else 0
                val sampleRow = rows.getOrNull(startIdx) ?: return

                val col2IsNumeric = parseDoubleLoose(sampleRow[2]) != null
                val fallbackMap = if (col2IsNumeric) {
                    // Layout B: [0]=date, [1]=code/name, [2]=shares, [3]=cost, [4]=sellPrice, [5]=profit, [6]=profitPct
                    SheetColumnMap(
                        date = 0, codeNameCombined = 1, shares = 2, cost = 3, sellPrice = 4, profit = 5, profitPct = 6, note = 7
                    )
                } else {
                    // Layout A: [0]=date, [1]=code, [2]=name, [3]=shares, [4]=cost, [5]=sellPrice, [6]=profit, [7]=profitPct
                    SheetColumnMap(
                        date = 0, code = 1, name = 2, shares = 3, cost = 4, sellPrice = 5, profit = 6, profitPct = 7, note = 8
                    )
                }
                parseTradeRows(rows, startIdx = startIdx, colMap = fallbackMap, out = tradesOut)
            }
        }
    }

    private fun parseTradeRows(
        rows: List<Map<Int, String>>,
        startIdx: Int,
        colMap: SheetColumnMap,
        out: MutableList<TradeRecord>
    ) {
        for (i in startIdx until rows.size) {
            val row = rows[i]
            val rawCode = colMap.code?.let { row[it] }.orEmpty()
            val rawName = colMap.name?.let { row[it] }.orEmpty()
            val combined = colMap.codeNameCombined?.let { row[it] }.orEmpty()

            val (code, name) = if (rawCode.isNotBlank()) {
                splitCodeAndName(rawCode, rawName)
            } else {
                splitCodeAndName(combined, rawName)
            }
            if (code.isEmpty()) continue

            val shares = parseDoubleLoose(colMap.shares?.let { row[it] }) ?: continue
            val cost = parseDoubleLoose(colMap.cost?.let { row[it] }) ?: continue
            val sellPrice = parseDoubleLoose(colMap.sellPrice?.let { row[it] }) ?: continue
            if (shares <= 0.0 || sellPrice <= 0.0) continue

            val rawDate = colMap.date?.let { row[it] }.orEmpty()
            val date = parseDate(rawDate).ifEmpty { LocalDate.now().format(DATE_FMT) }

            val profit = parseDoubleLoose(colMap.profit?.let { row[it] })
                ?: TradeRecord.computeProfit(cost, sellPrice, shares)
            val rawPct = parseDoubleLoose(colMap.profitPct?.let { row[it] })
            // Handle Google Sheets percent cell stored as decimal (e.g. 0.0523 when cell wasn't formatted with %)
            val computedPct = TradeRecord.computeProfitPct(cost, sellPrice)
            val profitPct = when {
                rawPct == null -> computedPct
                kotlin.math.abs(rawPct * 100.0 - computedPct) < kotlin.math.abs(rawPct - computedPct) &&
                    kotlin.math.abs(rawPct) < 2.0 &&
                    kotlin.math.abs(computedPct) > 2.0 -> rawPct * 100.0
                else -> rawPct
            }
            val note = colMap.note?.let { row[it] }?.trim().orEmpty()

            out.add(
                TradeRecord(
                    date = date,
                    code = code,
                    name = name.ifEmpty { code },
                    shares = shares,
                    cost = cost,
                    sellPrice = sellPrice,
                    profit = profit,
                    profitPct = profitPct,
                    note = note
                )
            )
        }
    }

    private fun parseHoldingRows(
        rows: List<Map<Int, String>>,
        startIdx: Int,
        colMap: SheetColumnMap,
        out: MutableList<HoldingRecord>
    ) {
        for (i in startIdx until rows.size) {
            val row = rows[i]
            val rawCode = colMap.code?.let { row[it] }.orEmpty()
            val rawName = colMap.name?.let { row[it] }.orEmpty()
            val combined = colMap.codeNameCombined?.let { row[it] }.orEmpty()
            val (code, name) = if (rawCode.isNotBlank()) {
                splitCodeAndName(rawCode, rawName)
            } else {
                splitCodeAndName(combined, rawName)
            }
            if (code.isEmpty()) continue

            val shares = parseDoubleLoose(colMap.shares?.let { row[it] }) ?: continue
            val cost = parseDoubleLoose(colMap.cost?.let { row[it] }) ?: continue
            if (shares <= 0.0) continue
            val price = parseDoubleLoose(colMap.currentPrice?.let { row[it] }) ?: cost
            val buyDate = parseDate(colMap.date?.let { row[it] }.orEmpty())

            out.add(
                HoldingRecord(
                    code = code,
                    name = name.ifEmpty { code },
                    shares = shares,
                    cost = cost,
                    price = price,
                    buyDate = buyDate
                )
            )
        }
    }

    private fun detectSheetHeaders(headerRow: Map<Int, String>): SheetColumnMap {
        var date: Int? = null
        var code: Int? = null
        var name: Int? = null
        var codeNameCombined: Int? = null
        var shares: Int? = null
        var cost: Int? = null
        var sellPrice: Int? = null
        var currentPrice: Int? = null
        var profit: Int? = null
        var profitPct: Int? = null
        var note: Int? = null

        for ((colIdx, rawName) in headerRow) {
            val h = normalizeHeader(rawName)
            when {
                h.contains("股號") && h.contains("股名") -> codeNameCombined = colIdx
                h in setOf("date", "selldate", "tradedate", "buydate", "日期", "賣出日期", "買進日期", "成交日期", "交易日期", "時間") -> date = colIdx
                h in setOf("code", "symbol", "stockcode", "股號", "代號", "股票代號") -> code = colIdx
                h in setOf("name", "stockname", "股名", "名稱", "股票名稱") -> name = colIdx
                h in setOf("shares", "lots", "qty", "quantity", "張數", "持股張數", "賣出張數", "成交張數", "數量") -> shares = colIdx
                h in setOf("cost", "buyprice", "avgcost", "成本", "買進成本", "成本價", "買進價格", "平均成本", "買價") -> cost = colIdx
                h in setOf("sellprice", "sell", "exitprice", "賣出價格", "賣價", "賣出價", "成交價", "賣出均價") -> sellPrice = colIdx
                h in setOf("price", "currentprice", "現價", "股價", "市價") -> currentPrice = colIdx
                h in setOf("profit", "pnl", "realizedprofit", "損益", "已實現損益", "獲利", "淨損益", "未實現損益") -> profit = colIdx
                h.contains("報酬率") || h in setOf("profitpct", "roi", "return", "returnpct", "損益率") -> profitPct = colIdx
                h in setOf("note", "notes", "memo", "remark", "備註", "筆記", "說明") -> note = colIdx
            }
        }
        return SheetColumnMap(
            date = date,
            code = code,
            name = name,
            codeNameCombined = codeNameCombined,
            shares = shares,
            cost = cost,
            sellPrice = sellPrice,
            currentPrice = currentPrice,
            profit = profit,
            profitPct = profitPct,
            note = note
        )
    }

    internal fun splitCodeAndName(rawCodeOrCombined: String, rawName: String): Pair<String, String> {
        val cleaned = rawCodeOrCombined.trim().replace("'", "")
        if (cleaned.isEmpty()) return Pair("", rawName.trim())

        // Excel may store numeric stock code like "2330.0" or "9816.0"
        val strippedDotZero = if (cleaned.matches(Regex("""^\d+\.0+$"""))) {
            cleaned.substringBefore('.')
        } else {
            cleaned
        }

        val parts = strippedDotZero.split(Regex("""[\s/／|]+""")).filter { it.isNotBlank() }
        if (parts.size >= 2) {
            val codeCandidate = parts[0].uppercase(Locale.ROOT)
            val nameCandidate = parts.drop(1).joinToString(" ")
            val finalName = rawName.trim().ifEmpty { nameCandidate }
            return Pair(normalizeTaiwanStockCode(codeCandidate, finalName), finalName)
        }

        val match = Regex("""^([0-9A-Za-z]{2,6})\s*(.*)$""").find(strippedDotZero)
        if (match != null) {
            val c = match.groupValues[1].uppercase(Locale.ROOT)
            val n = match.groupValues[2].trim()
            val finalName = rawName.trim().ifEmpty { n }
            return Pair(normalizeTaiwanStockCode(c, finalName), finalName)
        }

        val finalName = rawName.trim()
        return Pair(normalizeTaiwanStockCode(strippedDotZero.uppercase(Locale.ROOT), finalName), finalName)
    }

    /**
     * Restores leading "00" on Taiwan ETF stock codes that spreadsheets stripped as numbers
     * (e.g., 50 -> 0050, 878 -> 00878, 9816 + "凱基台灣TOP50" -> 009816, 6208 + "富邦台50" -> 006208).
     */
    fun normalizeTaiwanStockCode(rawCode: String, stockName: String = ""): String {
        var code = rawCode.trim().uppercase(Locale.ROOT).replace("'", "")
        if (code.matches(Regex("""^\d+\.0+$"""))) {
            code = code.substringBefore('.')
        }
        if (code.isEmpty() || code.startsWith("00")) return code

        // Numeric-only codes
        if (code.all { it.isDigit() }) {
            // 2-digit or 3-digit Taiwan codes are always 00xx / 00xxx ETFs (e.g., 50 -> 0050, 878 -> 00878)
            if (code.length == 2 || code.length == 3) {
                return "00$code"
            }
            // 4-digit codes starting with 6/7/8/9 where name indicates a Taiwan ETF (e.g., 9816 -> 009816, 6208 -> 006208)
            if (code.length == 4 && code[0] in setOf('6', '7', '8', '9')) {
                if (isLikelyTaiwanEtfName(stockName) || code.startsWith("98") && code != "9802") {
                    return "00$code"
                }
            }
        } else {
            // Alphanumeric ETF codes with stripped leading "00" (e.g., 631L -> 00631L, 679B -> 00679B)
            if (code.matches(Regex("""^[6-9]\d{2,3}[A-Z]$"""))) {
                return "00$code"
            }
        }
        return code
    }

    private fun isLikelyTaiwanEtfName(name: String): Boolean {
        if (name.isBlank()) return false
        val upper = name.uppercase(Locale.ROOT)
        val keywords = listOf(
            "ETF", "TOP", "ESG", "AI", "50", "100", "S&P",
            "台灣", "臺灣", "台50", "高股息", "高息", "息", "優息", "月配", "季配",
            "元大", "國泰", "富邦", "凱基", "復華", "群益", "中信", "統一", "兆豐",
            "野村", "永豐", "台新", "大華", "保德信", "主動", "野村", "第一金", "新光",
            "美債", "公債", "債", "正2", "反1", "期", "半導體", "永續", "市值", "動能",
            "那斯達克", "標普", "費半", "日本", "美國", "科技", "電動車", "航太"
        )
        return keywords.any { upper.contains(it) }
    }

    internal fun parseDate(raw: String): String {
        val s = raw.trim()
        if (s.isEmpty()) return ""

        // Excel serial date
        val serial = s.toDoubleOrNull()
        if (serial != null && serial in 20000.0..80000.0) {
            return EXCEL_EPOCH.plusDays(floor(serial).toLong()).format(DATE_FMT)
        }

        // YYYY-M-D / YYYY/M/D / YYYY.M.D / YYYY年M月D日
        val ymd = Regex("""(\d{4})[-/.年](\d{1,2})[-/.月](\d{1,2})""").find(s)
        if (ymd != null) {
            val y = ymd.groupValues[1].toIntOrNull() ?: return ""
            val m = ymd.groupValues[2].toIntOrNull() ?: return ""
            val d = ymd.groupValues[3].toIntOrNull() ?: return ""
            return runCatching { LocalDate.of(y, m, d).format(DATE_FMT) }.getOrDefault("")
        }

        // ROC date (e.g. 115/01/02 or 115-1-2)
        val roc = Regex("""^(\d{2,3})[-/.年](\d{1,2})[-/.月](\d{1,2})""").find(s)
        if (roc != null) {
            val y = (roc.groupValues[1].toIntOrNull() ?: return "") + 1911
            val m = roc.groupValues[2].toIntOrNull() ?: return ""
            val d = roc.groupValues[3].toIntOrNull() ?: return ""
            return runCatching { LocalDate.of(y, m, d).format(DATE_FMT) }.getOrDefault("")
        }

        // M/D/YYYY
        val mdy = Regex("""^(\d{1,2})/(\d{1,2})/(\d{4})""").find(s)
        if (mdy != null) {
            val m = mdy.groupValues[1].toIntOrNull() ?: return ""
            val d = mdy.groupValues[2].toIntOrNull() ?: return ""
            val y = mdy.groupValues[3].toIntOrNull() ?: return ""
            return runCatching { LocalDate.of(y, m, d).format(DATE_FMT) }.getOrDefault("")
        }

        // Compact yyyyMMdd
        val compact = Regex("""^(\d{4})(\d{2})(\d{2})$""").find(s)
        if (compact != null) {
            val y = compact.groupValues[1].toIntOrNull() ?: return ""
            val m = compact.groupValues[2].toIntOrNull() ?: return ""
            val d = compact.groupValues[3].toIntOrNull() ?: return ""
            return runCatching { LocalDate.of(y, m, d).format(DATE_FMT) }.getOrDefault("")
        }

        return ""
    }

    internal fun parseDoubleLoose(raw: String?): Double? {
        if (raw.isNullOrBlank()) return null
        val cleaned = raw.trim()
            .replace(",", "")
            .replace("$", "")
            .replace("NT$", "", ignoreCase = true)
            .replace("元", "")
            .replace("張", "")
            .replace("%", "")
            .replace("+", "")
            .trim()
        cleaned.toDoubleOrNull()?.let { return it }
        val m = Regex("""-?\d+(\.\d+)?""").find(cleaned) ?: return null
        return m.value.toDoubleOrNull()
    }

    // ==================== XLSX BUILDING HELPERS ====================

    private fun buildTradeSheetXml(trades: List<TradeRecord>, sstIndex: (String) -> Int): String {
        TRADE_HEADERS.forEach { sstIndex(it) }
        val sorted = trades.sortedByDescending { it.date }
        val sb = StringBuilder(8192)
        sb.append("""<?xml version="1.0" encoding="UTF-8" standalone="yes"?>""")
        sb.append("""<worksheet xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main">""")
        sb.append("""<sheetViews><sheetView tabSelected="1" workbookViewId="0"><pane ySplit="1" topLeftCell="A2" activePane="bottomLeft" state="frozen"/></sheetView></sheetViews>""")
        sb.append("""<cols><col min="1" max="1" width="14" customWidth="1"/><col min="2" max="2" width="11" customWidth="1"/><col min="3" max="3" width="16" customWidth="1"/><col min="4" max="6" width="12" customWidth="1"/><col min="7" max="8" width="14" customWidth="1"/><col min="9" max="9" width="24" customWidth="1"/></cols>""")
        sb.append("<sheetData>")

        sb.append("""<row r="1" ht="24" customHeight="1">""")
        TRADE_HEADERS.forEachIndexed { col, title ->
            sb.append("""<c r="${colIndexToLetters(col)}1" t="s" s="1"><v>${sstIndex(title)}</v></c>""")
        }
        sb.append("</row>")

        sorted.forEachIndexed { idx, t ->
            val r = idx + 2
            sb.append("""<row r="$r">""")
            sb.append(strCell(0, r, t.date, 3, sstIndex))
            sb.append(strCell(1, r, t.code, 3, sstIndex))
            sb.append(strCell(2, r, t.name, 2, sstIndex))
            sb.append(numCell(3, r, t.shares, 3))
            sb.append(numCell(4, r, t.cost, 3))
            sb.append(numCell(5, r, t.sellPrice, 3))
            sb.append(numCell(6, r, t.profitRounded, 3))
            sb.append(numCell(7, r, round2(t.profitPct), 3))
            sb.append(strCell(8, r, t.note, 2, sstIndex))
            sb.append("</row>")
        }

        sb.append("</sheetData></worksheet>")
        return sb.toString()
    }

    private fun buildHoldingSheetXml(holdings: List<HoldingRecord>, sstIndex: (String) -> Int): String {
        HOLDING_HEADERS.forEach { sstIndex(it) }
        val sb = StringBuilder(4096)
        sb.append("""<?xml version="1.0" encoding="UTF-8" standalone="yes"?>""")
        sb.append("""<worksheet xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main">""")
        sb.append("""<sheetViews><sheetView workbookViewId="0"><pane ySplit="1" topLeftCell="A2" activePane="bottomLeft" state="frozen"/></sheetView></sheetViews>""")
        sb.append("""<cols><col min="1" max="1" width="11" customWidth="1"/><col min="2" max="2" width="16" customWidth="1"/><col min="3" max="9" width="13" customWidth="1"/></cols>""")
        sb.append("<sheetData>")

        sb.append("""<row r="1" ht="24" customHeight="1">""")
        HOLDING_HEADERS.forEachIndexed { col, title ->
            sb.append("""<c r="${colIndexToLetters(col)}1" t="s" s="1"><v>${sstIndex(title)}</v></c>""")
        }
        sb.append("</row>")

        holdings.forEachIndexed { idx, h ->
            val r = idx + 2
            sb.append("""<row r="$r">""")
            sb.append(strCell(0, r, h.code, 3, sstIndex))
            sb.append(strCell(1, r, h.name, 2, sstIndex))
            sb.append(numCell(2, r, h.shares, 3))
            sb.append(numCell(3, r, h.cost, 3))
            sb.append(numCell(4, r, h.price, 3))
            sb.append(numCell(5, r, h.investedAmount.toLong(), 3))
            sb.append(numCell(6, r, h.marketValue.toLong(), 3))
            sb.append(numCell(7, r, h.unrealizedProfitRounded, 3))
            sb.append(numCell(8, r, round2(h.unrealizedProfitPct), 3))
            sb.append(strCell(9, r, h.buyDate, 3, sstIndex))
            sb.append("</row>")
        }

        sb.append("</sheetData></worksheet>")
        return sb.toString()
    }

    private fun buildMetaSheetXml(totalCapital: Double, strategyNotes: String, sstIndex: (String) -> Int): String {
        META_HEADERS.forEach { sstIndex(it) }
        val sb = StringBuilder(2048)
        sb.append("""<?xml version="1.0" encoding="UTF-8" standalone="yes"?>""")
        sb.append("""<worksheet xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main">""")
        sb.append("""<cols><col min="1" max="1" width="18" customWidth="1"/><col min="2" max="2" width="60" customWidth="1"/></cols>""")
        sb.append("<sheetData>")
        sb.append("""<row r="1" ht="24" customHeight="1">""")
        sb.append(strCell(0, 1, META_HEADERS[0], 1, sstIndex))
        sb.append(strCell(1, 1, META_HEADERS[1], 1, sstIndex))
        sb.append("</row>")
        sb.append("""<row r="2">""")
        sb.append(strCell(0, 2, "投資總資金", 2, sstIndex))
        sb.append(numCell(1, 2, totalCapital.toLong(), 2))
        sb.append("</row>")
        sb.append("""<row r="3">""")
        sb.append(strCell(0, 3, "交易戰法筆記", 2, sstIndex))
        sb.append(strCell(1, 3, strategyNotes, 2, sstIndex))
        sb.append("</row>")
        sb.append("</sheetData></worksheet>")
        return sb.toString()
    }

    private fun strCell(col: Int, row: Int, text: String, style: Int, sstIndex: (String) -> Int): String =
        """<c r="${colIndexToLetters(col)}$row" t="s" s="$style"><v>${sstIndex(text)}</v></c>"""

    private fun numCell(col: Int, row: Int, value: Number, style: Int): String =
        """<c r="${colIndexToLetters(col)}$row" s="$style"><v>$value</v></c>"""

    // ==================== XML & CSV UTILS ====================

    private fun resolveOrderedSheetPaths(entries: Map<String, ByteArray>): List<String> {
        val result = mutableListOf<String>()
        val wbBytes = entries["xl/workbook.xml"]
        val relsBytes = entries["xl/_rels/workbook.xml.rels"]
        if (wbBytes != null && relsBytes != null) {
            runCatching {
                val relMap = HashMap<String, String>()
                val relsDoc = parseXml(relsBytes)
                val relNodes = relsDoc.getElementsByTagName("Relationship")
                for (i in 0 until relNodes.length) {
                    val el = relNodes.item(i) as? Element ?: continue
                    val id = el.getAttribute("Id")
                    val target = el.getAttribute("Target").trimStart('/')
                    if (id.isNotEmpty() && target.isNotEmpty()) {
                        relMap[id] = if (target.startsWith("xl/")) target else "xl/$target"
                    }
                }
                val wbDoc = parseXml(wbBytes)
                val sheets = wbDoc.getElementsByTagName("sheet")
                for (i in 0 until sheets.length) {
                    val el = sheets.item(i) as? Element ?: continue
                    val rId = el.getAttribute("r:id").orEmpty()
                        .ifEmpty { el.getAttributeNS("http://schemas.openxmlformats.org/officeDocument/2006/relationships", "id").orEmpty() }
                    relMap[rId]?.let { path ->
                        if (entries.containsKey(path)) result.add(path)
                    }
                }
            }
        }
        if (result.isEmpty()) {
            entries.keys.filter { it.startsWith("xl/worksheets/sheet") && it.endsWith(".xml") }
                .sorted()
                .forEach { result.add(it) }
        }
        return result
    }

    private fun parseSharedStrings(bytes: ByteArray): List<String> {
        val doc = parseXml(bytes)
        val siList = doc.getElementsByTagName("si")
        val strings = ArrayList<String>(siList.length)
        for (i in 0 until siList.length) {
            val si = siList.item(i) as? Element ?: continue
            val tNodes = si.getElementsByTagName("t")
            val sb = StringBuilder()
            for (j in 0 until tNodes.length) sb.append(tNodes.item(j).textContent ?: "")
            strings.add(sb.toString())
        }
        return strings
    }

    private fun parseZeroPadWidthsByStyle(stylesBytes: ByteArray): Map<Int, Int> {
        val result = HashMap<Int, Int>()
        runCatching {
            val doc = parseXml(stylesBytes)
            val customFmts = HashMap<Int, String>()
            val numFmts = doc.getElementsByTagName("numFmt")
            for (i in 0 until numFmts.length) {
                val el = numFmts.item(i) as? Element ?: continue
                val id = el.getAttribute("numFmtId").toIntOrNull() ?: continue
                val code = el.getAttribute("formatCode").orEmpty()
                customFmts[id] = code
            }
            val cellXfsList = doc.getElementsByTagName("cellXfs")
            if (cellXfsList.length > 0) {
                val cellXfs = cellXfsList.item(0) as? Element ?: return@runCatching
                val xfs = cellXfs.getElementsByTagName("xf")
                for (styleIdx in 0 until xfs.length) {
                    val xf = xfs.item(styleIdx) as? Element ?: continue
                    val fmtId = xf.getAttribute("numFmtId").toIntOrNull() ?: continue
                    val fmtCode = customFmts[fmtId]?.trim()?.replace("\"", "") ?: continue
                    if (fmtCode.matches(Regex("""^0{4,6}$"""))) {
                        result[styleIdx] = fmtCode.length
                    }
                }
            }
        }
        return result
    }

    private fun parseSheetRows(
        bytes: ByteArray,
        sharedStrings: List<String>,
        zeroPadWidths: Map<Int, Int> = emptyMap()
    ): List<Map<Int, String>> {
        val doc = parseXml(bytes)
        val rowNodes = doc.getElementsByTagName("row")
        val rows = ArrayList<Map<Int, String>>(rowNodes.length)
        for (i in 0 until rowNodes.length) {
            val rowEl = rowNodes.item(i) as? Element ?: continue
            val cells = rowEl.getElementsByTagName("c")
            val rowMap = LinkedHashMap<Int, String>()
            var fallbackCol = 0
            for (j in 0 until cells.length) {
                val cell = cells.item(j) as? Element ?: continue
                val ref = cell.getAttribute("r")
                val colIdx = if (ref.isNotEmpty()) cellRefToColIndex(ref) else fallbackCol
                fallbackCol = colIdx + 1
                val cellType = cell.getAttribute("t")
                var value = when (cellType) {
                    "s" -> {
                        val idx = childText(cell, "v")?.trim()?.toIntOrNull()
                        if (idx != null && idx in sharedStrings.indices) sharedStrings[idx] else ""
                    }
                    "inlineStr" -> {
                        val tNodes = cell.getElementsByTagName("t")
                        val sb = StringBuilder()
                        for (k in 0 until tNodes.length) sb.append(tNodes.item(k).textContent ?: "")
                        sb.toString()
                    }
                    else -> childText(cell, "v").orEmpty()
                }
                if (cellType.isEmpty() && value.isNotEmpty()) {
                    val styleIdx = cell.getAttribute("s").toIntOrNull()
                    val padWidth = styleIdx?.let { zeroPadWidths[it] }
                    val intVal = value.toDoubleOrNull()?.takeIf { it >= 0.0 && it == floor(it) }?.toLong()
                    if (padWidth != null && intVal != null) {
                        value = intVal.toString().padStart(padWidth, '0')
                    }
                }
                if (value.isNotEmpty()) rowMap[colIdx] = value
            }
            if (rowMap.isNotEmpty()) rows.add(rowMap)
        }
        return rows
    }

    private fun splitDelimitedLine(line: String, delimiter: Char): List<String> {
        val out = mutableListOf<String>()
        val cur = StringBuilder()
        var inQuotes = false
        var i = 0
        while (i < line.length) {
            val ch = line[i]
            when {
                ch == '"' -> {
                    if (inQuotes && i + 1 < line.length && line[i + 1] == '"') {
                        cur.append('"')
                        i++
                    } else {
                        inQuotes = !inQuotes
                    }
                }
                ch == delimiter && !inQuotes -> {
                    out.add(cur.toString())
                    cur.setLength(0)
                }
                else -> cur.append(ch)
            }
            i++
        }
        out.add(cur.toString())
        return out
    }

    private fun decodeTextSmart(bytes: ByteArray): String {
        val hasUtf8Bom = bytes.size >= 3 &&
            bytes[0] == 0xEF.toByte() && bytes[1] == 0xBB.toByte() && bytes[2] == 0xBF.toByte()
        if (hasUtf8Bom) {
            return String(bytes, 3, bytes.size - 3, StandardCharsets.UTF_8)
        }
        val utf8 = String(bytes, StandardCharsets.UTF_8)
        if (!utf8.contains('\uFFFD')) return utf8
        return runCatching { String(bytes, Charset.forName("Big5")) }.getOrDefault(utf8)
    }

    private fun normalizeHeader(raw: String): String = raw.trim()
        .lowercase(Locale.ROOT)
        .replace(" ", "")
        .replace("_", "")
        .replace("（", "(")
        .replace("）", ")")
        .replace("(%)", "")
        .replace("(元)", "")
        .replace("(張)", "")

    private fun parseXml(bytes: ByteArray) = DocumentBuilderFactory.newInstance().apply {
        isNamespaceAware = false
    }.newDocumentBuilder().parse(ByteArrayInputStream(bytes))

    private fun childText(parent: Element, tagName: String): String? {
        val nodes = parent.getElementsByTagName(tagName)
        return if (nodes.length > 0) nodes.item(0).textContent else null
    }

    private fun cellRefToColIndex(ref: String): Int {
        var idx = 0
        for (ch in ref) {
            if (ch in 'A'..'Z') idx = idx * 26 + (ch - 'A' + 1)
            else if (ch in 'a'..'z') idx = idx * 26 + (ch - 'a' + 1)
            else break
        }
        return (idx - 1).coerceAtLeast(0)
    }

    private fun colIndexToLetters(index: Int): String {
        var n = index + 1
        val sb = StringBuilder()
        while (n > 0) {
            val rem = (n - 1) % 26
            sb.append(('A'.code + rem).toChar())
            n = (n - 1) / 26
        }
        return sb.reverse().toString()
    }

    private fun escapeXml(text: String): String = buildString(text.length + 16) {
        for (c in text) {
            when (c) {
                '&' -> append("&amp;")
                '<' -> append("&lt;")
                '>' -> append("&gt;")
                '"' -> append("&quot;")
                '\'' -> append("&apos;")
                else -> if (c.code >= 0x20 || c == '\t' || c == '\n' || c == '\r') append(c)
            }
        }
    }

    private fun csvEscape(v: String): String {
        return if (v.contains(',') || v.contains('"') || v.contains('\n')) {
            "\"${v.replace("\"", "\"\"")}\""
        } else v
    }

    private fun putZipEntry(zos: ZipOutputStream, name: String, content: String) {
        zos.putNextEntry(ZipEntry(name))
        zos.write(content.toByteArray(StandardCharsets.UTF_8))
        zos.closeEntry()
    }

    private fun round2(v: Double): Double = round(v * 100.0) / 100.0

    private fun formatDecimal(v: Double): String {
        return if (v == floor(v)) v.toLong().toString() else String.format(Locale.US, "%.4f", v).trimEnd('0').trimEnd('.')
    }

    private const val CONTENT_TYPES_XML =
        """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>""" +
            """<Types xmlns="http://schemas.openxmlformats.org/package/2006/content-types">""" +
            """<Default Extension="rels" ContentType="application/vnd.openxmlformats-package.relationships+xml"/>""" +
            """<Default Extension="xml" ContentType="application/xml"/>""" +
            """<Override PartName="/xl/workbook.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.sheet.main+xml"/>""" +
            """<Override PartName="/xl/worksheets/sheet1.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.worksheet+xml"/>""" +
            """<Override PartName="/xl/worksheets/sheet2.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.worksheet+xml"/>""" +
            """<Override PartName="/xl/worksheets/sheet3.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.worksheet+xml"/>""" +
            """<Override PartName="/xl/styles.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.styles+xml"/>""" +
            """<Override PartName="/xl/sharedStrings.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.sharedStrings+xml"/>""" +
            """</Types>"""

    private const val ROOT_RELS_XML =
        """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>""" +
            """<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">""" +
            """<Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/officeDocument" Target="xl/workbook.xml"/>""" +
            """</Relationships>"""

    private const val WORKBOOK_XML =
        """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>""" +
            """<workbook xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main" """ +
            """xmlns:r="http://schemas.openxmlformats.org/officeDocument/2006/relationships">""" +
            """<sheets>""" +
            """<sheet name="已實現交易紀錄" sheetId="1" r:id="rId1"/>""" +
            """<sheet name="目前持股清單" sheetId="2" r:id="rId2"/>""" +
            """<sheet name="設定與戰法" sheetId="3" r:id="rId3"/>""" +
            """</sheets></workbook>"""

    private const val WORKBOOK_RELS_XML =
        """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>""" +
            """<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">""" +
            """<Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/worksheet" Target="worksheets/sheet1.xml"/>""" +
            """<Relationship Id="rId2" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/worksheet" Target="worksheets/sheet2.xml"/>""" +
            """<Relationship Id="rId3" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/worksheet" Target="worksheets/sheet3.xml"/>""" +
            """<Relationship Id="rId4" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/styles" Target="styles.xml"/>""" +
            """<Relationship Id="rId5" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/sharedStrings" Target="sharedStrings.xml"/>""" +
            """</Relationships>"""

    private const val STYLES_XML =
        """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>""" +
            """<styleSheet xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main">""" +
            """<fonts count="2">""" +
            """<font><sz val="11"/><name val="Arial"/></font>""" +
            """<font><b/><sz val="11"/><color rgb="FFFDF6E3"/><name val="Arial"/></font>""" +
            """</fonts>""" +
            """<fills count="3">""" +
            """<fill><patternFill patternType="none"/></fill>""" +
            """<fill><patternFill patternType="gray125"/></fill>""" +
            """<fill><patternFill patternType="solid"><fgColor rgb="FF16233B"/><bgColor indexed="64"/></patternFill></fill>""" +
            """</fills>""" +
            """<borders count="2">""" +
            """<border><left/><right/><top/><bottom/><diagonal/></border>""" +
            """<border><left style="thin"><color rgb="FFE2D9C5"/></left><right style="thin"><color rgb="FFE2D9C5"/></right><top style="thin"><color rgb="FFE2D9C5"/></top><bottom style="thin"><color rgb="FFE2D9C5"/></bottom><diagonal/></border>""" +
            """</borders>""" +
            """<cellStyleXfs count="1"><xf numFmtId="0" fontId="0" fillId="0" borderId="0"/></cellStyleXfs>""" +
            """<cellXfs count="4">""" +
            """<xf numFmtId="0" fontId="0" fillId="0" borderId="0" xfId="0"/>""" +
            """<xf numFmtId="0" fontId="1" fillId="2" borderId="1" xfId="0" applyFont="1" applyFill="1" applyBorder="1" applyAlignment="1"><alignment horizontal="center" vertical="center"/></xf>""" +
            """<xf numFmtId="0" fontId="0" fillId="0" borderId="1" xfId="0" applyBorder="1" applyAlignment="1"><alignment horizontal="left" vertical="center"/></xf>""" +
            """<xf numFmtId="0" fontId="0" fillId="0" borderId="1" xfId="0" applyBorder="1" applyAlignment="1"><alignment horizontal="center" vertical="center"/></xf>""" +
            """</cellXfs>""" +
            """</styleSheet>"""
}
