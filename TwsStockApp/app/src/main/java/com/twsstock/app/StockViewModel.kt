package com.twsstock.app

import android.app.Application
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.twsstock.app.data.AppPreferences
import com.twsstock.app.data.AutoRefreshOption
import com.twsstock.app.data.FifoCalculator
import com.twsstock.app.data.FontScaleOption
import com.twsstock.app.data.HoldingGroup
import com.twsstock.app.data.HoldingRecord
import com.twsstock.app.data.ImportResult
import com.twsstock.app.data.RangeFilter
import com.twsstock.app.data.StockDataCodec
import com.twsstock.app.data.StockDatabaseHelper
import com.twsstock.app.data.StockQuote
import com.twsstock.app.data.TradeRecord
import com.twsstock.app.service.StockQuoteService
import com.twsstock.app.ui.theme.LuxuryStockPalette
import com.twsstock.app.ui.theme.StockThemes
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.abs
import kotlin.math.round

sealed class UndoAction {
    data class DeletedHolding(val holdingIds: List<Long>, val label: String) : UndoAction()
    data class DeletedTrade(val tradeId: Long, val label: String) : UndoAction()
    data class ExecutedSellFifo(
        val tradeIds: List<Long>,
        val previousLots: List<HoldingRecord>,
        val removedLotIds: Set<Long>,
        val label: String
    ) : UndoAction()
}

data class StockUiState(
    val totalCapital: Double = AppPreferences.DEFAULT_CAPITAL,
    val holdings: List<HoldingRecord> = emptyList(),
    val trades: List<TradeRecord> = emptyList(),
    val deletedHoldings: List<HoldingRecord> = emptyList(),
    val deletedTrades: List<TradeRecord> = emptyList(),
    val selectedRange: RangeFilter = RangeFilter.ONE_MONTH,
    val strategyNotes: String = AppPreferences.DEFAULT_NOTES,
    val previousStrategyNotes: String? = null,
    val includeNotesInCopy: Boolean = false,
    val palette: LuxuryStockPalette = StockThemes.IvoryGold,
    val fontScale: FontScaleOption = FontScaleOption.LARGE,
    val autoRefresh: AutoRefreshOption = AutoRefreshOption.SEC_30,
    val isRefreshingQuotes: Boolean = false,
    val lastRefreshClock: String = "",
    val lastRefreshSource: String = "",
    val isMarketOpenNow: Boolean = false,
    val searchQuery: String = "",
    val isSearching: Boolean = false,
    val searchQuote: StockQuote? = null,
    val searchError: String? = null,
    val snackbarMessage: String? = null,
    val pendingUndo: UndoAction? = null,
    val lastImportResult: ImportResult? = null
) {
    val holdingGroups: List<HoldingGroup>
        get() {
            val map = LinkedHashMap<String, MutableList<HoldingRecord>>()
            holdings.forEach { h ->
                map.getOrPut(h.code) { mutableListOf() }.add(h)
            }
            return map.entries.map { (code, lots) -> HoldingGroup(code = code, lots = lots) }
        }

    val trashCount: Int
        get() = deletedHoldings.size + deletedTrades.size

    val totalInvested: Double
        get() = holdings.sumOf { it.investedAmount }

    val totalMarketValue: Double
        get() = holdings.sumOf { it.marketValue }

    val totalUnrealizedProfit: Double
        get() = totalMarketValue - totalInvested

    val totalUnrealizedProfitPct: Double
        get() = if (totalInvested > 0.0) (totalUnrealizedProfit / totalInvested) * 100.0 else 0.0

    val usedCapitalPct: Double
        get() = if (totalCapital > 0.0) (totalInvested / totalCapital) * 100.0 else 0.0

    val cashAmount: Double
        get() = (totalCapital - totalInvested).coerceAtLeast(0.0)

    val cashPct: Double
        get() = (100.0 - usedCapitalPct).coerceAtLeast(0.0)

    val filteredTrades: List<TradeRecord>
        get() {
            if (selectedRange == RangeFilter.ALL) return trades
            val cutoff = LocalDate.now().minusMonths(selectedRange.months.toLong())
            return trades.filter { rec ->
                val d = runCatching { LocalDate.parse(rec.date) }.getOrNull()
                d != null && !d.isBefore(cutoff)
            }
        }

    fun buildSummaryText(includeNotes: Boolean = includeNotesInCopy): String {
        val capital = totalCapital
        val base = if (holdingGroups.isEmpty()) {
            "目前現金100%。"
        } else {
            val parts = holdingGroups.map { g ->
                val pct = g.weightPct(capital)
                "${formatCompactPct(pct)}%的資金在${g.code}，成本${formatPriceCompact(g.averageCost)}"
            }
            "${parts.joinToString("；")}，目前現金${formatCompactPct(cashPct)}%。"
        }

        val threeDaysAgo = LocalDate.now().minusDays(3)
        val recentTrades = trades.filter { r ->
            val d = runCatching { LocalDate.parse(r.date) }.getOrNull()
            d != null && !d.isBefore(threeDaysAgo)
        }

        val withRecent = if (recentTrades.isNotEmpty()) {
            val tradeParts = recentTrades.map { r ->
                val pct = if (capital > 0.0) (r.investedAmount / capital) * 100.0 else 0.0
                "${formatCompactPct(pct)}%資金的${r.code}賣在${formatPriceCompact(r.sellPrice)}，成本${formatPriceCompact(r.cost)}"
            }
            "$base\n近三日成交：${tradeParts.joinToString("；")}。"
        } else {
            base
        }

        return if (includeNotes && strategyNotes.isNotBlank()) {
            "$withRecent\n交易戰法：${strategyNotes.trim()}"
        } else {
            withRecent
        }
    }

    companion object {
        fun formatCompactPct(pct: Double): String {
            val rounded1 = round(pct * 10.0) / 10.0
            return if (abs(rounded1 - round(rounded1)) < 0.001) {
                round(rounded1).toInt().toString()
            } else {
                String.format(Locale.US, "%.1f", rounded1)
            }
        }

        fun formatPriceCompact(v: Double): String {
            val rounded2 = round(v * 100.0) / 100.0
            return if (abs(rounded2 - round(rounded2)) < 0.001) {
                round(rounded2).toLong().toString()
            } else {
                String.format(Locale.US, "%.2f", rounded2).trimEnd('0').trimEnd('.')
            }
        }
    }
}

