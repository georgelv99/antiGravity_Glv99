package com.taipeiparking.app.ui

import android.content.Intent
import android.net.Uri
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.LocationOn
import androidx.compose.material.icons.filled.Navigation
import androidx.compose.material.icons.filled.NearMe
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.outlined.StarBorder
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.taipeiparking.app.model.City
import com.taipeiparking.app.model.ParkingLot
import com.taipeiparking.app.util.GeoUtils

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ParkingScreen(
    viewModel: ParkingViewModel,
    onRequestPermission: () -> Unit
) {
    val state by viewModel.uiState.collectAsState()
    val theme = state.selectedTheme
    val context = LocalContext.current
    var showThemePicker by remember { mutableStateOf(false) }

    val openNavigation: (ParkingLot) -> Unit = { lot ->
        val uri = Uri.parse("google.navigation:q=${lot.latitude},${lot.longitude}")
        val intent = Intent(Intent.ACTION_VIEW, uri).apply {
            setPackage("com.google.android.apps.maps")
        }
        if (intent.resolveActivity(context.packageManager) != null) {
            context.startActivity(intent)
        } else {
            val webUri = Uri.parse(
                "https://www.google.com/maps/search/?api=1&query=${lot.latitude},${lot.longitude}"
            )
            context.startActivity(Intent(Intent.ACTION_VIEW, webUri))
        }
    }

    Scaffold(
        containerColor = theme.appBg,
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = theme.topBarBg,
                    titleContentColor = theme.topBarText,
                    actionIconContentColor = theme.topBarText
                ),
                title = {
                    Column {
                        Text(
                            text = when (state.selectedTab) {
                                ParkingTab.NEARBY -> "雙北公有停車場空位"
                                ParkingTab.FAVORITES -> "常用停車場"
                                ParkingTab.SEARCH -> "搜尋停車場"
                            },
                            fontSize = 19.sp,
                            fontWeight = FontWeight.Bold,
                            color = theme.topBarText
                        )
                        val subtitle = when {
                            state.lastUpdated != null -> when (state.selectedTab) {
                                ParkingTab.NEARBY -> "由近到遠・最多20筆・更新 ${state.lastUpdated}"
                                ParkingTab.FAVORITES -> "已收藏 ${state.favoriteOrder.size} 處・可自訂順序・更新 ${state.lastUpdated}"
                                ParkingTab.SEARCH -> "雙北共 ${state.allLots.size} 處・更新 ${state.lastUpdated}"
                            }
                            else -> "臺北市・新北市即時剩餘車位"
                        }
                        Text(
                            text = subtitle,
                            fontSize = 12.sp,
                            color = theme.topBarSubText
                        )
                    }
                },
                actions = {
                    IconButton(onClick = { showThemePicker = !showThemePicker }) {
                        Icon(
                            imageVector = Icons.Default.Palette,
                            contentDescription = "切換配色",
                            tint = if (showThemePicker) theme.accentPrimary else theme.topBarText
                        )
                    }
                    IconButton(
                        onClick = { viewModel.refresh(context) },
                        enabled = !state.isLoading
                    ) {
                        Icon(
                            imageVector = Icons.Default.Refresh,
                            contentDescription = "重新整理",
                            tint = theme.topBarText
                        )
                    }
                }
            )
        },
        bottomBar = {
            // Order: Left = 附近車位, Middle = 常用, Right = 搜尋
            NavigationBar(
                containerColor = theme.topBarBg,
                tonalElevation = 0.dp
            ) {
                NavigationBarItem(
                    selected = state.selectedTab == ParkingTab.NEARBY,
                    onClick = { viewModel.selectTab(ParkingTab.NEARBY) },
                    icon = {
                        Icon(
                            imageVector = Icons.Default.NearMe,
                            contentDescription = "附近車位"
                        )
                    },
                    label = { Text("附近車位", fontSize = 12.sp) },
                    colors = NavigationBarItemDefaults.colors(
                        selectedIconColor = theme.topBarText,
                        selectedTextColor = theme.topBarText,
                        indicatorColor = theme.accentPrimary.copy(alpha = 0.28f),
                        unselectedIconColor = theme.topBarSubText,
                        unselectedTextColor = theme.topBarSubText
                    )
                )
                NavigationBarItem(
                    selected = state.selectedTab == ParkingTab.FAVORITES,
                    onClick = { viewModel.selectTab(ParkingTab.FAVORITES) },
                    icon = {
                        Icon(
                            imageVector = Icons.Default.Star,
                            contentDescription = "常用"
                        )
                    },
                    label = {
                        val favCount = state.favoriteOrder.size
                        Text(
                            text = if (favCount > 0) "常用 ($favCount)" else "常用",
                            fontSize = 12.sp
                        )
                    },
                    colors = NavigationBarItemDefaults.colors(
                        selectedIconColor = theme.favoriteActiveColor,
                        selectedTextColor = theme.topBarText,
                        indicatorColor = theme.accentPrimary.copy(alpha = 0.28f),
                        unselectedIconColor = theme.topBarSubText,
                        unselectedTextColor = theme.topBarSubText
                    )
                )
                NavigationBarItem(
                    selected = state.selectedTab == ParkingTab.SEARCH,
                    onClick = { viewModel.selectTab(ParkingTab.SEARCH) },
                    icon = {
                        Icon(
                            imageVector = Icons.Default.Search,
                            contentDescription = "搜尋"
                        )
                    },
                    label = { Text("搜尋", fontSize = 12.sp) },
                    colors = NavigationBarItemDefaults.colors(
                        selectedIconColor = theme.topBarText,
                        selectedTextColor = theme.topBarText,
                        indicatorColor = theme.accentPrimary.copy(alpha = 0.28f),
                        unselectedIconColor = theme.topBarSubText,
                        unselectedTextColor = theme.topBarSubText
                    )
                )
            }
        }
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
        ) {
            AnimatedVisibility(visible = showThemePicker) {
                ThemePickerBar(
                    currentTheme = theme,
                    onSelectTheme = { chosen ->
                        viewModel.selectTheme(chosen, context)
                    }
                )
            }

            ColorLegendBar(theme = theme)

            if ((state.isLoading && state.allLots.isNotEmpty()) || state.isHydratingSearch) {
                LinearProgressIndicator(
                    modifier = Modifier.fillMaxWidth(),
                    color = theme.accentPrimary,
                    trackColor = theme.topBarBg
                )
            }

            if (state.warnings.isNotEmpty()) {
                Surface(
                    color = theme.lowBg,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 4.dp),
                    shape = RoundedCornerShape(8.dp)
                ) {
                    Text(
                        text = state.warnings.joinToString("；"),
                        color = theme.cardTitleText,
                        fontSize = 12.sp,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                    )
                }
            }

            when (state.selectedTab) {
                ParkingTab.NEARBY -> NearbyTabContent(
                    state = state,
                    theme = theme,
                    onRequestPermission = onRequestPermission,
                    onRefresh = { viewModel.refresh(context) },
                    onToggleFavorite = { viewModel.toggleFavorite(it, context) },
                    onNavigate = openNavigation
                )

                ParkingTab.FAVORITES -> FavoritesTabContent(
                    state = state,
                    theme = theme,
                    onGoToSearch = { viewModel.selectTab(ParkingTab.SEARCH) },
                    onRefresh = { viewModel.refresh(context) },
                    onToggleFavorite = { viewModel.toggleFavorite(it, context) },
                    onMoveUp = { viewModel.moveFavoriteUp(it, context) },
                    onMoveDown = { viewModel.moveFavoriteDown(it, context) },
                    onNavigate = openNavigation
                )

                ParkingTab.SEARCH -> SearchTabContent(
                    state = state,
                    theme = theme,
                    onQueryChange = { viewModel.updateSearchQuery(it) },
                    onRefresh = { viewModel.refresh(context) },
                    onToggleFavorite = { viewModel.toggleFavorite(it, context) },
                    onNavigate = openNavigation
                )
            }
        }
    }
}

