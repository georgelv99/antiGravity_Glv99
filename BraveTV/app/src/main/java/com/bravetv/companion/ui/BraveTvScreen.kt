package com.bravetv.companion.ui

import android.content.Intent
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Gamepad
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.Launch
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.bravetv.companion.BuildConfig
import com.bravetv.companion.data.ControlMode
import com.bravetv.companion.data.CursorSize
import com.bravetv.companion.data.CursorSpeed
import java.util.Locale

@Composable
fun BraveTvScreen(
    viewModel: BraveTvViewModel,
    onLaunchIntent: (Intent) -> Unit
) {
    val state by viewModel.uiState.collectAsState()

    Row(
        modifier = Modifier
            .fillMaxSize()
            .background(TvPalette.Background)
            .padding(24.dp),
        horizontalArrangement = Arrangement.spacedBy(24.dp)
    ) {
        // Left TV Navigation Rail
        TvSidebar(
            state = state,
            onSelectTab = viewModel::selectTab
        )

        // Right Main Content Pane
        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxHeight()
                .verticalScroll(rememberScrollState())
        ) {
            when (state.selectedTab) {
                TvTab.HOME -> HomeAndUpdaterTab(
                    state = state,
                    viewModel = viewModel,
                    onLaunchIntent = onLaunchIntent
                )

                TvTab.REMOTE -> RemoteSettingsTab(
                    state = state,
                    viewModel = viewModel
                )

                TvTab.SETUP -> SetupWizardTab(
                    state = state,
                    viewModel = viewModel,
                    onLaunchIntent = onLaunchIntent
                )

                TvTab.BOOKMARKS -> BookmarksTab(
                    state = state,
                    viewModel = viewModel
                )
            }
        }
    }
}

@Composable
private fun TvSidebar(
    state: BraveTvUiState,
    onSelectTab: (TvTab) -> Unit
) {
    Surface(
        modifier = Modifier
            .width(230.dp)
            .fillMaxHeight(),
        shape = RoundedCornerShape(20.dp),
        color = TvPalette.Surface,
        border = BorderStroke(1.dp, TvPalette.SubtleBorder)
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            // Brand Header
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier.padding(bottom = 12.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(44.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(TvPalette.BraveOrange),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Default.Language,
                        contentDescription = null,
                        tint = Color.White,
                        modifier = Modifier.size(26.dp)
                    )
                }
                Column {
                    Text(
                        text = "Brave TV",
                        color = TvPalette.TextPrimary,
                        fontSize = 20.sp,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = "v${BuildConfig.VERSION_NAME}",
                        color = TvPalette.TextSecondary,
                        fontSize = 12.sp
                    )
                }
            }

            NavItem(
                icon = Icons.Default.Home,
                label = TvTab.HOME.title,
                badge = if (state.hasUpdate) "有更新" else null,
                selected = state.selectedTab == TvTab.HOME,
                onClick = { onSelectTab(TvTab.HOME) }
            )
            NavItem(
                icon = Icons.Default.Gamepad,
                label = TvTab.REMOTE.title,
                badge = null,
                selected = state.selectedTab == TvTab.REMOTE,
                onClick = { onSelectTab(TvTab.REMOTE) }
            )
            NavItem(
                icon = Icons.Default.Security,
                label = TvTab.SETUP.title,
                badge = if (!state.accessibilityEnabled || !state.installPermissionGranted) "待設定" else null,
                selected = state.selectedTab == TvTab.SETUP,
                onClick = { onSelectTab(TvTab.SETUP) }
            )
            NavItem(
                icon = Icons.Default.Bookmark,
                label = TvTab.BOOKMARKS.title,
                badge = null,
                selected = state.selectedTab == TvTab.BOOKMARKS,
                onClick = { onSelectTab(TvTab.BOOKMARKS) }
            )

            Spacer(modifier = Modifier.weight(1f))

            // Compact live status footer
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(TvPalette.Background, RoundedCornerShape(12.dp))
                    .padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                StatusDotRow(
                    label = "遙控游標服務",
                    ok = state.accessibilityEnabled
                )
                StatusDotRow(
                    label = "APK 一鍵更新權限",
                    ok = state.installPermissionGranted
                )
                Text(
                    text = "系統架構：${state.deviceAbis.firstOrNull() ?: "未知"}",
                    color = TvPalette.TextSecondary,
                    fontSize = 11.sp
                )
            }
        }
    }
}