class StockViewModel(application: Application) : AndroidViewModel(application) {

    private val db = StockDatabaseHelper(application)
    private val prefs = AppPreferences(application)
    private val taipeiZone = ZoneId.of("Asia/Taipei")
    private val clockFmt = DateTimeFormatter.ofPattern("HH:mm:ss")

    private val _uiState = MutableStateFlow(StockUiState())
    val uiState: StateFlow<StockUiState> = _uiState.asStateFlow()

    private var autoRefreshJob: Job? = null

    init {
        loadAllData()
        startAutoRefreshLoop()
    }

    private fun loadAllData() {
        viewModelScope.launch {
            val stateData = withContext(Dispatchers.IO) {
                db.repairLeadingZeroStockCodes()
                val activeHoldings = db.getActiveHoldings()
                val activeTrades = db.getActiveTrades()
                val delHoldings = db.getDeletedHoldings()
                val delTrades = db.getDeletedTrades()
                Pair(Pair(activeHoldings, activeTrades), Pair(delHoldings, delTrades))
            }
            _uiState.update {
                it.copy(
                    totalCapital = prefs.getTotalCapital(),
                    strategyNotes = prefs.getStrategyNotes(),
                    previousStrategyNotes = prefs.getPreviousStrategyNotes(),
                    includeNotesInCopy = prefs.getIncludeNotesInCopy(),
                    palette = StockThemes.byId(prefs.getThemeId()),
                    fontScale = prefs.getFontScale(),
                    autoRefresh = prefs.getAutoRefresh(),
                    holdings = stateData.first.first,
                    trades = stateData.first.second,
                    deletedHoldings = stateData.second.first,
                    deletedTrades = stateData.second.second,
                    isMarketOpenNow = StockQuoteService.isTaiwanMarketHours()
                )
            }
            if (stateData.first.first.isNotEmpty()) {
                refreshAllQuotes(silent = true)
            }
        }
    }

