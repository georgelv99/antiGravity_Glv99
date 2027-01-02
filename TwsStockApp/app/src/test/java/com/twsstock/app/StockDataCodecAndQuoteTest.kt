package com.twsstock.app

import com.twsstock.app.data.HoldingRecord
import com.twsstock.app.data.StockDataCodec
import com.twsstock.app.data.StockQuote
import com.twsstock.app.data.TradeRecord
import com.twsstock.app.service.StockQuoteService
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayOutputStream

class StockDataCodecAndQuoteTest {

    @Test
    fun xlsxRoundTripPreservesTradesHoldingsAndMeta() {
        val trades = listOf(
            TradeRecord(
                date = "2026-12-28",
                code = "2330",
                name = "台積電",
                shares = 1.5,
                cost = 1020.0,
                sellPrice = 1080.0,
                profit = 90000.0,
                profitPct = 5.88,
                note = "突破前高減碼"
            ),
            TradeRecord(
                date = "2026-12-31",
                code = "009816",
                name = "凱基台灣TOP50",
                shares = 10.0,
                cost = 13.0,
                sellPrice = 13.3,
                profit = 3000.0,
                profitPct = 2.31,
                note = ""
            )
        )
        val holdings = listOf(
            HoldingRecord(
                code = "8069",
                name = "元太",
                shares = 2.0,
                cost = 145.5,
                price = 149.5
            )
        )
        val bos = ByteArrayOutputStream()
        StockDataCodec.writeXlsx(
            trades = trades,
            holdings = holdings,
            totalCapital = 1_500_000.0,
            strategyNotes = "以18日線跟50日線，輔以MACD判斷多空。",
            out = bos
        )

        val parsed = StockDataCodec.parseAnyBytes(bos.toByteArray())
        assertEquals(2, parsed.trades.size)
        assertEquals(1, parsed.holdings.size)
        assertEquals(1_500_000.0, parsed.totalCapital ?: 0.0, 0.01)
        assertEquals("以18日線跟50日線，輔以MACD判斷多空。", parsed.strategyNotes)
        assertEquals("009816", parsed.trades[0].code)
        assertEquals("2330", parsed.trades[1].code)
        assertEquals("8069", parsed.holdings[0].code)
        assertEquals(2.0, parsed.holdings[0].shares, 0.0001)
    }

    @Test
    fun importsLegacyGoogleSheetTsvAndRocDates() {
        val pasted = """
            賣出日期	股號 / 股名	張數	買進成本	賣出價格	已實現損益	報酬率
            115/12/20	2330 台積電	1	1000	1050	50,000	5.00%
            2026/12/29	009816 凱基台灣TOP50	5	13.10	13.50		
        """.trimIndent()

        val parsed = StockDataCodec.parsePastedText(pasted)
        assertEquals(2, parsed.trades.size)

        val t1 = parsed.trades[0]
        assertEquals("2026-12-20", t1.date)
        assertEquals("2330", t1.code)
        assertEquals("台積電", t1.name)
        assertEquals(50000.0, t1.profit, 0.1)

        val t2 = parsed.trades[1]
        assertEquals("2026-12-29", t2.date)
        assertEquals("009816", t2.code)
        assertEquals("凱基台灣TOP50", t2.name)
        assertEquals(2000.0, t2.profit, 0.1)
        assertTrue(t2.profitPct > 3.0)
    }

    @Test
    fun importsLegacyHtmlLocalStorageJson() {
        val legacyJson = """
            {
              "totalCapital": 2000000,
              "holdings": [
                {"code": "2330", "name": "台積電", "price": 1080, "shares": 1, "cost": 1010}
              ],
              "notes": "嚴守18日線停損紀律"
            }
        """.trimIndent()

        val parsed = StockDataCodec.parsePastedText(legacyJson)
        assertEquals(2_000_000.0, parsed.totalCapital ?: 0.0, 0.01)
        assertEquals("嚴守18日線停損紀律", parsed.strategyNotes)
        assertEquals(1, parsed.holdings.size)
        assertEquals("2330", parsed.holdings[0].code)
    }

    @Test
    fun importsLegacyGasHistoryJson() {
        val gasJson = """
            {
              "status": "ok",
              "data": [
                {"row": 2, "date": "2026-12-30", "code": "2317", "name": "鴻海", "shares": 3, "cost": 180, "sellPrice": 190, "profit": 30000, "profitPct": 5.56}
              ]
            }
        """.trimIndent()

        val parsed = StockDataCodec.parsePastedText(gasJson)
        assertEquals(1, parsed.trades.size)
        assertEquals("2317", parsed.trades[0].code)
        assertEquals(30000.0, parsed.trades[0].profit, 0.01)
    }