@Composable
private fun NavItem(
    icon: ImageVector,
    label: String,
    badge: String?,
    selected: Boolean,
    onClick: () -> Unit
) {
    TvFocusableButton(
        onClick = onClick,
        modifier = Modifier.fillMaxWidth(),
        primary = selected,
        containerColor = if (selected) TvPalette.BraveOrange else TvPalette.Background
    ) {
        Icon(icon, contentDescription = null, modifier = Modifier.size(20.dp))
        Text(
            text = label,
            fontSize = 15.sp,
            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
            modifier = Modifier.weight(1f)
        )
        if (badge != null) {
            Box(
                modifier = Modifier
                    .background(
                        if (selected) Color.White.copy(alpha = 0.25f) else TvPalette.WarningAmber.copy(alpha = 0.25f),
                        RoundedCornerShape(8.dp)
                    )
                    .padding(horizontal = 6.dp, vertical = 2.dp)
            ) {
                Text(
                    text = badge,
                    color = if (selected) Color.White else TvPalette.WarningAmber,
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Bold
                )
            }
        }
    }
}

@Composable
private fun StatusDotRow(label: String, ok: Boolean) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Box(
            modifier = Modifier
                .size(8.dp)
                .clip(CircleShape)
                .background(if (ok) TvPalette.SuccessGreen else TvPalette.WarningAmber)
        )
        Text(
            text = label,
            color = TvPalette.TextSecondary,
            fontSize = 12.sp
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun HomeAndUpdaterTab(
    state: BraveTvUiState,
    viewModel: BraveTvViewModel,
    onLaunchIntent: (Intent) -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(20.dp)) {
        // Hero Card: Brave Status + One-Click Launch & Update
        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(20.dp),
            color = TvPalette.Surface,
            border = BorderStroke(1.dp, TvPalette.SubtleBorder)
        ) {
            Column(
                modifier = Modifier.padding(24.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(
                            text = "Brave 官方瀏覽器 · TV 遙控中心",
                            color = TvPalette.TextPrimary,
                            fontSize = 24.sp,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = "完整保留 Brave Shields 廣告阻擋與官方原版簽章，支援 TV 一鍵原地更新",
                            color = TvPalette.TextSecondary,
                            fontSize = 14.sp
                        )
                    }

                    val pillText = when {
                        !state.installedBrave.isInstalled -> "尚未安裝 Brave"
                        state.hasUpdate -> "有新版本可更新"
                        else -> "已是最新版本"
                    }
                    val pillColor = when {
                        !state.installedBrave.isInstalled -> TvPalette.WarningAmber
                        state.hasUpdate -> TvPalette.BraveOrange
                        else -> TvPalette.SuccessGreen
                    }
                    StatusPill(text = pillText, color = pillColor)
                }

                // Version & ABI telemetry strip
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(TvPalette.Background, RoundedCornerShape(14.dp))
                        .padding(16.dp),
                    horizontalArrangement = Arrangement.spacedBy(24.dp)
                ) {
                    MetricBlock(
                        label = "目前安裝版本",
                        value = state.installedBrave.coreVersion?.let { "v$it" } ?: "未安裝",
                        modifier = Modifier.weight(1f)
                    )
                    MetricBlock(
                        label = "GitHub 最新正式版",
                        value = state.latestRelease?.tagName ?: if (state.isCheckingUpdate) "檢查中..." else "尚未取得",
                        modifier = Modifier.weight(1f)
                    )
                    MetricBlock(
                        label = "自動對應 APK（${state.deviceAbis.firstOrNull() ?: "-"}）",
                        value = state.latestRelease?.selectedAsset?.name ?: "自動偵測",
                        modifier = Modifier.weight(1.3f)
                    )
                }

                // Status / Error Banner
                state.errorMessage?.let { err ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(TvPalette.ErrorRed.copy(alpha = 0.16f), RoundedCornerShape(12.dp))
                            .padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Icon(Icons.Default.Warning, contentDescription = null, tint = TvPalette.ErrorRed)
                        Text(text = err, color = TvPalette.TextPrimary, fontSize = 13.sp)
                    }
                } ?: state.statusMessage?.let { msg ->
                    Text(
                        text = msg,
                        color = TvPalette.TextSecondary,
                        fontSize = 13.sp
                    )
                }

                // Live Download Progress Bar
                if (state.isDownloading) {
                    val p = state.downloadProgress
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        LinearProgressIndicator(
                            progress = { (p?.percent ?: 0) / 100f },
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(10.dp)
                                .clip(RoundedCornerShape(5.dp)),
                            color = TvPalette.BraveOrange,
                            trackColor = TvPalette.Background
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            val sizeText = if (p != null && p.totalBytes > 0) {
                                "${formatMb(p.downloadedBytes)} / ${formatMb(p.totalBytes)}"
                            } else {
                                "準備下載..."
                            }
                            Text(
                                text = "下載進度：${p?.percent ?: 0}%（$sizeText）",
                                color = TvPalette.TextPrimary,
                                fontSize = 13.sp,
                                fontWeight = FontWeight.Medium
                            )
                            Text(
                                text = "下載完成將自動啟動安裝程式",
                                color = TvPalette.TextSecondary,
                                fontSize = 12.sp
                            )
                        }
                    }
                }

                // Primary Action Row
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    if (state.installedBrave.isInstalled) {
                        TvFocusableButton(
                            onClick = { viewModel.launchBrave() },
                            primary = true
                        ) {
                            Icon(Icons.Default.Launch, contentDescription = null)
                            Text("啟動 Brave 瀏覽器", fontSize = 16.sp, fontWeight = FontWeight.Bold)
                        }
                    }

                    if (state.isDownloading) {
                        TvFocusableButton(
                            onClick = { viewModel.cancelDownload() },
                            containerColor = TvPalette.ErrorRed.copy(alpha = 0.85f)
                        ) {
                            Icon(Icons.Default.Close, contentDescription = null)
                            Text("取消下載", fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                        }
                    } else {
                        val updateLabel = when {
                            !state.installedBrave.isInstalled -> "一鍵安裝官方 Brave"
                            state.hasUpdate -> "一鍵更新至 ${state.latestRelease?.tagName ?: "新版"}"
                            else -> "重新下載／覆蓋安裝官方版"
                        }
                        TvFocusableButton(
                            onClick = {
                                viewModel.startDownloadAndInstall(
                                    onReadyToInstall = onLaunchIntent,
                                    onNeedInstallPermission = { viewModel.selectTab(TvTab.SETUP) }
                                )
                            },
                            primary = !state.installedBrave.isInstalled || state.hasUpdate
                        ) {
                            Icon(Icons.Default.Download, contentDescription = null)
                            Text(updateLabel, fontSize = 16.sp, fontWeight = FontWeight.Bold)
                        }
                    }

                    TvFocusableButton(
                        onClick = { viewModel.checkForUpdates() },
                        enabled = !state.isCheckingUpdate && !state.isDownloading
                    ) {
                        if (state.isCheckingUpdate) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(18.dp),
                                color = Color.White,
                                strokeWidth = 2.dp
                            )
                        } else {
                            Icon(Icons.Default.Refresh, contentDescription = null)
                        }
                        Text("檢查更新", fontSize = 15.sp)
                    }
                }
            }
        }

        // Reminder banner if Accessibility Service is not yet turned on
        if (!state.accessibilityEnabled) {
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(16.dp),
                color = TvPalette.WarningAmber.copy(alpha = 0.14f),
                border = BorderStroke(1.dp, TvPalette.WarningAmber.copy(alpha = 0.6f))
            ) {
                Row(
                    modifier = Modifier.padding(18.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(16.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.Warning,
                        contentDescription = null,
                        tint = TvPalette.WarningAmber,
                        modifier = Modifier.size(28.dp)
                    )
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "尚未開啟「Brave TV 遙控游標服務」",
                            color = TvPalette.TextPrimary,
                            fontSize = 16.sp,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = "開啟無障礙權限後，在 Brave 內就能用遙控器方向鍵控制虛擬滑鼠、自動捲動與長按 OK 開快捷列。",
                            color = TvPalette.TextSecondary,
                            fontSize = 13.sp
                        )
                    }
                    TvFocusableButton(
                        onClick = { viewModel.selectTab(TvTab.SETUP) },
                        primary = true
                    ) {
                        Text("前往開啟", fontWeight = FontWeight.Bold)
                    }
                }
            }
        }

        // Quick Launch Bookmarks Section
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(
                text = "TV 快速書籤（點選直接以 Brave 開啟）",
                color = TvPalette.TextPrimary,
                fontSize = 18.sp,
                fontWeight = FontWeight.Bold
            )
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                state.bookmarks.forEach { bm ->
                    TvFocusableCard(
                        onClick = { viewModel.launchBrave(bm.url) },
                        modifier = Modifier.width(220.dp)
                    ) {
                        Column(
                            modifier = Modifier.padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Text(
                                text = bm.title,
                                color = TvPalette.TextPrimary,
                                fontSize = 15.sp,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = bm.url.removePrefix("https://").removePrefix("http://"),
                                color = TvPalette.TextSecondary,
                                fontSize = 12.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun MetricBlock(label: String, value: String, modifier: Modifier = Modifier) {
    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(text = label, color = TvPalette.TextSecondary, fontSize = 12.sp)
        Text(
            text = value,
            color = TvPalette.TextPrimary,
            fontSize = 15.sp,
            fontWeight = FontWeight.Bold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun RemoteSettingsTab(
    state: BraveTvUiState,
    viewModel: BraveTvViewModel
) {
    val s = state.settings
    Column(verticalArrangement = Arrangement.spacedBy(18.dp)) {
        Text(
            text = "遙控器與虛擬游標設定",
            color = TvPalette.TextPrimary,
            fontSize = 24.sp,
            fontWeight = FontWeight.Bold
        )

        // Speed
        SettingSection("游標移動速度") {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                CursorSpeed.entries.forEach { speed ->
                    TvFocusableButton(
                        onClick = { viewModel.setCursorSpeed(speed) },
                        primary = s.cursorSpeed == speed
                    ) {
                        Text(speed.label)
                    }
                }
            }
        }

        // Size
        SettingSection("游標顯示大小") {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                CursorSize.entries.forEach { size ->
                    TvFocusableButton(
                        onClick = { viewModel.setCursorSize(size) },
                        primary = s.cursorSize == size
                    ) {
                        Text(size.label)
                    }
                }
            }
        }

        // Default Mode
        SettingSection("進入 Brave 時預設操作模式") {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                ControlMode.entries.forEach { mode ->
                    TvFocusableButton(
                        onClick = { viewModel.setDefaultControlMode(mode) },
                        primary = s.defaultControlMode == mode
                    ) {
                        Text(mode.label)
                    }
                }
            }
        }

        // Auto Hide
        SettingSection("閒置自動隱藏游標（看影片時自動消失）") {
            val options = listOf(3 to "3 秒", 5 to "5 秒（推薦）", 10 to "10 秒", 0 to "永不隱藏")
            FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                options.forEach { (sec, label) ->
                    TvFocusableButton(
                        onClick = { viewModel.setAutoHideSeconds(sec) },
                        primary = s.autoHideSeconds == sec
                    ) {
                        Text(label)
                    }
                }
            }
        }

        // Toggles
        SettingSection("進階手勢與快捷列") {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                TvFocusableButton(
                    onClick = { viewModel.toggleEdgeAutoScroll() },
                    primary = s.edgeAutoScroll
                ) {
                    Text("螢幕邊緣自動捲動：${if (s.edgeAutoScroll) "開啟" else "關閉"}")
                }
                TvFocusableButton(
                    onClick = { viewModel.toggleLongPressToolbar() },
                    primary = s.longPressOkOpensToolbar
                ) {
                    Text("長按 OK 開啟快捷列：${if (s.longPressOkOpensToolbar) "開啟" else "關閉"}")
                }
            }
        }

        // Remote Key Cheat Sheet
        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(16.dp),
            color = TvPalette.Surface,
            border = BorderStroke(1.dp, TvPalette.SubtleBorder)
        ) {
            Column(
                modifier = Modifier.padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    text = "Google TV Streamer 實體遙控器操作速查表（在 Brave 畫面內）",
                    color = TvPalette.BraveOrange,
                    fontSize = 16.sp,
                    fontWeight = FontWeight.Bold
                )
                KeyHintLine("方向鍵（游標模式）", "自由移動游標（瞄準按鈕亮橘框＋綠邊）；推到最頂／最底自動捲動網頁")
                KeyHintLine("方向鍵（跳格捲動模式）", "像原生電視 App 在按鈕／影片／Tab 間直接跳格選取，到底自動捲動網頁")
                KeyHintLine("OK 鍵（短按）", "兩種模式都能直接點擊目前鎖定的按鈕、搜尋框、YouTube 首頁／Shorts 或影片")
                KeyHintLine("OK 鍵（長按 0.5 秒）", "開啟底部「Brave TV 快捷列」（網址列、分頁、重整、切跳格／原生／游標、檢查更新）")
                KeyHintLine("返回鍵（短按／長按）", "短按返回上一頁或關閉快捷列；長按 0.6 秒強制回 Brave TV 主頁")
                KeyHintLine("開啟螢幕鍵盤輸入文字時", "自動暫停游標攔截，讓你直接用方向鍵打字，關閉鍵盤自動恢復")
            }
        }
    }
}