    private fun reloadDbOnly() {
        viewModelScope.launch {
            val (h, t, dh, dt) = withContext(Dispatchers.IO) {
                Quadruple(
                    db.getActiveHoldings(),
                    db.getActiveTrades(),
                    db.getDeletedHoldings(),
                    db.getDeletedTrades()
                )
            }
            _uiState.update {
                it.copy(
                    holdings = h,
                    trades = t,
                    deletedHoldings = dh,
                    deletedTrades = dt,
                    isMarketOpenNow = StockQuoteService.isTaiwanMarketHours()
                )
            }
        }
    }

    private data class Quadruple<A, B, C, D>(val first: A, val second: B, val third: C, val fourth: D)

    private fun startAutoRefreshLoop() {
        autoRefreshJob?.cancel()
        autoRefreshJob = viewModelScope.launch {
            while (isActive) {
                val opt = _uiState.value.autoRefresh
                val waitSec = if (opt.seconds > 0) opt.seconds else 30
                delay(waitSec * 1000L)
                val marketOpen = StockQuoteService.isTaiwanMarketHours()
                _uiState.update { it.copy(isMarketOpenNow = marketOpen) }
                if (opt.seconds > 0 && marketOpen && _uiState.value.holdings.isNotEmpty() && !_uiState.value.isRefreshingQuotes) {
                    refreshAllQuotes(silent = true)
                }
            }
        }
    }

    // ==================== QUOTE SEARCH & LIVE REFRESH ====================

    fun updateSearchQuery(q: String) {
        _uiState.update { it.copy(searchQuery = q, searchError = null) }
    }

    fun clearSearchResult() {
        _uiState.update { it.copy(searchQuote = null, searchError = null, searchQuery = "") }
    }

    fun searchStock(inputCode: String = _uiState.value.searchQuery) {
        val code = inputCode.trim().uppercase().removeSuffix(".TW").removeSuffix(".TWO")
        if (code.isEmpty()) return
        viewModelScope.launch {
            _uiState.update { it.copy(searchQuery = code, isSearching = true, searchError = null) }
            try {
                val map = StockQuoteService.fetchRealTimeQuotes(listOf(code))
                val quote = map[code]
                if (quote == null) {
                    _uiState.update {
                        it.copy(
                            isSearching = false,
                            searchQuote = null,
                            searchError = "查無股號 $code，請確認台股上市／上櫃代碼是否正確"
                        )
                    }
                } else {
                    _uiState.update {
                        it.copy(
                            isSearching = false,
                            searchQuote = quote,
                            searchError = null,
                            isMarketOpenNow = StockQuoteService.isTaiwanMarketHours()
                        )
                    }
                }
            } catch (e: Exception) {
                _uiState.update {
                    it.copy(
                        isSearching = false,
                        searchError = "查詢失敗：${e.message ?: "請檢查網路連線"}"
                    )
                }
            }
        }
    }