@Composable
private fun NearbyTabContent(
    state: ParkingUiState,
    theme: ParkingColorTheme,
    onRequestPermission: () -> Unit,
    onRefresh: () -> Unit,
    onToggleFavorite: (String) -> Unit,
    onNavigate: (ParkingLot) -> Unit
) {
    when {
        !state.hasLocationPermission -> {
            CenterMessage(
                theme = theme,
                message = state.locationError ?: "請授權定位權限以顯示您附近的停車場。",
                buttonText = "授權定位權限",
                onClick = onRequestPermission
            )
        }

        state.isLoading && state.nearbyLots.isEmpty() -> {
            LoadingPlaceholder(theme = theme, text = "正在定位並整合雙北即時車位...")
        }

        state.locationError != null && state.nearbyLots.isEmpty() -> {
            CenterMessage(
                theme = theme,
                message = state.locationError,
                buttonText = "重新定位",
                onClick = onRefresh
            )
        }

        state.errorMessage != null && state.nearbyLots.isEmpty() -> {
            CenterMessage(
                theme = theme,
                message = state.errorMessage,
                buttonText = "重新整理",
                onClick = onRefresh
            )
        }

        state.nearbyLots.isEmpty() -> {
            CenterMessage(
                theme = theme,
                message = "附近目前查無即時剩餘車位資料。",
                buttonText = "重新整理",
                onClick = onRefresh
            )
        }

        else -> {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                itemsIndexed(
                    items = state.nearbyLots,
                    key = { _, item -> item.id }
                ) { index, lot ->
                    ParkingLotCard(
                        rank = index + 1,
                        lot = lot,
                        isFavorite = lot.id in state.favoriteIds,
                        theme = theme,
                        onToggleFavorite = { onToggleFavorite(lot.id) },
                        onNavigateClick = { onNavigate(lot) }
                    )
                }
            }
        }
    }
}

