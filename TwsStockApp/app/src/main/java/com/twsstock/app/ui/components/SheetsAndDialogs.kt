package com.twsstock.app.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.ContentPaste
import androidx.compose.material.icons.rounded.DeleteForever
import androidx.compose.material.icons.rounded.FileDownload
import androidx.compose.material.icons.rounded.FileUpload
import androidx.compose.material.icons.rounded.Restore
import androidx.compose.material.icons.rounded.RestoreFromTrash
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.twsstock.app.StockUiState
import com.twsstock.app.data.AutoRefreshOption
import com.twsstock.app.data.FifoCalculator
import com.twsstock.app.data.FontScaleOption
import com.twsstock.app.data.HoldingGroup
import com.twsstock.app.data.HoldingRecord
import com.twsstock.app.data.ImportResult
import com.twsstock.app.data.TradeRecord
import com.twsstock.app.ui.theme.LocalStockPalette
import com.twsstock.app.ui.theme.LuxuryStockPalette
import com.twsstock.app.ui.theme.StockThemes
import java.time.LocalDate
import java.util.Locale

@Composable
fun SellHoldingDialog(
    group: HoldingGroup,
    onDismiss: () -> Unit,
    onConfirmSell: (shares: Double, sellPrice: Double, date: String, note: String) -> Unit
) {
    val palette = LocalStockPalette.current
    var useStockUnit by remember(group.code) { mutableStateOf(group.totalShares < 1.0) }
    var sharesText by remember(group.code) {
        mutableStateOf(
            if (group.totalShares < 1.0) (group.totalShares * 1000.0).toLong().toString()
            else FormatUtils.formatShares(group.totalShares)
        )
    }
    var priceText by remember(group.code) { mutableStateOf(FormatUtils.formatPriceCompact(group.price).replace(",", "")) }
    var dateText by remember(group.code) { mutableStateOf(LocalDate.now().toString()) }
    var noteText by remember(group.code) { mutableStateOf("") }

    val rawQty = sharesText.toDoubleOrNull() ?: 0.0
    val sellShares = if (useStockUnit) rawQty / 1000.0 else rawQty
    val clampedSellShares = sellShares.coerceAtMost(group.totalShares)
    val exceedsHolding = sellShares > group.totalShares + 0.0001
    val sellPrice = priceText.toDoubleOrNull() ?: 0.0
    val fifoSlices = remember(group.lots, clampedSellShares, sellPrice) {
        if (clampedSellShares > 0.0 && sellPrice > 0.0) {
            FifoCalculator.planFifoSell(group.lots, clampedSellShares, sellPrice)
        } else emptyList()
    }
    val estProfit = fifoSlices.sumOf { it.profit }
    val estInvested = fifoSlices.sumOf { it.lot.cost * it.sellShares * 1000.0 }
    val estPct = if (estInvested > 0.0) (estProfit / estInvested) * 100.0 else 0.0

    val profitColor = when {
        estProfit > 0.5 -> palette.upColor
        estProfit < -0.5 -> palette.downColor
        else -> palette.flatColor
    }
    val profitBg = when {
        estProfit > 0.5 -> palette.upBg
        estProfit < -0.5 -> palette.downBg
        else -> palette.surfaceElevated
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = palette.surface,
        title = {
            Text(
                text = "賣出 ${group.code} ${group.name}",
                style = MaterialTheme.typography.titleLarge,
                color = palette.textPrimary
            )
        },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text(
                    text = "合計持股 ${FormatUtils.formatSharesWithUnit(group.totalShares)} · 平均買價 ${FormatUtils.formatPriceCompact(group.averageCost)}",
                    style = MaterialTheme.typography.bodyMedium,
                    color = palette.textSecondary
                )

                // Quick share chips + Unit toggle
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        AssistChip(
                            onClick = {
                                sharesText = if (useStockUnit) (group.totalShares * 1000.0).toLong().toString()
                                else FormatUtils.formatShares(group.totalShares)
                            },
                            label = { Text("全部") }
                        )
                        if (group.totalShares >= 0.002) {
                            AssistChip(
                                onClick = {
                                    sharesText = if (useStockUnit) ((group.totalShares * 1000.0) / 2.0).toLong().coerceAtLeast(1L).toString()
                                    else FormatUtils.formatShares(group.totalShares / 2.0)
                                },
                                label = { Text("一半") }
                            )
                        }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        listOf(false to "張", true to "股").forEach { (isStock, lbl) ->
                            val sel = useStockUnit == isStock
                            Surface(
                                onClick = {
                                    if (useStockUnit != isStock) {
                                        val cur = sharesText.toDoubleOrNull()
                                        useStockUnit = isStock
                                        if (cur != null && cur > 0.0) {
                                            sharesText = if (isStock) (cur * 1000.0).toLong().toString()
                                            else FormatUtils.formatShares(cur / 1000.0)
                                        }
                                    }
                                },
                                shape = RoundedCornerShape(8.dp),
                                color = if (sel) palette.primary else palette.surfaceElevated,
                                border = BorderStroke(1.dp, if (sel) palette.primary else palette.cardBorder)
                            ) {
                                Text(
                                    text = lbl,
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 5.dp),
                                    style = MaterialTheme.typography.labelMedium,
                                    color = if (sel) palette.onPrimary else palette.textPrimary,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }
                    }
                }

                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedTextField(
                        value = sharesText,
                        onValueChange = { sharesText = it },
                        modifier = Modifier.weight(1f),
                        label = { Text(if (useStockUnit) "賣出股數（股）" else "賣出張數（張）") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(
                            keyboardType = if (useStockUnit) KeyboardType.Number else KeyboardType.Decimal
                        ),
                        shape = RoundedCornerShape(10.dp)
                    )
                    OutlinedTextField(
                        value = priceText,
                        onValueChange = { priceText = it },
                        modifier = Modifier.weight(1f),
                        label = { Text("賣出價格") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        shape = RoundedCornerShape(10.dp)
                    )
                }

                if (exceedsHolding) {
                    Text(
                        text = "輸入數量超過持有總數，將以最大持股 ${FormatUtils.formatSharesWithUnit(group.totalShares)} 計算",
                        style = MaterialTheme.typography.bodySmall,
                        color = palette.upColor
                    )
                }

                OutlinedTextField(
                    value = dateText,
                    onValueChange = { dateText = it },
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text("賣出日期（YYYY-MM-DD）") },
                    singleLine = true,
                    shape = RoundedCornerShape(10.dp)
                )

                OutlinedTextField(
                    value = noteText,
                    onValueChange = { noteText = it },
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text("交易備註（選填）") },
                    singleLine = true,
                    shape = RoundedCornerShape(10.dp)
                )

                // Live FIFO Split Preview when holding has multiple purchase batches
                if (group.lots.size > 1 && fifoSlices.isNotEmpty()) {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = palette.surfaceElevated,
                        border = BorderStroke(1.dp, palette.accentGold.copy(alpha = 0.4f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(5.dp)
                        ) {
                            Text(
                                text = "先進先出（FIFO）分批扣減預覽",
                                style = MaterialTheme.typography.labelLarge,
                                color = palette.accentGold,
                                fontWeight = FontWeight.Bold
                            )
                            fifoSlices.forEachIndexed { idx, slice ->
                                val sColor = if (slice.profit >= 0) palette.upColor else palette.downColor
                                Text(
                                    text = "第 ${idx + 1} 批（買價 ${FormatUtils.formatPriceCompact(slice.lot.cost)}）：賣 ${FormatUtils.formatSharesWithUnit(slice.sellShares)} → ${FormatUtils.formatMoney(slice.profit, true)} 元 (${FormatUtils.formatPercent(slice.profitPct)})",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = sColor,
                                    fontWeight = FontWeight.SemiBold
                                )
                            }
                        }
                    }
                }

                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = profitBg,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(12.dp)) {
                        Text(
                            text = if (fifoSlices.size > 1) "合計預估已實現損益（將分 ${fifoSlices.size} 筆紀錄）" else "預估已實現損益",
                            style = MaterialTheme.typography.bodySmall,
                            color = palette.textSecondary
                        )
                        Text(
                            text = "${FormatUtils.formatMoney(estProfit, showSign = true)} 元 (${FormatUtils.formatPercent(estPct)})",
                            style = MaterialTheme.typography.titleLarge,
                            color = profitColor,
                            fontWeight = FontWeight.ExtraBold
                        )
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    onConfirmSell(clampedSellShares, sellPrice, dateText, noteText)
                    onDismiss()
                },
                enabled = clampedSellShares > 0.0 && sellPrice > 0.0,
                colors = ButtonDefaults.buttonColors(
                    containerColor = palette.accentGold,
                    contentColor = Color(0xFF141820)
                )
            ) {
                Text("確認賣出並存檔", fontWeight = FontWeight.Bold)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("取消") }
        }
    )
}