    fun refreshAllQuotes(silent: Boolean = false) {
        val currentHoldings = _uiState.value.holdings
        if (currentHoldings.isEmpty()) {
            if (!silent) showMessage("目前無持股可更新報價")
            return
        }
        viewModelScope.launch {
            _uiState.update { it.copy(isRefreshingQuotes = true) }
            try {
                val codes = currentHoldings.map { it.code }
                val quotes = StockQuoteService.fetchRealTimeQuotes(codes)
                if (quotes.isNotEmpty()) {
                    withContext(Dispatchers.IO) {
                        db.updateHoldingQuotes(quotes)
                    }
                    val refreshedHoldings = withContext(Dispatchers.IO) { db.getActiveHoldings() }
                    val sourceLabel = quotes.values.firstOrNull()?.source.orEmpty()
                    val nowClock = LocalTime.now(taipeiZone).format(clockFmt)
                    _uiState.update {
                        it.copy(
                            holdings = refreshedHoldings,
                            isRefreshingQuotes = false,
                            lastRefreshClock = nowClock,
                            lastRefreshSource = sourceLabel,
                            isMarketOpenNow = StockQuoteService.isTaiwanMarketHours()
                        )
                    }
                    if (!silent) {
                        showMessage("已更新 ${quotes.size} 檔即時股價（$nowClock $sourceLabel）")
                    }
                } else {
                    _uiState.update { it.copy(isRefreshingQuotes = false) }
                    if (!silent) showMessage("暫時無法取得即時報價，請稍後再試")
                }
            } catch (e: Exception) {
                _uiState.update { it.copy(isRefreshingQuotes = false) }
                if (!silent) showMessage("更新報價失敗：${e.message ?: "網路錯誤"}")
            }
        }
    }

    // ==================== HOLDINGS CRUD + SELL ====================

    fun addHoldingFromQuote(quote: StockQuote, shares: Double, cost: Double, buyDate: String = LocalDate.now().toString()) {
        if (shares <= 0.0 || cost <= 0.0) {
            showMessage("請輸入有效的張數與成本價")
            return
        }
        val validDate = StockDataCodec.parseDate(buyDate).ifEmpty { LocalDate.now().toString() }
        viewModelScope.launch {
            withContext(Dispatchers.IO) {
                db.addHoldingLot(
                    HoldingRecord(
                        code = quote.code,
                        name = quote.name,
                        shares = StockDatabaseHelper.round4(shares),
                        cost = StockDatabaseHelper.round2(cost),
                        price = quote.price,
                        change = quote.change,
                        changePct = quote.changePct,
                        volume = quote.volume,
                        bid = quote.bid,
                        ask = quote.ask,
                        quoteTime = quote.quoteTime,
                        quoteSource = quote.source,
                        buyDate = validDate
                    )
                )
            }
            reloadDbOnly()
            _uiState.update { it.copy(searchQuote = null, searchQuery = "") }
            showMessage("已加入持股批次 ${quote.code} ${quote.name}")
        }
    }

    fun updateHolding(holding: HoldingRecord, newShares: Double, newCost: Double, newBuyDate: String = holding.buyDate) {
        if (newShares <= 0.0 || newCost <= 0.0) {
            showMessage("張數與成本需大於 0")
            return
        }
        val validDate = StockDataCodec.parseDate(newBuyDate).ifEmpty { holding.buyDate }
        viewModelScope.launch {
            withContext(Dispatchers.IO) {
                db.updateHolding(
                    holding.copy(
                        shares = StockDatabaseHelper.round4(newShares),
                        cost = StockDatabaseHelper.round2(newCost),
                        buyDate = validDate,
                        updatedAt = System.currentTimeMillis()
                    )
                )
            }
            reloadDbOnly()
            showMessage("已更新 ${holding.code} 持股資料")
        }
    }

    fun softDeleteHolding(holding: HoldingRecord) {
        viewModelScope.launch {
            withContext(Dispatchers.IO) {
                db.softDeleteHolding(holding.id)
            }
            reloadDbOnly()
            _uiState.update {
                it.copy(
                    snackbarMessage = "已移至回收桶：${holding.code} ${holding.name}",
                    pendingUndo = UndoAction.DeletedHolding(listOf(holding.id), "${holding.code} ${holding.name}")
                )
            }
        }
    }