@Composable
private fun FavoritesTabContent(
    state: ParkingUiState,
    theme: ParkingColorTheme,
    onGoToSearch: () -> Unit,
    onRefresh: () -> Unit,
    onToggleFavorite: (String) -> Unit,
    onMoveUp: (String) -> Unit,
    onMoveDown: (String) -> Unit,
    onNavigate: (ParkingLot) -> Unit
) {
    when {
        state.isLoading && state.allLots.isEmpty() -> {
            LoadingPlaceholder(theme = theme, text = "正在更新常用停車場即時車位...")
        }

        state.favoriteOrder.isEmpty() -> {
            CenterMessage(
                theme = theme,
                message = "尚未收藏任何常用停車場。\n\n您可以在「附近車位」或「搜尋」中點擊停車場卡片右上角的星號加入常用。",
                buttonText = "前往搜尋停車場",
                onClick = onGoToSearch
            )
        }

        state.favoriteLots.isEmpty() -> {
            CenterMessage(
                theme = theme,
                message = "尚未載入已收藏的停車場資料，請重新整理。",
                buttonText = "重新整理",
                onClick = onRefresh
            )
        }

        else -> {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                itemsIndexed(
                    items = state.favoriteLots,
                    key = { _, item -> item.id }
                ) { index, lot ->
                    val showReorder = state.favoriteLots.size > 1
                    ParkingLotCard(
                        modifier = Modifier.animateItem(),
                        rank = index + 1,
                        lot = lot,
                        isFavorite = true,
                        theme = theme,
                        showReorderControls = showReorder,
                        canMoveUp = index > 0,
                        canMoveDown = index < state.favoriteLots.lastIndex,
                        onMoveUp = { onMoveUp(lot.id) },
                        onMoveDown = { onMoveDown(lot.id) },
                        onToggleFavorite = { onToggleFavorite(lot.id) },
                        onNavigateClick = { onNavigate(lot) }
                    )
                }
            }
        }
    }
}

