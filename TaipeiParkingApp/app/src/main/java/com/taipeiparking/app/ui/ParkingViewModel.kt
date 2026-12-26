package com.taipeiparking.app.ui

import android.annotation.SuppressLint
import android.content.Context
import android.location.Location
import android.location.LocationManager
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.google.android.gms.location.LocationServices
import com.google.android.gms.location.Priority
import com.google.android.gms.tasks.CancellationTokenSource
import com.taipeiparking.app.data.ParkingRepository
import com.taipeiparking.app.model.City
import com.taipeiparking.app.model.ParkingLot
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.coroutines.resume

enum class ParkingTab(val label: String) {
    NEARBY("附近車位"),
    FAVORITES("常用"),
    SEARCH("搜尋")
}

data class ParkingUiState(
    val isLoading: Boolean = false,
    val isHydratingSearch: Boolean = false,
    val allLots: List<ParkingLot> = emptyList(),
    val nearbyLots: List<ParkingLot> = emptyList(),
    val searchQuery: String = "",
    val searchResults: List<ParkingLot> = emptyList(),
    val favoriteOrder: List<String> = emptyList(),
    val favoriteIds: Set<String> = emptySet(),
    val favoriteLots: List<ParkingLot> = emptyList(),
    val selectedTab: ParkingTab = ParkingTab.NEARBY,
    val errorMessage: String? = null,
    val locationError: String? = null,
    val warnings: List<String> = emptyList(),
    val lastUpdated: String? = null,
    val userLat: Double? = null,
    val userLon: Double? = null,
    val hasLocationPermission: Boolean = false,
    val selectedTheme: ParkingColorTheme = AppThemes.all.first()
)

