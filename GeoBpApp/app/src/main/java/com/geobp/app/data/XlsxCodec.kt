package com.geobp.app.data

import org.w3c.dom.Element
import java.io.ByteArrayInputStream
import java.io.InputStream
import java.io.OutputStream
import java.nio.charset.StandardCharsets
import java.time.LocalDate
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import java.util.Locale
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream
import javax.xml.parsers.DocumentBuilderFactory
import kotlin.math.floor
import kotlin.math.roundToInt

/**
 * Pure Kotlin OpenXML (.xlsx) reader & writer compatible with Google Sheets, Excel, LibreOffice.
 * Zero heavy dependencies; runs cleanly on both Android and standard JVM unit tests.
 */
object XlsxCodec {

    private val EXPORT_HEADERS = listOf(
        "id",
        "timestamp",
        "日期",
        "時間",
        "收縮壓",
        "舒張壓",
        "心率",
        "備註",
        "用藥",
        "氣溫(°C)",
        "地區"
    )

    private val EXCEL_EPOCH: LocalDate = LocalDate.of(1899, 12, 30)
    private val DATE_FMT: DateTimeFormatter = DateTimeFormatter.ofPattern("yyyy-MM-dd")
    private val TIME_FMT: DateTimeFormatter = DateTimeFormatter.ofPattern("HH:mm")

    /**
     * Exports records into a valid .xlsx workbook matching the spreadsheet layout.
     * Columns A..H align 1-to-1 with the original Google Sheet (id, timestamp, date, time, sys, dia, hr, note),
     * followed by medication, temperature, and location in columns I..K.
     */
    fun writeXlsx(records: List<BpRecord>, out: OutputStream) {
        val sorted = records.sortedWith(compareBy<BpRecord> { it.timestamp }.thenBy { it.id })
        val sharedStrings = LinkedHashMap<String, Int>()
        fun sstIndex(value: String): Int = sharedStrings.getOrPut(value) { sharedStrings.size }

        // Pre-populate header strings
        EXPORT_HEADERS.forEach { sstIndex(it) }

        val sheetXml = StringBuilder(8192)
        sheetXml.append("""<?xml version="1.0" encoding="UTF-8" standalone="yes"?>""")
        sheetXml.append(
            """<worksheet xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main" """ +
                """xmlns:r="http://schemas.openxmlformats.org/officeDocument/2006/relationships">"""
        )
        sheetXml.append(
            """<sheetViews><sheetView tabSelected="1" workbookViewId="0">""" +
                """<pane ySplit="1" topLeftCell="A2" activePane="bottomLeft" state="frozen"/>""" +
                """</sheetView></sheetViews>"""
        )
        sheetXml.append(
            """<cols>""" +
                """<col min="1" max="1" width="16" customWidth="1"/>""" +
                """<col min="2" max="2" width="21" customWidth="1"/>""" +
                """<col min="3" max="3" width="13" customWidth="1"/>""" +
                """<col min="4" max="4" width="9" customWidth="1"/>""" +
                """<col min="5" max="7" width="10" customWidth="1"/>""" +
                """<col min="8" max="8" width="24" customWidth="1"/>""" +
                """<col min="9" max="9" width="13" customWidth="1"/>""" +
                """<col min="10" max="10" width="11" customWidth="1"/>""" +
                """<col min="11" max="11" width="16" customWidth="1"/>""" +
                """</cols>"""
        )
        sheetXml.append("<sheetData>")

        // Header row (row 1, style s="1")
        sheetXml.append("""<row r="1" ht="22" customHeight="1">""")
        EXPORT_HEADERS.forEachIndexed { colIdx, title ->
            val ref = "${colIndexToLetters(colIdx)}1"
            sheetXml.append("""<c r="$ref" t="s" s="1"><v>${sstIndex(title)}</v></c>""")
        }
        sheetXml.append("</row>")

        // Data rows
        sorted.forEachIndexed { idx, rec ->
            val rowNum = idx + 2
            sheetXml.append("""<row r="$rowNum">""")

            fun addStringCell(colIdx: Int, text: String, style: Int = 2) {
                val ref = "${colIndexToLetters(colIdx)}$rowNum"
                sheetXml.append("""<c r="$ref" t="s" s="$style"><v>${sstIndex(text)}</v></c>""")
            }

            fun addNumberCell(colIdx: Int, num: Number, style: Int = 3) {
                val ref = "${colIndexToLetters(colIdx)}$rowNum"
                sheetXml.append("""<c r="$ref" s="$style"><v>$num</v></c>""")
            }

            addStringCell(0, rec.id, style = 2)
            addStringCell(1, rec.timestamp, style = 2)
            addStringCell(2, rec.date, style = 3)
            addStringCell(3, rec.time, style = 3)
            addNumberCell(4, rec.sys, style = 3)
            addNumberCell(5, rec.dia, style = 3)
            addNumberCell(6, rec.hr, style = 3)
            addStringCell(7, rec.note, style = 2)
            addStringCell(8, rec.medStatus.sheetLabel, style = 3)
            if (rec.temperature != null) {
                val roundedTemp = (rec.temperature * 10.0).roundToInt() / 10.0
                addNumberCell(9, roundedTemp, style = 3)
            } else {
                addStringCell(9, "", style = 3)
            }
            addStringCell(10, rec.locationName, style = 2)

            sheetXml.append("</row>")
        }

        sheetXml.append("</sheetData></worksheet>")

        // Shared strings XML
        val sstXml = StringBuilder(4096)
        sstXml.append("""<?xml version="1.0" encoding="UTF-8" standalone="yes"?>""")
        sstXml.append(
            """<sst xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main" """ +
                """count="${sharedStrings.size}" uniqueCount="${sharedStrings.size}">"""
        )
        for (str in sharedStrings.keys) {
            sstXml.append("""<si><t xml:space="preserve">${escapeXml(str)}</t></si>""")
        }
        sstXml.append("</sst>")

        ZipOutputStream(out).use { zos ->
            putZipEntry(zos, "[Content_Types].xml", CONTENT_TYPES_XML)
            putZipEntry(zos, "_rels/.rels", ROOT_RELS_XML)
            putZipEntry(zos, "xl/workbook.xml", WORKBOOK_XML)
            putZipEntry(zos, "xl/_rels/workbook.xml.rels", WORKBOOK_RELS_XML)
            putZipEntry(zos, "xl/styles.xml", STYLES_XML)
            putZipEntry(zos, "xl/sharedStrings.xml", sstXml.toString())
            putZipEntry(zos, "xl/worksheets/sheet1.xml", sheetXml.toString())
        }
    }