@Composable
fun EditHoldingDialog(
    holding: HoldingRecord,
    onDismiss: () -> Unit,
    onConfirm: (shares: Double, cost: Double, buyDate: String) -> Unit
) {
    val palette = LocalStockPalette.current
    var useStockUnit by remember(holding.id) { mutableStateOf(holding.shares < 1.0) }
    var sharesText by remember(holding.id) {
        mutableStateOf(
            if (holding.shares < 1.0) (holding.shares * 1000.0).toLong().toString()
            else FormatUtils.formatShares(holding.shares)
        )
    }
    var costText by remember(holding.id) { mutableStateOf(FormatUtils.formatPriceCompact(holding.cost).replace(",", "")) }
    var buyDateText by remember(holding.id) { mutableStateOf(holding.buyDate.ifBlank { LocalDate.now().toString() }) }

    val rawQty = sharesText.toDoubleOrNull() ?: 0.0
    val lotsVal = if (useStockUnit) rawQty / 1000.0 else rawQty
    val costVal = costText.toDoubleOrNull() ?: 0.0
    val totalInvested = lotsVal * costVal * 1000.0

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = palette.surface,
        title = {
            Text("編輯持股 ${holding.code} ${holding.name}", style = MaterialTheme.typography.titleLarge)
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedTextField(
                    value = buyDateText,
                    onValueChange = { buyDateText = it },
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text("買進日期（YYYY-MM-DD）") },
                    singleLine = true,
                    shape = RoundedCornerShape(10.dp)
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("單位（1 張 = 1,000 股）", style = MaterialTheme.typography.bodySmall, color = palette.textSecondary)
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        listOf(false to "張", true to "股").forEach { (isStock, lbl) ->
                            val sel = useStockUnit == isStock
                            Surface(
                                onClick = {
                                    if (useStockUnit != isStock) {
                                        val cur = sharesText.toDoubleOrNull()
                                        useStockUnit = isStock
                                        if (cur != null && cur > 0.0) {
                                            sharesText = if (isStock) (cur * 1000.0).toLong().toString()
                                            else FormatUtils.formatShares(cur / 1000.0)
                                        }
                                    }
                                },
                                shape = RoundedCornerShape(8.dp),
                                color = if (sel) palette.primary else palette.surfaceElevated,
                                border = BorderStroke(1.dp, if (sel) palette.primary else palette.cardBorder)
                            ) {
                                Text(
                                    text = lbl,
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 5.dp),
                                    style = MaterialTheme.typography.labelMedium,
                                    color = if (sel) palette.onPrimary else palette.textPrimary,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }
                    }
                }
                OutlinedTextField(
                    value = sharesText,
                    onValueChange = { sharesText = it },
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text(if (useStockUnit) "持股股數（股）" else "持股張數（張）") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(
                        keyboardType = if (useStockUnit) KeyboardType.Number else KeyboardType.Decimal
                    ),
                    shape = RoundedCornerShape(10.dp)
                )
                OutlinedTextField(
                    value = costText,
                    onValueChange = { costText = it },
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text("每股買進均價") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    shape = RoundedCornerShape(10.dp)
                )
                if (lotsVal > 0.0 && costVal > 0.0) {
                    Text(
                        text = "換算 ${FormatUtils.formatSharesWithUnit(lotsVal)} · 買進成本 ${FormatUtils.formatMoney(totalInvested)} 元",
                        style = MaterialTheme.typography.bodySmall,
                        color = palette.accentGold,
                        fontWeight = FontWeight.SemiBold
                    )
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    if (lotsVal > 0.0 && costVal > 0.0) {
                        onConfirm(lotsVal, costVal, buyDateText)
                        onDismiss()
                    }
                },
                colors = ButtonDefaults.buttonColors(containerColor = palette.primary, contentColor = palette.onPrimary)
            ) {
                Text("儲存變更")
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("取消") } }
    )
}

