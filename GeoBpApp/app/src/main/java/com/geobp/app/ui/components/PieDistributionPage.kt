package com.geobp.app.ui.components

import android.app.DatePickerDialog
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CalendarToday
import androidx.compose.material.icons.rounded.DateRange
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.geobp.app.data.BpRecord
import com.geobp.app.data.ThresholdConfig
import com.geobp.app.ui.theme.BpPalette
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.atan2
import kotlin.math.hypot

private enum class PeriodMode {
    DAYS_7, DAYS_14, DAYS_30, ALL, CUSTOM_DAYS, CUSTOM_RANGE
}

private enum class MetricType {
    SYSTOLIC, DIASTOLIC
}

private data class IntervalSlice(
    val lowerBound: Int,
    val label: String,
    val count: Int,
    val ratio: Float,
    val color: Color
)

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun PieDistributionPage(
    records: List<BpRecord>,
    config: ThresholdConfig,
    theme: BpPalette,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val dateFmt = remember { DateTimeFormatter.ofPattern("yyyy-MM-dd") }
    val today = remember { LocalDate.now() }

    var periodMode by remember { mutableStateOf(PeriodMode.DAYS_30) }
    var customDays by remember { mutableIntStateOf(60) }
    var showCustomDaysDialog by remember { mutableStateOf(false) }

    var customStart by remember { mutableStateOf(today.minusDays(29).format(dateFmt)) }
    var customEnd by remember { mutableStateOf(today.format(dateFmt)) }

    var metricType by remember { mutableStateOf(MetricType.SYSTOLIC) }
    var sortByRatio by remember { mutableStateOf(true) }
    var selectedBucketLower by remember { mutableStateOf<Int?>(null) }

    // Filter records by selected period
    val filteredRecords = remember(records, periodMode, customDays, customStart, customEnd) {
        when (periodMode) {
            PeriodMode.DAYS_7 -> {
                val startStr = today.minusDays(6).format(dateFmt)
                records.filter { it.date >= startStr }
            }
            PeriodMode.DAYS_14 -> {
                val startStr = today.minusDays(13).format(dateFmt)
                records.filter { it.date >= startStr }
            }
            PeriodMode.DAYS_30 -> {
                val startStr = today.minusDays(29).format(dateFmt)
                records.filter { it.date >= startStr }
            }
            PeriodMode.CUSTOM_DAYS -> {
                val days = customDays.coerceAtLeast(1)
                val startStr = today.minusDays((days - 1).toLong()).format(dateFmt)
                records.filter { it.date >= startStr }
            }
            PeriodMode.CUSTOM_RANGE -> {
                val lo = minOf(customStart, customEnd)
                val hi = maxOf(customStart, customEnd)
                records.filter { it.date in lo..hi }
            }
            PeriodMode.ALL -> records
        }
    }

    val periodCaption = remember(periodMode, customDays, customStart, customEnd, filteredRecords.size) {
        val label = when (periodMode) {
            PeriodMode.DAYS_7 -> "近 7 天"
            PeriodMode.DAYS_14 -> "近 14 天"
            PeriodMode.DAYS_30 -> "近 30 天"
            PeriodMode.CUSTOM_DAYS -> "近 $customDays 天"
            PeriodMode.CUSTOM_RANGE -> "${minOf(customStart, customEnd)} ～ ${maxOf(customStart, customEnd)}"
            PeriodMode.ALL -> "全部期間"
        }
        "$label · 共 ${filteredRecords.size} 筆"
    }

    // Group into 10-mmHg intervals (e.g. 110–119, 120–129, 130–139)
    val slices = remember(filteredRecords, metricType, config, sortByRatio) {
        if (filteredRecords.isEmpty()) {
            emptyList()
        } else {
            val total = filteredRecords.size.toFloat()
            val grouped = filteredRecords.groupingBy { r ->
                val v = if (metricType == MetricType.SYSTOLIC) r.sys else r.dia
                (v / 10) * 10
            }.eachCount()

            val orderedBuckets = grouped.entries.sortedBy { it.key }
            val maxThresh = if (metricType == MetricType.SYSTOLIC) config.sysMax else config.diaMax
            val minThresh = if (metricType == MetricType.SYSTOLIC) config.sysMin else config.diaMin

            val rawSlices = orderedBuckets.mapIndexed { idx, (low, cnt) ->
                IntervalSlice(
                    lowerBound = low,
                    label = "$low–${low + 9}",
                    count = cnt,
                    ratio = cnt / total,
                    color = bucketColorFor(low, minThresh, maxThresh, idx)
                )
            }
            if (sortByRatio) {
                rawSlices.sortedWith(compareByDescending<IntervalSlice> { it.count }.thenBy { it.lowerBound })
            } else {
                rawSlices.sortedBy { it.lowerBound }
            }
        }
    }

    // Reset selection if bucket no longer exists
    val activeSlice = remember(slices, selectedBucketLower) {
        slices.firstOrNull { it.lowerBound == selectedBucketLower }
            ?: slices.maxByOrNull { it.count }
    }

    fun pickDate(initial: String, onPicked: (String) -> Unit) {
        val parts = initial.split("-").mapNotNull { it.toIntOrNull() }
        val y = parts.getOrElse(0) { today.year }
        val m = (parts.getOrElse(1) { today.monthValue }) - 1
        val d = parts.getOrElse(2) { today.dayOfMonth }
        DatePickerDialog(context, { _, year, month, dayOfMonth ->
            onPicked(String.format(Locale.US, "%04d-%02d-%02d", year, month + 1, dayOfMonth))
        }, y, m, d).show()
    }

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 32.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // Card 1: Period & Metric Controls
        item(key = "period_card") {
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(22.dp),
                colors = CardDefaults.cardColors(containerColor = theme.card),
                border = BorderStroke(0.8.dp, theme.border),
                elevation = CardDefaults.cardElevation(defaultElevation = 0.5.dp)
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "統計期間",
                            fontSize = 14.5.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = theme.text
                        )
                        Text(
                            text = periodCaption,
                            fontSize = 11.5.sp,
                            color = theme.muted
                        )
                    }

                    Spacer(modifier = Modifier.height(10.dp))

                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(7.dp),
                        verticalArrangement = Arrangement.spacedBy(7.dp)
                    ) {
                        PeriodChip("7 天", periodMode == PeriodMode.DAYS_7, theme) {
                            periodMode = PeriodMode.DAYS_7
                            selectedBucketLower = null
                        }
                        PeriodChip("14 天", periodMode == PeriodMode.DAYS_14, theme) {
                            periodMode = PeriodMode.DAYS_14
                            selectedBucketLower = null
                        }
                        PeriodChip("30 天", periodMode == PeriodMode.DAYS_30, theme) {
                            periodMode = PeriodMode.DAYS_30
                            selectedBucketLower = null
                        }
                        PeriodChip("全部", periodMode == PeriodMode.ALL, theme) {
                            periodMode = PeriodMode.ALL
                            selectedBucketLower = null
                        }
                        PeriodChip(
                            label = if (periodMode == PeriodMode.CUSTOM_DAYS) "自訂 ${customDays} 天" else "自訂天數",
                            selected = periodMode == PeriodMode.CUSTOM_DAYS,
                            theme = theme
                        ) {
                            showCustomDaysDialog = true
                        }
                        PeriodChip("自訂期間", periodMode == PeriodMode.CUSTOM_RANGE, theme) {
                            periodMode = PeriodMode.CUSTOM_RANGE
                            selectedBucketLower = null
                        }
                    }

                    if (periodMode == PeriodMode.CUSTOM_RANGE) {
                        Spacer(modifier = Modifier.height(12.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            DatePill(
                                label = "起",
                                value = customStart,
                                theme = theme,
                                modifier = Modifier.weight(1f)
                            ) {
                                pickDate(customStart) { customStart = it; selectedBucketLower = null }
                            }
                            Text("～", color = theme.muted, fontSize = 13.sp)
                            DatePill(
                                label = "迄",
                                value = customEnd,
                                theme = theme,
                                modifier = Modifier.weight(1f)
                            ) {
                                pickDate(customEnd) { customEnd = it; selectedBucketLower = null }
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(14.dp))

                    // Systolic / Diastolic segmented toggle
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(14.dp))
                            .background(theme.surfaceSoft)
                            .padding(3.dp)
                    ) {
                        MetricTab(
                            label = "收縮壓（高壓）",
                            selected = metricType == MetricType.SYSTOLIC,
                            theme = theme,
                            modifier = Modifier.weight(1f)
                        ) {
                            metricType = MetricType.SYSTOLIC
                            selectedBucketLower = null
                        }
                        MetricTab(
                            label = "舒張壓（低壓）",
                            selected = metricType == MetricType.DIASTOLIC,
                            theme = theme,
                            modifier = Modifier.weight(1f)
                        ) {
                            metricType = MetricType.DIASTOLIC
                            selectedBucketLower = null
                        }
                    }
                }
            }
        }

        // Card 2: Interactive Donut Chart (10-mmHg buckets)
        item(key = "donut_card") {
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(22.dp),
                colors = CardDefaults.cardColors(containerColor = theme.card),
                border = BorderStroke(0.8.dp, theme.border),
                elevation = CardDefaults.cardElevation(defaultElevation = 0.5.dp)
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(18.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = if (metricType == MetricType.SYSTOLIC) "收縮壓區間分布" else "舒張壓區間分布",
                            fontSize = 15.5.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = theme.text
                        )
                        Text(
                            text = "每 10 mmHg 一區間",
                            fontSize = 11.sp,
                            color = theme.muted
                        )
                    }

                    Spacer(modifier = Modifier.height(16.dp))

                    if (slices.isEmpty()) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(200.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = "此期間內尚無血壓紀錄",
                                fontSize = 13.5.sp,
                                color = theme.muted
                            )
                        }
                    } else {
                        Box(
                            modifier = Modifier.size(224.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Canvas(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .pointerInput(slices) {
                                        detectTapGestures { offset ->
                                            val cx = size.width / 2f
                                            val cy = size.height / 2f
                                            val dx = offset.x - cx
                                            val dy = offset.y - cy
                                            val dist = hypot(dx, dy)
                                            val outerR = minOf(size.width, size.height) / 2f
                                            val innerR = outerR * 0.42f
                                            if (dist in innerR..outerR) {
                                                // Convert touch angle to 0..360 starting from -90 deg (top)
                                                var deg = Math.toDegrees(atan2(dy.toDouble(), dx.toDouble())).toFloat()
                                                deg = (deg + 90f + 360f) % 360f
                                                var accum = 0f
                                                for (slice in slices) {
                                                    val sweep = slice.ratio * 360f
                                                    if (deg >= accum && deg <= accum + sweep) {
                                                        selectedBucketLower =
                                                            if (selectedBucketLower == slice.lowerBound) null else slice.lowerBound
                                                        break
                                                    }
                                                    accum += sweep
                                                }
                                            }
                                        }
                                    }
                            ) {
                                val minDim = size.minDimension
                                val baseStroke = 30.dp.toPx()
                                val highlightStroke = 36.dp.toPx()
                                val gapDeg = if (slices.size > 1) 2.2f else 0f

                                var startAngle = -90f
                                slices.forEach { slice ->
                                    val sweep = (slice.ratio * 360f - gapDeg).coerceAtLeast(1.5f)
                                    val isFocused = activeSlice?.lowerBound == slice.lowerBound
                                    val strokeW = if (isFocused) highlightStroke else baseStroke
                                    val pad = (highlightStroke / 2f) + 4.dp.toPx()
                                    val arcDiameter = minDim - pad * 2f

                                    drawArc(
                                        color = if (isFocused) slice.color else slice.color.copy(alpha = 0.78f),
                                        startAngle = startAngle + gapDeg / 2f,
                                        sweepAngle = sweep,
                                        useCenter = false,
                                        topLeft = Offset(pad, pad),
                                        size = Size(arcDiameter, arcDiameter),
                                        style = Stroke(width = strokeW, cap = StrokeCap.Butt)
                                    )
                                    startAngle += slice.ratio * 360f
                                }
                            }

                            // Center summary readout
                            activeSlice?.let { focus ->
                                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                    Text(
                                        text = if (selectedBucketLower == null) "最常出現" else "已選區間",
                                        fontSize = 11.sp,
                                        color = theme.muted
                                    )
                                    Spacer(modifier = Modifier.height(2.dp))
                                    Text(
                                        text = focus.label,
                                        fontSize = 20.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = focus.color,
                                        style = TextStyle(fontFeatureSettings = "tnum")
                                    )
                                    Text(
                                        text = String.format(Locale.US, "%.1f%% · %d筆", focus.ratio * 100f, focus.count),
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.Medium,
                                        color = theme.text
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        // Card 3: Detailed Interval Breakdown Bars
        if (slices.isNotEmpty()) {
            item(key = "breakdown_card") {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(22.dp),
                    colors = CardDefaults.cardColors(containerColor = theme.card),
                    border = BorderStroke(0.8.dp, theme.border),
                    elevation = CardDefaults.cardElevation(defaultElevation = 0.5.dp)
                ) {
                    Column(modifier = Modifier.padding(16.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "各區間比例明細",
                                fontSize = 14.5.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = theme.text
                            )
                            Row(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(theme.surfaceSoft)
                                    .padding(2.dp),
                                horizontalArrangement = Arrangement.spacedBy(2.dp)
                            ) {
                                SmallSortChip("依比例", sortByRatio, theme) { sortByRatio = true }
                                SmallSortChip("依數值", !sortByRatio, theme) { sortByRatio = false }
                            }
                        }

                        Spacer(modifier = Modifier.height(12.dp))

                        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            slices.forEach { slice ->
                                val isSelected = activeSlice?.lowerBound == slice.lowerBound
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(12.dp))
                                        .background(if (isSelected) theme.surfaceSoft else Color.Transparent)
                                        .clickable {
                                            selectedBucketLower =
                                                if (selectedBucketLower == slice.lowerBound) null else slice.lowerBound
                                        }
                                        .padding(horizontal = 8.dp, vertical = 6.dp)
                                ) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Row(verticalAlignment = Alignment.CenterVertically) {
                                            Box(
                                                modifier = Modifier
                                                    .size(10.dp)
                                                    .clip(CircleShape)
                                                    .background(slice.color)
                                            )
                                            Spacer(modifier = Modifier.width(8.dp))
                                            Text(
                                                text = "${slice.label} mmHg",
                                                fontSize = 13.sp,
                                                fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Medium,
                                                color = theme.text,
                                                style = TextStyle(fontFeatureSettings = "tnum")
                                            )
                                        }
                                        Text(
                                            text = String.format(Locale.US, "%d 筆  (%.1f%%)", slice.count, slice.ratio * 100f),
                                            fontSize = 12.5.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            color = if (isSelected) slice.color else theme.muted,
                                            style = TextStyle(fontFeatureSettings = "tnum")
                                        )
                                    }
                                    Spacer(modifier = Modifier.height(6.dp))
                                    Box(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .height(7.dp)
                                            .clip(RoundedCornerShape(99.dp))
                                            .background(theme.border.copy(alpha = 0.65f))
                                    ) {
                                        Box(
                                            modifier = Modifier
                                                .fillMaxWidth(slice.ratio.coerceIn(0.03f, 1f))
                                                .height(7.dp)
                                                .clip(RoundedCornerShape(99.dp))
                                                .background(slice.color)
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    // Custom Days Dialog
    if (showCustomDaysDialog) {
        var inputDays by remember { mutableStateOf(customDays.toString()) }
        AlertDialog(
            onDismissRequest = { showCustomDaysDialog = false },
            shape = RoundedCornerShape(22.dp),
            containerColor = Color.White,
            title = {
                Text("自訂統計天數", fontWeight = FontWeight.SemiBold, color = theme.text)
            },
            text = {
                Column {
                    Text(
                        text = "輸入要統計的最近天數（例如 45、60、90 天）：",
                        fontSize = 13.sp,
                        color = theme.muted
                    )
                    Spacer(modifier = Modifier.height(10.dp))
                    OutlinedTextField(
                        value = inputDays,
                        onValueChange = { inputDays = it.filter(Char::isDigit).take(4) },
                        singleLine = true,
                        suffix = { Text("天", color = theme.muted) },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        textStyle = TextStyle(fontSize = 17.sp, fontWeight = FontWeight.SemiBold, textAlign = TextAlign.Center),
                        shape = RoundedCornerShape(12.dp),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = theme.primary,
                            unfocusedBorderColor = theme.border
                        ),
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        val d = inputDays.toIntOrNull()?.coerceIn(1, 3650)
                        if (d != null) {
                            customDays = d
                            periodMode = PeriodMode.CUSTOM_DAYS
                            selectedBucketLower = null
                        }
                        showCustomDaysDialog = false
                    }
                ) {
                    Text("套用", color = theme.primary, fontWeight = FontWeight.SemiBold)
                }
            },
            dismissButton = {
                TextButton(onClick = { showCustomDaysDialog = false }) {
                    Text("取消", color = theme.muted)
                }
            }
        )
    }
}

@Composable
private fun PeriodChip(
    label: String,
    selected: Boolean,
    theme: BpPalette,
    onClick: () -> Unit
) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(99.dp))
            .background(if (selected) theme.primary else theme.surfaceSoft)
            .border(
                width = 0.8.dp,
                color = if (selected) theme.primary else theme.border,
                shape = RoundedCornerShape(99.dp)
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 6.dp)
    ) {
        Text(
            text = label,
            fontSize = 12.sp,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
            color = if (selected) Color.White else theme.text
        )
    }
}

@Composable
private fun DatePill(
    label: String,
    value: String,
    theme: BpPalette,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    Row(
        modifier = modifier
            .clip(RoundedCornerShape(12.dp))
            .background(theme.surfaceSoft)
            .border(0.8.dp, theme.border, RoundedCornerShape(12.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 9.dp),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            imageVector = Icons.Rounded.CalendarToday,
            contentDescription = null,
            tint = theme.primary,
            modifier = Modifier.size(13.dp)
        )
        Spacer(modifier = Modifier.width(5.dp))
        Text(
            text = "$label $value",
            fontSize = 12.sp,
            fontWeight = FontWeight.Medium,
            color = theme.text
        )
    }
}

@Composable
private fun MetricTab(
    label: String,
    selected: Boolean,
    theme: BpPalette,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(11.dp))
            .background(if (selected) Color.White else Color.Transparent)
            .clickable(onClick = onClick)
            .padding(vertical = 8.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = label,
            fontSize = 13.sp,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
            color = if (selected) theme.primary else theme.muted
        )
    }
}