@Composable
private fun SettingSection(title: String, content: @Composable () -> Unit) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        color = TvPalette.Surface,
        border = BorderStroke(1.dp, TvPalette.SubtleBorder)
    ) {
        Column(
            modifier = Modifier.padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(
                text = title,
                color = TvPalette.TextPrimary,
                fontSize = 16.sp,
                fontWeight = FontWeight.SemiBold
            )
            content()
        }
    }
}

@Composable
private fun KeyHintLine(keyName: String, desc: String) {
    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(
            text = keyName,
            color = TvPalette.TextPrimary,
            fontSize = 13.sp,
            fontWeight = FontWeight.Bold,
            modifier = Modifier.width(210.dp)
        )
        Text(
            text = desc,
            color = TvPalette.TextSecondary,
            fontSize = 13.sp,
            modifier = Modifier.weight(1f)
        )
    }
}

@Composable
private fun SetupWizardTab(
    state: BraveTvUiState,
    viewModel: BraveTvViewModel,
    onLaunchIntent: (Intent) -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(18.dp)) {
        Text(
            text = "Google TV Streamer 權限與首次設定",
            color = TvPalette.TextPrimary,
            fontSize = 24.sp,
            fontWeight = FontWeight.Bold
        )

        // Step 1: Accessibility Service
        PermissionCard(
            stepTitle = "步驟 1：開啟「Brave TV 遙控游標服務」（無障礙權限）",
            description = "讓遙控器方向鍵在 Brave 瀏覽器中化身滑鼠游標與快捷列，不需額外懸浮視窗權限。",
            granted = state.accessibilityEnabled,
            primaryButtonText = "開啟系統無障礙設定",
            onPrimaryClick = { onLaunchIntent(viewModel.createAccessibilitySettingsIntent()) },
            secondaryButtonText = "開啟 App 資訊頁（Android 14 解除受限設定）",
            onSecondaryClick = { onLaunchIntent(viewModel.createAppDetailsIntent()) }
        )

        // Step 2: Unknown Sources Install Permission
        PermissionCard(
            stepTitle = "步驟 2：允許「安裝未知應用程式」（一鍵更新 Brave 必備）",
            description = "允許 Brave TV 下載官方 GitHub Releases 的 Brave APK 後直接喚起安裝程式進行原地無損更新。",
            granted = state.installPermissionGranted,
            primaryButtonText = "開啟安裝未知來源設定",
            onPrimaryClick = { onLaunchIntent(viewModel.createInstallPermissionIntent()) }
        )

        // Google TV Streamer Android 14 Restricted Settings Tip
        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(16.dp),
            color = TvPalette.Surface,
            border = BorderStroke(1.dp, TvPalette.SubtleBorder)
        ) {
            Column(
                modifier = Modifier.padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    text = "💡 Google TV Streamer（Android TV 14）特別提示",
                    color = TvPalette.BraveOrange,
                    fontSize = 16.sp,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = "1. 若點擊無障礙開關「立刻自動彈回關閉」，通常是 Android TV 14 針對側載 APK 的「受限設定」保護（部分 TV 系統會隱藏允許按鈕）：\n" +
                        "   • 方法 A（先試試看）：按上方「開啟 App 資訊頁」→ 往下看是否有「允許受限設定」，有的話先允許再回無障礙開啟。\n" +
                        "   • 方法 B（最穩！用 ADB 解除受限設定並直接啟用，可用電腦或手機 App「atvTools」執行）：\n" +
                        "     adb shell appops set com.bravetv.companion ACCESS_RESTRICTED_SETTINGS allow\n" +
                        "     adb shell settings put secure enabled_accessibility_services com.bravetv.companion/com.bravetv.companion.remote.BraveRemoteService\n" +
                        "     adb shell settings put secure accessibility_enabled 1\n" +
                        "   • 方法 C（Google TV Streamer 系統語系 Bug）：若開關仍閃退，可先暫時將系統語言切到 English (United States) 開啟無障礙後，再切回繁體中文。",
                    color = TvPalette.TextSecondary,
                    fontSize = 13.sp,
                    lineHeight = 20.sp
                )
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun PermissionCard(
    stepTitle: String,
    description: String,
    granted: Boolean,
    primaryButtonText: String,
    onPrimaryClick: () -> Unit,
    secondaryButtonText: String? = null,
    onSecondaryClick: (() -> Unit)? = null
) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        color = TvPalette.Surface,
        border = BorderStroke(
            1.dp,
            if (granted) TvPalette.SuccessGreen.copy(alpha = 0.6f) else TvPalette.SubtleBorder
        )
    ) {
        Column(
            modifier = Modifier.padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    text = stepTitle,
                    color = TvPalette.TextPrimary,
                    fontSize = 17.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.weight(1f)
                )
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Icon(
                        imageVector = if (granted) Icons.Default.CheckCircle else Icons.Default.Warning,
                        contentDescription = null,
                        tint = if (granted) TvPalette.SuccessGreen else TvPalette.WarningAmber,
                        modifier = Modifier.size(18.dp)
                    )
                    Text(
                        text = if (granted) "已啟用" else "尚未啟用",
                        color = if (granted) TvPalette.SuccessGreen else TvPalette.WarningAmber,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
            Text(text = description, color = TvPalette.TextSecondary, fontSize = 13.sp)
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                TvFocusableButton(onClick = onPrimaryClick, primary = !granted) {
                    Icon(Icons.Default.Settings, contentDescription = null, modifier = Modifier.size(18.dp))
                    Text(primaryButtonText, fontWeight = FontWeight.SemiBold)
                }
                if (secondaryButtonText != null && onSecondaryClick != null) {
                    TvFocusableButton(onClick = onSecondaryClick) {
                        Text(secondaryButtonText)
                    }
                }
            }
        }
    }
}