@Composable
fun TradeEditorDialog(
    existing: TradeRecord?,
    onDismiss: () -> Unit,
    onSave: (date: String, code: String, name: String, shares: Double, cost: Double, sellPrice: Double, note: String) -> Unit
) {
    val palette = LocalStockPalette.current
    var dateText by remember(existing?.id) { mutableStateOf(existing?.date ?: LocalDate.now().toString()) }
    var codeText by remember(existing?.id) { mutableStateOf(existing?.code ?: "") }
    var nameText by remember(existing?.id) { mutableStateOf(existing?.name ?: "") }
    var sharesText by remember(existing?.id) { mutableStateOf(existing?.let { FormatUtils.formatShares(it.shares) } ?: "1") }
    var costText by remember(existing?.id) { mutableStateOf(existing?.let { String.format(Locale.US, "%.2f", it.cost) } ?: "") }
    var sellText by remember(existing?.id) { mutableStateOf(existing?.let { String.format(Locale.US, "%.2f", it.sellPrice) } ?: "") }
    var noteText by remember(existing?.id) { mutableStateOf(existing?.note ?: "") }

    val shares = sharesText.toDoubleOrNull() ?: 0.0
    val cost = costText.toDoubleOrNull() ?: 0.0
    val sell = sellText.toDoubleOrNull() ?: 0.0
    val canSave = codeText.isNotBlank() && shares > 0.0 && cost > 0.0 && sell > 0.0

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = palette.surface,
        title = {
            Text(
                text = if (existing == null) "補記已實現交易" else "編輯交易紀錄 ${existing.code}",
                style = MaterialTheme.typography.titleLarge
            )
        },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedTextField(
                    value = dateText,
                    onValueChange = { dateText = it },
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text("賣出日期（YYYY-MM-DD）") },
                    singleLine = true,
                    shape = RoundedCornerShape(10.dp)
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = codeText,
                        onValueChange = { codeText = it.uppercase() },
                        modifier = Modifier.weight(1f),
                        label = { Text("股號") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Characters),
                        shape = RoundedCornerShape(10.dp)
                    )
                    OutlinedTextField(
                        value = nameText,
                        onValueChange = { nameText = it },
                        modifier = Modifier.weight(1.3f),
                        label = { Text("股名（選填）") },
                        singleLine = true,
                        shape = RoundedCornerShape(10.dp)
                    )
                }
                OutlinedTextField(
                    value = sharesText,
                    onValueChange = { sharesText = it },
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text("賣出張數") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    shape = RoundedCornerShape(10.dp)
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = costText,
                        onValueChange = { costText = it },
                        modifier = Modifier.weight(1f),
                        label = { Text("買進成本") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        shape = RoundedCornerShape(10.dp)
                    )
                    OutlinedTextField(
                        value = sellText,
                        onValueChange = { sellText = it },
                        modifier = Modifier.weight(1f),
                        label = { Text("賣出價格") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        shape = RoundedCornerShape(10.dp)
                    )
                }
                OutlinedTextField(
                    value = noteText,
                    onValueChange = { noteText = it },
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text("備註（選填）") },
                    singleLine = true,
                    shape = RoundedCornerShape(10.dp)
                )
                if (shares > 0.0 && cost > 0.0 && sell > 0.0) {
                    val p = TradeRecord.computeProfit(cost, sell, shares)
                    val pct = TradeRecord.computeProfitPct(cost, sell)
                    Text(
                        text = "計算損益：${FormatUtils.formatMoney(p, true)} 元 (${FormatUtils.formatPercent(pct)})",
                        style = MaterialTheme.typography.titleSmall,
                        color = if (p >= 0) palette.upColor else palette.downColor,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    onSave(dateText, codeText, nameText, shares, cost, sell, noteText)
                    onDismiss()
                },
                enabled = canSave,
                colors = ButtonDefaults.buttonColors(containerColor = palette.primary, contentColor = palette.onPrimary)
            ) { Text("儲存") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("取消") } }
    )
}