    fun softDeleteHoldingGroup(group: HoldingGroup) {
        val ids = group.lots.map { it.id }
        viewModelScope.launch {
            withContext(Dispatchers.IO) {
                ids.forEach { db.softDeleteHolding(it) }
            }
            reloadDbOnly()
            _uiState.update {
                it.copy(
                    snackbarMessage = "已移至回收桶：${group.code} ${group.name}（共 ${ids.size} 筆）",
                    pendingUndo = UndoAction.DeletedHolding(ids, "${group.code} ${group.name}")
                )
            }
        }
    }

    fun executeSellFifo(
        group: HoldingGroup,
        sellShares: Double,
        sellPrice: Double,
        sellDate: String,
        note: String
    ) {
        if (sellShares <= 0.0 || sellPrice <= 0.0) {
            showMessage("請輸入有效的賣出張數與價格")
            return
        }
        val validDate = StockDataCodec.parseDate(sellDate).ifEmpty { LocalDate.now().toString() }
        val slices = FifoCalculator.planFifoSell(group.lots, sellShares, sellPrice)
        if (slices.isEmpty()) {
            showMessage("無可賣出的持股張數")
            return
        }

        viewModelScope.launch {
            val (createdTradeIds, removedIds, previousLots) = withContext(Dispatchers.IO) {
                val tIds = mutableListOf<Long>()
                val remIds = mutableSetOf<Long>()
                val prevLots = mutableListOf<HoldingRecord>()
                for (slice in slices) {
                    val lot = slice.lot
                    prevLots.add(lot)
                    val lotNote = buildString {
                        if (note.isNotBlank()) append(note.trim())
                        if (slices.size > 1 && lot.buyDate.isNotBlank()) {
                            if (isNotEmpty()) append(" · ")
                            append("買進日 ${lot.buyDate}")
                        }
                    }
                    val tId = db.insertTrade(
                        TradeRecord(
                            date = validDate,
                            code = lot.code,
                            name = lot.name,
                            shares = slice.sellShares,
                            cost = lot.cost,
                            sellPrice = sellPrice,
                            profit = slice.profit,
                            profitPct = slice.profitPct,
                            note = lotNote
                        )
                    )
                    tIds.add(tId)
                    if (slice.fullyConsumed) {
                        db.softDeleteHolding(lot.id)
                        remIds.add(lot.id)
                    } else {
                        val remaining = StockDatabaseHelper.round4(lot.shares - slice.sellShares)
                        db.updateHolding(lot.copy(shares = remaining, updatedAt = System.currentTimeMillis()))
                    }
                }
                Triple(tIds, remIds, prevLots)
            }
            val totalProfit = slices.sumOf { it.profit }
            val splitHint = if (slices.size > 1) "，已依先進先出拆為 ${slices.size} 筆損益" else ""
            reloadDbOnly()
            _uiState.update {
                it.copy(
                    snackbarMessage = "已賣出 ${group.code} ${group.name}（${if (totalProfit >= 0) "+" else ""}${totalProfit.toLong()} 元$splitHint）",
                    pendingUndo = UndoAction.ExecutedSellFifo(
                        tradeIds = createdTradeIds,
                        previousLots = previousLots,
                        removedLotIds = removedIds,
                        label = "${group.code} ${group.name}"
                    )
                )
            }
        }
    }

    // ==================== TRADES CRUD ====================

    fun addManualTrade(
        date: String,
        code: String,
        name: String,
        shares: Double,
        cost: Double,
        sellPrice: Double,
        note: String
    ) {
        val cleanCode = code.trim().uppercase()
        if (cleanCode.isEmpty() || shares <= 0.0 || cost <= 0.0 || sellPrice <= 0.0) {
            showMessage("請填寫完整的股號、張數、買進成本與賣出價格")
            return
        }
        val validDate = StockDataCodec.parseDate(date).ifEmpty { LocalDate.now().toString() }
        val profit = TradeRecord.computeProfit(cost, sellPrice, shares)
        val profitPct = TradeRecord.computeProfitPct(cost, sellPrice)
        viewModelScope.launch {
            withContext(Dispatchers.IO) {
                db.insertTrade(
                    TradeRecord(
                        date = validDate,
                        code = cleanCode,
                        name = name.trim().ifEmpty { cleanCode },
                        shares = StockDatabaseHelper.round4(shares),
                        cost = StockDatabaseHelper.round2(cost),
                        sellPrice = StockDatabaseHelper.round2(sellPrice),
                        profit = profit,
                        profitPct = profitPct,
                        note = note.trim()
                    )
                )
            }
            reloadDbOnly()
            showMessage("已新增交易紀錄 $cleanCode")
        }
    }