@Composable
private fun SmallSortChip(
    label: String,
    selected: Boolean,
    theme: BpPalette,
    onClick: () -> Unit
) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(8.dp))
            .background(if (selected) Color.White else Color.Transparent)
            .clickable(onClick = onClick)
            .padding(horizontal = 8.dp, vertical = 3.dp)
    ) {
        Text(
            text = label,
            fontSize = 11.sp,
            color = if (selected) theme.primary else theme.muted,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal
        )
    }
}

/**
 * Harmonious soft Morandi colors mapped intuitively to clinical pressure zones:
 * Low -> jade/mint, Normal -> serene blue/teal/sage, Borderline -> warm amber/sand, High -> coral/terracotta/plum
 */
private fun bucketColorFor(lowerBound: Int, minThresh: Int, maxThresh: Int, fallbackIdx: Int): Color {
    val lowZonePalette = listOf(Color(0xFF4CA88B), Color(0xFF62B5A2), Color(0xFF3E947A))
    val normalZonePalette = listOf(Color(0xFF5A84B5), Color(0xFF6D9BC3), Color(0xFF5E9696), Color(0xFF7D78B3), Color(0xFF6A9468))
    val elevatedZonePalette = listOf(Color(0xFFD19A4E), Color(0xFFCF7B56), Color(0xFFC95A5A), Color(0xFFA84C5C), Color(0xFF8C4663))

    return when {
        lowerBound + 9 < minThresh -> lowZonePalette[fallbackIdx % lowZonePalette.size]
        lowerBound > maxThresh -> {
            val step = ((lowerBound - maxThresh) / 10).coerceAtLeast(0)
            elevatedZonePalette[(step + 1).coerceAtMost(elevatedZonePalette.lastIndex)]
        }
        lowerBound + 9 > maxThresh -> elevatedZonePalette[0]
        else -> normalZonePalette[fallbackIdx % normalZonePalette.size]
    }
}