@Composable
fun TotalCapitalDialog(
    currentCapital: Double,
    onDismiss: () -> Unit,
    onConfirm: (Double) -> Unit
) {
    val palette = LocalStockPalette.current
    var text by remember(currentCapital) { mutableStateOf(currentCapital.toLong().toString()) }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = palette.surface,
        title = { Text("設定投資總資金（元）", style = MaterialTheme.typography.titleLarge) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedTextField(
                    value = text,
                    onValueChange = { text = it.filter { ch -> ch.isDigit() } },
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text("總資金（新台幣元）") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    shape = RoundedCornerShape(10.dp)
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    listOf(500_000L to "50萬", 1_000_000L to "100萬", 2_000_000L to "200萬", 5_000_000L to "500萬").forEach { (amt, lbl) ->
                        AssistChip(
                            onClick = { text = amt.toString() },
                            label = { Text(lbl) }
                        )
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val v = text.toDoubleOrNull() ?: currentCapital
                    onConfirm(v)
                    onDismiss()
                },
                colors = ButtonDefaults.buttonColors(containerColor = palette.primary, contentColor = palette.onPrimary)
            ) { Text("套用") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("取消") } }
    )
}

/**
 * Trash & Recovery Dialog (Requirement #4: Prevent accidental deletion with full recovery).
 */
