package com.twsstock.app.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.ReceiptLong
import androidx.compose.material.icons.rounded.RestoreFromTrash
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.twsstock.app.StockUiState
import com.twsstock.app.data.RangeFilter
import com.twsstock.app.data.TradeRecord
import com.twsstock.app.ui.theme.LocalFontScale
import com.twsstock.app.ui.theme.LocalStockPalette

@Composable
fun HistoryPage(
    state: StockUiState,
    onSelectRange: (RangeFilter) -> Unit,
    onAddManualTradeClick: () -> Unit,
    onEditTradeClick: (TradeRecord) -> Unit,
    onDeleteTradeClick: (TradeRecord) -> Unit,
    onOpenTrashClick: () -> Unit
) {
    val palette = LocalStockPalette.current
    val fontScale = LocalFontScale.current.multiplier

    val filtered = state.filteredTrades
    val totalProfit = filtered.sumOf { it.profit }
    val winCount = filtered.count { it.profit > 0.0 }
    val lossCount = filtered.size - winCount
    val winRate = if (filtered.isNotEmpty()) (winCount * 100.0 / filtered.size) else 0.0
    val avgPct = if (filtered.isNotEmpty()) filtered.map { it.profitPct }.average() else 0.0

    val heroProfitColor = when {
        totalProfit > 0.5 -> Color(0xFFFF6B6B)
        totalProfit < -0.5 -> Color(0xFF4ADE80)
        else -> palette.heroText
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(palette.background),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // 1. Range Filter Chips
        item {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                RangeFilter.entries.forEach { range ->
                    val selected = state.selectedRange == range
                    FilterChip(
                        selected = selected,
                        onClick = { onSelectRange(range) },
                        label = {
                            Text(
                                text = range.label,
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium
                            )
                        },
                        shape = RoundedCornerShape(50),
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = palette.primary,
                            selectedLabelColor = palette.onPrimary,
                            containerColor = palette.surface,
                            labelColor = palette.textSecondary
                        ),
                        border = FilterChipDefaults.filterChipBorder(
                            enabled = true,
                            selected = selected,
                            borderColor = palette.cardBorder,
                            selectedBorderColor = palette.primary
                        )
                    )
                }
            }
        }

        // 2. Realized P&L Summary Hero Card
        item {
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(22.dp),
                border = BorderStroke(1.dp, palette.accentGold.copy(alpha = 0.45f)),
                elevation = CardDefaults.cardElevation(defaultElevation = 3.dp)
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(Brush.linearGradient(listOf(palette.heroStart, palette.heroEnd)))
                        .padding(18.dp)
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        Text(
                            text = "${state.selectedRange.label}已實現總損益",
                            style = MaterialTheme.typography.bodyMedium,
                            color = palette.heroSubText
                        )
                        Text(
                            text = "${FormatUtils.formatMoney(totalProfit, showSign = true)} 元",
                            fontSize = (28f * fontScale).sp,
                            fontWeight = FontWeight.ExtraBold,
                            color = heroProfitColor,
                            style = MaterialTheme.typography.headlineMedium.copy(fontFeatureSettings = "tnum")
                        )
                        HorizontalDivider(color = Color.White.copy(alpha = 0.14f))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text("成交筆數", style = MaterialTheme.typography.bodySmall, color = palette.heroSubText)
                                Text(
                                    "${filtered.size} 筆",
                                    style = MaterialTheme.typography.titleMedium,
                                    color = palette.heroText,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                            Column(modifier = Modifier.weight(1.1f)) {
                                Text("交易勝率", style = MaterialTheme.typography.bodySmall, color = palette.heroSubText)
                                Text(
                                    "${String.format(java.util.Locale.US, "%.1f", winRate)}%",
                                    style = MaterialTheme.typography.titleMedium,
                                    color = palette.accentGold,
                                    fontWeight = FontWeight.Bold
                                )
                                Text(
                                    "(${winCount}勝 / ${lossCount}負)",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = palette.heroSubText
                                )
                            }
                            Column(modifier = Modifier.weight(0.9f), horizontalAlignment = Alignment.End) {
                                Text("平均報酬", style = MaterialTheme.typography.bodySmall, color = palette.heroSubText)
                                Text(
                                    FormatUtils.formatPercent(avgPct),
                                    style = MaterialTheme.typography.titleMedium,
                                    color = heroProfitColor,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }
                    }
                }
            }
        }

        // 3. Action Header + Trash Recovery Shortcut
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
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
                        text = "已實現交易紀錄",
                        style = MaterialTheme.typography.titleLarge,
                        color = palette.textPrimary
                    )
                }

                Button(
                    onClick = onAddManualTradeClick,
                    shape = RoundedCornerShape(10.dp),
                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = palette.primary,
                        contentColor = palette.onPrimary
                    )
                ) {
                    Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("補記交易", style = MaterialTheme.typography.labelLarge)
                }
            }
        }

        if (state.trashCount > 0) {
            item {
                Surface(
                    onClick = onOpenTrashClick,
                    shape = RoundedCornerShape(14.dp),
                    color = palette.warningBg,
                    border = BorderStroke(1.dp, palette.warningColor.copy(alpha = 0.35f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                            Icon(
                                imageVector = Icons.Rounded.RestoreFromTrash,
                                contentDescription = null,
                                tint = palette.warningColor,
                                modifier = Modifier.size(22.dp)
                            )
                            Spacer(Modifier.width(10.dp))
                            Text(
                                text = "回收桶內有 ${state.trashCount} 筆已刪除紀錄，點此隨時回復",
                                style = MaterialTheme.typography.bodyMedium,
                                color = palette.warningColor,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                    }
                }
            }
        }

        // 4. Trade Cards List
        if (filtered.isEmpty()) {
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
                            imageVector = Icons.Rounded.ReceiptLong,
                            contentDescription = null,
                            tint = palette.accentGold,
                            modifier = Modifier.size(44.dp)
                        )
                        Spacer(Modifier.height(10.dp))
                        Text(
                            text = "此期間尚無已實現交易紀錄",
                            style = MaterialTheme.typography.titleMedium,
                            color = palette.textPrimary
                        )
                        Spacer(Modifier.height(6.dp))
                        Text(
                            text = "在「持股」頁賣出股票會自動記錄於此，也可點擊「補記交易」或從「設定」匯入舊有試算表。",
                            style = MaterialTheme.typography.bodyMedium,
                            color = palette.textSecondary
                        )
                    }
                }
            }
        } else {
            items(filtered, key = { it.id }) { trade ->
                TradeHistoryCard(
                    trade = trade,
                    onEditClick = { onEditTradeClick(trade) },
                    onDeleteClick = { onDeleteTradeClick(trade) }
                )
            }
        }

        item { Spacer(Modifier.height(20.dp)) }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun TradeHistoryCard(
    trade: TradeRecord,
    onEditClick: () -> Unit,
    onDeleteClick: () -> Unit
) {
    val palette = LocalStockPalette.current
    val fontScale = LocalFontScale.current.multiplier

    val profitColor = when {
        trade.profit > 0.5 -> palette.upColor
        trade.profit < -0.5 -> palette.downColor
        else -> palette.flatColor
    }
    val profitBg = when {
        trade.profit > 0.5 -> palette.upBg
        trade.profit < -0.5 -> palette.downBg
        else -> palette.surfaceElevated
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
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            // Row 1: Date + Code + Full Stock Name (unobstructed full width)
            Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
                Text(
                    text = trade.date,
                    style = MaterialTheme.typography.bodySmall,
                    color = palette.textSecondary,
                    fontWeight = FontWeight.Medium
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Surface(shape = RoundedCornerShape(7.dp), color = palette.accentSoft) {
                        Text(
                            text = trade.code,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                            style = MaterialTheme.typography.titleSmall,
                            color = palette.primary,
                            fontWeight = FontWeight.ExtraBold
                        )
                    }
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = trade.name,
                        style = MaterialTheme.typography.titleLarge,
                        color = palette.textPrimary,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                }
            }

            // Row 2: Realized P&L + Return % Badge
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    text = "${FormatUtils.formatMoney(trade.profit, showSign = true)} 元",
                    fontSize = (21f * fontScale).sp,
                    fontWeight = FontWeight.ExtraBold,
                    color = profitColor,
                    style = MaterialTheme.typography.titleLarge.copy(fontFeatureSettings = "tnum")
                )
                Surface(shape = RoundedCornerShape(6.dp), color = profitBg) {
                    Text(
                        text = FormatUtils.formatPercent(trade.profitPct),
                        modifier = Modifier.padding(horizontal = 9.dp, vertical = 3.dp),
                        style = MaterialTheme.typography.labelMedium,
                        color = profitColor,
                        fontWeight = FontWeight.Bold
                    )
                }
            }

            Surface(
                shape = RoundedCornerShape(10.dp),
                color = palette.surfaceElevated,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 9.dp),
                    verticalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    FlowRow(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(14.dp),
                        verticalArrangement = Arrangement.spacedBy(3.dp)
                    ) {
                        Text(
                            text = "數量 ${FormatUtils.formatSharesWithUnit(trade.shares)}",
                            style = MaterialTheme.typography.bodyMedium,
                            color = palette.textPrimary,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1
                        )
                        Text(
                            text = "買進成本 ${FormatUtils.formatMoney(trade.investedAmount)} 元",
                            style = MaterialTheme.typography.bodyMedium.copy(fontFeatureSettings = "tnum"),
                            color = palette.textSecondary,
                            maxLines = 1
                        )
                    }
                    Text(
                        text = "成本 ${FormatUtils.formatPriceCompact(trade.cost)} → 賣出 ${FormatUtils.formatPriceCompact(trade.sellPrice)}",
                        style = MaterialTheme.typography.bodyMedium.copy(fontFeatureSettings = "tnum"),
                        color = palette.textSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            if (trade.note.isNotBlank()) {
                Text(
                    text = "備註：${trade.note}",
                    style = MaterialTheme.typography.bodyMedium,
                    color = palette.textSecondary
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedButton(
                    onClick = onEditClick,
                    modifier = Modifier
                        .weight(1f)
                        .height(42.dp),
                    shape = RoundedCornerShape(10.dp),
                    border = BorderStroke(1.dp, palette.cardBorder)
                ) {
                    Icon(Icons.Rounded.Edit, contentDescription = null, modifier = Modifier.size(17.dp), tint = palette.textPrimary)
                    Spacer(Modifier.width(5.dp))
                    Text("編輯", style = MaterialTheme.typography.labelLarge, color = palette.textPrimary)
                }

                OutlinedButton(
                    onClick = onDeleteClick,
                    modifier = Modifier
                        .weight(1f)
                        .height(42.dp),
                    shape = RoundedCornerShape(10.dp),
                    border = BorderStroke(1.dp, palette.upColor.copy(alpha = 0.35f))
                ) {
                    Icon(Icons.Rounded.DeleteOutline, contentDescription = null, modifier = Modifier.size(18.dp), tint = palette.upColor)
                    Spacer(Modifier.width(5.dp))
                    Text("刪除（可回復）", style = MaterialTheme.typography.labelLarge, color = palette.upColor)
                }
            }
        }
    }
}
