package com.geobp.app

import android.Manifest
import android.database.Cursor
import android.net.Uri
import android.os.Bundle
import android.provider.OpenableColumns
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.CalendarMonth
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.DeviceThermostat
import androidx.compose.material.icons.rounded.DonutLarge
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.ShowChart
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.FloatingActionButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowInsetsControllerCompat
import com.geobp.app.data.BpRecord
import com.geobp.app.data.MedStatus
import com.geobp.app.data.ThresholdConfig
import com.geobp.app.ui.components.BpChartCard
import com.geobp.app.ui.components.CalendarInsightPage
import com.geobp.app.ui.components.PieDistributionPage
import com.geobp.app.ui.components.PillDoseIcon
import com.geobp.app.ui.components.RecordEditorDialog
import com.geobp.app.ui.components.SettingsDialog
import com.geobp.app.ui.theme.BpPalette
import kotlinx.coroutines.delay
import java.time.DayOfWeek
import java.time.LocalDate
import java.util.Locale
import kotlin.math.roundToInt

private enum class AppTab(
    val label: String,
    val headerTitle: String,
    val icon: ImageVector
) {
    OVERVIEW("總覽", "血壓紀錄", Icons.Rounded.ShowChart),
    DISTRIBUTION("分布", "血壓分布", Icons.Rounded.DonutLarge),
    CALENDAR("日曆", "日曆分析", Icons.Rounded.CalendarMonth)
}

class MainActivity : ComponentActivity() {

    private val viewModel: BpViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            val state by viewModel.uiState.collectAsState()

            LaunchedEffect(state.theme.headerBg) {
                @Suppress("DEPRECATION")
                window.statusBarColor = state.theme.headerBg.toArgb()
                WindowInsetsControllerCompat(window, window.decorView).isAppearanceLightStatusBars = true
            }

            MaterialTheme {
                GeoBpAppScreen(
                    state = state,
                    viewModel = viewModel
                )
            }
        }
    }
}