    fun updateTrade(
        original: TradeRecord,
        date: String,
        code: String,
        name: String,
        shares: Double,
        cost: Double,
        sellPrice: Double,
        note: String
    ) {
        if (shares <= 0.0 || cost <= 0.0 || sellPrice <= 0.0) {
            showMessage("張數、成本與賣價需大於 0")
            return
        }
        val cleanName = name.trim().ifEmpty { original.name }
        val cleanCode = StockDataCodec.normalizeTaiwanStockCode(code.trim().ifEmpty { original.code }, cleanName)
        val validDate = StockDataCodec.parseDate(date).ifEmpty { original.date }
        val profit = TradeRecord.computeProfit(cost, sellPrice, shares)
        val profitPct = TradeRecord.computeProfitPct(cost, sellPrice)
        viewModelScope.launch {
            withContext(Dispatchers.IO) {
                db.updateTrade(
                    original.copy(
                        date = validDate,
                        code = cleanCode,
                        name = cleanName,
                        shares = StockDatabaseHelper.round4(shares),
                        cost = StockDatabaseHelper.round2(cost),
                        sellPrice = StockDatabaseHelper.round2(sellPrice),
                        profit = profit,
                        profitPct = profitPct,
                        note = note.trim()
                    )
                )
            }
            reloadDbOnly()
            showMessage("已更新 $cleanCode 交易紀錄")
        }
    }

    fun softDeleteTrade(trade: TradeRecord) {
        viewModelScope.launch {
            withContext(Dispatchers.IO) {
                db.softDeleteTrade(trade.id)
            }
            reloadDbOnly()
            _uiState.update {
                it.copy(
                    snackbarMessage = "已移至回收桶：${trade.code} ${trade.name} (${trade.date})",
                    pendingUndo = UndoAction.DeletedTrade(trade.id, "${trade.code} ${trade.name}")
                )
            }
        }
    }

    fun selectRangeFilter(range: RangeFilter) {
        _uiState.update { it.copy(selectedRange = range) }
    }

    // ==================== UNDO & TRASH RECOVERY ====================

    fun executePendingUndo() {
        val action = _uiState.value.pendingUndo ?: return
        viewModelScope.launch {
            withContext(Dispatchers.IO) {
                when (action) {
                    is UndoAction.DeletedHolding -> action.holdingIds.forEach { db.restoreHolding(it) }
                    is UndoAction.DeletedTrade -> db.restoreTrade(action.tradeId)
                    is UndoAction.ExecutedSellFifo -> {
                        action.tradeIds.forEach { db.purgeTrade(it) }
                        action.previousLots.forEach { prev ->
                            if (prev.id in action.removedLotIds) {
                                db.restoreHolding(prev.id)
                            }
                            db.updateHolding(prev.copy(deletedAt = null))
                        }
                    }
                }
            }
            reloadDbOnly()
            _uiState.update {
                it.copy(
                    pendingUndo = null,
                    snackbarMessage = "已復原上次操作"
                )
            }
        }
    }

    fun restoreHoldingFromTrash(id: Long) {
        viewModelScope.launch {
            withContext(Dispatchers.IO) { db.restoreHolding(id) }
            reloadDbOnly()
            showMessage("已回復持股紀錄")
        }
    }

    fun restoreTradeFromTrash(id: Long) {
        viewModelScope.launch {
            withContext(Dispatchers.IO) { db.restoreTrade(id) }
            reloadDbOnly()
            showMessage("已回復交易紀錄")
        }
    }