@Composable
fun TrashRecoveryDialog(
    state: StockUiState,
    onDismiss: () -> Unit,
    onRestoreHolding: (Long) -> Unit,
    onRestoreTrade: (Long) -> Unit,
    onRestoreAll: () -> Unit,
    onPurgeHolding: (Long) -> Unit,
    onPurgeTrade: (Long) -> Unit,
    onEmptyTrash: () -> Unit
) {
    val palette = LocalStockPalette.current
    var confirmEmpty by remember { mutableStateOf(false) }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = palette.surface,
        title = {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Rounded.RestoreFromTrash, contentDescription = null, tint = palette.accentGold)
                    Spacer(Modifier.width(8.dp))
                    Text("回收桶與誤刪回復", style = MaterialTheme.typography.titleLarge)
                }
            }
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 460.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                if (state.trashCount == 0) {
                    Text(
                        text = "回收桶目前是空的。刪除任何持股或交易紀錄時，系統都會先保留於此，避免誤刪遺失資料。",
                        style = MaterialTheme.typography.bodyMedium,
                        color = palette.textSecondary
                    )
                } else {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Button(
                            onClick = onRestoreAll,
                            modifier = Modifier.weight(1f),
                            shape = RoundedCornerShape(10.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = palette.primary,
                                contentColor = palette.onPrimary
                            )
                        ) {
                            Icon(Icons.Rounded.Restore, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("全部回復 (${state.trashCount})")
                        }
                        OutlinedButton(
                            onClick = { confirmEmpty = true },
                            shape = RoundedCornerShape(10.dp),
                            border = BorderStroke(1.dp, palette.upColor.copy(alpha = 0.45f))
                        ) {
                            Text("清空", color = palette.upColor)
                        }
                    }

                    if (confirmEmpty) {
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = palette.upBg,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                Text(
                                    text = "確定要永久清除回收桶內全部 ${state.trashCount} 筆紀錄？此動作無法再回復。",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = palette.upColor
                                )
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Button(
                                        onClick = {
                                            confirmEmpty = false
                                            onEmptyTrash()
                                        },
                                        colors = ButtonDefaults.buttonColors(containerColor = palette.upColor, contentColor = Color.White),
                                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp)
                                    ) { Text("確定清空") }
                                    TextButton(onClick = { confirmEmpty = false }) { Text("取消") }
                                }
                            }
                        }
                    }

                    if (state.deletedHoldings.isNotEmpty()) {
                        Text(
                            text = "已刪除持股（${state.deletedHoldings.size}）",
                            style = MaterialTheme.typography.titleSmall,
                            color = palette.accentGold
                        )
                        state.deletedHoldings.forEach { h ->
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = palette.surfaceElevated,
                                border = BorderStroke(1.dp, palette.cardBorder),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Row(
                                    modifier = Modifier.padding(12.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = "${h.code} ${h.name}",
                                            style = MaterialTheme.typography.titleMedium,
                                            color = palette.textPrimary
                                        )
                                        Text(
                                            text = "${FormatUtils.formatShares(h.shares)} 張 · 成本 ${FormatUtils.formatPrice(h.cost)} · 刪於 ${FormatUtils.formatDeletedTime(h.deletedAt)}",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = palette.textSecondary
                                        )
                                    }
                                    Row {
                                        TextButton(onClick = { onRestoreHolding(h.id) }) {
                                            Text("回復", fontWeight = FontWeight.Bold, color = palette.primary)
                                        }
                                        IconButton(onClick = { onPurgeHolding(h.id) }) {
                                            Icon(Icons.Rounded.DeleteForever, contentDescription = "永久刪除", tint = palette.upColor)
                                        }
                                    }
                                }
                            }
                        }
                    }

                    if (state.deletedTrades.isNotEmpty()) {
                        Text(
                            text = "已刪除交易紀錄（${state.deletedTrades.size}）",
                            style = MaterialTheme.typography.titleSmall,
                            color = palette.accentGold
                        )
                        state.deletedTrades.forEach { t ->
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = palette.surfaceElevated,
                                border = BorderStroke(1.dp, palette.cardBorder),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Row(
                                    modifier = Modifier.padding(12.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = "${t.code} ${t.name} (${t.date})",
                                            style = MaterialTheme.typography.titleMedium,
                                            color = palette.textPrimary
                                        )
                                        Text(
                                            text = "${FormatUtils.formatShares(t.shares)} 張 · 損益 ${FormatUtils.formatMoney(t.profit, true)} 元 · 刪於 ${FormatUtils.formatDeletedTime(t.deletedAt)}",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = palette.textSecondary
                                        )
                                    }
                                    Row {
                                        TextButton(onClick = { onRestoreTrade(t.id) }) {
                                            Text("回復", fontWeight = FontWeight.Bold, color = palette.primary)
                                        }
                                        IconButton(onClick = { onPurgeTrade(t.id) }) {
                                            Icon(Icons.Rounded.DeleteForever, contentDescription = "永久刪除", tint = palette.upColor)
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text("關閉") }
        }
    )
}

