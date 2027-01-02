package com.twsstock.app.data

import kotlin.math.roundToLong

data class HoldingRecord(
    val id: Long = 0L,
    val code: String,
    val name: String,
    val shares: Double,
    val cost: Double,
    val price: Double,
    val change: Double = 0.0,
    val changePct: Double = 0.0,
    val volume: Long = 0L,
    val bid: Double = 0.0,
    val ask: Double = 0.0,
    val quoteTime: String = "",
    val quoteSource: String = "",
    val buyDate: String = "",
    val updatedAt: Long = System.currentTimeMillis(),
    val deletedAt: Long? = null
) {
    val investedAmount: Double
        get() = cost * shares * 1000.0

    val marketValue: Double
        get() = price * shares * 1000.0

    val unrealizedProfit: Double
        get() = marketValue - investedAmount

    val unrealizedProfitRounded: Long
        get() = unrealizedProfit.roundToLong()

    val unrealizedProfitPct: Double
        get() = if (investedAmount > 0.0) (unrealizedProfit / investedAmount) * 100.0 else 0.0

    fun weightPct(totalCapital: Double): Double =
        if (totalCapital > 0.0) (investedAmount / totalCapital) * 100.0 else 0.0
}

/**
 * Aggregated view of one stock symbol across 1 or more FIFO purchase lots.
 */
data class HoldingGroup(
    val code: String,
    val lots: List<HoldingRecord>
) {
    val primaryLot: HoldingRecord get() = lots.last()
    val name: String get() = lots.lastOrNull { it.name.isNotBlank() }?.name ?: code
    val price: Double get() = lots.lastOrNull { it.price > 0.0 }?.price ?: lots.first().price
    val change: Double get() = primaryLot.change
    val changePct: Double get() = primaryLot.changePct
    val volume: Long get() = lots.maxOfOrNull { it.volume } ?: 0L
    val quoteTime: String get() = lots.lastOrNull { it.quoteTime.isNotBlank() }?.quoteTime.orEmpty()
    val quoteSource: String get() = lots.lastOrNull { it.quoteSource.isNotBlank() }?.quoteSource.orEmpty()

    val totalShares: Double get() = lots.sumOf { it.shares }
    val totalInvested: Double get() = lots.sumOf { it.investedAmount }
    val totalMarketValue: Double get() = totalShares * price * 1000.0
    val averageCost: Double get() = if (totalShares > 0.0) totalInvested / (totalShares * 1000.0) else 0.0
    val unrealizedProfit: Double get() = totalMarketValue - totalInvested
    val unrealizedProfitPct: Double get() = if (totalInvested > 0.0) (unrealizedProfit / totalInvested) * 100.0 else 0.0

    fun weightPct(totalCapital: Double): Double =
        if (totalCapital > 0.0) (totalInvested / totalCapital) * 100.0 else 0.0
}

data class FifoSellSlice(
    val lot: HoldingRecord,
    val sellShares: Double,
    val sellPrice: Double,
    val profit: Double,
    val profitPct: Double,
    val fullyConsumed: Boolean
)

object FifoCalculator {
    fun planFifoSell(
        lotsInFifoOrder: List<HoldingRecord>,
        totalSellShares: Double,
        sellPrice: Double
    ): List<FifoSellSlice> {
        if (totalSellShares <= 0.0 || lotsInFifoOrder.isEmpty()) return emptyList()
        var remaining = totalSellShares
        val slices = mutableListOf<FifoSellSlice>()
        for (lot in lotsInFifoOrder) {
            if (remaining <= 0.00005) break
            if (lot.shares <= 0.0) continue
            val take = if (remaining >= lot.shares - 0.00005) lot.shares else remaining
            val roundedTake = kotlin.math.round(take * 10000.0) / 10000.0
            val fullyConsumed = roundedTake >= lot.shares - 0.00005
            val profit = TradeRecord.computeProfit(lot.cost, sellPrice, roundedTake)
            val profitPct = TradeRecord.computeProfitPct(lot.cost, sellPrice)
            slices.add(
                FifoSellSlice(
                    lot = lot,
                    sellShares = roundedTake,
                    sellPrice = sellPrice,
                    profit = profit,
                    profitPct = profitPct,
                    fullyConsumed = fullyConsumed
                )
            )
            remaining = kotlin.math.round((remaining - roundedTake) * 10000.0) / 10000.0
        }
        return slices
    }
}

data class TradeRecord(
    val id: Long = 0L,
    val date: String, // yyyy-MM-dd
    val code: String,
    val name: String,
    val shares: Double,
    val cost: Double,
    val sellPrice: Double,
    val profit: Double,
    val profitPct: Double,
    val note: String = "",
    val createdAt: Long = System.currentTimeMillis(),
    val deletedAt: Long? = null
) {
    val profitRounded: Long
        get() = profit.roundToLong()

    val investedAmount: Double
        get() = cost * shares * 1000.0

    companion object {
        fun computeProfit(cost: Double, sellPrice: Double, shares: Double): Double =
            ((sellPrice - cost) * shares * 1000.0).roundToLong().toDouble()

        fun computeProfitPct(cost: Double, sellPrice: Double): Double =
            if (cost > 0.0) ((sellPrice - cost) / cost) * 100.0 else 0.0
    }
}

data class StockQuote(
    val code: String,
    val name: String,
    val price: Double,
    val prevClose: Double,
    val change: Double,
    val changePct: Double,
    val volume: Long,
    val bid: Double = 0.0,
    val ask: Double = 0.0,
    val quoteTime: String = "",
    val quoteEpochMillis: Long = 0L,
    val source: String = "",
    val isLiveTrade: Boolean = true
)

enum class FontScaleOption(val key: String, val label: String, val multiplier: Float) {
    STANDARD("standard", "標準", 1.0f),
    LARGE("large", "加大", 1.13f),
    XLARGE("xlarge", "特大", 1.25f);

    companion object {
        fun fromKey(key: String?): FontScaleOption =
            entries.firstOrNull { it.key == key } ?: LARGE
    }
}

enum class AutoRefreshOption(val seconds: Int, val label: String) {
    OFF(0, "手動更新"),
    SEC_15(15, "每 15 秒"),
    SEC_30(30, "每 30 秒"),
    SEC_60(60, "每 60 秒");

    companion object {
        fun fromSeconds(sec: Int): AutoRefreshOption =
            entries.firstOrNull { it.seconds == sec } ?: SEC_30
    }
}

enum class RangeFilter(val months: Int, val label: String) {
    ONE_MONTH(1, "近1月"),
    THREE_MONTHS(3, "近3月"),
    SIX_MONTHS(6, "近半年"),
    ONE_YEAR(12, "近1年"),
    ALL(0, "全部")
}

data class ParsedImportPayload(
    val trades: List<TradeRecord> = emptyList(),
    val holdings: List<HoldingRecord> = emptyList(),
    val totalCapital: Double? = null,
    val strategyNotes: String? = null,
    val formatLabel: String = ""
)

data class ImportResult(
    val importedTrades: Int = 0,
    val skippedTrades: Int = 0,
    val importedHoldings: Int = 0,
    val updatedHoldings: Int = 0,
    val updatedCapital: Boolean = false,
    val updatedNotes: Boolean = false,
    val formatLabel: String = ""
)
