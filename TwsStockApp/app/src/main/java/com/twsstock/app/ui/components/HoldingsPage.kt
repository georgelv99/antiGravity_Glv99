package com.twsstock.app.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Sell
import androidx.compose.material.icons.rounded.TrendingUp
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.twsstock.app.StockUiState
import com.twsstock.app.data.HoldingGroup
import com.twsstock.app.data.HoldingRecord
import com.twsstock.app.data.StockQuote
import com.twsstock.app.ui.theme.LocalFontScale
import com.twsstock.app.ui.theme.LocalStockPalette
import java.time.LocalDate

@Composable
fun HoldingsPage(
    state: StockUiState,
    onRefreshAll: () -> Unit,
    onEditCapitalClick: () -> Unit,
    onSearchQueryChange: (String) -> Unit,
    onSearchSubmit: () -> Unit,
    onAddHoldingFromQuote: (StockQuote, Double, Double, String) -> Unit,
    onSellGroupClick: (HoldingGroup) -> Unit,
    onEditLotClick: (HoldingRecord) -> Unit,
    onDeleteLotClick: (HoldingRecord) -> Unit,
    onDeleteGroupClick: (HoldingGroup) -> Unit
) {
    val palette = LocalStockPalette.current
    val groups = state.holdingGroups

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(palette.background),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // 1. Portfolio Luxury Hero Card
        item {
            PortfolioHeroCard(
                state = state,
                onRefreshAll = onRefreshAll,
                onEditCapitalClick = onEditCapitalClick
            )
        }

        // 2. Live Stock Search & Quick Add Card
        item {
            LiveSearchCard(
                query = state.searchQuery,
                isSearching = state.isSearching,
                quote = state.searchQuote,
                error = state.searchError,
                onQueryChange = onSearchQueryChange,
                onSearchSubmit = onSearchSubmit,
                onAddHolding = onAddHoldingFromQuote
            )
        }

        // 3. Holdings Section Header
        item {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 4.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        modifier = Modifier
                            .width(4.dp)
                            .height(20.dp)
                            .clip(RoundedCornerShape(2.dp))
                            .background(palette.accentGold)
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = "目前持股清單（${groups.size} 檔）",
                        style = MaterialTheme.typography.titleLarge,
                        color = palette.textPrimary
                    )
                }
                if (groups.isNotEmpty()) {
                    Text(
                        text = "投入 ${FormatUtils.formatWeight(state.usedCapitalPct)}",
                        style = MaterialTheme.typography.labelLarge,
                        color = palette.accentGold
                    )
                }
            }
        }

        // 4. Holdings List or Empty Card
        if (groups.isEmpty()) {
            item {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(18.dp),
                    colors = CardDefaults.cardColors(containerColor = palette.surface),
                    border = BorderStroke(1.dp, palette.cardBorder)
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 32.dp, horizontal = 20.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.TrendingUp,
                            contentDescription = null,
                            tint = palette.accentGold,
                            modifier = Modifier.size(44.dp)
                        )
                        Spacer(Modifier.height(10.dp))
                        Text(
                            text = "目前尚無持股紀錄",
                            style = MaterialTheme.typography.titleMedium,
                            color = palette.textPrimary
                        )
                        Spacer(Modifier.height(6.dp))
                        Text(
                            text = "可由上方輸入台股股號查詢即時報價並加入，或在右上角「設定」直接匯入舊有資料。",
                            style = MaterialTheme.typography.bodyMedium,
                            color = palette.textSecondary
                        )
                    }
                }
            }
        } else {
            items(groups, key = { it.code }) { group ->
                HoldingGroupCard(
                    group = group,
                    totalCapital = state.totalCapital,
                    onSellClick = { onSellGroupClick(group) },
                    onEditLotClick = onEditLotClick,
                    onDeleteLotClick = onDeleteLotClick,
                    onDeleteGroupClick = { onDeleteGroupClick(group) }
                )
            }
        }

        item { Spacer(Modifier.height(20.dp)) }
    }
}

