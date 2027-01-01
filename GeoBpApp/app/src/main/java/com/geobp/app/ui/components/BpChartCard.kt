package com.geobp.app.ui.components

import android.graphics.Paint
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateCentroid
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.geobp.app.data.BpRecord
import com.geobp.app.data.ThresholdConfig
import com.geobp.app.ui.theme.BpPalette
import java.util.Locale
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.roundToInt

@Composable
fun BpChartCard(
    records: List<BpRecord>,
    config: ThresholdConfig,
    theme: BpPalette,
    zoomDays: Int,
    onZoomChange: (Int) -> Unit,
    modifier: Modifier = Modifier
) {
    var showSys by remember { mutableStateOf(true) }
    var showDia by remember { mutableStateOf(true) }
    var showHr by remember { mutableStateOf(false) }

    val total = records.size
    val minSpan = 3f.coerceAtMost(total.coerceAtLeast(1).toFloat())
    val maxSpan = total.coerceAtLeast(1).toFloat()

    // Fractional zoom span and window start for smooth pinch-to-zoom & pan
    var spanFloat by remember { mutableFloatStateOf(zoomDays.toFloat()) }
    var startFloat by remember { mutableFloatStateOf(0f) }
    var selectedGlobalIdx by remember { mutableStateOf<Int?>(null) }

    // Sync when preset button is tapped or total records change
    LaunchedEffect(total, zoomDays) {
        val targetSpan = zoomDays.toFloat().coerceIn(minSpan, maxSpan)
        spanFloat = targetSpan
        startFloat = (total - targetSpan).coerceAtLeast(0f)
        selectedGlobalIdx = null
    }

    val effectiveSpan = spanFloat.roundToInt().coerceIn(1, total.coerceAtLeast(1))
    val maxStartInt = (total - effectiveSpan).coerceAtLeast(0)
    val startInt = startFloat.roundToInt().coerceIn(0, maxStartInt)
    val endInt = (startInt + effectiveSpan).coerceAtMost(total)

    val visibleRecords = if (total == 0) emptyList() else records.subList(startInt, endInt)

    // Keep fresh references inside pointerInput
    val latestTotal by rememberUpdatedState(total)
    val latestMinSpan by rememberUpdatedState(minSpan)
    val latestMaxSpan by rememberUpdatedState(maxSpan)
    val latestVisibleSize by rememberUpdatedState(visibleRecords.size)
    val latestStartInt by rememberUpdatedState(startInt)

    Card(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(22.dp),
        colors = CardDefaults.cardColors(containerColor = theme.card),
        border = BorderStroke(0.8.dp, theme.border),
        elevation = CardDefaults.cardElevation(defaultElevation = 0.5.dp)
    ) {
        Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 16.dp)) {
            // Chart header + 7 / 14 / 30 range pills only
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "趨勢折線圖",
                    fontSize = 15.5.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = theme.text,
                    letterSpacing = 0.2.sp
                )
                Row(
                    modifier = Modifier
                        .clip(RoundedCornerShape(12.dp))
                        .background(theme.surfaceSoft)
                        .padding(3.dp),
                    horizontalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    listOf(7, 14, 30).forEach { presetVal ->
                        val active = zoomDays == presetVal &&
                            effectiveSpan == presetVal.coerceAtMost(total.coerceAtLeast(1))
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(9.dp))
                                .background(if (active) Color.White else Color.Transparent)
                                .clickable {
                                    onZoomChange(presetVal)
                                    val target = presetVal.toFloat().coerceIn(minSpan, maxSpan)
                                    spanFloat = target
                                    startFloat = (total - target).coerceAtLeast(0f)
                                    selectedGlobalIdx = null
                                }
                                .padding(horizontal = 11.dp, vertical = 4.dp)
                        ) {
                            Text(
                                text = presetVal.toString(),
                                fontSize = 12.sp,
                                color = if (active) theme.primary else theme.muted,
                                fontWeight = if (active) FontWeight.SemiBold else FontWeight.Medium
                            )
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            if (visibleRecords.isEmpty()) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(210.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = "尚無血壓資料，點擊右下角開始第一筆記錄",
                        color = theme.muted,
                        fontSize = 13.sp
                    )
                }
            } else {
                // Selected record tooltip card
                val selectedRec = selectedGlobalIdx?.let { records.getOrNull(it) }
                if (selectedRec != null) {
                    SelectedPointBanner(record = selectedRec, config = config, theme = theme)
                    Spacer(modifier = Modifier.height(8.dp))
                }

                // Compute Y range smoothly
                val allVals = buildList {
                    visibleRecords.forEach { r ->
                        if (showSys) add(r.sys)
                        if (showDia) add(r.dia)
                        if (showHr && r.hr > 0) add(r.hr)
                    }
                }.ifEmpty { listOf(60, 140) }

                val yMin = (floor((allVals.min() - 10) / 10.0) * 10).toInt().coerceAtLeast(30)
                val yMax = (ceil((allVals.max() + 14) / 10.0) * 10).toInt().coerceAtLeast(yMin + 20)

                val density = LocalDensity.current
                val labelTextSizePx = with(density) { 10.5.sp.toPx() }
                val axisTextSizePx = with(density) { 10.sp.toPx() }

                val leftPadPx = with(density) { 32.dp.toPx() }
                val rightPadPx = with(density) { 14.dp.toPx() }
                val topPadPx = with(density) { 22.dp.toPx() }
                val bottomPadPx = with(density) { 26.dp.toPx() }
                val touchSlopPx = with(density) { 8.dp.toPx() }

                Canvas(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(242.dp)
                        .pointerInput(Unit) {
                            awaitEachGesture {
                                val firstDown = awaitFirstDown(requireUnconsumed = false)
                                val downPos = firstDown.position
                                var totalDragX = 0f
                                var totalDragY = 0f
                                var isPinching = false
                                var isHorizontalPan = false
                                var isVerticalScroll = false
                                var moved = false

                                while (true) {
                                    val event = awaitPointerEvent()
                                    val pressedCount = event.changes.count { it.pressed }
                                    if (pressedCount == 0) break

                                    val plotW = (size.width - leftPadPx - rightPadPx).coerceAtLeast(1f)

                                    if (pressedCount >= 2) {
                                        // Two-finger pinch-to-zoom + horizontal pan!
                                        isPinching = true
                                        moved = true
                                        val zoom = event.calculateZoom()
                                        val pan = event.calculatePan()
                                        val centroid = event.calculateCentroid(useCurrent = true)

                                        if (latestTotal > 1) {
                                            val oldSpan = spanFloat
                                            val newSpan = (oldSpan / zoom).coerceIn(latestMinSpan, latestMaxSpan)
                                            val focusRatio = ((centroid.x - leftPadPx) / plotW).coerceIn(0f, 1f)
                                            val anchorIdx = startFloat + focusRatio * oldSpan
                                            val panDeltaIndices = -(pan.x / plotW) * newSpan
                                            val maxS = (latestTotal - newSpan).coerceAtLeast(0f)

                                            spanFloat = newSpan
                                            startFloat = (anchorIdx - focusRatio * newSpan + panDeltaIndices).coerceIn(0f, maxS)
                                            selectedGlobalIdx = null
                                        }
                                        event.changes.forEach { change ->
                                            if (change.positionChanged()) change.consume()
                                        }
                                    } else if (!isPinching) {
                                        val change = event.changes.first()
                                        val delta = change.position - change.previousPosition
                                        totalDragX += delta.x
                                        totalDragY += delta.y

                                        if (!moved && (abs(totalDragX) > touchSlopPx || abs(totalDragY) > touchSlopPx)) {
                                            moved = true
                                            if (abs(totalDragX) > abs(totalDragY) * 1.1f) {
                                                isHorizontalPan = true
                                            } else {
                                                isVerticalScroll = true
                                            }
                                        }

                                        if (isHorizontalPan && !isVerticalScroll) {
                                            val maxS = (latestTotal - spanFloat).coerceAtLeast(0f)
                                            if (maxS > 0.05f) {
                                                // Smoothly pan across history when zoomed in
                                                val deltaIdx = -(delta.x / plotW) * spanFloat
                                                startFloat = (startFloat + deltaIdx).coerceIn(0f, maxS)
                                            } else if (latestVisibleSize > 0) {
                                                // Scrub inspection tooltip when all records fit
                                                val ratio = ((change.position.x - leftPadPx) / plotW).coerceIn(0f, 1f)
                                                val localIdx = if (latestVisibleSize == 1) 0
                                                else (ratio * (latestVisibleSize - 1)).roundToInt()
                                                selectedGlobalIdx = latestStartInt + localIdx
                                            }
                                            if (change.positionChanged()) change.consume()
                                        }
                                    }
                                }

                                // Pure single tap -> toggle data point inspection
                                if (!moved && !isPinching && latestVisibleSize > 0) {
                                    val plotW = (size.width - leftPadPx - rightPadPx).coerceAtLeast(1f)
                                    val ratio = ((downPos.x - leftPadPx) / plotW).coerceIn(0f, 1f)
                                    val localIdx = if (latestVisibleSize == 1) 0
                                    else (ratio * (latestVisibleSize - 1)).roundToInt()
                                    val targetGlobal = latestStartInt + localIdx
                                    selectedGlobalIdx = if (selectedGlobalIdx == targetGlobal) null else targetGlobal
                                }
                            }
                        }
                ) {
                    val plotLeft = leftPadPx
                    val plotRight = size.width - rightPadPx
                    val plotTop = topPadPx
                    val plotBottom = size.height - bottomPadPx
                    val plotWidth = (plotRight - plotLeft).coerceAtLeast(1f)
                    val plotHeight = (plotBottom - plotTop).coerceAtLeast(1f)

                    fun xFor(i: Int): Float {
                        return if (visibleRecords.size <= 1) {
                            plotLeft + plotWidth / 2f
                        } else {
                            plotLeft + plotWidth * (i.toFloat() / (visibleRecords.size - 1).toFloat())
                        }
                    }

                    fun yFor(v: Int): Float {
                        val norm = (v - yMin).toFloat() / (yMax - yMin).toFloat()
                        return plotBottom - norm * plotHeight
                    }

                    val axisPaint = Paint().apply {
                        isAntiAlias = true
                        color = theme.muted.copy(alpha = 0.8f).toArgb()
                        textSize = axisTextSizePx
                        textAlign = Paint.Align.RIGHT
                    }
                    val xAxisPaint = Paint().apply {
                        isAntiAlias = true
                        color = theme.muted.copy(alpha = 0.8f).toArgb()
                        textSize = axisTextSizePx
                        textAlign = Paint.Align.CENTER
                    }
                    val valPaint = Paint().apply {
                        isAntiAlias = true
                        color = theme.text.toArgb()
                        textSize = labelTextSizePx
                        isFakeBoldText = true
                        textAlign = Paint.Align.CENTER
                    }

                    // Soft horizontal grid lines
                    val steps = 4
                    for (s in 0..steps) {
                        val v = yMin + ((yMax - yMin) * s / steps)
                        val y = yFor(v)
                        drawLine(
                            color = theme.border.copy(alpha = 0.85f),
                            start = Offset(plotLeft, y),
                            end = Offset(plotRight, y),
                            strokeWidth = 0.9.dp.toPx()
                        )
                        drawContext.canvas.nativeCanvas.drawText(
                            v.toString(),
                            plotLeft - 6.dp.toPx(),
                            y + axisTextSizePx * 0.35f,
                            axisPaint
                        )
                    }

                    // Subtle threshold reference lines
                    val dashEffect = PathEffect.dashPathEffect(floatArrayOf(9f, 7f), 0f)
                    if (showSys && config.sysMax in yMin..yMax) {
                        val y = yFor(config.sysMax)
                        drawLine(
                            color = theme.red.copy(alpha = 0.25f),
                            start = Offset(plotLeft, y),
                            end = Offset(plotRight, y),
                            strokeWidth = 1.dp.toPx(),
                            pathEffect = dashEffect
                        )
                    }
                    if (showDia && config.diaMax in yMin..yMax) {
                        val y = yFor(config.diaMax)
                        drawLine(
                            color = theme.red.copy(alpha = 0.18f),
                            start = Offset(plotLeft, y),
                            end = Offset(plotRight, y),
                            strokeWidth = 1.dp.toPx(),
                            pathEffect = dashEffect
                        )
                    }

                    // Selected crosshair
                    val selLocal = selectedGlobalIdx?.let { it - startInt }
                    if (selLocal != null && selLocal in visibleRecords.indices) {
                        val sx = xFor(selLocal)
                        drawLine(
                            color = theme.primary.copy(alpha = 0.3f),
                            start = Offset(sx, plotTop),
                            end = Offset(sx, plotBottom),
                            strokeWidth = 1.4.dp.toPx(),
                            pathEffect = dashEffect
                        )
                    }

                    // Helper to build smooth cubic Bezier curve
                    fun buildSmoothPath(points: List<Offset>): Path {
                        val path = Path()
                        if (points.isEmpty()) return path
                        path.moveTo(points[0].x, points[0].y)
                        for (i in 0 until points.lastIndex) {
                            val p0 = points[i]
                            val p1 = points[i + 1]
                            val midX = (p0.x + p1.x) / 2f
                            path.cubicTo(midX, p0.y, midX, p1.y, p1.x, p1.y)
                        }
                        return path
                    }

                    fun drawSmoothSeries(
                        values: List<Int>,
                        lineColor: Color,
                        dashed: Boolean,
                        fillGradient: Boolean,
                        strokeDp: Float,
                        pointRadiusDp: Float,
                        showLabels: Boolean,
                        pointColorOf: (Int) -> Color
                    ) {
                        if (values.isEmpty()) return
                        val pts = values.mapIndexed { idx, v -> Offset(xFor(idx), yFor(v)) }

                        if (pts.size > 1) {
                            val curvePath = buildSmoothPath(pts)

                            // Soft gradient fill under curve for luxury look
                            if (fillGradient) {
                                val fillPath = Path().apply {
                                    addPath(curvePath)
                                    lineTo(pts.last().x, plotBottom)
                                    lineTo(pts.first().x, plotBottom)
                                    close()
                                }
                                drawPath(
                                    path = fillPath,
                                    brush = Brush.verticalGradient(
                                        colors = listOf(
                                            lineColor.copy(alpha = 0.14f),
                                            lineColor.copy(alpha = 0.0f)
                                        ),
                                        startY = plotTop,
                                        endY = plotBottom
                                    )
                                )
                            }

                            drawPath(
                                path = curvePath,
                                color = lineColor,
                                style = Stroke(
                                    width = strokeDp.dp.toPx(),
                                    cap = StrokeCap.Round,
                                    join = StrokeJoin.Round,
                                    pathEffect = if (dashed) dashEffect else null
                                )
                            )
                        }

                        val labelStep = when {
                            values.size <= 9 -> 1
                            values.size <= 16 -> 2
                            values.size <= 26 -> 3
                            else -> 5
                        }

                        pts.forEachIndexed { idx, pt ->
                            val v = values[idx]
                            val ptColor = pointColorOf(v)
                            val isSelected = selLocal == idx
                            val r = (if (isSelected) pointRadiusDp + 2.2f else pointRadiusDp).dp.toPx()

                            // Outer halo ring
                            if (isSelected) {
                                drawCircle(
                                    color = ptColor.copy(alpha = 0.22f),
                                    radius = r + 5.dp.toPx(),
                                    center = pt
                                )
                            }
                            drawCircle(color = Color.White, radius = r + 1.6.dp.toPx(), center = pt)
                            drawCircle(color = ptColor, radius = r, center = pt)

                            if (showLabels && (idx % labelStep == 0 || idx == values.lastIndex || isSelected)) {
                                valPaint.color = ptColor.toArgb()
                                drawContext.canvas.nativeCanvas.drawText(
                                    v.toString(),
                                    pt.x,
                                    pt.y - r - 4.5.dp.toPx(),
                                    valPaint
                                )
                            }
                        }
                    }

                    // Heart rate (background dashed)
                    if (showHr) {
                        drawSmoothSeries(
                            values = visibleRecords.map { it.hr },
                            lineColor = Color(0xFFA0A8B4),
                            dashed = true,
                            fillGradient = false,
                            strokeDp = 1.5f,
                            pointRadiusDp = 2.8f,
                            showLabels = false,
                            pointColorOf = { Color(0xFF7B8390) }
                        )
                    }

                    // Diastolic
                    if (showDia) {
                        drawSmoothSeries(
                            values = visibleRecords.map { it.dia },
                            lineColor = theme.diaColor,
                            dashed = false,
                            fillGradient = true,
                            strokeDp = 2.3f,
                            pointRadiusDp = 3.8f,
                            showLabels = true,
                            pointColorOf = { v ->
                                when {
                                    v > config.diaMax -> theme.red
                                    v < config.diaMin -> theme.green
                                    else -> theme.diaColor
                                }
                            }
                        )
                    }

                    // Systolic
                    if (showSys) {
                        drawSmoothSeries(
                            values = visibleRecords.map { it.sys },
                            lineColor = theme.sysColor,
                            dashed = false,
                            fillGradient = true,
                            strokeDp = 2.5f,
                            pointRadiusDp = 4.0f,
                            showLabels = true,
                            pointColorOf = { v ->
                                when {
                                    v > config.sysMax -> theme.red
                                    v < config.sysMin -> theme.green
                                    else -> theme.sysColor
                                }
                            }
                        )
                    }

                    // X-axis date labels
                    val xStep = when {
                        visibleRecords.size <= 7 -> 1
                        visibleRecords.size <= 14 -> 2
                        visibleRecords.size <= 24 -> 4
                        else -> 6
                    }
                    visibleRecords.forEachIndexed { idx, rec ->
                        if (idx % xStep == 0 || idx == visibleRecords.lastIndex) {
                            val parts = rec.date.split("-")
                            val label = if (parts.size == 3) {
                                "${parts[1].toIntOrNull() ?: parts[1]}/${parts[2].toIntOrNull() ?: parts[2]}"
                            } else {
                                rec.date
                            }
                            drawContext.canvas.nativeCanvas.drawText(
                                label,
                                xFor(idx),
                                plotBottom + 16.dp.toPx(),
                                xAxisPaint
                            )
                        }
                    }
                }

                // Refined Legend toggles
                Spacer(modifier = Modifier.height(6.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    LegendChip("收縮壓", theme.sysColor, showSys, theme) { showSys = !showSys }
                    Spacer(modifier = Modifier.width(12.dp))
                    LegendChip("舒張壓", theme.diaColor, showDia, theme) { showDia = !showDia }
                    Spacer(modifier = Modifier.width(12.dp))
                    LegendChip("心率", Color(0xFF9CA3AF), showHr, theme) { showHr = !showHr }
                }

                // History scrubber slider when zoomed in
                if (maxStartInt > 0) {
                    Spacer(modifier = Modifier.height(4.dp))
                    Slider(
                        value = startFloat.coerceIn(0f, maxStartInt.toFloat()),
                        onValueChange = { startFloat = it.coerceIn(0f, maxStartInt.toFloat()) },
                        valueRange = 0f..maxStartInt.toFloat(),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(26.dp),
                        colors = SliderDefaults.colors(
                            thumbColor = theme.primary,
                            activeTrackColor = theme.primary.copy(alpha = 0.4f),
                            inactiveTrackColor = theme.border
                        )
                    )
                }
            }
        }
    }
}