    fun restoreAllTrash() {
        viewModelScope.launch {
            val count = withContext(Dispatchers.IO) { db.restoreAllTrash() }
            reloadDbOnly()
            showMessage("已回復全部 $count 筆紀錄")
        }
    }

    fun purgeHoldingForever(id: Long) {
        viewModelScope.launch {
            withContext(Dispatchers.IO) { db.purgeHolding(id) }
            reloadDbOnly()
            showMessage("已永久移除該筆持股")
        }
    }

    fun purgeTradeForever(id: Long) {
        viewModelScope.launch {
            withContext(Dispatchers.IO) { db.purgeTrade(id) }
            reloadDbOnly()
            showMessage("已永久移除該筆交易紀錄")
        }
    }

    fun emptyTrash() {
        viewModelScope.launch {
            val count = withContext(Dispatchers.IO) { db.emptyTrash() }
            reloadDbOnly()
            showMessage("已清空回收桶（共 $count 筆）")
        }
    }

    // ==================== SETTINGS & STRATEGY ====================

    fun updateTotalCapital(capital: Double) {
        val valid = capital.coerceAtLeast(0.0)
        prefs.setTotalCapital(valid)
        _uiState.update { it.copy(totalCapital = valid) }
    }

    fun updateStrategyNotes(notes: String) {
        prefs.setStrategyNotes(notes)
        _uiState.update {
            it.copy(
                strategyNotes = notes,
                previousStrategyNotes = prefs.getPreviousStrategyNotes()
            )
        }
    }

    fun restorePreviousStrategyNotes() {
        val prev = prefs.getPreviousStrategyNotes() ?: return
        prefs.setStrategyNotes(prev)
        _uiState.update {
            it.copy(
                strategyNotes = prev,
                previousStrategyNotes = prefs.getPreviousStrategyNotes()
            )
        }
        showMessage("已回復上一版交易戰法筆記")
    }

    fun setIncludeNotesInCopy(include: Boolean) {
        prefs.setIncludeNotesInCopy(include)
        _uiState.update { it.copy(includeNotesInCopy = include) }
    }

    fun setTheme(palette: LuxuryStockPalette) {
        prefs.setThemeId(palette.id)
        _uiState.update { it.copy(palette = palette) }
    }

    fun setFontScale(option: FontScaleOption) {
        prefs.setFontScale(option)
        _uiState.update { it.copy(fontScale = option) }
    }

    fun setAutoRefresh(option: AutoRefreshOption) {
        prefs.setAutoRefresh(option)
        _uiState.update { it.copy(autoRefresh = option) }
        startAutoRefreshLoop()
    }

    // ==================== EXPORT & IMPORT ====================

    fun exportXlsxToUri(uri: Uri) {
        viewModelScope.launch {
            try {
                val state = _uiState.value
                withContext(Dispatchers.IO) {
                    val bytes = ByteArrayOutputStream().use { bos ->
                        StockDataCodec.writeXlsx(
                            trades = state.trades,
                            holdings = state.holdings,
                            totalCapital = state.totalCapital,
                            strategyNotes = state.strategyNotes,
                            out = bos
                        )
                        bos.toByteArray()
                    }
                    getApplication<Application>().contentResolver.openOutputStream(uri)?.use { out ->
                        out.write(bytes)
                        out.flush()
                    } ?: throw IllegalStateException("無法寫入指定檔案")
                }
                showMessage("已匯出 Excel 試算表（.xlsx）")
            } catch (e: Exception) {
                showMessage("匯出失敗：${e.message ?: "請重試"}")
            }
        }
    }