@Composable
private fun GeoBpAppScreen(
    state: BpUiState,
    viewModel: BpViewModel
) {
    val context = LocalContext.current
    val theme = state.theme

    var activeTab by remember { mutableStateOf(AppTab.OVERVIEW) }
    var showRecordDialog by remember { mutableStateOf(false) }
    var editingRecord by remember { mutableStateOf<BpRecord?>(null) }
    var showSettingsDialog by remember { mutableStateOf(false) }
    var deletingRecord by remember { mutableStateOf<BpRecord?>(null) }

    // Silently request location permission on first launch so temperature is ready when adding a record
    val locationPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) {
        viewModel.refreshWeather(silentIfFresh = false)
    }

    LaunchedEffect(Unit) {
        if (!viewModel.hasLocationPermission()) {
            locationPermissionLauncher.launch(
                arrayOf(
                    Manifest.permission.ACCESS_COARSE_LOCATION,
                    Manifest.permission.ACCESS_FINE_LOCATION
                )
            )
        }
    }

    // XLSX Export launcher
    val exportLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument(
            "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"
        )
    ) { uri: Uri? ->
        if (uri != null) {
            viewModel.exportToXlsx(uri)
        }
    }

    // XLSX / JSON Import launcher
    val importLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        if (uri != null) {
            val fileName = resolveFileName(context, uri)
            viewModel.importFromFile(uri, fileName)
        }
    }

    fun triggerExport() {
        exportLauncher.launch(viewModel.suggestedExportFilename())
    }

    fun triggerImport() {
        importLauncher.launch(
            arrayOf(
                "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet",
                "application/json",
                "application/octet-stream",
                "*/*"
            )
        )
    }

    LaunchedEffect(state.toastMessage) {
        if (state.toastMessage != null) {
            delay(2200L)
            viewModel.clearToast()
        }
    }

    Box(modifier = Modifier.fillMaxSize()) {
        Scaffold(
            containerColor = theme.bg,
            topBar = {
                SereneHeader(
                    title = activeTab.headerTitle,
                    theme = theme,
                    onThemeClick = { viewModel.cycleTheme() },
                    onSettingsClick = { showSettingsDialog = true }
                )
            },
            bottomBar = {
                SereneBottomBar(
                    activeTab = activeTab,
                    theme = theme,
                    onSelect = { activeTab = it }
                )
            },
            floatingActionButton = {
                if (activeTab == AppTab.OVERVIEW) {
                    ExtendedFloatingActionButton(
                        onClick = {
                            editingRecord = null
                            showRecordDialog = true
                            viewModel.refreshWeather(silentIfFresh = true)
                        },
                        containerColor = theme.fabBg,
                        contentColor = theme.fabText,
                        shape = RoundedCornerShape(99.dp),
                        elevation = FloatingActionButtonDefaults.elevation(
                            defaultElevation = 4.dp,
                            pressedElevation = 6.dp
                        ),
                        icon = {
                            Icon(
                                imageVector = Icons.Rounded.Add,
                                contentDescription = null,
                                modifier = Modifier.size(20.dp)
                            )
                        },
                        text = {
                            Text(
                                text = "新增紀錄",
                                fontWeight = FontWeight.SemiBold,
                                fontSize = 14.5.sp,
                                letterSpacing = 0.3.sp
                            )
                        }
                    )
                }
            }
        ) { innerPadding ->
            when (activeTab) {
                AppTab.OVERVIEW -> {
                    OverviewPage(
                        state = state,
                        theme = theme,
                        onZoomChange = { viewModel.setZoomDays(it) },
                        onEditRecord = { rec ->
                            editingRecord = rec
                            showRecordDialog = true
                        },
                        onDeleteRecord = { rec -> deletingRecord = rec },
                        modifier = Modifier.padding(innerPadding)
                    )
                }
                AppTab.DISTRIBUTION -> {
                    PieDistributionPage(
                        records = state.records,
                        config = state.config,
                        theme = theme,
                        modifier = Modifier.padding(innerPadding)
                    )
                }
                AppTab.CALENDAR -> {
                    CalendarInsightPage(
                        records = state.records,
                        config = state.config,
                        theme = theme,
                        onEditRecord = { rec ->
                            editingRecord = rec
                            showRecordDialog = true
                        },
                        onDeleteRecord = { rec -> deletingRecord = rec },
                        modifier = Modifier.padding(innerPadding)
                    )
                }
            }
        }

        // Refined Floating Toast Pill
        AnimatedVisibility(
            visible = state.toastMessage != null,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier
                .align(Alignment.TopCenter)
                .statusBarsPadding()
                .padding(top = 60.dp)
        ) {
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(99.dp))
                    .background(Color(0xE6262B33))
                    .padding(horizontal = 18.dp, vertical = 9.dp)
            ) {
                Text(
                    text = state.toastMessage.orEmpty(),
                    color = Color.White,
                    fontSize = 12.5.sp,
                    fontWeight = FontWeight.Medium,
                    letterSpacing = 0.2.sp
                )
            }
        }
    }

    // Add / Edit Record Dialog (auto-loads current time, location & temperature)
    if (showRecordDialog) {
        RecordEditorDialog(
            editingRecord = editingRecord,
            weather = state.weather,
            isLoadingWeather = state.isLoadingWeather,
            theme = theme,
            onRefreshWeather = { viewModel.refreshWeather(silentIfFresh = false) },
            onDismiss = { showRecordDialog = false },
            onSave = { id, date, time, sys, dia, hr, med, temp, loc, note ->
                viewModel.saveRecord(id, date, time, sys, dia, hr, med, temp, loc, note)
                showRecordDialog = false
            }
        )
    }

    // Settings Dialog (houses local record count, XLSX import/export, 7 themes & thresholds)
    if (showSettingsDialog) {
        SettingsDialog(
            recordCount = state.records.size,
            config = state.config,
            theme = theme,
            onSelectTheme = { viewModel.selectTheme(it) },
            onDismiss = { showSettingsDialog = false },
            onSave = { newCfg ->
                viewModel.updateThresholds(newCfg)
                showSettingsDialog = false
            },
            onExportXlsx = ::triggerExport,
            onImportXlsx = ::triggerImport
        )
    }

    // Delete Confirmation Dialog
    deletingRecord?.let { rec ->
        AlertDialog(
            onDismissRequest = { deletingRecord = null },
            shape = RoundedCornerShape(22.dp),
            containerColor = Color.White,
            title = {
                Text(
                    text = "刪除紀錄",
                    fontWeight = FontWeight.SemiBold,
                    color = theme.text
                )
            },
            text = {
                Text(
                    text = "確定要刪除 ${rec.date} ${rec.time}（${rec.sys}/${rec.dia} mmHg）這筆血壓紀錄嗎？",
                    color = theme.muted
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        viewModel.deleteRecord(rec.id)
                        deletingRecord = null
                    }
                ) {
                    Text("刪除", color = theme.red, fontWeight = FontWeight.SemiBold)
                }
            },
            dismissButton = {
                TextButton(onClick = { deletingRecord = null }) {
                    Text("取消", color = theme.muted)
                }
            }
        )
    }
}

