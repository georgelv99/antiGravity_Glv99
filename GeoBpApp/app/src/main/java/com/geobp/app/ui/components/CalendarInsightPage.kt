package com.geobp.app.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ChevronLeft
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.DeviceThermostat
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.TrendingDown
import androidx.compose.material.icons.rounded.TrendingUp
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.geobp.app.data.BpRecord
import com.geobp.app.data.MedStatus
import com.geobp.app.data.ThresholdConfig
import com.geobp.app.ui.theme.BpPalette
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.roundToInt

private enum class WeekdayScope {
    ALL, THIS_MONTH, DAYS_30
}

private data class WeekdayStat(
    val dayOfWeek: DayOfWeek,
    val shortLabel: String,
    val fullLabel: String,
    val count: Int,
    val avgSys: Int?,
    val avgDia: Int?
)

@Composable
fun CalendarInsightPage(
    records: List<BpRecord>,
    config: ThresholdConfig,
    theme: BpPalette,
    onEditRecord: (BpRecord) -> Unit,
    onDeleteRecord: (BpRecord) -> Unit,
    modifier: Modifier = Modifier
) {
    val today = remember { LocalDate.now() }
    val dateFmt = remember { DateTimeFormatter.ofPattern("yyyy-MM-dd") }

    var currentMonth by remember { mutableStateOf(YearMonth.from(today)) }
    var selectedDate by remember { mutableStateOf(today) }
    var weekdayScope by remember { mutableStateOf(WeekdayScope.ALL) }

    // Group all records by LocalDate string "yyyy-MM-dd"
    val recordsByDate = remember(records) {
        records.groupBy { it.date }
    }

    // Filter records for the Day-of-Week analysis
    val weekdayRecords = remember(records, weekdayScope, currentMonth) {
        when (weekdayScope) {
            WeekdayScope.ALL -> records
            WeekdayScope.THIS_MONTH -> {
                val ymPrefix = String.format(Locale.US, "%04d-%02d-", currentMonth.year, currentMonth.monthValue)
                records.filter { it.date.startsWith(ymPrefix) }
            }
            WeekdayScope.DAYS_30 -> {
                val startStr = today.minusDays(29).format(dateFmt)
                records.filter { it.date >= startStr }
            }
        }
    }

    val orderedDays = remember {
        listOf(
            Triple(DayOfWeek.MONDAY, "一", "週一"),
            Triple(DayOfWeek.TUESDAY, "二", "週二"),
            Triple(DayOfWeek.WEDNESDAY, "三", "週三"),
            Triple(DayOfWeek.THURSDAY, "四", "週四"),
            Triple(DayOfWeek.FRIDAY, "五", "週五"),
            Triple(DayOfWeek.SATURDAY, "六", "週六"),
            Triple(DayOfWeek.SUNDAY, "日", "週日")
        )
    }

    val weekdayStats = remember(weekdayRecords) {
        val grouped = weekdayRecords.mapNotNull { rec ->
            val d = runCatching { LocalDate.parse(rec.date) }.getOrNull() ?: return@mapNotNull null
            d.dayOfWeek to rec
        }.groupBy({ it.first }, { it.second })

        orderedDays.map { (dow, shortLbl, fullLbl) ->
            val list = grouped[dow].orEmpty()
            WeekdayStat(
                dayOfWeek = dow,
                shortLabel = shortLbl,
                fullLabel = fullLbl,
                count = list.size,
                avgSys = if (list.isNotEmpty()) list.map { it.sys }.average().roundToInt() else null,
                avgDia = if (list.isNotEmpty()) list.map { it.dia }.average().roundToInt() else null
            )
        }
    }

    val populatedStats = remember(weekdayStats) { weekdayStats.filter { it.avgSys != null } }
    val highestDay = remember(populatedStats) {
        if (populatedStats.size >= 2) populatedStats.maxWithOrNull(compareBy<WeekdayStat> { it.avgSys!! }.thenBy { it.avgDia!! })
        else populatedStats.firstOrNull()
    }
    val lowestDay = remember(populatedStats) {
        if (populatedStats.size >= 2) populatedStats.minWithOrNull(compareBy<WeekdayStat> { it.avgSys!! }.thenBy { it.avgDia!! })
        else null
    }

    val selectedDateStr = selectedDate.format(dateFmt)
    val selectedDayRecords = remember(recordsByDate, selectedDateStr) {
        recordsByDate[selectedDateStr].orEmpty().reversed()
    }

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 32.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // Card 1: Weekday High / Low Insight Card (禮拜幾血壓較高／較低)
        item(key = "weekday_insight") {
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
                            text = "星期血壓分析",
                            fontSize = 15.5.sp,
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
                            ScopePill("全部", weekdayScope == WeekdayScope.ALL, theme) {
                                weekdayScope = WeekdayScope.ALL
                            }
                            ScopePill("近30天", weekdayScope == WeekdayScope.DAYS_30, theme) {
                                weekdayScope = WeekdayScope.DAYS_30
                            }
                            ScopePill("本月", weekdayScope == WeekdayScope.THIS_MONTH, theme) {
                                weekdayScope = WeekdayScope.THIS_MONTH
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(12.dp))

                    if (populatedStats.isEmpty()) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 22.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text("此期間尚無足夠紀錄進行星期分析", fontSize = 13.sp, color = theme.muted)
                        }
                    } else {
                        // Highlight insight chips (highest & lowest weekday)
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            highestDay?.let { hi ->
                                InsightBadge(
                                    icon = Icons.Rounded.TrendingUp,
                                    title = "平均最高 · ${hi.fullLabel}",
                                    value = "${hi.avgSys}/${hi.avgDia}",
                                    accent = theme.red,
                                    bg = Color(0xFFFDF3F3),
                                    border = Color(0xFFF3D5D5),
                                    modifier = Modifier.weight(1f)
                                )
                            }
                            lowestDay?.let { lo ->
                                InsightBadge(
                                    icon = Icons.Rounded.TrendingDown,
                                    title = "平均最低 · ${lo.fullLabel}",
                                    value = "${lo.avgSys}/${lo.avgDia}",
                                    accent = theme.green,
                                    bg = Color(0xFFF0F9F5),
                                    border = Color(0xFFC9E6DB),
                                    modifier = Modifier.weight(1f)
                                )
                            }
                        }

                        Spacer(modifier = Modifier.height(16.dp))

                        // 7-weekday vertical bar comparison chart
                        val maxSys = (populatedStats.maxOf { it.avgSys!! }).coerceAtLeast(100)
                        val minSys = (populatedStats.minOf { it.avgSys!! } - 18).coerceAtLeast(50)
                        val span = (maxSys - minSys).coerceAtLeast(15).toFloat()

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(5.dp),
                            verticalAlignment = Alignment.Bottom
                        ) {
                            weekdayStats.forEach { st ->
                                val isHighest = highestDay?.dayOfWeek == st.dayOfWeek && populatedStats.size >= 2
                                val isLowest = lowestDay?.dayOfWeek == st.dayOfWeek && populatedStats.size >= 2
                                val barColor = when {
                                    st.avgSys == null -> theme.border
                                    isHighest -> theme.red
                                    isLowest -> theme.green
                                    st.avgSys > config.sysMax -> theme.red.copy(alpha = 0.72f)
                                    else -> theme.primary
                                }
                                val barHeightDp = if (st.avgSys != null) {
                                    val frac = ((st.avgSys - minSys) / span).coerceIn(0.18f, 1f)
                                    (18f + frac * 68f).dp
                                } else {
                                    8.dp
                                }

                                Column(
                                    modifier = Modifier.weight(1f),
                                    horizontalAlignment = Alignment.CenterHorizontally
                                ) {
                                    Text(
                                        text = st.avgSys?.toString() ?: "—",
                                        fontSize = 11.5.sp,
                                        fontWeight = if (isHighest || isLowest) FontWeight.Bold else FontWeight.Medium,
                                        color = if (st.avgSys != null) barColor else theme.muted.copy(alpha = 0.5f),
                                        style = TextStyle(fontFeatureSettings = "tnum")
                                    )
                                    if (st.avgDia != null) {
                                        Text(
                                            text = "/${st.avgDia}",
                                            fontSize = 9.5.sp,
                                            color = theme.muted,
                                            style = TextStyle(fontFeatureSettings = "tnum")
                                        )
                                    } else {
                                        Spacer(modifier = Modifier.height(12.dp))
                                    }
                                    Spacer(modifier = Modifier.height(4.dp))
                                    Box(
                                        modifier = Modifier
                                            .height(92.dp)
                                            .fillMaxWidth(),
                                        contentAlignment = Alignment.BottomCenter
                                    ) {
                                        Box(
                                            modifier = Modifier
                                                .width(20.dp)
                                                .height(barHeightDp)
                                                .clip(RoundedCornerShape(topStart = 8.dp, topEnd = 8.dp, bottomStart = 4.dp, bottomEnd = 4.dp))
                                                .background(barColor.copy(alpha = if (st.avgSys != null) 0.85f else 0.4f))
                                        )
                                    }
                                    Spacer(modifier = Modifier.height(6.dp))
                                    Text(
                                        text = st.shortLabel,
                                        fontSize = 12.sp,
                                        fontWeight = if (isHighest || isLowest) FontWeight.Bold else FontWeight.Medium,
                                        color = if (isHighest || isLowest) barColor else theme.text
                                    )
                                    Text(
                                        text = if (st.count > 0) "${st.count}筆" else "",
                                        fontSize = 9.5.sp,
                                        color = theme.muted
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        // Card 2: Monthly Color-Coded Calendar
        item(key = "monthly_calendar") {
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(22.dp),
                colors = CardDefaults.cardColors(containerColor = theme.card),
                border = BorderStroke(0.8.dp, theme.border),
                elevation = CardDefaults.cardElevation(defaultElevation = 0.5.dp)
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    // Month navigation header
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            CalendarArrowButton(Icons.Rounded.ChevronLeft, theme) {
                                currentMonth = currentMonth.minusMonths(1)
                            }
                            Spacer(modifier = Modifier.width(10.dp))
                            Text(
                                text = "${currentMonth.year} 年 ${currentMonth.monthValue} 月",
                                fontSize = 16.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = theme.text
                            )
                            Spacer(modifier = Modifier.width(10.dp))
                            CalendarArrowButton(Icons.Rounded.ChevronRight, theme) {
                                currentMonth = currentMonth.plusMonths(1)
                            }
                        }
                        if (currentMonth != YearMonth.from(today)) {
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(99.dp))
                                    .background(theme.primarySoft)
                                    .clickable {
                                        currentMonth = YearMonth.from(today)
                                        selectedDate = today
                                    }
                                    .padding(horizontal = 10.dp, vertical = 4.dp)
                            ) {
                                Text("本月", fontSize = 11.5.sp, color = theme.primary, fontWeight = FontWeight.SemiBold)
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(14.dp))

                    // Weekday headers (Mon .. Sun)
                    Row(modifier = Modifier.fillMaxWidth()) {
                        listOf("一", "二", "三", "四", "五", "六", "日").forEachIndexed { idx, label ->
                            Text(
                                text = label,
                                modifier = Modifier.weight(1f),
                                textAlign = TextAlign.Center,
                                fontSize = 11.5.sp,
                                fontWeight = FontWeight.Medium,
                                color = if (idx >= 5) theme.primary.copy(alpha = 0.8f) else theme.muted
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(8.dp))

                    // Build calendar cells (Monday = 0 .. Sunday = 6)
                    val firstOfMonth = currentMonth.atDay(1)
                    val leadingEmpty = firstOfMonth.dayOfWeek.value - 1
                    val daysInMonth = currentMonth.lengthOfMonth()
                    val totalCells = ((leadingEmpty + daysInMonth + 6) / 7) * 7
                    val rowsCount = totalCells / 7

                    Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
                        for (row in 0 until rowsCount) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                for (col in 0..6) {
                                    val cellIdx = row * 7 + col
                                    val dayNum = cellIdx - leadingEmpty + 1
                                    if (dayNum !in 1..daysInMonth) {
                                        Spacer(modifier = Modifier.weight(1f).height(50.dp))
                                    } else {
                                        val cellDate = currentMonth.atDay(dayNum)
                                        val cellKey = cellDate.format(dateFmt)
                                        val dayRecs = recordsByDate[cellKey].orEmpty()
                                        val isSelected = cellDate == selectedDate
                                        val isToday = cellDate == today

                                        CalendarDayCell(
                                            dayNum = dayNum,
                                            records = dayRecs,
                                            isSelected = isSelected,
                                            isToday = isToday,
                                            config = config,
                                            theme = theme,
                                            modifier = Modifier.weight(1f),
                                            onClick = { selectedDate = cellDate }
                                        )
                                    }
                                }
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(10.dp))

                    // Subtle color legend
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.Center,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        DotLegend("正常", theme.primary, theme)
                        Spacer(modifier = Modifier.width(14.dp))
                        DotLegend("偏高", theme.red, theme)
                        Spacer(modifier = Modifier.width(14.dp))
                        DotLegend("偏低", theme.green, theme)
                    }
                }
            }
        }

        // Card 3: Selected Date Records
        item(key = "selected_day_records") {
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
                        val dowZh = when (selectedDate.dayOfWeek) {
                            DayOfWeek.MONDAY -> "週一"
                            DayOfWeek.TUESDAY -> "週二"
                            DayOfWeek.WEDNESDAY -> "週三"
                            DayOfWeek.THURSDAY -> "週四"
                            DayOfWeek.FRIDAY -> "週五"
                            DayOfWeek.SATURDAY -> "週六"
                            DayOfWeek.SUNDAY -> "週日"
                        }
                        Text(
                            text = "${selectedDate.monthValue}月${selectedDate.dayOfMonth}日 $dowZh",
                            fontSize = 15.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = theme.text
                        )
                        Text(
                            text = "${selectedDayRecords.size} 筆紀錄",
                            fontSize = 12.sp,
                            color = theme.muted
                        )
                    }

                    if (selectedDayRecords.isEmpty()) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 20.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text("這一天尚無血壓紀錄", fontSize = 13.sp, color = theme.muted)
                        }
                    } else {
                        Spacer(modifier = Modifier.height(10.dp))
                        selectedDayRecords.forEachIndexed { idx, rec ->
                            if (idx > 0) {
                                HorizontalDivider(
                                    color = theme.border.copy(alpha = 0.7f),
                                    thickness = 0.7.dp,
                                    modifier = Modifier.padding(vertical = 8.dp)
                                )
                            }
                            SelectedDayRecordRow(
                                record = rec,
                                config = config,
                                theme = theme,
                                onEdit = { onEditRecord(rec) },
                                onDelete = { onDeleteRecord(rec) }
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun InsightBadge(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    title: String,
    value: String,
    accent: Color,
    bg: Color,
    border: Color,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier
            .clip(RoundedCornerShape(14.dp))
            .background(bg)
            .border(0.8.dp, border, RoundedCornerShape(14.dp))
            .padding(horizontal = 10.dp, vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = accent,
            modifier = Modifier.size(18.dp)
        )
        Spacer(modifier = Modifier.width(7.dp))
        Column {
            Text(text = title, fontSize = 10.5.sp, color = accent.copy(alpha = 0.9f), fontWeight = FontWeight.Medium)
            Text(
                text = value,
                fontSize = 15.sp,
                fontWeight = FontWeight.Bold,
                color = accent,
                style = TextStyle(fontFeatureSettings = "tnum")
            )
        }
    }
}

@Composable
private fun CalendarArrowButton(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    theme: BpPalette,
    onClick: () -> Unit
) {
    Box(
        modifier = Modifier
            .size(32.dp)
            .clip(CircleShape)
            .background(theme.surfaceSoft)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Icon(imageVector = icon, contentDescription = null, tint = theme.primary, modifier = Modifier.size(19.dp))
    }
}

@Composable
private fun CalendarDayCell(
    dayNum: Int,
    records: List<BpRecord>,
    isSelected: Boolean,
    isToday: Boolean,
    config: ThresholdConfig,
    theme: BpPalette,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    val hasData = records.isNotEmpty()
    val avgSys = if (hasData) records.map { it.sys }.average().roundToInt() else null
    val avgDia = if (hasData) records.map { it.dia }.average().roundToInt() else null

    val isHigh = hasData && records.any { it.sys > config.sysMax || it.dia > config.diaMax }
    val isLow = hasData && !isHigh && records.any { it.sys < config.sysMin || it.dia < config.diaMin }

    val statusColor = when {
        isHigh -> theme.red
        isLow -> theme.green
        hasData -> theme.primary
        else -> Color.Transparent
    }
    val cellBg = when {
        isSelected -> theme.primarySoft
        isHigh -> Color(0xFFFDF2F2)
        isLow -> Color(0xFFEFF9F5)
        hasData -> theme.surfaceSoft
        else -> Color.Transparent
    }

    Column(
        modifier = modifier
            .height(50.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(cellBg)
            .border(
                width = if (isSelected) 1.5.dp else if (isToday) 1.dp else 0.dp,
                color = when {
                    isSelected -> theme.primary
                    isToday -> theme.primary.copy(alpha = 0.45f)
                    else -> Color.Transparent
                },
                shape = RoundedCornerShape(12.dp)
            )
            .clickable(onClick = onClick)
            .padding(vertical = 4.dp, horizontal = 2.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.SpaceBetween
    ) {
        Text(
            text = dayNum.toString(),
            fontSize = 12.sp,
            fontWeight = if (isSelected || isToday) FontWeight.Bold else FontWeight.Medium,
            color = if (isSelected) theme.primary else theme.text
        )
        if (avgSys != null && avgDia != null) {
            Text(
                text = "$avgSys/$avgDia",
                fontSize = 8.5.sp,
                fontWeight = FontWeight.SemiBold,
                color = statusColor,
                maxLines = 1,
                overflow = TextOverflow.Clip,
                style = TextStyle(fontFeatureSettings = "tnum")
            )
            Box(
                modifier = Modifier
                    .size(4.5.dp)
                    .clip(CircleShape)
                    .background(statusColor)
            )
        } else {
            Spacer(modifier = Modifier.height(14.dp))
        }
    }
}

@Composable
private fun SelectedDayRecordRow(
    record: BpRecord,
    config: ThresholdConfig,
    theme: BpPalette,
    onEdit: () -> Unit,
    onDelete: () -> Unit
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
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.Bottom) {
                Text(
                    text = "${record.sys}",
                    fontSize = 18.sp,
                    fontWeight = FontWeight.Bold,
                    color = sysColor,
                    style = TextStyle(fontFeatureSettings = "tnum")
                )
                Text("/", fontSize = 16.sp, color = Color(0xFFB0B7C3))
                Text(
                    text = "${record.dia}",
                    fontSize = 18.sp,
                    fontWeight = FontWeight.Bold,
                    color = diaColor,
                    style = TextStyle(fontFeatureSettings = "tnum")
                )
                Text(" mmHg", fontSize = 10.5.sp, color = theme.muted, modifier = Modifier.padding(bottom = 1.dp))
                Spacer(modifier = Modifier.width(10.dp))
                if (record.medStatus != MedStatus.NONE) {
                    val isHalf = record.medStatus == MedStatus.HALF
                    Row(
                        modifier = Modifier
                            .clip(RoundedCornerShape(99.dp))
                            .background(if (isHalf) Color(0xFFFDF6EC) else Color(0xFFF0F9F5))
                            .padding(horizontal = 6.dp, vertical = 2.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        PillDoseIcon(
                            isHalf = isHalf,
                            tint = if (isHalf) Color(0xFFC27C35) else Color(0xFF3A8A6E),
                            size = 10.dp
                        )
                        Spacer(modifier = Modifier.width(3.dp))
                        Text(
                            text = if (isHalf) "半顆" else "整顆",
                            fontSize = 10.sp,
                            color = if (isHalf) Color(0xFF9E6224) else Color(0xFF2B6F57)
                        )
                    }
                }
            }
            Spacer(modifier = Modifier.height(4.dp))
            Row(
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Rounded.Schedule, null, tint = theme.muted, modifier = Modifier.size(12.dp))
                    Spacer(modifier = Modifier.width(3.dp))
                    Text(record.time, fontSize = 11.5.sp, color = theme.muted)
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Rounded.FavoriteBorder, null, tint = theme.muted, modifier = Modifier.size(12.dp))
                    Spacer(modifier = Modifier.width(3.dp))
                    Text("${record.hr} bpm", fontSize = 11.5.sp, color = theme.muted)
                }
                record.temperature?.let { t ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Rounded.DeviceThermostat, null, tint = theme.muted, modifier = Modifier.size(12.dp))
                        Spacer(modifier = Modifier.width(2.dp))
                        Text(String.format(Locale.US, "%.1f°C", t), fontSize = 11.5.sp, color = theme.muted)
                    }
                }
            }
            if (record.note.isNotBlank()) {
                Text(
                    text = record.note,
                    fontSize = 11.5.sp,
                    color = theme.muted,
                    modifier = Modifier.padding(top = 4.dp)
                )
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Box(
                modifier = Modifier
                    .size(32.dp)
                    .clip(CircleShape)
                    .background(theme.editBg)
                    .clickable(onClick = onEdit),
                contentAlignment = Alignment.Center
            ) {
                Icon(Icons.Rounded.Edit, "修改", tint = theme.primary, modifier = Modifier.size(15.dp))
            }
            Box(
                modifier = Modifier
                    .size(32.dp)
                    .clip(CircleShape)
                    .background(Color(0xFFFDF2F2))
                    .clickable(onClick = onDelete),
                contentAlignment = Alignment.Center
            ) {
                Icon(Icons.Rounded.DeleteOutline, "刪除", tint = theme.red.copy(alpha = 0.85f), modifier = Modifier.size(15.dp))
            }
        }
    }
}

@Composable
private fun ScopePill(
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

@Composable
private fun DotLegend(
    label: String,
    color: Color,
    theme: BpPalette
) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(
            modifier = Modifier
                .size(7.dp)
                .clip(CircleShape)
                .background(color)
        )
        Spacer(modifier = Modifier.width(5.dp))
        Text(text = label, fontSize = 11.sp, color = theme.muted)
    }
}