    /**
     * Reads records from an .xlsx workbook (Google Sheets, Excel, or exported by this app).
     * Automatically handles Chinese/English headers, arbitrary column order, and Excel serial dates/times.
     */
    fun readXlsx(input: InputStream): List<BpRecord> {
        val entries = HashMap<String, ByteArray>()
        ZipInputStream(input).use { zis ->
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
        val sheetBytes = findFirstSheetBytes(entries)
            ?: throw IllegalArgumentException("找不到有效的試算表工作表（sheet）")

        val rawRows = parseSheetRows(sheetBytes, sharedStrings)
        if (rawRows.isEmpty()) return emptyList()

        return parseRowsToRecords(rawRows)
    }

    /**
     * Also supports importing legacy JSON backups exported from the original GeoBp HTML page.
     */
    fun readLegacyJson(input: InputStream): List<BpRecord> {
        val text = input.readBytes().toString(StandardCharsets.UTF_8).trim()
        if (!text.startsWith("[")) return emptyList()
        val arr = org.json.JSONArray(text)
        val result = mutableListOf<BpRecord>()
        for (i in 0 until arr.length()) {
            val obj = arr.optJSONObject(i) ?: continue
            val sys = obj.optInt("sys", 0)
            val dia = obj.optInt("dia", 0)
            val hr = obj.optInt("hr", 0)
            if (sys <= 0 || dia <= 0) continue

            val rawDate = obj.optString("date", "")
            val rawTime = obj.optString("time", "")
            val rawTs = obj.optString("timestamp", "")
            val (date, time, ts) = normalizeDateTime(rawDate, rawTime, rawTs)
            if (date.isEmpty()) continue

            val id = obj.optString("id", "").ifBlank { "imp_${date}_${time}_$i" }
            val med = MedStatus.fromString(obj.optString("medStatus", obj.optString("med", "")))
            val temp = if (obj.has("temperature") && !obj.isNull("temperature")) {
                obj.optDouble("temperature").takeIf { !it.isNaN() }
            } else null
            val loc = obj.optString("locationName", obj.optString("location", ""))
            val note = obj.optString("note", "")

            result.add(
                BpRecord(
                    id = id,
                    timestamp = ts,
                    date = date,
                    time = time,
                    sys = sys,
                    dia = dia,
                    hr = hr,
                    medStatus = med,
                    temperature = temp,
                    locationName = loc,
                    note = note
                )
            )
        }
        return result
    }

    private fun findFirstSheetBytes(entries: Map<String, ByteArray>): ByteArray? {
        // Resolve via workbook.xml -> workbook.xml.rels if available
        val wbBytes = entries["xl/workbook.xml"]
        val relsBytes = entries["xl/_rels/workbook.xml.rels"]
        if (wbBytes != null && relsBytes != null) {
            try {
                val wbDoc = parseXml(wbBytes)
                val sheets = wbDoc.getElementsByTagName("sheet")
                if (sheets.length > 0) {
                    val firstSheet = sheets.item(0) as? Element
                    val rId = firstSheet?.getAttribute("r:id").orEmpty()
                        .ifEmpty { firstSheet?.getAttributeNS("http://schemas.openxmlformats.org/officeDocument/2006/relationships", "id").orEmpty() }
                    if (rId.isNotEmpty()) {
                        val relsDoc = parseXml(relsBytes)
                        val rels = relsDoc.getElementsByTagName("Relationship")
                        for (i in 0 until rels.length) {
                            val rel = rels.item(i) as? Element ?: continue
                            if (rel.getAttribute("Id") == rId) {
                                val target = rel.getAttribute("Target").trimStart('/')
                                val fullPath = if (target.startsWith("xl/")) target else "xl/$target"
                                entries[fullPath]?.let { return it }
                            }
                        }
                    }
                }
            } catch (_: Exception) {
                // Fall back below
            }
        }
        entries["xl/worksheets/sheet1.xml"]?.let { return it }
        return entries.entries.firstOrNull {
            it.key.startsWith("xl/worksheets/sheet") && it.key.endsWith(".xml")
        }?.value
    }

    private fun parseSharedStrings(bytes: ByteArray): List<String> {
        val doc = parseXml(bytes)
        val siList = doc.getElementsByTagName("si")
        val strings = ArrayList<String>(siList.length)
        for (i in 0 until siList.length) {
            val si = siList.item(i) as? Element ?: continue
            val tNodes = si.getElementsByTagName("t")
            val sb = StringBuilder()
            for (j in 0 until tNodes.length) {
                sb.append(tNodes.item(j).textContent ?: "")
            }
            strings.add(sb.toString())
        }
        return strings
    }

    private fun parseSheetRows(bytes: ByteArray, sharedStrings: List<String>): List<Map<Int, String>> {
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
                val value = when (cellType) {
                    "s" -> {
                        val vText = childText(cell, "v")?.trim()
                        val idx = vText?.toIntOrNull()
                        if (idx != null && idx in sharedStrings.indices) sharedStrings[idx] else ""
                    }
                    "inlineStr" -> {
                        val tNodes = cell.getElementsByTagName("t")
                        val sb = StringBuilder()
                        for (k in 0 until tNodes.length) {
                            sb.append(tNodes.item(k).textContent ?: "")
                        }
                        sb.toString()
                    }
                    "str", "b", "e" -> childText(cell, "v").orEmpty()
                    else -> childText(cell, "v").orEmpty()
                }
                if (value.isNotEmpty()) {
                    rowMap[colIdx] = value
                }
            }
            if (rowMap.isNotEmpty()) {
                rows.add(rowMap)
            }
        }
        return rows
    }

    private data class ColumnMap(
        val id: Int? = null,
        val timestamp: Int? = null,
        val date: Int? = null,
        val time: Int? = null,
        val sys: Int? = null,
        val dia: Int? = null,
        val hr: Int? = null,
        val note: Int? = null,
        val med: Int? = null,
        val temp: Int? = null,
        val location: Int? = null
    ) {
        val isRecognized: Boolean
            get() = sys != null && dia != null
    }

    private fun parseRowsToRecords(rows: List<Map<Int, String>>): List<BpRecord> {
        val firstRow = rows.first()
        var colMap = detectHeaders(firstRow)
        val startRowIdx: Int

        if (colMap.isRecognized) {
            startRowIdx = 1
        } else {
            // Positional fallback: check if 8-col GAS layout (id, timestamp, date, time, sys, dia, hr, note)
            // or 6-col layout (date, time, sys, dia, hr, note)
            val maxCol = firstRow.keys.maxOrNull() ?: 0
            colMap = if (maxCol >= 6) {
                ColumnMap(
                    id = 0, timestamp = 1, date = 2, time = 3,
                    sys = 4, dia = 5, hr = 6, note = 7,
                    med = 8, temp = 9, location = 10
                )
            } else {
                ColumnMap(
                    date = 0, time = 1, sys = 2, dia = 3, hr = 4, note = 5
                )
            }
            // Skip row 0 if sys cell isn't numeric (it was an unrecognized header row)
            startRowIdx = if (parseIntLoose(firstRow[colMap.sys]) == null) 1 else 0
        }

        val records = mutableListOf<BpRecord>()
        for (i in startRowIdx until rows.size) {
            val row = rows[i]
            val sys = parseIntLoose(row[colMap.sys]) ?: continue
            val dia = parseIntLoose(row[colMap.dia]) ?: continue
            if (sys <= 0 || dia <= 0) continue

            val hr = parseIntLoose(row[colMap.hr]) ?: 0
            val rawDate = colMap.date?.let { row[it] }.orEmpty()
            val rawTime = colMap.time?.let { row[it] }.orEmpty()
            val rawTs = colMap.timestamp?.let { row[it] }.orEmpty()

            val (date, time, timestamp) = normalizeDateTime(rawDate, rawTime, rawTs)
            if (date.isEmpty()) continue

            val rawId = colMap.id?.let { row[it] }?.trim().orEmpty()
            val cleanId = cleanIdString(rawId).ifEmpty {
                "xlsx_${date.replace("-", "")}_${time.replace(":", "")}_${sys}_${dia}_$i"
            }

            val note = colMap.note?.let { row[it] }?.trim().orEmpty()
            val medRaw = colMap.med?.let { row[it] }?.trim().orEmpty()
            val med = if (medRaw.isNotEmpty()) MedStatus.fromString(medRaw) else MedStatus.NONE
            val temp = colMap.temp?.let { parseTempLoose(row[it]) }
            val loc = colMap.location?.let { row[it] }?.trim().orEmpty()

            records.add(
                BpRecord(
                    id = cleanId,
                    timestamp = timestamp,
                    date = date,
                    time = time,
                    sys = sys,
                    dia = dia,
                    hr = hr,
                    medStatus = med,
                    temperature = temp,
                    locationName = loc,
                    note = note
                )
            )
        }
        return records
    }

    private fun detectHeaders(headerRow: Map<Int, String>): ColumnMap {
        var id: Int? = null
        var timestamp: Int? = null
        var date: Int? = null
        var time: Int? = null
        var sys: Int? = null
        var dia: Int? = null
        var hr: Int? = null
        var note: Int? = null
        var med: Int? = null
        var temp: Int? = null
        var location: Int? = null

        for ((colIdx, rawName) in headerRow) {
            val h = rawName.trim().lowercase(Locale.ROOT)
                .replace(" ", "")
                .replace("_", "")
                .replace("（", "(")
                .replace("）", ")")

            when {
                h in setOf("id", "編號", "序號", "紀錄編號") -> id = colIdx
                h in setOf("timestamp", "時間戳", "時間戳記", "日期時間", "datetime", "建立時間") -> timestamp = colIdx
                h in setOf("date", "日期", "測量日期", "量測日期", "紀錄日期") -> date = colIdx
                h in setOf("time", "時間", "測量時間", "量測時間", "紀錄時間") -> time = colIdx
                h.startsWith("sys") || h.contains("收縮壓") || h.contains("高壓") -> sys = colIdx
                h.startsWith("dia") || h.contains("舒張壓") || h.contains("低壓") -> dia = colIdx
                h in setOf("hr", "bpm", "pulse", "heartrate") || h.contains("心率") || h.contains("脈搏") || h.contains("心跳") -> hr = colIdx
                h in setOf("note", "notes", "memo", "remark", "remarks") || h.contains("備註") || h.contains("註記") || h.contains("說明") -> note = colIdx
                h.startsWith("med") || h.contains("用藥") || h.contains("吃藥") || h.contains("服藥") -> med = colIdx
                h.startsWith("temp") || h.contains("氣溫") || h.contains("溫度") -> temp = colIdx
                h.startsWith("loc") || h in setOf("city", "region", "area") || h.contains("地區") || h.contains("地點") || h.contains("城市") || h.contains("位置") -> location = colIdx
            }
        }
        return ColumnMap(id, timestamp, date, time, sys, dia, hr, note, med, temp, location)
    }

    internal fun normalizeDateTime(rawDate: String, rawTime: String, rawTs: String): Triple<String, String, String> {
        var parsedDate = parseDate(rawDate)
        var parsedTime = parseTime(rawTime)
        var parsedSec = "00"

        // If rawDate itself was an Excel datetime serial (e.g., 46023.354167), extract time too
        if (parsedTime.isEmpty() && rawDate.isNotBlank()) {
            val serial = rawDate.trim().toDoubleOrNull()
            if (serial != null && serial > 20000.0 && (serial - floor(serial)) > 0.0001) {
                parsedTime = excelFractionToTime(serial - floor(serial))
            }
        }

        // Parse from rawTs if date or time is missing
        if (rawTs.isNotBlank() && (parsedDate.isEmpty() || parsedTime.isEmpty())) {
            val tsDouble = rawTs.trim().toDoubleOrNull()
            if (tsDouble != null && tsDouble > 20000.0) {
                if (parsedDate.isEmpty()) {
                    parsedDate = EXCEL_EPOCH.plusDays(floor(tsDouble).toLong()).format(DATE_FMT)
                }
                if (parsedTime.isEmpty()) {
                    parsedTime = excelFractionToTime(tsDouble - floor(tsDouble))
                }
            } else {
                val cleaned = rawTs.trim().replace("T", " ").replace("Z", "")
                val parts = cleaned.split(Regex("\\s+"))
                if (parts.isNotEmpty() && parsedDate.isEmpty()) {
                    parsedDate = parseDate(parts[0])
                }
                if (parts.size >= 2 && parsedTime.isEmpty()) {
                    val timePart = parts.drop(1).joinToString(" ")
                    parsedTime = parseTime(timePart)
                    val secMatch = Regex("\\d{1,2}:\\d{2}:(\\d{2})").find(timePart)
                    if (secMatch != null) {
                        parsedSec = secMatch.groupValues[1]
                    }
                }
            }
        }

        if (parsedDate.isEmpty()) return Triple("", "", "")
        if (parsedTime.isEmpty()) parsedTime = "00:00"

        val normalizedTs = "$parsedDate $parsedTime:$parsedSec"
        return Triple(parsedDate, parsedTime, normalizedTs)
    }

    internal fun parseDate(raw: String): String {
        val s = raw.trim()
        if (s.isEmpty()) return ""

        // Excel serial date (e.g., 45658 or 45658.5)
        val serial = s.toDoubleOrNull()
        if (serial != null && serial >= 20000.0 && serial <= 80000.0) {
            return EXCEL_EPOCH.plusDays(floor(serial).toLong()).format(DATE_FMT)
        }

        // ISO or slash or dot or Chinese: YYYY-M-D, YYYY/M/D, YYYY.M.D, YYYY年M月D日
        val ymd = Regex("""(\d{4})[-/.年](\d{1,2})[-/.月](\d{1,2})""").find(s)
        if (ymd != null) {
            val y = ymd.groupValues[1].toIntOrNull() ?: return ""
            val m = ymd.groupValues[2].toIntOrNull() ?: return ""
            val d = ymd.groupValues[3].toIntOrNull() ?: return ""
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

        return ""
    }

    internal fun parseTime(raw: String): String {
        val s = raw.trim()
        if (s.isEmpty()) return ""

        // Excel fractional day (e.g. 0.3541666 -> 08:30) or datetime serial
        val serial = s.toDoubleOrNull()
        if (serial != null && serial >= 0.0) {
            val frac = serial - floor(serial)
            return excelFractionToTime(frac)
        }

        val isPm = s.contains("下午") || s.contains("晚上") || s.lowercase(Locale.ROOT).contains("pm")
        val isAm = s.contains("上午") || s.contains("凌晨") || s.lowercase(Locale.ROOT).contains("am")

        val hm = Regex("""(\d{1,2}):(\d{1,2})""").find(s)
        if (hm != null) {
            var h = hm.groupValues[1].toIntOrNull() ?: return ""
            val m = hm.groupValues[2].toIntOrNull() ?: return ""
            if (isPm && h in 1..11) h += 12
            if (isAm && h == 12) h = 0
            return runCatching { LocalTime.of(h.coerceIn(0, 23), m.coerceIn(0, 59)).format(TIME_FMT) }.getOrDefault("")
        }

        return ""
    }

    private fun excelFractionToTime(fraction: Double): String {
        val totalMinutes = (fraction * 24.0 * 60.0).roundToInt().coerceIn(0, 1439)
        val h = totalMinutes / 60
        val m = totalMinutes % 60
        return String.format(Locale.US, "%02d:%02d", h, m)
    }

    private fun parseIntLoose(raw: String?): Int? {
        if (raw.isNullOrBlank()) return null
        val cleaned = raw.trim().replace(",", "")
        cleaned.toIntOrNull()?.let { return it }
        cleaned.toDoubleOrNull()?.let { return it.roundToInt() }
        val match = Regex("""-?\d+(\.\d+)?""").find(cleaned) ?: return null
        return match.value.toDoubleOrNull()?.roundToInt()
    }

    private fun parseTempLoose(raw: String?): Double? {
        if (raw.isNullOrBlank()) return null
        val cleaned = raw.trim().replace("°C", "", ignoreCase = true).replace("℃", "").replace("°", "").trim()
        val match = Regex("""-?\d+(\.\d+)?""").find(cleaned) ?: return null
        return match.value.toDoubleOrNull()
    }

    private fun cleanIdString(raw: String): String {
        if (raw.isEmpty()) return ""
        // Excel sometimes writes large numeric IDs (like epoch millis) in scientific notation or with .0
        val d = raw.toDoubleOrNull()
        return if (d != null && (raw.contains("E", ignoreCase = true) || raw.endsWith(".0"))) {
            d.toLong().toString()
        } else {
            raw
        }
    }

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
            if (ch in 'A'..'Z') {
                idx = idx * 26 + (ch - 'A' + 1)
            } else if (ch in 'a'..'z') {
                idx = idx * 26 + (ch - 'a' + 1)
            } else {
                break
            }
        }
        return (idx - 1).coerceAtLeast(0)
    }

    internal fun colIndexToLetters(index: Int): String {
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

    private fun putZipEntry(zos: ZipOutputStream, name: String, content: String) {
        zos.putNextEntry(ZipEntry(name))
        zos.write(content.toByteArray(StandardCharsets.UTF_8))
        zos.closeEntry()
    }

    private const val CONTENT_TYPES_XML =
        """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>""" +
            """<Types xmlns="http://schemas.openxmlformats.org/package/2006/content-types">""" +
            """<Default Extension="rels" ContentType="application/vnd.openxmlformats-package.relationships+xml"/>""" +
            """<Default Extension="xml" ContentType="application/xml"/>""" +
            """<Override PartName="/xl/workbook.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.sheet.main+xml"/>""" +
            """<Override PartName="/xl/worksheets/sheet1.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.worksheet+xml"/>""" +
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
            """<sheets><sheet name="血壓紀錄" sheetId="1" r:id="rId1"/></sheets>""" +
            """</workbook>"""

    private const val WORKBOOK_RELS_XML =
        """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>""" +
            """<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">""" +
            """<Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/worksheet" Target="worksheets/sheet1.xml"/>""" +
            """<Relationship Id="rId2" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/styles" Target="styles.xml"/>""" +
            """<Relationship Id="rId3" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/sharedStrings" Target="sharedStrings.xml"/>""" +
            """</Relationships>"""

    private const val STYLES_XML =
        """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>""" +
            """<styleSheet xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main">""" +
            """<fonts count="2">""" +
            """<font><sz val="11"/><name val="Arial"/></font>""" +
            """<font><b/><sz val="11"/><color rgb="FFFFFFFF"/><name val="Arial"/></font>""" +
            """</fonts>""" +
            """<fills count="3">""" +
            """<fill><patternFill patternType="none"/></fill>""" +
            """<fill><patternFill patternType="gray125"/></fill>""" +
            """<fill><patternFill patternType="solid"><fgColor rgb="FF1D4ED8"/><bgColor indexed="64"/></patternFill></fill>""" +
            """</fills>""" +
            """<borders count="2">""" +
            """<border><left/><right/><top/><bottom/><diagonal/></border>""" +
            """<border><left style="thin"><color rgb="FFDBEAFE"/></left><right style="thin"><color rgb="FFDBEAFE"/></right><top style="thin"><color rgb="FFDBEAFE"/></top><bottom style="thin"><color rgb="FFDBEAFE"/></bottom><diagonal/></border>""" +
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