/**
 * Settings, Luxury Theme Picker, Font Size, Intraday Auto-Refresh, and Export/Import Dialog.
 */
@Composable
fun SettingsDialog(
    state: StockUiState,
    onDismiss: () -> Unit,
    onSelectTheme: (LuxuryStockPalette) -> Unit,
    onSelectFontScale: (FontScaleOption) -> Unit,
    onSelectAutoRefresh: (AutoRefreshOption) -> Unit,
    onExportXlsx: () -> Unit,
    onExportJson: () -> Unit,
    onExportCsv: () -> Unit,
    onImportFile: () -> Unit,
    onOpenPasteImport: () -> Unit,
    onOpenTrash: () -> Unit
) {
    val palette = LocalStockPalette.current

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = palette.surface,
        title = {
            Text("設定與資料管理", style = MaterialTheme.typography.titleLarge)
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 520.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                // 1. Luxury Theme Selection
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("高級感外觀配色", style = MaterialTheme.typography.titleMedium, color = palette.textPrimary)
                    StockThemes.all.forEach { theme ->
                        val selected = theme.id == state.palette.id
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = if (selected) palette.accentSoft else palette.surfaceElevated,
                            border = BorderStroke(if (selected) 2.dp else 1.dp, if (selected) palette.accentGold else palette.cardBorder),
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { onSelectTheme(theme) }
                        ) {
                            Row(
                                modifier = Modifier.padding(12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Box(
                                        modifier = Modifier
                                            .size(28.dp)
                                            .clip(CircleShape)
                                            .background(theme.heroStart)
                                            .padding(4.dp)
                                    ) {
                                        Box(
                                            modifier = Modifier
                                                .size(10.dp)
                                                .align(Alignment.BottomEnd)
                                                .clip(CircleShape)
                                                .background(theme.accentGold)
                                        )
                                    }
                                    Spacer(Modifier.width(12.dp))
                                    Column {
                                        Text(theme.name, style = MaterialTheme.typography.titleSmall, color = palette.textPrimary)
                                        Text(theme.subtitle, style = MaterialTheme.typography.bodySmall, color = palette.textSecondary)
                                    }
                                }
                                if (selected) {
                                    Icon(Icons.Rounded.Check, contentDescription = null, tint = palette.accentGold)
                                }
                            }
                        }
                    }
                }

                HorizontalDivider(color = palette.cardBorder)

                // 2. Font Scale
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("版面字體大小", style = MaterialTheme.typography.titleMedium, color = palette.textPrimary)
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        FontScaleOption.entries.forEach { opt ->
                            val sel = state.fontScale == opt
                            Surface(
                                onClick = { onSelectFontScale(opt) },
                                modifier = Modifier.weight(1f),
                                shape = RoundedCornerShape(10.dp),
                                color = if (sel) palette.primary else palette.surfaceElevated,
                                border = BorderStroke(1.dp, if (sel) palette.primary else palette.cardBorder)
                            ) {
                                Box(
                                    modifier = Modifier.padding(vertical = 10.dp, horizontal = 4.dp),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(
                                        text = opt.label,
                                        style = MaterialTheme.typography.labelMedium,
                                        color = if (sel) palette.onPrimary else palette.textPrimary,
                                        fontWeight = FontWeight.Bold
                                    )
                                }
                            }
                        }
                    }
                }

                HorizontalDivider(color = palette.cardBorder)

                // 3. Intraday Auto-Refresh
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("盤中即時股價自動更新", style = MaterialTheme.typography.titleMedium, color = palette.textPrimary)
                    Text(
                        text = "採用「證交所 MIS ＋ Yahoo 奇摩即時」雙源即時比對，於平日 08:55–13:35 自動刷新最新成交價。",
                        style = MaterialTheme.typography.bodySmall,
                        color = palette.textSecondary
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        AutoRefreshOption.entries.forEach { opt ->
                            val sel = state.autoRefresh == opt
                            Surface(
                                onClick = { onSelectAutoRefresh(opt) },
                                modifier = Modifier.weight(1f),
                                shape = RoundedCornerShape(10.dp),
                                color = if (sel) palette.primary else palette.surfaceElevated,
                                border = BorderStroke(1.dp, if (sel) palette.primary else palette.cardBorder)
                            ) {
                                Box(
                                    modifier = Modifier.padding(vertical = 9.dp, horizontal = 2.dp),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(
                                        text = opt.label,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = if (sel) palette.onPrimary else palette.textPrimary,
                                        fontWeight = FontWeight.Bold
                                    )
                                }
                            }
                        }
                    }
                }

                HorizontalDivider(color = palette.cardBorder)

                // 4. Local Backup, Export & Legacy Import
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("資料備份、匯出與匯入（本機離線儲存）", style = MaterialTheme.typography.titleMedium, color = palette.textPrimary)
                    Text(
                        text = "本機目前共 ${state.holdingGroups.size} 檔持股（${state.holdings.size} 筆分批）、${state.trades.size} 筆已實現交易。匯入支援舊版 Google 試算表（.xlsx / .csv）及舊版網頁 JSON，自動略過重複資料。",
                        style = MaterialTheme.typography.bodySmall,
                        color = palette.textSecondary
                    )

                    Button(
                        onClick = {
                            onDismiss()
                            onImportFile()
                        },
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(11.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = palette.primary, contentColor = palette.onPrimary)
                    ) {
                        Icon(Icons.Rounded.FileUpload, contentDescription = null, modifier = Modifier.size(19.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("匯入檔案（.xlsx / .csv / .json）")
                    }

                    OutlinedButton(
                        onClick = {
                            onDismiss()
                            onOpenPasteImport()
                        },
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(11.dp),
                        border = BorderStroke(1.dp, palette.accentGold)
                    ) {
                        Icon(Icons.Rounded.ContentPaste, contentDescription = null, modifier = Modifier.size(19.dp), tint = palette.accentGold)
                        Spacer(Modifier.width(6.dp))
                        Text("貼上舊版資料文字匯入（試算表／JSON）", color = palette.textPrimary)
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedButton(
                            onClick = {
                                onDismiss()
                                onExportXlsx()
                            },
                            modifier = Modifier.weight(1f),
                            shape = RoundedCornerShape(11.dp),
                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 10.dp)
                        ) {
                            Icon(Icons.Rounded.FileDownload, contentDescription = null, modifier = Modifier.size(17.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("匯出 Excel")
                        }
                        OutlinedButton(
                            onClick = {
                                onDismiss()
                                onExportJson()
                            },
                            modifier = Modifier.weight(1f),
                            shape = RoundedCornerShape(11.dp),
                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 10.dp)
                        ) {
                            Icon(Icons.Rounded.FileDownload, contentDescription = null, modifier = Modifier.size(17.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("匯出 JSON")
                        }
                    }

                    OutlinedButton(
                        onClick = {
                            onDismiss()
                            onExportCsv()
                        },
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(11.dp)
                    ) {
                        Icon(Icons.Rounded.FileDownload, contentDescription = null, modifier = Modifier.size(17.dp))
                        Spacer(Modifier.width(5.dp))
                        Text("匯出交易明細（.csv）")
                    }

                    OutlinedButton(
                        onClick = {
                            onDismiss()
                            onOpenTrash()
                        },
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(11.dp),
                        border = BorderStroke(1.dp, palette.warningColor.copy(alpha = 0.5f))
                    ) {
                        Icon(Icons.Rounded.RestoreFromTrash, contentDescription = null, modifier = Modifier.size(18.dp), tint = palette.warningColor)
                        Spacer(Modifier.width(6.dp))
                        Text("開啟回收桶（${state.trashCount} 筆可回復）", color = palette.warningColor)
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text("完成") }
        }
    )
}

@Composable
fun PasteImportDialog(
    onDismiss: () -> Unit,
    onImportText: (String) -> Unit
) {
    val palette = LocalStockPalette.current
    var text by remember { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = palette.surface,
        title = { Text("貼上舊版資料匯入", style = MaterialTheme.typography.titleLarge) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = "可直接貼上從 Google 試算表複製的交易列（含標題或不含標題皆可），或貼上舊版網頁匯出的 JSON 文字。",
                    style = MaterialTheme.typography.bodySmall,
                    color = palette.textSecondary
                )
                OutlinedTextField(
                    value = text,
                    onValueChange = { text = it },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(180.dp),
                    placeholder = { Text("在此貼上 CSV / TSV 表格或 JSON 內容...") },
                    shape = RoundedCornerShape(10.dp)
                )
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    onImportText(text)
                    onDismiss()
                },
                enabled = text.isNotBlank(),
                colors = ButtonDefaults.buttonColors(containerColor = palette.primary, contentColor = palette.onPrimary)
            ) { Text("開始匯入") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("取消") } }
    )
}