@Composable
private fun BookmarksTab(
    state: BraveTvUiState,
    viewModel: BraveTvViewModel
) {
    var titleInput by remember { mutableStateOf("") }
    var urlInput by remember { mutableStateOf("") }

    Column(verticalArrangement = Arrangement.spacedBy(18.dp)) {
        Text(
            text = "管理 TV 快速書籤",
            color = TvPalette.TextPrimary,
            fontSize = 24.sp,
            fontWeight = FontWeight.Bold
        )

        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(16.dp),
            color = TvPalette.Surface,
            border = BorderStroke(1.dp, TvPalette.SubtleBorder)
        ) {
            Column(
                modifier = Modifier.padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text(
                    text = "新增常用網站（省去在電視上重複輸入網址）",
                    color = TvPalette.TextPrimary,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.SemiBold
                )
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    OutlinedTextField(
                        value = titleInput,
                        onValueChange = { titleInput = it },
                        label = { Text("網站名稱（如：巴哈姆特動畫瘋）") },
                        singleLine = true,
                        modifier = Modifier.weight(1f),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = TvPalette.BraveOrange,
                            unfocusedBorderColor = TvPalette.SubtleBorder,
                            focusedTextColor = TvPalette.TextPrimary,
                            unfocusedTextColor = TvPalette.TextPrimary,
                            focusedLabelColor = TvPalette.BraveOrange,
                            unfocusedLabelColor = TvPalette.TextSecondary
                        )
                    )
                    OutlinedTextField(
                        value = urlInput,
                        onValueChange = { urlInput = it },
                        label = { Text("網址（如：ani.gamer.com.tw）") },
                        singleLine = true,
                        modifier = Modifier.weight(1.3f),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = TvPalette.BraveOrange,
                            unfocusedBorderColor = TvPalette.SubtleBorder,
                            focusedTextColor = TvPalette.TextPrimary,
                            unfocusedTextColor = TvPalette.TextPrimary,
                            focusedLabelColor = TvPalette.BraveOrange,
                            unfocusedLabelColor = TvPalette.TextSecondary
                        )
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    TvFocusableButton(
                        onClick = {
                            if (urlInput.isNotBlank()) {
                                viewModel.addBookmark(titleInput, urlInput)
                                titleInput = ""
                                urlInput = ""
                            }
                        },
                        primary = true
                    ) {
                        Icon(Icons.Default.Add, contentDescription = null)
                        Text("加入書籤", fontWeight = FontWeight.Bold)
                    }
                    TvFocusableButton(onClick = { viewModel.resetBookmarks() }) {
                        Text("重設為預設書籤")
                    }
                }
            }
        }

        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            state.bookmarks.forEach { bm ->
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(14.dp),
                    color = TvPalette.Surface,
                    border = BorderStroke(1.dp, TvPalette.SubtleBorder)
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = bm.title,
                                color = TvPalette.TextPrimary,
                                fontSize = 15.sp,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                text = bm.url,
                                color = TvPalette.TextSecondary,
                                fontSize = 12.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        TvFocusableButton(onClick = { viewModel.launchBrave(bm.url) }) {
                            Icon(Icons.Default.Launch, contentDescription = null, modifier = Modifier.size(18.dp))
                            Text("開啟")
                        }
                        TvFocusableButton(
                            onClick = { viewModel.removeBookmark(bm.id) },
                            containerColor = TvPalette.ErrorRed.copy(alpha = 0.25f)
                        ) {
                            Icon(Icons.Default.Delete, contentDescription = null, modifier = Modifier.size(18.dp))
                            Text("刪除")
                        }
                    }
                }
            }
        }
    }
}

private fun formatMb(bytes: Long): String {
    val mb = bytes / (1024.0 * 1024.0)
    return String.format(Locale.US, "%.1f MB", mb)
}