@Composable
private fun SearchTabContent(
    state: ParkingUiState,
    theme: ParkingColorTheme,
    onQueryChange: (String) -> Unit,
    onRefresh: () -> Unit,
    onToggleFavorite: (String) -> Unit,
    onNavigate: (ParkingLot) -> Unit
) {
    val quickKeywords = remember {
        listOf("台北車站", "大安森林", "信義", "板橋", "新店", "中和", "淡水")
    }

    Column(modifier = Modifier.fillMaxSize()) {
        OutlinedTextField(
            value = state.searchQuery,
            onValueChange = onQueryChange,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            singleLine = true,
            shape = RoundedCornerShape(12.dp),
            placeholder = {
                Text(
                    text = "輸入停車場名稱、區域或地址（例：板橋、大安）",
                    color = theme.topBarSubText,
                    fontSize = 13.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            },
            leadingIcon = {
                Icon(
                    imageVector = Icons.Default.Search,
                    contentDescription = "搜尋",
                    tint = theme.topBarSubText
                )
            },
            trailingIcon = {
                if (state.searchQuery.isNotEmpty()) {
                    IconButton(onClick = { onQueryChange("") }) {
                        Icon(
                            imageVector = Icons.Default.Close,
                            contentDescription = "清除",
                            tint = theme.topBarSubText
                        )
                    }
                }
            },
            colors = OutlinedTextFieldDefaults.colors(
                focusedTextColor = theme.topBarText,
                unfocusedTextColor = theme.topBarText,
                focusedContainerColor = theme.topBarBg,
                unfocusedContainerColor = theme.topBarBg,
                focusedBorderColor = theme.accentPrimary,
                unfocusedBorderColor = theme.topBarSubText.copy(alpha = 0.35f),
                cursorColor = theme.accentPrimary
            )
        )

        when {
            state.isLoading && state.allLots.isEmpty() -> {
                LoadingPlaceholder(theme = theme, text = "正在載入雙北所有停車場資料...")
            }

            state.allLots.isEmpty() -> {
                CenterMessage(
                    theme = theme,
                    message = state.errorMessage ?: "尚未載入雙北停車場資料。",
                    buttonText = "重新載入",
                    onClick = onRefresh
                )
            }

            state.searchQuery.isBlank() -> {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 6.dp)
                ) {
                    Text(
                        text = "快速搜尋範例（支援空白分隔多關鍵字）：",
                        color = theme.topBarSubText,
                        fontSize = 13.sp
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(quickKeywords) { kw ->
                            SuggestionChip(
                                onClick = { onQueryChange(kw) },
                                label = {
                                    Text(
                                        text = kw,
                                        color = theme.topBarText,
                                        fontSize = 13.sp
                                    )
                                },
                                colors = SuggestionChipDefaults.suggestionChipColors(
                                    containerColor = theme.topBarBg
                                ),
                                border = BorderStroke(1.dp, theme.accentPrimary.copy(alpha = 0.5f))
                            )
                        }
                    }
                    Spacer(modifier = Modifier.height(14.dp))
                    Text(
                        text = "提示：找到目標停車場後，點選右上角星號即可加入「常用」，並可在常用頁面自由調整先後順序。",
                        color = theme.topBarSubText,
                        fontSize = 13.sp,
                        lineHeight = 19.sp
                    )
                }
            }

            state.searchResults.isEmpty() -> {
                CenterMessage(
                    theme = theme,
                    message = "找不到符合「${state.searchQuery}」的停車場，請嘗試其他關鍵字。",
                    buttonText = "清除搜尋",
                    onClick = { onQueryChange("") }
                )
            }

            else -> {
                Text(
                    text = "找到 ${state.searchResults.size} 筆符合結果（點擊星號可加入常用）",
                    color = theme.topBarSubText,
                    fontSize = 12.sp,
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 2.dp)
                )
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    items(
                        items = state.searchResults,
                        key = { it.id }
                    ) { lot ->
                        ParkingLotCard(
                            rank = null,
                            lot = lot,
                            isFavorite = lot.id in state.favoriteIds,
                            theme = theme,
                            onToggleFavorite = { onToggleFavorite(lot.id) },
                            onNavigateClick = { onNavigate(lot) }
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ThemePickerBar(
    currentTheme: ParkingColorTheme,
    onSelectTheme: (ParkingColorTheme) -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(currentTheme.topBarBg)
            .padding(top = 4.dp, bottom = 10.dp)
    ) {
        Text(
            text = "版面配色（點選即時切換）",
            color = currentTheme.topBarSubText,
            fontSize = 12.sp,
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 4.dp)
        )
        LazyRow(
            contentPadding = PaddingValues(horizontal = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            items(AppThemes.all, key = { it.id }) { item ->
                val isSelected = item.id == currentTheme.id
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = item.appBg,
                    border = BorderStroke(
                        width = if (isSelected) 2.dp else 1.dp,
                        color = if (isSelected) currentTheme.accentPrimary else item.plentyBorder.copy(alpha = 0.6f)
                    ),
                    modifier = Modifier
                        .clip(RoundedCornerShape(10.dp))
                        .clickable { onSelectTheme(item) }
                ) {
                    Column(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                            Box(
                                modifier = Modifier
                                    .size(12.dp)
                                    .clip(CircleShape)
                                    .background(item.fullBorder)
                            )
                            Box(
                                modifier = Modifier
                                    .size(12.dp)
                                    .clip(CircleShape)
                                    .background(item.lowBorder)
                            )
                            Box(
                                modifier = Modifier
                                    .size(12.dp)
                                    .clip(CircleShape)
                                    .background(item.plentyBorder)
                            )
                        }
                        Spacer(modifier = Modifier.height(5.dp))
                        Text(
                            text = item.name,
                            color = item.topBarText,
                            fontSize = 12.sp,
                            fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ColorLegendBar(theme: ParkingColorTheme) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(theme.legendBarBg)
            .padding(horizontal = 14.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        LegendChip(color = theme.fullBorder, label = "已滿 (0)", textColor = theme.legendText)
        LegendChip(color = theme.lowBorder, label = "剩餘 ≤10", textColor = theme.legendText)
        LegendChip(color = theme.plentyBorder, label = "剩餘 ≥11", textColor = theme.legendText)
    }
}

@Composable
private fun LegendChip(color: Color, label: String, textColor: Color) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(
            modifier = Modifier
                .size(10.dp)
                .background(color, RoundedCornerShape(3.dp))
        )
        Spacer(modifier = Modifier.width(6.dp))
        Text(
            text = label,
            color = textColor,
            fontSize = 12.sp
        )
    }
}

@Composable
private fun ParkingLotCard(
    modifier: Modifier = Modifier,
    rank: Int?,
    lot: ParkingLot,
    isFavorite: Boolean,
    theme: ParkingColorTheme,
    showReorderControls: Boolean = false,
    canMoveUp: Boolean = false,
    canMoveDown: Boolean = false,
    onMoveUp: (() -> Unit)? = null,
    onMoveDown: (() -> Unit)? = null,
    onToggleFavorite: () -> Unit,
    onNavigateClick: () -> Unit
) {
    val (bgColor, borderColor, badgeBg, statusText) = when {
        !lot.hasRealTimeCar -> Quad(theme.noRealtimeBg, theme.noRealtimeBorder, theme.noRealtimeBadgeBg, "無即時")
        lot.availableCar <= 0 -> Quad(theme.fullBg, theme.fullBorder, theme.fullBadgeBg, "已滿")
        lot.availableCar <= 10 -> Quad(theme.lowBg, theme.lowBorder, theme.lowBadgeBg, "車位偏少")
        else -> Quad(theme.plentyBg, theme.plentyBorder, theme.plentyBadgeBg, "尚有空位")
    }

    Card(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(containerColor = bgColor),
        border = BorderStroke(1.2.dp, borderColor),
        elevation = CardDefaults.cardElevation(defaultElevation = 2.dp)
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            // Row 1: City tag + name + distance + favorite star
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Surface(
                    color = if (lot.city == City.TAIPEI) theme.taipeiTagBg else theme.ntpcTagBg,
                    shape = RoundedCornerShape(6.dp)
                ) {
                    Text(
                        text = lot.city.label,
                        color = Color.White,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                    )
                }
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = if (rank != null) "$rank. ${lot.name}" else lot.name,
                    color = theme.cardTitleText,
                    fontSize = 17.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                if (lot.hasDistance) {
                    Spacer(modifier = Modifier.width(6.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            imageVector = Icons.Default.LocationOn,
                            contentDescription = null,
                            tint = theme.cardSubText,
                            modifier = Modifier.size(13.dp)
                        )
                        Spacer(modifier = Modifier.width(2.dp))
                        Text(
                            text = GeoUtils.formatDistance(lot.distanceMeters),
                            color = theme.cardSubText,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Medium,
                            maxLines = 1
                        )
                    }
                }
                Spacer(modifier = Modifier.width(4.dp))
                IconButton(
                    onClick = onToggleFavorite,
                    modifier = Modifier.size(32.dp)
                ) {
                    Icon(
                        imageVector = if (isFavorite) Icons.Default.Star else Icons.Outlined.StarBorder,
                        contentDescription = if (isFavorite) "取消收藏" else "加入常用",
                        tint = if (isFavorite) theme.favoriteActiveColor else theme.cardSubText,
                        modifier = Modifier.size(22.dp)
                    )
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            // Row 2: Dedicated Availability Badge Row (+ compact vertical reorder stepper on Favorites tab)
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Surface(
                    color = badgeBg,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.weight(1f, fill = false)
                ) {
                    if (lot.hasRealTimeCar) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.Bottom
                        ) {
                            Text(
                                text = "汽車剩餘 ",
                                color = theme.cardSubText,
                                fontSize = 13.sp,
                                maxLines = 1,
                                modifier = Modifier.padding(bottom = 3.dp)
                            )
                            Text(
                                text = "${lot.availableCar}",
                                color = theme.cardTitleText,
                                fontSize = 32.sp,
                                fontWeight = FontWeight.ExtraBold,
                                lineHeight = 34.sp,
                                maxLines = 1
                            )
                            Text(
                                text = " / ${lot.totalCar}",
                                color = theme.cardSubText,
                                fontSize = 17.sp,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                modifier = Modifier.padding(bottom = 2.dp)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = statusText,
                                color = theme.statusAccentText,
                                fontSize = 13.sp,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                modifier = Modifier.padding(bottom = 3.dp)
                            )
                        }
                    } else {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "總汽車格 ${lot.totalCar} 格・暫無即時車位訊號",
                                color = theme.cardSubText,
                                fontSize = 13.sp,
                                fontWeight = FontWeight.Medium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }

                if (showReorderControls) {
                    Spacer(modifier = Modifier.width(8.dp))
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Surface(
                            color = theme.navBtnBg,
                            shape = RoundedCornerShape(7.dp)
                        ) {
                            IconButton(
                                onClick = { onMoveUp?.invoke() },
                                enabled = canMoveUp,
                                modifier = Modifier.size(width = 32.dp, height = 24.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.KeyboardArrowUp,
                                    contentDescription = "上移",
                                    tint = if (canMoveUp) theme.navBtnText else theme.navBtnText.copy(alpha = 0.3f),
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }
                        Surface(
                            color = theme.navBtnBg,
                            shape = RoundedCornerShape(7.dp)
                        ) {
                            IconButton(
                                onClick = { onMoveDown?.invoke() },
                                enabled = canMoveDown,
                                modifier = Modifier.size(width = 32.dp, height = 24.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.KeyboardArrowDown,
                                    contentDescription = "下移",
                                    tint = if (canMoveDown) theme.navBtnText else theme.navBtnText.copy(alpha = 0.3f),
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            // Row 3: Price Headline + Fixed Compact Navigation Button
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = lot.priceHeadline,
                    color = theme.priceText,
                    fontSize = 22.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                Spacer(modifier = Modifier.width(8.dp))
                FilledTonalButton(
                    onClick = onNavigateClick,
                    modifier = Modifier
                        .height(32.dp)
                        .defaultMinSize(minWidth = 68.dp, minHeight = 32.dp),
                    shape = RoundedCornerShape(8.dp),
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 0.dp),
                    colors = ButtonDefaults.filledTonalButtonColors(
                        containerColor = theme.navBtnBg,
                        contentColor = theme.navBtnText
                    )
                ) {
                    Icon(
                        imageVector = Icons.Default.Navigation,
                        contentDescription = "導航",
                        modifier = Modifier.size(14.dp)
                    )
                    Spacer(modifier = Modifier.width(3.dp))
                    Text(
                        text = "導航",
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        softWrap = false
                    )
                }
            }

            // Row 4: Full rate explanation box
            if (!lot.priceDetail.isNullOrBlank()) {
                Spacer(modifier = Modifier.height(6.dp))
                Surface(
                    color = theme.detailBoxBg,
                    shape = RoundedCornerShape(8.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = "費率說明：${lot.priceDetail}",
                        color = theme.detailText,
                        fontSize = 13.sp,
                        lineHeight = 18.sp,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp)
                    )
                }
            }

            if (lot.address.isNotBlank()) {
                Spacer(modifier = Modifier.height(8.dp))
                Text(
                    text = "${lot.area}・${lot.address}",
                    color = theme.cardSubText,
                    fontSize = 12.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

@Composable
private fun LoadingPlaceholder(theme: ParkingColorTheme, text: String) {
    Box(
        modifier = Modifier.fillMaxSize(),
        contentAlignment = Alignment.Center
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            CircularProgressIndicator(color = theme.accentPrimary)
            Spacer(modifier = Modifier.height(14.dp))
            Text(
                text = text,
                color = theme.topBarSubText,
                fontSize = 14.sp
            )
        }
    }
}

@Composable
private fun CenterMessage(
    theme: ParkingColorTheme,
    message: String,
    buttonText: String,
    onClick: () -> Unit
) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .padding(24.dp),
        contentAlignment = Alignment.Center
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(
                text = message,
                color = theme.topBarText,
                fontSize = 15.sp,
                lineHeight = 22.sp
            )
            Spacer(modifier = Modifier.height(16.dp))
            Button(
                onClick = onClick,
                colors = ButtonDefaults.buttonColors(containerColor = theme.accentPrimary)
            ) {
                Text(text = buttonText, color = Color.White)
            }
        }
    }
}

private data class Quad<A, B, C, D>(val first: A, val second: B, val third: C, val fourth: D)