@Composable
fun ImportResultDialog(
    result: ImportResult,
    onDismiss: () -> Unit
) {
    val palette = LocalStockPalette.current
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = palette.surface,
        title = { Text("資料匯入完成", style = MaterialTheme.typography.titleLarge) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("辨識格式：${result.formatLabel}", style = MaterialTheme.typography.titleSmall, color = palette.accentGold)
                Text("• 新增已實現交易：${result.importedTrades} 筆", style = MaterialTheme.typography.bodyMedium)
                if (result.skippedTrades > 0) {
                    Text("• 自動略過重複交易：${result.skippedTrades} 筆", style = MaterialTheme.typography.bodyMedium, color = palette.textSecondary)
                }
                if (result.importedHoldings > 0 || result.updatedHoldings > 0) {
                    Text(
                        "• 持股資料：新增 ${result.importedHoldings} 檔、更新 ${result.updatedHoldings} 檔",
                        style = MaterialTheme.typography.bodyMedium
                    )
                }
                if (result.updatedCapital) {
                    Text("• 已同步匯入投資總資金設定", style = MaterialTheme.typography.bodyMedium)
                }
                if (result.updatedNotes) {
                    Text("• 已同步匯入交易戰法筆記", style = MaterialTheme.typography.bodyMedium)
                }
            }
        },
        confirmButton = {
            Button(
                onClick = onDismiss,
                colors = ButtonDefaults.buttonColors(containerColor = palette.primary, contentColor = palette.onPrimary)
            ) { Text("太棒了") }
        }
    )
}