@Composable
private fun OverviewPage(
    state: BpUiState,
    theme: BpPalette,
    onZoomChange: (Int) -> Unit,
    onEditRecord: (BpRecord) -> Unit,
    onDeleteRecord: (BpRecord) -> Unit,
    modifier: Modifier = Modifier
) {
    val reversedRecords = remember(state.records) { state.records.reversed() }

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 92.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // Recent 7 records summary stats
        item(key = "stats_grid") {
            RecentStatsRow(
                records = state.records,
                config = state.config,
                theme = theme
            )
        }

        // Pinch-to-Zoom Interactive Trend Chart
        item(key = "chart_card") {
            BpChartCard(
                records = state.records,
                config = state.config,
                theme = theme,
                zoomDays = state.zoomDays,
                onZoomChange = onZoomChange
            )
        }

        // History Section Title
        item(key = "history_header") {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 4.dp, end = 4.dp, top = 4.dp, bottom = 2.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "歷史紀錄",
                    fontSize = 15.5.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = theme.text,
                    letterSpacing = 0.2.sp
                )
                if (reversedRecords.isNotEmpty()) {
                    Text(
                        text = "最新優先",
                        fontSize = 11.5.sp,
                        color = theme.muted
                    )
                }
            }
        }

        if (reversedRecords.isEmpty()) {
            item(key = "history_empty") {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(20.dp),
                    colors = CardDefaults.cardColors(containerColor = theme.card),
                    border = BorderStroke(0.8.dp, theme.border),
                    elevation = CardDefaults.cardElevation(defaultElevation = 0.5.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 32.dp, horizontal = 20.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = "尚無血壓紀錄，點擊右下角新增或至設定匯入試算表",
                            fontSize = 13.sp,
                            color = theme.muted
                        )
                    }
                }
            }
        } else {
            itemsIndexed(
                items = reversedRecords,
                key = { _, rec -> rec.id }
            ) { _, rec ->
                RecordItemCard(
                    record = rec,
                    config = state.config,
                    theme = theme,
                    onEdit = { onEditRecord(rec) },
                    onDelete = { onDeleteRecord(rec) }
                )
            }
        }
    }
}

@Composable
private fun SereneHeader(
    title: String,
    theme: BpPalette,
    onThemeClick: () -> Unit,
    onSettingsClick: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(theme.headerBg)
            .statusBarsPadding()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 18.dp, vertical = 14.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = title,
                color = theme.headerContent,
                fontSize = 21.sp,
                fontWeight = FontWeight.SemiBold,
                letterSpacing = 0.6.sp
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                HeaderIconButton(
                    icon = Icons.Rounded.Palette,
                    contentDescription = "切換主題",
                    theme = theme,
                    onClick = onThemeClick
                )
                HeaderIconButton(
                    icon = Icons.Rounded.Settings,
                    contentDescription = "設定",
                    theme = theme,
                    onClick = onSettingsClick
                )
            }
        }
        HorizontalDivider(color = theme.border.copy(alpha = 0.7f), thickness = 0.6.dp)
    }
}