    fun exportJsonToUri(uri: Uri) {
        viewModelScope.launch {
            try {
                val state = _uiState.value
                withContext(Dispatchers.IO) {
                    val bytes = ByteArrayOutputStream().use { bos ->
                        StockDataCodec.writeJsonBackup(
                            trades = state.trades,
                            holdings = state.holdings,
                            totalCapital = state.totalCapital,
                            strategyNotes = state.strategyNotes,
                            out = bos
                        )
                        bos.toByteArray()
                    }
                    getApplication<Application>().contentResolver.openOutputStream(uri)?.use { out ->
                        out.write(bytes)
                        out.flush()
                    } ?: throw IllegalStateException("無法寫入指定檔案")
                }
                showMessage("已匯出完整備份檔（.json）")
            } catch (e: Exception) {
                showMessage("匯出失敗：${e.message ?: "請重試"}")
            }
        }
    }

    fun exportCsvToUri(uri: Uri) {
        viewModelScope.launch {
            try {
                val state = _uiState.value
                withContext(Dispatchers.IO) {
                    val bytes = ByteArrayOutputStream().use { bos ->
                        StockDataCodec.writeCsvTrades(state.trades, bos)
                        bos.toByteArray()
                    }
                    getApplication<Application>().contentResolver.openOutputStream(uri)?.use { out ->
                        out.write(bytes)
                        out.flush()
                    } ?: throw IllegalStateException("無法寫入指定檔案")
                }
                showMessage("已匯出交易紀錄（.csv）")
            } catch (e: Exception) {
                showMessage("匯出失敗：${e.message ?: "請重試"}")
            }
        }
    }

    fun importFromUri(uri: Uri) {
        viewModelScope.launch {
            try {
                val bytes = withContext(Dispatchers.IO) {
                    getApplication<Application>().contentResolver.openInputStream(uri)?.use { it.readBytes() }
                        ?: throw IllegalStateException("無法讀取檔案")
                }
                applyImportPayload(StockDataCodec.parseAnyBytes(bytes))
            } catch (e: Exception) {
                showMessage("匯入失敗：${e.message ?: "格式無法辨識"}")
            }
        }
    }

    fun importFromPastedText(rawText: String) {
        viewModelScope.launch {
            try {
                val payload = withContext(Dispatchers.IO) {
                    StockDataCodec.parsePastedText(rawText)
                }
                applyImportPayload(payload)
            } catch (e: Exception) {
                showMessage("貼上匯入失敗：${e.message ?: "請確認內容格式"}")
            }
        }
    }

    private suspend fun applyImportPayload(payload: com.twsstock.app.data.ParsedImportPayload) {
        val (tradeStats, holdingStats) = withContext(Dispatchers.IO) {
            val tRes = if (payload.trades.isNotEmpty()) db.importTradesDeduplicated(payload.trades) else Pair(0, 0)
            val hRes = if (payload.holdings.isNotEmpty()) db.importHoldingsMerged(payload.holdings) else Pair(0, 0)
            Pair(tRes, hRes)
        }
        var updatedCap = false
        var updatedNotes = false
        payload.totalCapital?.let { cap ->
            if (cap > 0.0) {
                prefs.setTotalCapital(cap)
                updatedCap = true
            }
        }
        payload.strategyNotes?.let { notes ->
            if (notes.isNotBlank()) {
                prefs.setStrategyNotes(notes)
                updatedNotes = true
            }
        }

        val result = ImportResult(
            importedTrades = tradeStats.first,
            skippedTrades = tradeStats.second,
            importedHoldings = holdingStats.first,
            updatedHoldings = holdingStats.second,
            updatedCapital = updatedCap,
            updatedNotes = updatedNotes,
            formatLabel = payload.formatLabel
        )
        loadAllData()
        _uiState.update { it.copy(lastImportResult = result) }
        if (result.importedHoldings > 0 || result.updatedHoldings > 0) {
            refreshAllQuotes(silent = true)
        }
    }

    fun dismissImportResult() {
        _uiState.update { it.copy(lastImportResult = null) }
    }

    fun showMessage(msg: String) {
        _uiState.update { it.copy(snackbarMessage = msg, pendingUndo = null) }
    }

    fun consumeSnackbar() {
        _uiState.update { it.copy(snackbarMessage = null) }
    }
}