class ParkingViewModel(
    private val repository: ParkingRepository = ParkingRepository()
) : ViewModel() {

    companion object {
        private const val PREFS_NAME = "taipei_parking_prefs"
        private const val KEY_THEME_ID = "selected_theme_id"
        private const val KEY_FAVORITE_IDS_LEGACY = "favorite_parking_ids"
        private const val KEY_FAVORITE_ORDER = "favorite_parking_order"
        private const val ORDER_DELIMITER = "|||"
        private const val MAX_SEARCH_RESULTS = 50

        /** Normalize 台/臺 and lowercase for smooth Taiwanese parking search. */
        fun normalizeForSearch(text: String): String {
            return text.lowercase(Locale.TAIWAN)
                .replace('臺', '台')
                .trim()
        }

        fun filterParkingLots(allLots: List<ParkingLot>, query: String): List<ParkingLot> {
            val tokens = normalizeForSearch(query)
                .split(Regex("""\s+"""))
                .filter { it.isNotEmpty() }
            if (tokens.isEmpty()) return emptyList()

            return allLots
                .asSequence()
                .mapNotNull { lot ->
                    val normName = normalizeForSearch(lot.name)
                    val normFull = normalizeForSearch("${lot.city.label} ${lot.area} ${lot.name} ${lot.address}")
                    if (tokens.all { token -> normFull.contains(token) }) {
                        val nameMatchScore = if (tokens.all { normName.contains(it) }) 0 else 1
                        val realTimeScore = if (lot.hasRealTimeCar) 0 else 1
                        Triple(lot, nameMatchScore, realTimeScore)
                    } else {
                        null
                    }
                }
                .sortedWith(
                    compareBy<Triple<ParkingLot, Int, Int>> { it.second }
                        .thenBy { it.third }
                        .thenBy { it.first.distanceMeters }
                        .thenBy { it.first.name }
                )
                .map { it.first }
                .take(MAX_SEARCH_RESULTS)
                .toList()
        }

        fun moveFavoriteInOrder(order: List<String>, lotId: String, delta: Int): List<String> {
            val idx = order.indexOf(lotId)
            if (idx < 0) return order
            val targetIdx = idx + delta
            if (targetIdx !in order.indices) return order
            val mutable = order.toMutableList()
            val item = mutable.removeAt(idx)
            mutable.add(targetIdx, item)
            return mutable
        }

        fun computeFavoriteLots(
            allLots: List<ParkingLot>,
            favoriteOrder: List<String>
        ): List<ParkingLot> {
            if (favoriteOrder.isEmpty()) return emptyList()
            val byId = allLots.associateBy { it.id }
            return favoriteOrder.mapNotNull { byId[it] }
        }
    }

    private val _uiState = MutableStateFlow(ParkingUiState())
    val uiState: StateFlow<ParkingUiState> = _uiState.asStateFlow()

    private var searchHydrateJob: Job? = null

    fun loadSavedPreferences(context: Context) {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val savedThemeId = prefs.getString(KEY_THEME_ID, null)

        val savedOrderRaw = prefs.getString(KEY_FAVORITE_ORDER, null)
        val orderList = if (savedOrderRaw != null) {
            if (savedOrderRaw.isBlank()) emptyList()
            else savedOrderRaw.split(ORDER_DELIMITER).filter { it.isNotBlank() }.distinct()
        } else {
            val legacy = prefs.getStringSet(KEY_FAVORITE_IDS_LEGACY, emptySet())?.toList() ?: emptyList()
            if (legacy.isNotEmpty()) {
                persistFavoriteOrder(context, legacy)
            }
            legacy
        }

        val currentAll = _uiState.value.allLots
        _uiState.value = _uiState.value.copy(
            selectedTheme = AppThemes.byId(savedThemeId),
            favoriteOrder = orderList,
            favoriteIds = orderList.toSet(),
            favoriteLots = computeFavoriteLots(currentAll, orderList)
        )
    }

    fun selectTheme(theme: ParkingColorTheme, context: Context) {
        _uiState.value = _uiState.value.copy(selectedTheme = theme)
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_THEME_ID, theme.id)
            .apply()
    }

    fun selectTab(tab: ParkingTab) {
        _uiState.value = _uiState.value.copy(selectedTab = tab)
    }

    fun updateSearchQuery(query: String) {
        val results = filterParkingLots(_uiState.value.allLots, query)
        _uiState.value = _uiState.value.copy(
            searchQuery = query,
            searchResults = results
        )

        searchHydrateJob?.cancel()
        val taipeiToHydrate = results
            .filter { it.city == City.TAIPEI && !it.hasRealTimeCar }
            .take(15)
        if (taipeiToHydrate.isNotEmpty()) {
            searchHydrateJob = viewModelScope.launch {
                delay(350)
                _uiState.value = _uiState.value.copy(isHydratingSearch = true)
                try {
                    val updates = repository.fetchLiveTaipeiUpdatesForLots(taipeiToHydrate)
                    if (updates.isNotEmpty()) {
                        applyLiveUpdates(updates)
                    }
                } finally {
                    _uiState.value = _uiState.value.copy(isHydratingSearch = false)
                }
            }
        } else {
            _uiState.value = _uiState.value.copy(isHydratingSearch = false)
        }
    }

    fun toggleFavorite(lotId: String, context: Context) {
        val currentOrder = _uiState.value.favoriteOrder
        val isAdding = lotId !in currentOrder
        val updatedOrder = if (isAdding) {
            currentOrder + lotId
        } else {
            currentOrder.filterNot { it == lotId }
        }
        applyFavoriteOrder(updatedOrder, context)

        if (isAdding) {
            val addedLot = _uiState.value.allLots.firstOrNull { it.id == lotId }
            if (addedLot != null && addedLot.city == City.TAIPEI && !addedLot.hasRealTimeCar) {
                viewModelScope.launch {
                    val updates = repository.fetchLiveTaipeiUpdatesForLots(listOf(addedLot))
                    if (updates.isNotEmpty()) {
                        applyLiveUpdates(updates)
                    }
                }
            }
        }
    }

    fun moveFavoriteUp(lotId: String, context: Context) {
        val updatedOrder = moveFavoriteInOrder(_uiState.value.favoriteOrder, lotId, -1)
        if (updatedOrder != _uiState.value.favoriteOrder) {
            applyFavoriteOrder(updatedOrder, context)
        }
    }

    fun moveFavoriteDown(lotId: String, context: Context) {
        val updatedOrder = moveFavoriteInOrder(_uiState.value.favoriteOrder, lotId, +1)
        if (updatedOrder != _uiState.value.favoriteOrder) {
            applyFavoriteOrder(updatedOrder, context)
        }
    }

    private fun applyLiveUpdates(updates: Map<String, Pair<Int, Int>>) {
        val updatedAll = _uiState.value.allLots.map { lot ->
            val u = updates[lot.id]
            if (u != null) {
                lot.copy(
                    availableCar = u.first,
                    totalCar = if (u.second > 0) u.second else lot.totalCar
                )
            } else {
                lot
            }
        }
        val state = _uiState.value
        val updatedNearby = if (state.userLat != null && state.userLon != null) {
            updatedAll
                .asSequence()
                .filter { it.hasRealTimeCar }
                .sortedBy { it.distanceMeters }
                .take(ParkingRepository.MAX_NEARBY_RESULTS)
                .toList()
        } else {
            state.nearbyLots
        }
        _uiState.value = state.copy(
            allLots = updatedAll,
            nearbyLots = updatedNearby,
            searchResults = filterParkingLots(updatedAll, state.searchQuery),
            favoriteLots = computeFavoriteLots(updatedAll, state.favoriteOrder)
        )
    }

    private fun applyFavoriteOrder(order: List<String>, context: Context) {
        _uiState.value = _uiState.value.copy(
            favoriteOrder = order,
            favoriteIds = order.toSet(),
            favoriteLots = computeFavoriteLots(_uiState.value.allLots, order)
        )
        persistFavoriteOrder(context, order)
    }

    private fun persistFavoriteOrder(context: Context, order: List<String>) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_FAVORITE_ORDER, order.joinToString(ORDER_DELIMITER))
            .apply()
    }

    fun onPermissionResult(granted: Boolean, context: Context) {
        _uiState.value = _uiState.value.copy(
            hasLocationPermission = granted,
            locationError = if (granted) null else "需要定位權限才能查詢您附近的停車場（您仍可使用「常用」與「搜尋」）。"
        )
        refresh(context)
    }

    fun refresh(context: Context, forceReloadStatic: Boolean = false) {
        if (_uiState.value.isLoading) return
        viewModelScope.launch {
            _uiState.value = _uiState.value.copy(isLoading = true, errorMessage = null)

            val location = if (_uiState.value.hasLocationPermission) {
                getCurrentOrLastLocation(context)
            } else {
                null
            }

            val locError = when {
                !_uiState.value.hasLocationPermission ->
                    "需要定位權限才能顯示「附近車位」，您仍可使用「常用」與「搜尋」。"
                location == null ->
                    "無法取得目前定位，請確認手機已開啟 GPS 後重試（仍可使用「常用」與「搜尋」）。"
                else -> null
            }

            try {
                val currentFavOrder = _uiState.value.favoriteOrder
                val result = repository.fetchAllParkingLots(
                    userLat = location?.latitude,
                    userLon = location?.longitude,
                    favoriteIds = currentFavOrder,
                    forceReloadStatic = forceReloadStatic
                )
                val timeStr = SimpleDateFormat("HH:mm:ss", Locale.TAIWAN).format(Date())
                val currentQuery = _uiState.value.searchQuery

                _uiState.value = _uiState.value.copy(
                    isLoading = false,
                    allLots = result.allLots,
                    nearbyLots = result.nearbyLots,
                    searchResults = filterParkingLots(result.allLots, currentQuery),
                    favoriteLots = computeFavoriteLots(result.allLots, currentFavOrder),
                    warnings = result.warnings,
                    lastUpdated = timeStr,
                    userLat = location?.latitude,
                    userLon = location?.longitude,
                    locationError = locError,
                    errorMessage = if (result.allLots.isEmpty()) "目前無法取得雙北停車場資料，請稍後重試。" else null
                )

                // If user currently has a Taipei search open, refresh live Taipei spaces for those results too
                if (currentQuery.isNotBlank()) {
                    val taipeiInSearch = _uiState.value.searchResults
                        .filter { it.city == City.TAIPEI && !it.hasRealTimeCar }
                        .take(15)
                    if (taipeiInSearch.isNotEmpty()) {
                        val updates = repository.fetchLiveTaipeiUpdatesForLots(taipeiInSearch)
                        if (updates.isNotEmpty()) {
                            applyLiveUpdates(updates)
                        }
                    }
                }
            } catch (e: Exception) {
                _uiState.value = _uiState.value.copy(
                    isLoading = false,
                    locationError = locError,
                    errorMessage = "載入停車場資料失敗：${e.localizedMessage ?: "請檢查網路連線"}"
                )
            }
        }
    }

    @SuppressLint("MissingPermission")
    private suspend fun getCurrentOrLastLocation(context: Context): Location? {
        val fusedClient = LocationServices.getFusedLocationProviderClient(context)

        val current = suspendCancellableCoroutine<Location?> { cont ->
            val cts = CancellationTokenSource()
            cont.invokeOnCancellation { cts.cancel() }
            fusedClient.getCurrentLocation(Priority.PRIORITY_HIGH_ACCURACY, cts.token)
                .addOnSuccessListener { loc ->
                    if (cont.isActive) cont.resume(loc)
                }
                .addOnFailureListener {
                    if (cont.isActive) cont.resume(null)
                }
        }
        if (current != null) return current

        val lastFused = suspendCancellableCoroutine<Location?> { cont ->
            fusedClient.lastLocation
                .addOnSuccessListener { loc ->
                    if (cont.isActive) cont.resume(loc)
                }
                .addOnFailureListener {
                    if (cont.isActive) cont.resume(null)
                }
        }
        if (lastFused != null) return lastFused

        val lm = context.getSystemService(Context.LOCATION_SERVICE) as? LocationManager
        return listOf(LocationManager.GPS_PROVIDER, LocationManager.NETWORK_PROVIDER)
            .mapNotNull { provider -> runCatching { lm?.getLastKnownLocation(provider) }.getOrNull() }
            .maxByOrNull { it.time }
    }
}
