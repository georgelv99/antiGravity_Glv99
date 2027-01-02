package com.twsstock.app

import android.app.Activity
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AccountBalanceWallet
import androidx.compose.material.icons.rounded.AutoStories
import androidx.compose.material.icons.rounded.ReceiptLong
import androidx.compose.material.icons.rounded.RestoreFromTrash
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Snackbar
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat
import com.twsstock.app.data.HoldingGroup
import com.twsstock.app.data.HoldingRecord
import com.twsstock.app.data.TradeRecord
import com.twsstock.app.ui.components.EditHoldingDialog
import com.twsstock.app.ui.components.HistoryPage
import com.twsstock.app.ui.components.HoldingsPage
import com.twsstock.app.ui.components.ImportResultDialog
import com.twsstock.app.ui.components.PasteImportDialog
import com.twsstock.app.ui.components.SellHoldingDialog
import com.twsstock.app.ui.components.SettingsDialog
import com.twsstock.app.ui.components.SummaryStrategyPage
import com.twsstock.app.ui.components.TotalCapitalDialog
import com.twsstock.app.ui.components.TradeEditorDialog
import com.twsstock.app.ui.components.TrashRecoveryDialog
import com.twsstock.app.ui.theme.LocalStockPalette
import com.twsstock.app.ui.theme.TwsStockTheme
import java.time.LocalDate

class MainActivity : ComponentActivity() {
    private val viewModel: StockViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            val state by viewModel.uiState.collectAsState()
            TwsStockTheme(
                palette = state.palette,
                fontScale = state.fontScale
            ) {
                ApplySystemBars(state.palette.background.toArgb(), state.palette.isDark)
                TwsStockAppRoot(viewModel = viewModel, state = state)
            }
        }
    }
}