@Composable
private fun LegendChip(
    label: String,
    color: Color,
    enabled: Boolean,
    theme: BpPalette,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .clip(RoundedCornerShape(99.dp))
            .background(if (enabled) theme.surfaceSoft else Color.Transparent)
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(8.dp)
                .clip(CircleShape)
                .background(if (enabled) color else Color(0xFFD1D5DB))
        )
        Spacer(modifier = Modifier.width(5.dp))
        Text(
            text = label,
            fontSize = 11.5.sp,
            color = if (enabled) theme.text else Color(0xFFA0A8B4),
            fontWeight = if (enabled) FontWeight.Medium else FontWeight.Normal
        )
    }
}

@Composable
private fun SelectedPointBanner(
    record: BpRecord,
    config: ThresholdConfig,
    theme: BpPalette
) {
    val sysColor = when {
        record.sys > config.sysMax -> theme.red
        record.sys < config.sysMin -> theme.green
        else -> theme.text
    }
    val diaColor = when {
        record.dia > config.diaMax -> theme.red
        record.dia < config.diaMin -> theme.green
        else -> theme.text
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(theme.surfaceSoft)
            .border(0.8.dp, theme.border, RoundedCornerShape(14.dp))
            .padding(horizontal = 12.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column {
            Text(
                text = "${record.date}  ${record.time}",
                fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold,
                color = theme.text
            )
            val extras = buildList {
                add(record.medStatus.sheetLabel)
                record.temperature?.let { add(String.format(Locale.US, "%.1f°C", it)) }
            }.joinToString(" · ")
            Text(
                text = extras,
                fontSize = 11.sp,
                color = theme.muted
            )
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(text = "${record.sys}", fontSize = 15.5.sp, fontWeight = FontWeight.Bold, color = sysColor)
            Text(text = "/", fontSize = 14.sp, color = theme.muted)
            Text(text = "${record.dia}", fontSize = 15.5.sp, fontWeight = FontWeight.Bold, color = diaColor)
            Spacer(modifier = Modifier.width(8.dp))
            Text(text = "${record.hr} bpm", fontSize = 11.5.sp, color = theme.muted)
        }
    }
}