@Composable
private fun PortfolioHeroCard(
    state: StockUiState,
    onRefreshAll: () -> Unit,
    onEditCapitalClick: () -> Unit
) {
    val palette = LocalStockPalette.current
    val fontScale = LocalFontScale.current.multiplier

    val profit = state.totalUnrealizedProfit
    val profitPct = state.totalUnrealizedProfitPct
    val profitColor = when {
        profit > 0.5 -> Color(0xFFFF6B6B)
        profit < -0.5 -> Color(0xFF4ADE80)
        else -> palette.heroText
    }

    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(22.dp),
        border = BorderStroke(1.dp, palette.accentGold.copy(alpha = 0.45f)),
        elevation = CardDefaults.cardElevation(defaultElevation = 4.dp)
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .background(
                    Brush.linearGradient(
                        colors = listOf(palette.heroStart, palette.heroEnd)
                    )
                )
                .padding(18.dp)
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                // Status + Refresh Row
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Box(
                                modifier = Modifier
                                    .size(8.dp)
                                    .clip(CircleShape)
                                    .background(if (state.isMarketOpenNow) Color(0xFFFF5252) else palette.accentGold)
                            )
                            Spacer(Modifier.width(6.dp))
                            Text(
                                text = if (state.isMarketOpenNow) "盤中即時連線" else "台股即時報價",
                                style = MaterialTheme.typography.labelLarge,
                                color = palette.accentGold
                            )
                        }
                        if (state.lastRefreshClock.isNotEmpty()) {
                            Text(
                                text = "更新 ${state.lastRefreshClock} · ${state.lastRefreshSource}",
                                style = MaterialTheme.typography.bodySmall,
                                color = palette.heroSubText
                            )
                        }
                    }

                    Surface(
                        onClick = onRefreshAll,
                        enabled = !state.isRefreshingQuotes,
                        shape = RoundedCornerShape(50),
                        color = palette.accentGold,
                        contentColor = Color(0xFF131A26)
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 9.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            if (state.isRefreshingQuotes) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(16.dp),
                                    strokeWidth = 2.dp,
                                    color = Color(0xFF131A26)
                                )
                            } else {
                                Icon(
                                    imageVector = Icons.Rounded.Refresh,
                                    contentDescription = "更新即時股價",
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                            Spacer(Modifier.width(6.dp))
                            Text(
                                text = if (state.isRefreshingQuotes) "更新中" else "即時報價",
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                }

                // Hero Unrealized P&L
                Column {
                    Text(
                        text = "未實現總損益",
                        style = MaterialTheme.typography.bodyMedium,
                        color = palette.heroSubText
                    )
                    Spacer(Modifier.height(4.dp))
                    Row(
                        verticalAlignment = Alignment.Bottom,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Text(
                            text = "${FormatUtils.formatMoney(profit, showSign = true)} 元",
                            fontSize = (28f * fontScale).sp,
                            fontWeight = FontWeight.ExtraBold,
                            color = profitColor,
                            style = MaterialTheme.typography.headlineMedium.copy(
                                fontFeatureSettings = "tnum"
                            )
                        )
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = profitColor.copy(alpha = 0.16f)
                        ) {
                            Text(
                                text = FormatUtils.formatPercent(profitPct),
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                                style = MaterialTheme.typography.labelLarge,
                                color = profitColor,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                }

                // Allocation Progress Bar
                val usedFraction = (state.usedCapitalPct / 100.0).toFloat().coerceIn(0f, 1f)
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(8.dp)
                            .clip(RoundedCornerShape(4.dp))
                            .background(Color.White.copy(alpha = 0.16f))
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth(usedFraction)
                                .height(8.dp)
                                .clip(RoundedCornerShape(4.dp))
                                .background(palette.accentGold)
                        )
                    }
                }

                // 3-column Capital Breakdown
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    HeroMetricItem(
                        label = "投入成本 (${FormatUtils.formatWeight(state.usedCapitalPct)})",
                        value = "${FormatUtils.formatMoney(state.totalInvested)} 元",
                        textColor = palette.heroText,
                        subColor = palette.heroSubText,
                        modifier = Modifier.weight(1f)
                    )
                    HeroMetricItem(
                        label = "剩餘現金 (${FormatUtils.formatWeight(state.cashPct)})",
                        value = "${FormatUtils.formatMoney(state.cashAmount)} 元",
                        textColor = palette.heroText,
                        subColor = palette.heroSubText,
                        modifier = Modifier.weight(1f)
                    )
                }

                HorizontalDivider(color = Color.White.copy(alpha = 0.14f))

                // Editable Total Capital Strip
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(10.dp))
                        .clickable { onEditCapitalClick() }
                        .padding(vertical = 4.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "投資總資金",
                        style = MaterialTheme.typography.bodyMedium,
                        color = palette.heroSubText
                    )
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            text = "${FormatUtils.formatMoney(state.totalCapital)} 元",
                            style = MaterialTheme.typography.titleMedium,
                            color = palette.heroText,
                            fontWeight = FontWeight.Bold
                        )
                        Spacer(Modifier.width(6.dp))
                        Icon(
                            imageVector = Icons.Rounded.Edit,
                            contentDescription = "編輯總資金",
                            tint = palette.accentGold,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun HeroMetricItem(
    label: String,
    value: String,
    textColor: Color,
    subColor: Color,
    modifier: Modifier = Modifier
) {
    Column(modifier = modifier) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodySmall,
            color = subColor,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        Spacer(Modifier.height(2.dp))
        Text(
            text = value,
            style = MaterialTheme.typography.titleMedium.copy(fontFeatureSettings = "tnum"),
            color = textColor,
            fontWeight = FontWeight.Bold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun LiveSearchCard(
    query: String,
    isSearching: Boolean,
    quote: StockQuote?,
    error: String?,
    onQueryChange: (String) -> Unit,
    onSearchSubmit: () -> Unit,
    onAddHolding: (StockQuote, Double, Double, String) -> Unit
) {
    val palette = LocalStockPalette.current
    val fontScale = LocalFontScale.current.multiplier
    val focusManager = LocalFocusManager.current

    var sharesInput by remember { mutableStateOf("1") }
    var useIndividualShares by remember { mutableStateOf(false) } // false = 張, true = 股
    var costInput by remember { mutableStateOf("") }
    var buyDateInput by remember { mutableStateOf(LocalDate.now().toString()) }

    LaunchedEffect(quote?.code, quote?.price) {
        if (quote != null) {
            useIndividualShares = false
            sharesInput = "1"
            costInput = FormatUtils.formatPriceCompact(quote.price).replace(",", "")
            buyDateInput = LocalDate.now().toString()
        }
    }

    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(containerColor = palette.surface),
        border = BorderStroke(1.dp, palette.cardBorder),
        elevation = CardDefaults.cardElevation(defaultElevation = 1.dp)
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(
                text = "即時查股與新增持股",
                style = MaterialTheme.typography.titleMedium,
                color = palette.textPrimary
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                OutlinedTextField(
                    value = query,
                    onValueChange = onQueryChange,
                    modifier = Modifier.weight(1f),
                    singleLine = true,
                    placeholder = {
                        Text(
                            text = "輸入股號（如 2330、009816）",
                            style = MaterialTheme.typography.bodyMedium
                        )
                    },
                    textStyle = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.SemiBold),
                    shape = RoundedCornerShape(12.dp),
                    keyboardOptions = KeyboardOptions(
                        capitalization = KeyboardCapitalization.Characters,
                        imeAction = ImeAction.Search
                    ),
                    keyboardActions = KeyboardActions(
                        onSearch = {
                            focusManager.clearFocus()
                            onSearchSubmit()
                        }
                    ),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = palette.accentGold,
                        unfocusedBorderColor = palette.cardBorder
                    )
                )

                Button(
                    onClick = {
                        focusManager.clearFocus()
                        onSearchSubmit()
                    },
                    enabled = !isSearching && query.isNotBlank(),
                    shape = RoundedCornerShape(12.dp),
                    contentPadding = PaddingValues(horizontal = 18.dp, vertical = 15.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = palette.primary,
                        contentColor = palette.onPrimary
                    )
                ) {
                    if (isSearching) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(20.dp),
                            strokeWidth = 2.dp,
                            color = palette.onPrimary
                        )
                    } else {
                        Icon(Icons.Rounded.Search, contentDescription = null, modifier = Modifier.size(20.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("查詢", style = MaterialTheme.typography.labelLarge)
                    }
                }
            }

            if (error != null) {
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = palette.upBg,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = error,
                        modifier = Modifier.padding(12.dp),
                        style = MaterialTheme.typography.bodyMedium,
                        color = palette.upColor
                    )
                }
            }

            if (quote != null) {
                val changeColor = when {
                    quote.change > 0.0 -> palette.upColor
                    quote.change < 0.0 -> palette.downColor
                    else -> palette.flatColor
                }
                val changeBg = when {
                    quote.change > 0.0 -> palette.upBg
                    quote.change < 0.0 -> palette.downBg
                    else -> palette.surfaceElevated
                }
                val arrow = when {
                    quote.change > 0.0 -> "▲ +"
                    quote.change < 0.0 -> "▼ "
                    else -> ""
                }

                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = palette.surfaceElevated,
                    border = BorderStroke(1.dp, palette.accentGold.copy(alpha = 0.5f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    val rawQty = sharesInput.toDoubleOrNull() ?: 0.0
                    val lotsValue = if (useIndividualShares) rawQty / 1000.0 else rawQty
                    val stocksCount = (lotsValue * 1000.0).toLong()
                    val unitCost = costInput.toDoubleOrNull() ?: quote.price
                    val estInvested = unitCost * lotsValue * 1000.0

                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        // Row 1: Full-width Code + Stock Name
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Surface(shape = RoundedCornerShape(7.dp), color = palette.accentSoft) {
                                Text(
                                    text = quote.code,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                                    style = MaterialTheme.typography.titleSmall,
                                    color = palette.primary,
                                    fontWeight = FontWeight.ExtraBold
                                )
                            }
                            Spacer(Modifier.width(8.dp))
                            Text(
                                text = quote.name,
                                style = MaterialTheme.typography.titleLarge,
                                color = palette.textPrimary,
                                modifier = Modifier.weight(1f)
                            )
                        }

                        // Row 2: Live Price + Change + Volume/Time
                        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Text(
                                    text = FormatUtils.formatPrice(quote.price),
                                    fontSize = (24f * fontScale).sp,
                                    fontWeight = FontWeight.ExtraBold,
                                    color = changeColor,
                                    style = MaterialTheme.typography.headlineSmall.copy(fontFeatureSettings = "tnum")
                                )
                                Surface(shape = RoundedCornerShape(6.dp), color = changeBg) {
                                    Text(
                                        text = "$arrow${String.format(java.util.Locale.US, "%.2f", quote.change)} (${FormatUtils.formatPercent(quote.changePct)})",
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                                        style = MaterialTheme.typography.labelMedium,
                                        color = changeColor,
                                        fontWeight = FontWeight.Bold
                                    )
                                }
                            }
                            Text(
                                text = "成交量 ${FormatUtils.formatVolume(quote.volume)} 張",
                                style = MaterialTheme.typography.bodySmall,
                                color = palette.textSecondary
                            )
                            if (quote.quoteTime.isNotEmpty() || quote.source.isNotEmpty()) {
                                Text(
                                    text = buildString {
                                        if (quote.quoteTime.isNotEmpty()) append(quote.quoteTime)
                                        if (quote.source.isNotEmpty()) {
                                            if (isNotEmpty()) append(" ")
                                            append("(${quote.source})")
                                        }
                                    },
                                    style = MaterialTheme.typography.bodySmall,
                                    color = palette.textSecondary
                                )
                            }
                        }

                        // Unit selector: 張 vs 股 (default: 張)
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "買進單位",
                                style = MaterialTheme.typography.bodySmall,
                                color = palette.textSecondary
                            )
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                listOf(false to "張", true to "股").forEach { (isStockUnit, lbl) ->
                                    val selected = useIndividualShares == isStockUnit
                                    Surface(
                                        onClick = {
                                            if (useIndividualShares != isStockUnit) {
                                                val cur = sharesInput.toDoubleOrNull()
                                                useIndividualShares = isStockUnit
                                                if (cur != null && cur > 0.0) {
                                                    sharesInput = if (isStockUnit) {
                                                        (cur * 1000.0).toLong().toString()
                                                    } else {
                                                        FormatUtils.formatShares(cur / 1000.0)
                                                    }
                                                } else {
                                                    sharesInput = if (isStockUnit) "100" else "1"
                                                }
                                            }
                                        },
                                        shape = RoundedCornerShape(8.dp),
                                        color = if (selected) palette.primary else palette.surface,
                                        border = BorderStroke(1.dp, if (selected) palette.primary else palette.cardBorder)
                                    ) {
                                        Text(
                                            text = lbl,
                                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp),
                                            style = MaterialTheme.typography.labelLarge,
                                            color = if (selected) palette.onPrimary else palette.textPrimary,
                                            fontWeight = FontWeight.Bold
                                        )
                                    }
                                }
                            }
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            OutlinedTextField(
                                value = sharesInput,
                                onValueChange = { sharesInput = it },
                                modifier = Modifier.weight(1f),
                                label = { Text(if (useIndividualShares) "股數" else "張數") },
                                singleLine = true,
                                keyboardOptions = KeyboardOptions(
                                    keyboardType = if (useIndividualShares) KeyboardType.Number else KeyboardType.Decimal
                                ),
                                shape = RoundedCornerShape(10.dp)
                            )
                            OutlinedTextField(
                                value = costInput,
                                onValueChange = { costInput = it },
                                modifier = Modifier.weight(1f),
                                label = { Text("每股成本價") },
                                singleLine = true,
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                shape = RoundedCornerShape(10.dp)
                            )
                        }

                        OutlinedTextField(
                            value = buyDateInput,
                            onValueChange = { buyDateInput = it },
                            modifier = Modifier.fillMaxWidth(),
                            label = { Text("買進日期") },
                            singleLine = true,
                            shape = RoundedCornerShape(10.dp)
                        )

                        if (lotsValue > 0.0 && unitCost > 0.0) {
                            Text(
                                text = "買進成本 ${FormatUtils.formatMoney(estInvested)} 元",
                                style = MaterialTheme.typography.bodySmall,
                                color = palette.accentGold,
                                fontWeight = FontWeight.SemiBold
                            )
                        }

                        Button(
                            onClick = {
                                val qty = sharesInput.toDoubleOrNull() ?: 0.0
                                val finalLots = if (useIndividualShares) qty / 1000.0 else qty
                                val c = costInput.toDoubleOrNull() ?: quote.price
                                focusManager.clearFocus()
                                onAddHolding(quote, finalLots, c, buyDateInput)
                            },
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(48.dp),
                            shape = RoundedCornerShape(12.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = palette.primary,
                                contentColor = palette.onPrimary
                            )
                        ) {
                            Icon(Icons.Rounded.Add, contentDescription = null)
                            Spacer(Modifier.width(6.dp))
                            Text("加入持股清單", style = MaterialTheme.typography.labelLarge)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun HoldingGroupCard(
    group: HoldingGroup,
    totalCapital: Double,
    onSellClick: () -> Unit,
    onEditLotClick: (HoldingRecord) -> Unit,
    onDeleteLotClick: (HoldingRecord) -> Unit,
    onDeleteGroupClick: () -> Unit
) {
    val palette = LocalStockPalette.current
    val fontScale = LocalFontScale.current.multiplier
    var expanded by remember(group.code) { mutableStateOf(false) }

    val priceColor = when {
        group.change > 0.0 -> palette.upColor
        group.change < 0.0 -> palette.downColor
        else -> palette.flatColor
    }
    val changeBg = when {
        group.change > 0.0 -> palette.upBg
        group.change < 0.0 -> palette.downBg
        else -> palette.surfaceElevated
    }
    val profit = group.unrealizedProfit
    val profitPct = group.unrealizedProfitPct
    val profitColor = when {
        profit > 0.5 -> palette.upColor
        profit < -0.5 -> palette.downColor
        else -> palette.flatColor
    }
    val weight = group.weightPct(totalCapital)
    val arrow = when {
        group.change > 0.0 -> "▲ +"
        group.change < 0.0 -> "▼ "
        else -> ""
    }
    val hasMultipleLots = group.lots.size > 1

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .then(
                if (hasMultipleLots) Modifier.clickable { expanded = !expanded } else Modifier
            ),
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(containerColor = palette.surface),
        border = BorderStroke(1.dp, if (expanded) palette.accentGold else palette.cardBorder),
        elevation = CardDefaults.cardElevation(defaultElevation = 1.dp)
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // Row 1: Full-width Code Badge + Complete Stock Name + Batch Count Pill
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = palette.accentSoft
                ) {
                    Text(
                        text = group.code,
                        modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp),
                        style = MaterialTheme.typography.titleSmall,
                        color = palette.primary,
                        fontWeight = FontWeight.ExtraBold
                    )
                }
                Spacer(Modifier.width(10.dp))
                Text(
                    text = group.name,
                    style = MaterialTheme.typography.titleLarge,
                    color = palette.textPrimary,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                if (hasMultipleLots) {
                    Spacer(Modifier.width(6.dp))
                    Surface(
                        shape = RoundedCornerShape(50),
                        color = palette.accentGold.copy(alpha = 0.16f)
                    ) {
                        Text(
                            text = "${group.lots.size} 筆",
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                            style = MaterialTheme.typography.labelMedium,
                            color = palette.accentGold,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }

            // Row 2: Live Stock Price & Change moved below Stock Name
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text(
                        text = FormatUtils.formatPrice(group.price),
                        fontSize = (23f * fontScale).sp,
                        fontWeight = FontWeight.ExtraBold,
                        color = priceColor,
                        style = MaterialTheme.typography.headlineSmall.copy(fontFeatureSettings = "tnum")
                    )
                    Surface(shape = RoundedCornerShape(6.dp), color = changeBg) {
                        Text(
                            text = "$arrow${String.format(java.util.Locale.US, "%.2f", group.change)} (${FormatUtils.formatPercent(group.changePct)})",
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                            style = MaterialTheme.typography.labelMedium,
                            color = priceColor,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
                Text(
                    text = buildString {
                        append("成交量 ${FormatUtils.formatVolume(group.volume)} 張")
                        if (group.quoteTime.isNotEmpty()) append(" · ${group.quoteTime}")
                        if (group.quoteSource.isNotEmpty()) append(" ${group.quoteSource}")
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = palette.textSecondary
                )
            }

            HorizontalDivider(color = palette.cardBorder.copy(alpha = 0.7f))

            // 2x2 Aggregated Position Metrics Grid (Total Buy Cost displayed as integer NTD)
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    MetricCell(
                        label = if (hasMultipleLots) "合計持股" else "持股數量",
                        value = FormatUtils.formatSharesWithUnit(group.totalShares),
                        valueColor = palette.textPrimary,
                        modifier = Modifier.weight(1.25f)
                    )
                    MetricCell(
                        label = "資金比重",
                        value = FormatUtils.formatWeight(weight),
                        valueColor = palette.accentGold,
                        modifier = Modifier.weight(0.75f)
                    )
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    MetricCell(
                        label = if (hasMultipleLots) "平均買價" else "買進均價",
                        value = FormatUtils.formatPriceCompact(group.averageCost),
                        valueColor = palette.textPrimary,
                        modifier = Modifier.weight(1f)
                    )
                    MetricCell(
                        label = if (hasMultipleLots) "合計買進成本" else "買進成本",
                        value = "${FormatUtils.formatMoney(group.totalInvested)} 元",
                        valueColor = palette.textPrimary,
                        modifier = Modifier.weight(1f)
                    )
                }
            }

            // Unrealized Profit Banner
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = palette.surfaceElevated,
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 10.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = if (hasMultipleLots) "合計目前損益" else "目前損益",
                        style = MaterialTheme.typography.bodyMedium,
                        color = palette.textSecondary
                    )
                    Text(
                        text = "${FormatUtils.formatMoney(profit, showSign = true)} 元 (${FormatUtils.formatPercent(profitPct)})",
                        style = MaterialTheme.typography.titleMedium.copy(fontFeatureSettings = "tnum"),
                        color = profitColor,
                        fontWeight = FontWeight.ExtraBold
                    )
                }
            }

            // Expandable Multi-Lot Toggle Strip (when same stock was bought in multiple batches)
            if (hasMultipleLots) {
                Surface(
                    onClick = { expanded = !expanded },
                    shape = RoundedCornerShape(10.dp),
                    color = palette.accentSoft.copy(alpha = 0.7f),
                    border = BorderStroke(1.dp, palette.accentGold.copy(alpha = 0.35f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 9.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = if (expanded) "收合各批買進明細（依先進先出排序）" else "點擊展開 ${group.lots.size} 筆分批買進損益明細",
                            style = MaterialTheme.typography.labelLarge,
                            color = palette.primary,
                            fontWeight = FontWeight.SemiBold
                        )
                        Icon(
                            imageVector = if (expanded) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                            contentDescription = null,
                            tint = palette.primary
                        )
                    }
                }

                AnimatedVisibility(visible = expanded) {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        group.lots.forEachIndexed { idx, lot ->
                            val lotProfit = lot.unrealizedProfit
                            val lotProfitPct = lot.unrealizedProfitPct
                            val lotColor = when {
                                lotProfit > 0.5 -> palette.upColor
                                lotProfit < -0.5 -> palette.downColor
                                else -> palette.flatColor
                            }
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = palette.surfaceElevated,
                                border = BorderStroke(1.dp, palette.cardBorder),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(
                                    modifier = Modifier.padding(12.dp),
                                    verticalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Row(verticalAlignment = Alignment.CenterVertically) {
                                            Surface(
                                                shape = RoundedCornerShape(6.dp),
                                                color = if (idx == 0) palette.accentGold.copy(alpha = 0.2f) else palette.cardBorder.copy(alpha = 0.5f)
                                            ) {
                                                Text(
                                                    text = if (idx == 0) "第 1 批 · 優先賣出" else "第 ${idx + 1} 批",
                                                    modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp),
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = if (idx == 0) palette.accentGold else palette.textSecondary,
                                                    fontWeight = FontWeight.Bold
                                                )
                                            }
                                            if (lot.buyDate.isNotBlank()) {
                                                Spacer(Modifier.width(8.dp))
                                                Text(
                                                    text = lot.buyDate,
                                                    style = MaterialTheme.typography.bodySmall,
                                                    color = palette.textSecondary
                                                )
                                            }
                                        }
                                        Row {
                                            IconButton(
                                                onClick = { onEditLotClick(lot) },
                                                modifier = Modifier.size(34.dp)
                                            ) {
                                                Icon(
                                                    imageVector = Icons.Rounded.Edit,
                                                    contentDescription = "編輯此批",
                                                    tint = palette.textPrimary,
                                                    modifier = Modifier.size(18.dp)
                                                )
                                            }
                                            IconButton(
                                                onClick = { onDeleteLotClick(lot) },
                                                modifier = Modifier.size(34.dp)
                                            ) {
                                                Icon(
                                                    imageVector = Icons.Rounded.DeleteOutline,
                                                    contentDescription = "刪除此批",
                                                    tint = palette.upColor,
                                                    modifier = Modifier.size(18.dp)
                                                )
                                            }
                                        }
                                    }

                                    Text(
                                        text = "${FormatUtils.formatSharesWithUnit(lot.shares)} · 買價 ${FormatUtils.formatPriceCompact(lot.cost)} · 成本 ${FormatUtils.formatMoney(lot.investedAmount)} 元",
                                        style = MaterialTheme.typography.bodyMedium.copy(fontFeatureSettings = "tnum"),
                                        color = palette.textPrimary
                                    )
                                    Text(
                                        text = "此批損益：${FormatUtils.formatMoney(lotProfit, showSign = true)} 元 (${FormatUtils.formatPercent(lotProfitPct)})",
                                        style = MaterialTheme.typography.titleSmall.copy(fontFeatureSettings = "tnum"),
                                        color = lotColor,
                                        fontWeight = FontWeight.Bold
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // Thumb-friendly Action Buttons
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Button(
                    onClick = onSellClick,
                    modifier = Modifier
                        .weight(1.35f)
                        .height(44.dp),
                    shape = RoundedCornerShape(11.dp),
                    contentPadding = PaddingValues(horizontal = 12.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = palette.accentGold,
                        contentColor = Color(0xFF141820)
                    )
                ) {
                    Icon(Icons.Rounded.Sell, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(5.dp))
                    Text("賣出", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold)
                }

                OutlinedButton(
                    onClick = {
                        if (hasMultipleLots) expanded = !expanded else onEditLotClick(group.lots.first())
                    },
                    modifier = Modifier
                        .weight(1f)
                        .height(44.dp),
                    shape = RoundedCornerShape(11.dp),
                    border = BorderStroke(1.dp, palette.cardBorder),
                    contentPadding = PaddingValues(horizontal = 10.dp)
                ) {
                    Icon(
                        imageVector = if (hasMultipleLots) (if (expanded) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore) else Icons.Rounded.Edit,
                        contentDescription = null,
                        modifier = Modifier.size(17.dp),
                        tint = palette.textPrimary
                    )
                    Spacer(Modifier.width(4.dp))
                    Text(
                        text = if (hasMultipleLots) "明細" else "編輯",
                        style = MaterialTheme.typography.labelLarge,
                        color = palette.textPrimary
                    )
                }

                OutlinedButton(
                    onClick = onDeleteGroupClick,
                    modifier = Modifier
                        .weight(0.95f)
                        .height(44.dp),
                    shape = RoundedCornerShape(11.dp),
                    border = BorderStroke(1.dp, palette.upColor.copy(alpha = 0.35f)),
                    contentPadding = PaddingValues(horizontal = 10.dp)
                ) {
                    Icon(Icons.Rounded.DeleteOutline, contentDescription = null, modifier = Modifier.size(18.dp), tint = palette.upColor)
                    Spacer(Modifier.width(3.dp))
                    Text("刪除", style = MaterialTheme.typography.labelLarge, color = palette.upColor)
                }
            }
        }
    }
}

@Composable
private fun MetricCell(
    label: String,
    value: String,
    valueColor: Color,
    modifier: Modifier = Modifier
) {
    val palette = LocalStockPalette.current
    Column(modifier = modifier) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodySmall,
            color = palette.textSecondary
        )
        Spacer(Modifier.height(2.dp))
        Text(
            text = value,
            style = MaterialTheme.typography.titleMedium.copy(fontFeatureSettings = "tnum"),
            color = valueColor,
            fontWeight = FontWeight.Bold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}