@Composable
private fun ApplySystemBars(barColor: Int, isDark: Boolean) {
    val view = LocalView.current
    if (!view.isInEditMode) {
        SideEffect {
            val window = (view.context as? Activity)?.window ?: return@SideEffect
            @Suppress("DEPRECATION")
            window.statusBarColor = barColor
            @Suppress("DEPRECATION")
            window.navigationBarColor = barColor
            WindowCompat.getInsetsController(window, view).apply {
                isAppearanceLightStatusBars = !isDark
                isAppearanceLightNavigationBars = !isDark
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun TwsStockAppRoot(
    viewModel: StockViewModel,
    state: StockUiState
) {
    val palette = LocalStockPalette.current
    val context = LocalContext.current
    val snackbarHostState = remember { SnackbarHostState() }

    var selectedTab by remember { mutableIntStateOf(0) }
    var sellingGroup by remember { mutableStateOf<HoldingGroup?>(null) }
    var editingHolding by remember { mutableStateOf<HoldingRecord?>(null) }
    var editingTrade by remember { mutableStateOf<TradeRecord?>(null) }
    var showAddTradeDialog by remember { mutableStateOf(false) }
    var showCapitalDialog by remember { mutableStateOf(false) }
    var showTrashDialog by remember { mutableStateOf(false) }
    var showSettingsDialog by remember { mutableStateOf(false) }
    var showPasteImportDialog by remember { mutableStateOf(false) }

    // File launchers for Export & Import
    val exportXlsxLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet")
    ) { uri -> if (uri != null) viewModel.exportXlsxToUri(uri) }

    val exportJsonLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/json")
    ) { uri -> if (uri != null) viewModel.exportJsonToUri(uri) }

    val exportCsvLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("text/csv")
    ) { uri -> if (uri != null) viewModel.exportCsvToUri(uri) }

    val importFileLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri -> if (uri != null) viewModel.importFromUri(uri) }

    // Snackbar with instant Undo action
    LaunchedEffect(state.snackbarMessage, state.pendingUndo) {
        val msg = state.snackbarMessage ?: return@LaunchedEffect
        val hasUndo = state.pendingUndo != null
        val res = snackbarHostState.showSnackbar(
            message = msg,
            actionLabel = if (hasUndo) "復原" else null,
            duration = if (hasUndo) SnackbarDuration.Long else SnackbarDuration.Short
        )
        if (res == SnackbarResult.ActionPerformed && hasUndo) {
            viewModel.executePendingUndo()
        } else {
            viewModel.consumeSnackbar()
        }
    }

    val tabTitles = listOf("持股總覽", "已實現損益", "摘要與戰法")

    Scaffold(
        containerColor = palette.background,
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = palette.background,
                    titleContentColor = palette.textPrimary
                ),
                title = {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            text = "台股智策",
                            style = MaterialTheme.typography.headlineSmall,
                            fontWeight = FontWeight.ExtraBold,
                            color = palette.textPrimary
                        )
                        Spacer(Modifier.width(8.dp))
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = palette.accentSoft
                        ) {
                            Text(
                                text = tabTitles[selectedTab],
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                                style = MaterialTheme.typography.labelMedium,
                                color = palette.accentGold,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                },
                actions = {
                    IconButton(onClick = { showTrashDialog = true }) {
                        BadgedBox(
                            badge = {
                                if (state.trashCount > 0) {
                                    Badge(
                                        containerColor = palette.upColor,
                                        contentColor = androidx.compose.ui.graphics.Color.White
                                    ) {
                                        Text("${state.trashCount}")
                                    }
                                }
                            }
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.RestoreFromTrash,
                                contentDescription = "回收桶與回復",
                                tint = if (state.trashCount > 0) palette.accentGold else palette.textSecondary,
                                modifier = Modifier.size(25.dp)
                            )
                        }
                    }
                    IconButton(onClick = { showSettingsDialog = true }) {
                        Icon(
                            imageVector = Icons.Rounded.Settings,
                            contentDescription = "設定與匯入匯出",
                            tint = palette.textPrimary,
                            modifier = Modifier.size(25.dp)
                        )
                    }
                }
            )
        },
        bottomBar = {
            NavigationBar(
                containerColor = palette.navBarBg,
                tonalElevation = 4.dp
            ) {
                NavigationBarItem(
                    selected = selectedTab == 0,
                    onClick = { selectedTab = 0 },
                    icon = { Icon(Icons.Rounded.AccountBalanceWallet, contentDescription = "持股", modifier = Modifier.size(24.dp)) },
                    label = { Text("持股", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold) },
                    colors = NavigationBarItemDefaults.colors(
                        selectedIconColor = palette.primary,
                        selectedTextColor = palette.primary,
                        indicatorColor = palette.accentSoft,
                        unselectedIconColor = palette.textSecondary,
                        unselectedTextColor = palette.textSecondary
                    )
                )
                NavigationBarItem(
                    selected = selectedTab == 1,
                    onClick = { selectedTab = 1 },
                    icon = { Icon(Icons.Rounded.ReceiptLong, contentDescription = "損益", modifier = Modifier.size(24.dp)) },
                    label = { Text("損益", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold) },
                    colors = NavigationBarItemDefaults.colors(
                        selectedIconColor = palette.primary,
                        selectedTextColor = palette.primary,
                        indicatorColor = palette.accentSoft,
                        unselectedIconColor = palette.textSecondary,
                        unselectedTextColor = palette.textSecondary
                    )
                )
                NavigationBarItem(
                    selected = selectedTab == 2,
                    onClick = { selectedTab = 2 },
                    icon = { Icon(Icons.Rounded.AutoStories, contentDescription = "摘要戰法", modifier = Modifier.size(24.dp)) },
                    label = { Text("摘要戰法", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold) },
                    colors = NavigationBarItemDefaults.colors(
                        selectedIconColor = palette.primary,
                        selectedTextColor = palette.primary,
                        indicatorColor = palette.accentSoft,
                        unselectedIconColor = palette.textSecondary,
                        unselectedTextColor = palette.textSecondary
                    )
                )
            }
        },
        snackbarHost = {
            SnackbarHost(hostState = snackbarHostState) { data ->
                Snackbar(
                    snackbarData = data,
                    containerColor = palette.heroStart,
                    contentColor = palette.heroText,
                    actionColor = palette.accentGold,
                    shape = RoundedCornerShape(12.dp)
                )
            }
        }
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(palette.background)
                .padding(innerPadding)
        ) {
            when (selectedTab) {
                0 -> HoldingsPage(
                    state = state,
                    onRefreshAll = { viewModel.refreshAllQuotes(silent = false) },
                    onEditCapitalClick = { showCapitalDialog = true },
                    onSearchQueryChange = viewModel::updateSearchQuery,
                    onSearchSubmit = { viewModel.searchStock() },
                    onAddHoldingFromQuote = viewModel::addHoldingFromQuote,
                    onSellGroupClick = { sellingGroup = it },
                    onEditLotClick = { editingHolding = it },
                    onDeleteLotClick = viewModel::softDeleteHolding,
                    onDeleteGroupClick = viewModel::softDeleteHoldingGroup
                )
                1 -> HistoryPage(
                    state = state,
                    onSelectRange = viewModel::selectRangeFilter,
                    onAddManualTradeClick = { showAddTradeDialog = true },
                    onEditTradeClick = { editingTrade = it },
                    onDeleteTradeClick = viewModel::softDeleteTrade,
                    onOpenTrashClick = { showTrashDialog = true }
                )
                2 -> SummaryStrategyPage(
                    state = state,
                    onIncludeNotesChange = viewModel::setIncludeNotesInCopy,
                    onCopySummary = { text ->
                        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                        cm.setPrimaryClip(ClipData.newPlainText("台股持股摘要", text))
                        viewModel.showMessage("已複製持股摘要到剪貼簿")
                    },
                    onShareSummary = { text ->
                        val shareIntent = Intent(Intent.ACTION_SEND).apply {
                            type = "text/plain"
                            putExtra(Intent.EXTRA_SUBJECT, "台股持股狀況摘要")
                            putExtra(Intent.EXTRA_TEXT, text)
                        }
                        context.startActivity(Intent.createChooser(shareIntent, "分享交易摘要"))
                    },
                    onNotesChange = viewModel::updateStrategyNotes,
                    onRestorePreviousNotes = viewModel::restorePreviousStrategyNotes
                )
            }
        }
    }

    // ==================== DIALOGS ====================

    sellingGroup?.let { g ->
        SellHoldingDialog(
            group = g,
            onDismiss = { sellingGroup = null },
            onConfirmSell = { shares, sellPrice, date, note ->
                viewModel.executeSellFifo(g, shares, sellPrice, date, note)
            }
        )
    }

    editingHolding?.let { h ->
        EditHoldingDialog(
            holding = h,
            onDismiss = { editingHolding = null },
            onConfirm = { shares, cost, buyDate -> viewModel.updateHolding(h, shares, cost, buyDate) }
        )
    }

    if (showAddTradeDialog) {
        TradeEditorDialog(
            existing = null,
            onDismiss = { showAddTradeDialog = false },
            onSave = { date, code, name, shares, cost, sellPrice, note ->
                viewModel.addManualTrade(date, code, name, shares, cost, sellPrice, note)
            }
        )
    }

    editingTrade?.let { t ->
        TradeEditorDialog(
            existing = t,
            onDismiss = { editingTrade = null },
            onSave = { date, code, name, shares, cost, sellPrice, note ->
                viewModel.updateTrade(t, date, code, name, shares, cost, sellPrice, note)
            }
        )
    }

    if (showCapitalDialog) {
        TotalCapitalDialog(
            currentCapital = state.totalCapital,
            onDismiss = { showCapitalDialog = false },
            onConfirm = viewModel::updateTotalCapital
        )
    }

    if (showTrashDialog) {
        TrashRecoveryDialog(
            state = state,
            onDismiss = { showTrashDialog = false },
            onRestoreHolding = viewModel::restoreHoldingFromTrash,
            onRestoreTrade = viewModel::restoreTradeFromTrash,
            onRestoreAll = viewModel::restoreAllTrash,
            onPurgeHolding = viewModel::purgeHoldingForever,
            onPurgeTrade = viewModel::purgeTradeForever,
            onEmptyTrash = viewModel::emptyTrash
        )
    }

    if (showSettingsDialog) {
        val today = LocalDate.now().toString()
        SettingsDialog(
            state = state,
            onDismiss = { showSettingsDialog = false },
            onSelectTheme = viewModel::setTheme,
            onSelectFontScale = viewModel::setFontScale,
            onSelectAutoRefresh = viewModel::setAutoRefresh,
            onExportXlsx = { exportXlsxLauncher.launch("台股智策備份_$today.xlsx") },
            onExportJson = { exportJsonLauncher.launch("台股智策備份_$today.json") },
            onExportCsv = { exportCsvLauncher.launch("台股交易紀錄_$today.csv") },
            onImportFile = { importFileLauncher.launch(arrayOf("*/*")) },
            onOpenPasteImport = { showPasteImportDialog = true },
            onOpenTrash = { showTrashDialog = true }
        )
    }

    if (showPasteImportDialog) {
        PasteImportDialog(
            onDismiss = { showPasteImportDialog = false },
            onImportText = viewModel::importFromPastedText
        )
    }

    state.lastImportResult?.let { result ->
        ImportResultDialog(
            result = result,
            onDismiss = viewModel::dismissImportResult
        )
    }
}