@Composable
private fun SereneBottomBar(
    activeTab: AppTab,
    theme: BpPalette,
    onSelect: (AppTab) -> Unit
) {
    Surface(
        color = Color.White,
        shadowElevation = 4.dp
    ) {
        Column(modifier = Modifier.navigationBarsPadding()) {
            HorizontalDivider(color = theme.border.copy(alpha = 0.85f), thickness = 0.7.dp)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.SpaceEvenly,
                verticalAlignment = Alignment.CenterVertically
            ) {
                AppTab.entries.forEach { tab ->
                    val selected = tab == activeTab
                    Row(
                        modifier = Modifier
                            .clip(RoundedCornerShape(99.dp))
                            .background(if (selected) theme.primarySoft else Color.Transparent)
                            .clickable { onSelect(tab) }
                            .padding(horizontal = 18.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = tab.icon,
                            contentDescription = tab.label,
                            tint = if (selected) theme.primary else theme.muted,
                            modifier = Modifier.size(20.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = tab.label,
                            fontSize = 13.sp,
                            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                            color = if (selected) theme.primary else theme.muted
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun HeaderIconButton(
    icon: ImageVector,
    contentDescription: String,
    theme: BpPalette,
    onClick: () -> Unit
) {
    Box(
        modifier = Modifier
            .size(38.dp)
            .clip(CircleShape)
            .background(Color.White.copy(alpha = 0.75f))
            .border(0.8.dp, theme.border, CircleShape)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            imageVector = icon,
            contentDescription = contentDescription,
            tint = theme.primary,
            modifier = Modifier.size(19.dp)
        )
    }
}

@Composable
private fun RecentStatsRow(
    records: List<BpRecord>,
    config: ThresholdConfig,
    theme: BpPalette
) {
    // Most recent 7 records (regardless of date gaps)
    val recent = remember(records) { records.takeLast(7) }

    val avgSys = if (recent.isNotEmpty()) recent.map { it.sys }.average().roundToInt() else null
    val avgDia = if (recent.isNotEmpty()) recent.map { it.dia }.average().roundToInt() else null
    val avgHr = if (recent.isNotEmpty()) recent.map { it.hr }.average().roundToInt() else null

    val minRec = remember(recent) {
        recent.minWithOrNull(compareBy<BpRecord> { it.sys }.thenBy { it.dia })
    }
    val maxRec = remember(recent) {
        recent.maxWithOrNull(compareBy<BpRecord> { it.sys }.thenBy { it.dia })
    }

    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        StatCard(
            title = "近期平均",
            sys = avgSys,
            dia = avgDia,
            subtitle = if (recent.isNotEmpty()) "近${recent.size}筆 · 心率 $avgHr" else "尚無紀錄",
            config = config,
            theme = theme,
            modifier = Modifier.weight(1f)
        )
        StatCard(
            title = "近期最低",
            sys = minRec?.sys,
            dia = minRec?.dia,
            subtitle = minRec?.let { formatShortDateTime(it.date, it.time) } ?: "尚無紀錄",
            config = config,
            theme = theme,
            modifier = Modifier.weight(1f)
        )
        StatCard(
            title = "近期最高",
            sys = maxRec?.sys,
            dia = maxRec?.dia,
            subtitle = maxRec?.let { formatShortDateTime(it.date, it.time) } ?: "尚無紀錄",
            config = config,
            theme = theme,
            modifier = Modifier.weight(1f)
        )
    }
}

@Composable
private fun StatCard(
    title: String,
    sys: Int?,
    dia: Int?,
    subtitle: String,
    config: ThresholdConfig,
    theme: BpPalette,
    modifier: Modifier = Modifier
) {
    Card(
        modifier = modifier,
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(containerColor = theme.card),
        border = BorderStroke(0.8.dp, theme.border),
        elevation = CardDefaults.cardElevation(defaultElevation = 0.5.dp)
    ) {
        Column(modifier = Modifier.padding(horizontal = 11.dp, vertical = 13.dp)) {
            Text(
                text = title,
                fontSize = 11.5.sp,
                color = theme.muted,
                fontWeight = FontWeight.Medium,
                letterSpacing = 0.2.sp
            )
            Spacer(modifier = Modifier.height(7.dp))
            if (sys != null && dia != null) {
                ColoredBpText(sys = sys, dia = dia, config = config, theme = theme, fontSizeSp = 18.5f)
            } else {
                Text(
                    text = "--/--",
                    fontSize = 18.5.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = theme.muted.copy(alpha = 0.6f)
                )
            }
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = subtitle,
                fontSize = 10.5.sp,
                color = theme.muted,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun RecordItemCard(
    record: BpRecord,
    config: ThresholdConfig,
    theme: BpPalette,
    onEdit: () -> Unit,
    onDelete: () -> Unit
) {
    val barColor = when {
        record.sys > config.sysMax || record.dia > config.diaMax -> theme.red
        record.sys < config.sysMin || record.dia < config.diaMin -> theme.green
        else -> theme.primary
    }

    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(containerColor = theme.card),
        border = BorderStroke(0.8.dp, theme.border),
        elevation = CardDefaults.cardElevation(defaultElevation = 0.5.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(IntrinsicSize.Min)
                .padding(horizontal = 14.dp, vertical = 13.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .width(3.5.dp)
                    .fillMaxHeight()
                    .clip(RoundedCornerShape(99.dp))
                    .background(barColor.copy(alpha = 0.85f))
            )

            Spacer(modifier = Modifier.width(12.dp))

            Column(modifier = Modifier.weight(1f)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = formatListDate(record.date),
                        fontSize = 13.5.sp,
                        fontWeight = FontWeight.Medium,
                        color = theme.text
                    )
                    Row(verticalAlignment = Alignment.Bottom) {
                        ColoredBpText(
                            sys = record.sys,
                            dia = record.dia,
                            config = config,
                            theme = theme,
                            fontSizeSp = 18.5f
                        )
                        Text(
                            text = " mmHg",
                            fontSize = 10.5.sp,
                            color = theme.muted,
                            modifier = Modifier.padding(bottom = 1.5.dp)
                        )
                    }
                }

                Spacer(modifier = Modifier.height(7.dp))

                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    MetaTag(icon = Icons.Rounded.Schedule, text = record.time, theme = theme)
                    MetaTag(icon = Icons.Rounded.FavoriteBorder, text = "${record.hr} bpm", theme = theme)
                    record.temperature?.let { temp ->
                        MetaTag(
                            icon = Icons.Rounded.DeviceThermostat,
                            text = String.format(Locale.US, "%.1f°C", temp),
                            theme = theme
                        )
                    }
                    MedStatusBadge(status = record.medStatus)
                }

                if (record.note.isNotBlank()) {
                    Spacer(modifier = Modifier.height(7.dp))
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .background(theme.surfaceSoft)
                            .padding(horizontal = 9.dp, vertical = 4.dp)
                    ) {
                        Text(
                            text = record.note,
                            fontSize = 11.5.sp,
                            color = theme.muted
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.width(8.dp))

            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                SoftCircleAction(
                    icon = Icons.Rounded.Edit,
                    contentDescription = "修改",
                    tint = theme.primary,
                    bg = theme.editBg,
                    onClick = onEdit
                )
                SoftCircleAction(
                    icon = Icons.Rounded.DeleteOutline,
                    contentDescription = "刪除",
                    tint = theme.red.copy(alpha = 0.85f),
                    bg = Color(0xFFFDF2F2),
                    onClick = onDelete
                )
            }
        }
    }
}

@Composable
private fun MetaTag(
    icon: ImageVector,
    text: String,
    theme: BpPalette
) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = theme.muted.copy(alpha = 0.8f),
            modifier = Modifier.size(13.dp)
        )
        Spacer(modifier = Modifier.width(3.dp))
        Text(
            text = text,
            fontSize = 11.5.sp,
            color = theme.muted
        )
    }
}

@Composable
private fun SoftCircleAction(
    icon: ImageVector,
    contentDescription: String,
    tint: Color,
    bg: Color,
    onClick: () -> Unit
) {
    Box(
        modifier = Modifier
            .size(32.dp)
            .clip(CircleShape)
            .background(bg)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            imageVector = icon,
            contentDescription = contentDescription,
            tint = tint,
            modifier = Modifier.size(15.dp)
        )
    }
}

@Composable
private fun MedStatusBadge(status: MedStatus) {
    when (status) {
        MedStatus.HALF -> {
            Row(
                modifier = Modifier
                    .clip(RoundedCornerShape(99.dp))
                    .background(Color(0xFFFDF6EC))
                    .border(0.7.dp, Color(0xFFECD7B9), RoundedCornerShape(99.dp))
                    .padding(horizontal = 7.dp, vertical = 2.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                PillDoseIcon(isHalf = true, tint = Color(0xFFC27C35), size = 11.dp)
                Spacer(modifier = Modifier.width(4.dp))
                Text("吃藥·半顆", fontSize = 10.5.sp, fontWeight = FontWeight.Medium, color = Color(0xFF9E6224))
            }
        }
        MedStatus.FULL -> {
            Row(
                modifier = Modifier
                    .clip(RoundedCornerShape(99.dp))
                    .background(Color(0xFFF0F9F5))
                    .border(0.7.dp, Color(0xFFC4E4D7), RoundedCornerShape(99.dp))
                    .padding(horizontal = 7.dp, vertical = 2.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                PillDoseIcon(isHalf = false, tint = Color(0xFF3A8A6E), size = 11.dp)
                Spacer(modifier = Modifier.width(4.dp))
                Text("吃藥·整顆", fontSize = 10.5.sp, fontWeight = FontWeight.Medium, color = Color(0xFF2B6F57))
            }
        }
        MedStatus.NONE -> {
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(99.dp))
                    .background(Color(0xFFF3F4F6))
                    .padding(horizontal = 7.dp, vertical = 2.dp)
            ) {
                Text("沒吃藥", fontSize = 10.5.sp, color = Color(0xFF818894))
            }
        }
    }
}

@Composable
private fun ColoredBpText(
    sys: Int,
    dia: Int,
    config: ThresholdConfig,
    theme: BpPalette,
    fontSizeSp: Float
) {
    val sysColor = when {
        sys > config.sysMax -> theme.red
        sys < config.sysMin -> theme.green
        else -> theme.text
    }
    val diaColor = when {
        dia > config.diaMax -> theme.red
        dia < config.diaMin -> theme.green
        else -> theme.text
    }
    Text(
        text = buildAnnotatedString {
            withStyle(SpanStyle(color = sysColor, fontWeight = FontWeight.Bold)) {
                append(sys.toString())
            }
            withStyle(SpanStyle(color = Color(0xFFB0B7C3), fontWeight = FontWeight.Light)) {
                append("/")
            }
            withStyle(SpanStyle(color = diaColor, fontWeight = FontWeight.Bold)) {
                append(dia.toString())
            }
        },
        style = TextStyle(fontFeatureSettings = "tnum"),
        fontSize = fontSizeSp.sp,
        maxLines = 1
    )
}

private fun formatShortDateTime(dateStr: String, timeStr: String): String {
    val parts = dateStr.split("-")
    return if (parts.size == 3) {
        "${parts[1].toIntOrNull() ?: parts[1]}月${parts[2].toIntOrNull() ?: parts[2]}日 $timeStr"
    } else {
        "$dateStr $timeStr"
    }
}

private fun formatListDate(dateStr: String): String {
    val today = LocalDate.now()
    val parsed = runCatching { LocalDate.parse(dateStr) }.getOrNull() ?: return dateStr
    return when (parsed) {
        today -> "今天"
        today.minusDays(1) -> "昨天"
        else -> "${parsed.monthValue}月${parsed.dayOfMonth}日 ${dayOfWeekZh(parsed.dayOfWeek)}"
    }
}

private fun dayOfWeekZh(dow: DayOfWeek): String = when (dow) {
    DayOfWeek.MONDAY -> "週一"
    DayOfWeek.TUESDAY -> "週二"
    DayOfWeek.WEDNESDAY -> "週三"
    DayOfWeek.THURSDAY -> "週四"
    DayOfWeek.FRIDAY -> "週五"
    DayOfWeek.SATURDAY -> "週六"
    DayOfWeek.SUNDAY -> "週日"
}

private fun resolveFileName(context: android.content.Context, uri: Uri): String? {
    var cursor: Cursor? = null
    return try {
        cursor = context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
        if (cursor != null && cursor.moveToFirst()) {
            val idx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
            if (idx >= 0) cursor.getString(idx) else null
        } else {
            uri.lastPathSegment
        }
    } catch (_: Exception) {
        uri.lastPathSegment
    } finally {
        cursor?.close()
    }
}