    @Test
    fun realTimeArbitrationPrefersYahooLiveWhenTwseMisIsDashIntraday() {
        val misJson = """
            {
              "msgArray": [
                {"c": "2330", "n": "台積電", "z": "-", "y": "2175.0000", "v": "12000", "b": "2160.0000_", "a": "2165.0000_", "d": "20261231", "t": "10:15:00"}
              ]
            }
        """.trimIndent()
        val yahooJson = """
            [
              {
                "symbol": "2330.TW",
                "symbolName": "台積電",
                "price": {"raw": "2165", "fmt": "2,165", "sort": 2165},
                "regularMarketPreviousClose": {"raw": "2175", "sort": 2175},
                "change": {"raw": "-10", "sort": -10},
                "changePercent": "-0.46%",
                "volume": "12500000",
                "regularMarketTime": "2026-12-31T02:15:05Z"
              }
            ]
        """.trimIndent()

        val misQuote = StockQuoteService.parseTwseMisJson(misJson)["2330"]
        val yahooQuote = StockQuoteService.parseYahooTaiwanJson(yahooJson)["2330"]
        assertNotNull(misQuote)
        assertNotNull(yahooQuote)

        val winner: StockQuote? = StockQuoteService.selectFreshestQuote(misQuote, yahooQuote)
        assertNotNull(winner)
        assertEquals(2165.0, winner!!.price, 0.01)
        assertEquals(12500L, winner.volume)
        assertEquals("Yahoo即時", winner.source)
    }

    @Test
    fun restoresLeadingZerosForTaiwanEtfCodesAndKeepsRegularStocks() {
        assertEquals("009816", StockDataCodec.normalizeTaiwanStockCode("9816", "凱基台灣TOP50"))
        assertEquals("009816", StockDataCodec.normalizeTaiwanStockCode("9816.0", "凱基台灣TOP50"))
        assertEquals("006208", StockDataCodec.normalizeTaiwanStockCode("6208", "富邦台50"))
        assertEquals("0050", StockDataCodec.normalizeTaiwanStockCode("50", "元大台灣50"))
        assertEquals("00878", StockDataCodec.normalizeTaiwanStockCode("878", "國泰永續高股息"))
        assertEquals("00631L", StockDataCodec.normalizeTaiwanStockCode("631L", "元大台灣50正2"))
        assertEquals("2330", StockDataCodec.normalizeTaiwanStockCode("2330", "台積電"))
        assertEquals("9802", StockDataCodec.normalizeTaiwanStockCode("9802", "鈺齊-KY"))
    }

    @Test
    fun fractionalLotTotalBuyCostCalculatesCorrectIntegerAmount() {
        val h = HoldingRecord(
            code = "2330",
            name = "台積電",
            shares = 0.01, // 10 shares
            cost = 2150.0,
            price = 2150.0
        )
        assertEquals(21500.0, h.investedAmount, 0.01)
        assertEquals("21,500", com.twsstock.app.ui.components.FormatUtils.formatMoney(h.investedAmount))
        assertEquals("0.01 張 (10股)", com.twsstock.app.ui.components.FormatUtils.formatSharesWithUnit(h.shares))
    }

    @Test
    fun fifoSellSplitsAcrossTwoPurchaseLotsAccurately() {
        val lot1 = HoldingRecord(
            id = 1L,
            code = "009816",
            name = "凱基台灣TOP50",
            shares = 5.0,
            cost = 10.0,
            price = 15.0,
            buyDate = "2026-12-20"
        )
        val lot2 = HoldingRecord(
            id = 2L,
            code = "009816",
            name = "凱基台灣TOP50",
            shares = 5.0,
            cost = 12.0,
            price = 15.0,
            buyDate = "2026-12-28"
        )
        val group = com.twsstock.app.data.HoldingGroup(code = "009816", lots = listOf(lot1, lot2))
        assertEquals(10.0, group.totalShares, 0.0001)
        assertEquals(110000.0, group.totalInvested, 0.01)
        assertEquals(11.0, group.averageCost, 0.001)

        // Sell 6 lots @ 15 -> FIFO consumes 5 lots @ 10 and 1 lot @ 12
        val slices = com.twsstock.app.data.FifoCalculator.planFifoSell(group.lots, 6.0, 15.0)
        assertEquals(2, slices.size)

        assertEquals(5.0, slices[0].sellShares, 0.0001)
        assertEquals(10.0, slices[0].lot.cost, 0.001)
        assertEquals(25000.0, slices[0].profit, 0.01)
        assertEquals(50.0, slices[0].profitPct, 0.01)
        assertTrue(slices[0].fullyConsumed)

        assertEquals(1.0, slices[1].sellShares, 0.0001)
        assertEquals(12.0, slices[1].lot.cost, 0.001)
        assertEquals(3000.0, slices[1].profit, 0.01)
        assertEquals(25.0, slices[1].profitPct, 0.01)
        assertTrue(!slices[1].fullyConsumed)
    }
}
