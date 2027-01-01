package com.geobp.app

import com.geobp.app.data.BpRecord
import com.geobp.app.data.MedStatus
import com.geobp.app.data.XlsxCodec
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.nio.charset.StandardCharsets
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class XlsxCodecTest {

    @Test
    fun roundTripWriteAndReadXlsx() {
        val sample = listOf(
            BpRecord(
                id = "1734096000000",
                timestamp = "2026-12-13 08:30:00",
                date = "2026-12-13",
                time = "08:30",
                sys = 128,
                dia = 78,
                hr = 70,
                medStatus = MedStatus.HALF,
                temperature = 19.5,
                locationName = "臺北市 信義區",
                note = "起床量 & 喝水 <測試>"
            ),
            BpRecord(
                id = "1734139200000",
                timestamp = "2026-12-13 20:15:00",
                date = "2026-12-13",
                time = "20:15",
                sys = 136,
                dia = 84,
                hr = 75,
                medStatus = MedStatus.FULL,
                temperature = 17.2,
                locationName = "新北市 板橋區",
                note = "睡前"
            ),
            BpRecord(
                id = "1734182400000",
                timestamp = "2026-12-14 07:45:00",
                date = "2026-12-14",
                time = "07:45",
                sys = 118,
                dia = 74,
                hr = 66,
                medStatus = MedStatus.NONE,
                temperature = null,
                locationName = "",
                note = ""
            )
        )

        val baos = ByteArrayOutputStream()
        XlsxCodec.writeXlsx(sample, baos)

        val parsed = XlsxCodec.readXlsx(ByteArrayInputStream(baos.toByteArray()))
        assertEquals(3, parsed.size)

        assertEquals("1734096000000", parsed[0].id)
        assertEquals("2026-12-13", parsed[0].date)
        assertEquals("08:30", parsed[0].time)
        assertEquals(128, parsed[0].sys)
        assertEquals(78, parsed[0].dia)
        assertEquals(70, parsed[0].hr)
        assertEquals(MedStatus.HALF, parsed[0].medStatus)
        assertEquals(19.5, parsed[0].temperature!!, 0.01)
        assertEquals("臺北市 信義區", parsed[0].locationName)
        assertEquals("起床量 & 喝水 <測試>", parsed[0].note)

        assertEquals(MedStatus.FULL, parsed[1].medStatus)
        assertEquals(136, parsed[1].sys)

        assertEquals(MedStatus.NONE, parsed[2].medStatus)
        assertNull(parsed[2].temperature)
    }

    @Test
    fun readGoogleSheetsFormatWithExcelSerialDates() {
        // Simulates a Google Sheets .xlsx download:
        // English headers: id, timestamp, date, time, sys, dia, hr, note
        // Excel serial date 46023 = 2026-01-01, fractional time 0.3541666667 = 08:30
        val sheetXml = """<?xml version="1.0" encoding="UTF-8"?>
            <worksheet xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main">
              <sheetData>
                <row r="1">
                  <c r="A1" t="inlineStr"><is><t>id</t></is></c>
                  <c r="B1" t="inlineStr"><is><t>timestamp</t></is></c>
                  <c r="C1" t="inlineStr"><is><t>date</t></is></c>
                  <c r="D1" t="inlineStr"><is><t>time</t></is></c>
                  <c r="E1" t="inlineStr"><is><t>sys</t></is></c>
                  <c r="F1" t="inlineStr"><is><t>dia</t></is></c>
                  <c r="G1" t="inlineStr"><is><t>hr</t></is></c>
                  <c r="H1" t="inlineStr"><is><t>note</t></is></c>
                </row>
                <row r="2">
                  <c r="A2"><v>1.7672274E12</v></c>
                  <c r="B2"><v>46023.3541666667</v></c>
                  <c r="C2"><v>46023</v></c>
                  <c r="D2"><v>0.3541666667</v></c>
                  <c r="E2"><v>125</v></c>
                  <c r="F2"><v>79</v></c>
                  <c r="G2"><v>68</v></c>
                  <c r="H2" t="inlineStr"><is><t>起床量測</t></is></c>
                </row>
              </sheetData>
            </worksheet>
        """.trimIndent()

        val baos = ByteArrayOutputStream()
        ZipOutputStream(baos).use { zos ->
            zos.putNextEntry(ZipEntry("xl/worksheets/sheet1.xml"))
            zos.write(sheetXml.toByteArray(StandardCharsets.UTF_8))
            zos.closeEntry()
        }

        val parsed = XlsxCodec.readXlsx(ByteArrayInputStream(baos.toByteArray()))
        assertEquals(1, parsed.size)
        assertEquals("1767227400000", parsed[0].id)
        assertEquals("2026-01-01", parsed[0].date)
        assertEquals("08:30", parsed[0].time)
        assertEquals(125, parsed[0].sys)
        assertEquals(79, parsed[0].dia)
        assertEquals(68, parsed[0].hr)
        assertEquals("起床量測", parsed[0].note)
        assertEquals(MedStatus.NONE, parsed[0].medStatus)
    }

    @Test
    fun medStatusParsingCoversAllAliases() {
        assertEquals(MedStatus.HALF, MedStatus.fromString("吃藥(半顆)"))
        assertEquals(MedStatus.HALF, MedStatus.fromString("半顆"))
        assertEquals(MedStatus.HALF, MedStatus.fromString("0.5"))
        assertEquals(MedStatus.FULL, MedStatus.fromString("吃藥(整顆)"))
        assertEquals(MedStatus.FULL, MedStatus.fromString("整顆"))
        assertEquals(MedStatus.FULL, MedStatus.fromString("有吃藥"))
        assertEquals(MedStatus.NONE, MedStatus.fromString("沒吃藥"))
        assertEquals(MedStatus.NONE, MedStatus.fromString(""))
    }
}
