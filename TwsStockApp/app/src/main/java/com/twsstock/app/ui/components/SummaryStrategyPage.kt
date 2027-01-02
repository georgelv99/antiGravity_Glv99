package com.twsstock.app.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material3.AssistChip
import androidx.compose.material3.AssistChipDefaults
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.twsstock.app.StockUiState
import com.twsstock.app.ui.theme.LocalStockPalette
import kotlinx.coroutines.delay

/**
 * Dedicated Page for Trading Summary & Trading Strategy (Requirement #7).
 */
@Composable
fun SummaryStrategyPage(
    state: StockUiState,
    onIncludeNotesChange: (Boolean) -> Unit,
    onCopySummary: (String) -> Unit,
    onShareSummary: (String) -> Unit,
    onNotesChange: (String) -> Unit,
    onRestorePreviousNotes: () -> Unit
) {
    val palette = LocalStockPalette.current
    var copiedRecently by remember { mutableStateOf(false) }

    LaunchedEffect(copiedRecently) {
        if (copiedRecently) {
            delay(1800)
            copiedRecently = false
        }
    }

    val summaryOnly = state.buildSummaryText(includeNotes = false)
    val summaryForAction = state.buildSummaryText(includeNotes = state.includeNotesInCopy)

    val allocationPalette = listOf(
        Color(0xFFC59B3B),
        Color(0xFF2B5B84),
        Color(0xFF2D8A70),
        Color(0xFFB85D43),
        Color(0xFF6D5D9E),
        Color(0xFF3E8CA8)
    )

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(palette.background),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        // 1. Capital Allocation Visual Strip Card
        item {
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
                                text = "資金配置一覽",
                                style = MaterialTheme.typography.titleLarge,
                                color = palette.textPrimary
                            )
                        }
                        Text(
                            text = "現金 ${FormatUtils.formatWeight(state.cashPct)}",
                            style = MaterialTheme.typography.labelLarge,
                            color = palette.accentGold,
                            fontWeight = FontWeight.Bold
                        )
                    }

                    // Segmented Allocation Bar
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(14.dp)
                            .clip(RoundedCornerShape(7.dp))
                            .background(palette.surfaceElevated)
                    ) {
                        state.holdingGroups.forEachIndexed { idx, g ->
                            val w = g.weightPct(state.totalCapital).toFloat().coerceAtLeast(0f)
                            if (w > 0.2f) {
                                Box(
                                    modifier = Modifier
                                        .weight(w)
                                        .height(14.dp)
                                        .background(allocationPalette[idx % allocationPalette.size])
                                )
                            }
                        }
                        val cashW = state.cashPct.toFloat().coerceAtLeast(0f)
                        if (cashW > 0.2f) {
                            Box(
                                modifier = Modifier
                                    .weight(cashW)
                                    .height(14.dp)
                                    .background(palette.cardBorder)
                            )
                        }
                    }

                    // Legend Chips
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        state.holdingGroups.forEachIndexed { idx, g ->
                            val color = allocationPalette[idx % allocationPalette.size]
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Box(
                                    modifier = Modifier
                                        .size(10.dp)
                                        .clip(CircleShape)
                                        .background(color)
                                )
                                Spacer(Modifier.width(5.dp))
                                Text(
                                    text = "${g.code} ${FormatUtils.formatWeight(g.weightPct(state.totalCapital))}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = palette.textPrimary,
                                    fontWeight = FontWeight.SemiBold
                                )
                            }
                        }
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Box(
                                modifier = Modifier
                                    .size(10.dp)
                                    .clip(CircleShape)
                                    .background(palette.cardBorder)
                            )
                            Spacer(Modifier.width(5.dp))
                            Text(
                                text = "現金 ${FormatUtils.formatWeight(state.cashPct)}",
                                style = MaterialTheme.typography.bodySmall,
                                color = palette.textSecondary
                            )
                        }
                    }
                }
            }
        }

        // 2. Trading Summary Card
        item {
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(18.dp),
                colors = CardDefaults.cardColors(containerColor = palette.surface),
                border = BorderStroke(1.dp, palette.cardBorder),
                elevation = CardDefaults.cardElevation(defaultElevation = 1.dp)
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            imageVector = Icons.Rounded.AutoAwesome,
                            contentDescription = null,
                            tint = palette.accentGold,
                            modifier = Modifier.size(22.dp)
                        )
                        Spacer(Modifier.width(8.dp))
                        Text(
                            text = "持股與交易狀況摘要",
                            style = MaterialTheme.typography.titleLarge,
                            color = palette.textPrimary
                        )
                    }

                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = palette.accentSoft.copy(alpha = 0.65f),
                        border = BorderStroke(1.dp, palette.accentGold.copy(alpha = 0.35f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = summaryOnly,
                            modifier = Modifier.padding(16.dp),
                            style = MaterialTheme.typography.bodyLarge,
                            color = palette.textPrimary
                        )
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "複製／分享時一併附上交易戰法筆記",
                            style = MaterialTheme.typography.bodyMedium,
                            color = palette.textPrimary,
                            modifier = Modifier.weight(1f)
                        )
                        Switch(
                            checked = state.includeNotesInCopy,
                            onCheckedChange = onIncludeNotesChange,
                            colors = SwitchDefaults.colors(
                                checkedThumbColor = palette.onPrimary,
                                checkedTrackColor = palette.primary
                            )
                        )
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Button(
                            onClick = {
                                onCopySummary(summaryForAction)
                                copiedRecently = true
                            },
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp),
                            shape = RoundedCornerShape(12.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = palette.primary,
                                contentColor = palette.onPrimary
                            )
                        ) {
                            Icon(
                                imageVector = if (copiedRecently) Icons.Rounded.Check else Icons.Rounded.ContentCopy,
                                contentDescription = null,
                                modifier = Modifier.size(19.dp)
                            )
                            Spacer(Modifier.width(6.dp))
                            Text(
                                text = if (copiedRecently) "已複製" else "複製",
                                style = MaterialTheme.typography.labelLarge
                            )
                        }

                        OutlinedButton(
                            onClick = { onShareSummary(summaryForAction) },
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp),
                            shape = RoundedCornerShape(12.dp),
                            border = BorderStroke(1.dp, palette.accentGold)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Share,
                                contentDescription = null,
                                modifier = Modifier.size(19.dp),
                                tint = palette.accentGold
                            )
                            Spacer(Modifier.width(6.dp))
                            Text(
                                text = "分享",
                                style = MaterialTheme.typography.labelLarge,
                                color = palette.textPrimary
                            )
                        }
                    }
                }
            }
        }

        // 3. Trading Strategy Notes Card
        item {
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
                                text = "股市交易戰法筆記",
                                style = MaterialTheme.typography.titleLarge,
                                color = palette.textPrimary
                            )
                        }

                        if (!state.previousStrategyNotes.isNullOrBlank() && state.previousStrategyNotes != state.strategyNotes) {
                            TextButton(onClick = onRestorePreviousNotes) {
                                Icon(
                                    imageVector = Icons.Rounded.History,
                                    contentDescription = null,
                                    modifier = Modifier.size(17.dp),
                                    tint = palette.accentGold
                                )
                                Spacer(Modifier.width(4.dp))
                                Text("回復上一版", color = palette.accentGold)
                            }
                        }
                    }

                    OutlinedTextField(
                        value = state.strategyNotes,
                        onValueChange = onNotesChange,
                        modifier = Modifier.fillMaxWidth(),
                        minLines = 7,
                        maxLines = 16,
                        placeholder = {
                            Text("例如：以18日線跟50日線，輔以MACD判斷多空。")
                        },
                        textStyle = MaterialTheme.typography.bodyLarge,
                        shape = RoundedCornerShape(14.dp),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = palette.accentGold,
                            unfocusedBorderColor = palette.cardBorder,
                            focusedContainerColor = palette.surfaceElevated,
                            unfocusedContainerColor = palette.surfaceElevated
                        )
                    )

                    // Quick strategy tags for mobile convenience
                    val quickTags = listOf("18日線", "50日線", "MACD多空", "跌破停損", "分批獲利", "量增突破")
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        quickTags.forEach { tag ->
                            AssistChip(
                                onClick = {
                                    val sep = if (state.strategyNotes.isBlank() || state.strategyNotes.endsWith("\n") || state.strategyNotes.endsWith(" ")) "" else "、"
                                    onNotesChange(state.strategyNotes + sep + tag)
                                },
                                label = {
                                    Text(
                                        text = "+ $tag",
                                        style = MaterialTheme.typography.labelMedium
                                    )
                                },
                                shape = RoundedCornerShape(50),
                                colors = AssistChipDefaults.assistChipColors(
                                    containerColor = palette.surfaceElevated,
                                    labelColor = palette.textPrimary
                                ),
                                border = BorderStroke(1.dp, palette.cardBorder)
                            )
                        }
                    }

                    Text(
                        text = "所有筆記皆自動加密儲存於手機本機，不會上傳至任何公開網路。",
                        style = MaterialTheme.typography.bodySmall,
                        color = palette.textSecondary
                    )
                }
            }
        }

        item { Spacer(Modifier.height(24.dp)) }
    }
}
