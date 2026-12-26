package com.taipeiparking.app.car

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.location.Location
import android.location.LocationManager
import android.text.SpannableString
import android.text.Spanned
import androidx.car.app.CarContext
import androidx.car.app.CarToast
import androidx.car.app.Screen
import androidx.car.app.constraints.ConstraintManager
import androidx.car.app.model.Action
import androidx.car.app.model.ActionStrip
import androidx.car.app.model.CarColor
import androidx.car.app.model.CarLocation
import androidx.car.app.model.Distance
import androidx.car.app.model.DistanceSpan
import androidx.car.app.model.ForegroundCarColorSpan
import androidx.car.app.model.ItemList
import androidx.car.app.model.Metadata
import androidx.car.app.model.Place
import androidx.car.app.model.PlaceListMapTemplate
import androidx.car.app.model.PlaceMarker
import androidx.car.app.model.Row
import androidx.car.app.model.Template
import androidx.core.content.ContextCompat
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import com.google.android.gms.location.LocationServices
import com.google.android.gms.location.Priority
import com.google.android.gms.tasks.CancellationTokenSource
import com.taipeiparking.app.data.ParkingRepository
import com.taipeiparking.app.model.ParkingLot
import com.taipeiparking.app.ui.ParkingViewModel
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.coroutines.resume
import kotlin.math.roundToInt

class ParkingListCarScreen(carContext: CarContext) : Screen(carContext) {

    companion object {
        private const val PREFS_NAME = "taipei_parking_prefs"
        private const val KEY_FAVORITE_ORDER = "favorite_parking_order"
        private const val KEY_FAVORITE_IDS_LEGACY = "favorite_parking_ids"
        private const val ORDER_DELIMITER = "|||"
    }

    private val repository = ParkingRepository()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    private var isLoading = true
    private var showingFavorites = false
    private var allLots: List<ParkingLot> = emptyList()
    private var nearbyLots: List<ParkingLot> = emptyList()
    private var favoriteLots: List<ParkingLot> = emptyList()
    private var favoriteOrder: List<String> = emptyList()
    private var userLat: Double? = null
    private var userLon: Double? = null
    private var lastUpdated: String? = null
    private var errorMessage: String? = null

    init {
        lifecycle.addObserver(object : DefaultLifecycleObserver {
            override fun onDestroy(owner: LifecycleOwner) {
                scope.cancel()
            }
        })
        loadData()
    }

    private fun readFavoriteOrder(): List<String> {
        val prefs = carContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val raw = prefs.getString(KEY_FAVORITE_ORDER, null)
        return if (raw != null) {
            if (raw.isBlank()) emptyList()
            else raw.split(ORDER_DELIMITER).filter { it.isNotBlank() }.distinct()
        } else {
            prefs.getStringSet(KEY_FAVORITE_IDS_LEGACY, emptySet())?.toList() ?: emptyList()
        }
    }

    private fun hasLocationPermission(): Boolean {
        val fine = ContextCompat.checkSelfPermission(
            carContext, Manifest.permission.ACCESS_FINE_LOCATION
        ) == PackageManager.PERMISSION_GRANTED
        val coarse = ContextCompat.checkSelfPermission(
            carContext, Manifest.permission.ACCESS_COARSE_LOCATION
        ) == PackageManager.PERMISSION_GRANTED
        return fine || coarse
    }

    private fun loadData() {
        isLoading = true
        errorMessage = null
        invalidate()

        scope.launch {
            favoriteOrder = readFavoriteOrder()
            val granted = hasLocationPermission()
            val location = if (granted) getCurrentOrLastLocation() else null
            userLat = location?.latitude
            userLon = location?.longitude

            try {
                val result = repository.fetchAllParkingLots(
                    userLat = userLat,
                    userLon = userLon,
                    favoriteIds = favoriteOrder,
                    forceReloadStatic = false
                )
                allLots = result.allLots
                nearbyLots = result.nearbyLots
                favoriteLots = ParkingViewModel.computeFavoriteLots(allLots, favoriteOrder)
                lastUpdated = SimpleDateFormat("HH:mm", Locale.TAIWAN).format(Date())
                errorMessage = null
            } catch (e: Exception) {
                errorMessage = "載入失敗，請按「更新」重試"
            } finally {
                isLoading = false
                invalidate()
            }
        }
    }

    private fun refreshFavoritesFromPrefs() {
        favoriteOrder = readFavoriteOrder()
        favoriteLots = ParkingViewModel.computeFavoriteLots(allLots, favoriteOrder)
        invalidate()
    }

    override fun onGetTemplate(): Template {
        val titlePrefix = if (showingFavorites) "常用停車場" else "附近停車空位"
        val title = if (lastUpdated != null) "$titlePrefix ($lastUpdated)" else titlePrefix

        val actionStrip = ActionStrip.Builder()
            .addAction(
                Action.Builder()
                    .setTitle(if (showingFavorites) "看附近" else "看常用")
                    .setOnClickListener {
                        showingFavorites = !showingFavorites
                        refreshFavoritesFromPrefs()
                    }
                    .build()
            )
            .addAction(
                Action.Builder()
                    .setTitle("更新")
                    .setOnClickListener {
                        CarToast.makeText(carContext, "正在更新雙北即時車位...", CarToast.LENGTH_SHORT).show()
                        loadData()
                    }
                    .build()
            )
            .build()

        val builder = PlaceListMapTemplate.Builder()
            .setTitle(title)
            .setHeaderAction(Action.APP_ICON)
            .setActionStrip(actionStrip)

        if (hasLocationPermission()) {
            builder.setCurrentLocationEnabled(true)
        }

        if (isLoading) {
            return builder.setLoading(true).build()
        }

        val maxItems = getMaxPlaceListItems()
        val displayLots = (if (showingFavorites) favoriteLots else nearbyLots).take(maxItems)

        val itemListBuilder = ItemList.Builder()
        if (displayLots.isEmpty()) {
            val emptyMsg = when {
                errorMessage != null -> errorMessage!!
                showingFavorites -> "尚未收藏常用停車場，請先於手機加入常用，或點右上角「看附近」。"
                !hasLocationPermission() -> "請先於手機開啟雙北停車空位並授權定位權限（仍可點右上角「看常用」）。"
                userLat == null -> "尚未取得車機 GPS 定位，請稍後按「更新」重試。"
                else -> "附近目前查無即時停車空位。"
            }
            itemListBuilder.setNoItemsMessage(emptyMsg)
        } else {
            for (lot in displayLots) {
                itemListBuilder.addItem(buildLotRow(lot))
            }
            val anchorLat = if (showingFavorites) displayLots.first().latitude else (userLat ?: displayLots.first().latitude)
            val anchorLon = if (showingFavorites) displayLots.first().longitude else (userLon ?: displayLots.first().longitude)
            builder.setAnchor(
                Place.Builder(CarLocation.create(anchorLat, anchorLon)).build()
            )
        }

        return builder
            .setItemList(itemListBuilder.build())
            .build()
    }

    private fun buildLotRow(lot: ParkingLot): Row {
        val statusColor = when {
            !lot.hasRealTimeCar -> CarColor.DEFAULT
            lot.availableCar <= 0 -> CarColor.RED
            lot.availableCar <= 10 -> CarColor.YELLOW
            else -> CarColor.GREEN
        }

        val markerLabel = when {
            !lot.hasRealTimeCar -> "無"
            lot.availableCar <= 0 -> "滿"
            lot.availableCar > 99 -> "99+"
            else -> lot.availableCar.toString()
        }

        val marker = PlaceMarker.Builder()
            .setColor(statusColor)
            .setLabel(markerLabel)
            .build()

        val place = Place.Builder(CarLocation.create(lot.latitude, lot.longitude))
            .setMarker(marker)
            .build()

        val statusSummary = when {
            !lot.hasRealTimeCar -> "總車位 ${lot.totalCar}（無即時）"
            lot.availableCar <= 0 -> "已滿 0 / ${lot.totalCar}"
            lot.availableCar <= 10 -> "剩 ${lot.availableCar} / ${lot.totalCar}（偏少）"
            else -> "剩 ${lot.availableCar} / ${lot.totalCar}"
        }

        val line1: CharSequence = if (lot.hasDistance) {
            val raw = "  · $statusSummary"
            val span = SpannableString(raw)
            val distObj = if (lot.distanceMeters < 1000f) {
                Distance.create(lot.distanceMeters.roundToInt().toDouble(), Distance.UNIT_METERS)
            } else {
                Distance.create(lot.distanceMeters / 1000.0, Distance.UNIT_KILOMETERS_P1)
            }
            span.setSpan(DistanceSpan.create(distObj), 0, 1, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
            val statusStart = raw.indexOf(statusSummary)
            if (statusStart >= 0 && statusColor != CarColor.DEFAULT) {
                span.setSpan(
                    ForegroundCarColorSpan.create(statusColor),
                    statusStart,
                    raw.length,
                    Spanned.SPAN_EXCLUSIVE_EXCLUSIVE
                )
            }
            span
        } else {
            val span = SpannableString(statusSummary)
            if (statusColor != CarColor.DEFAULT) {
                span.setSpan(
                    ForegroundCarColorSpan.create(statusColor),
                    0,
                    statusSummary.length,
                    Spanned.SPAN_EXCLUSIVE_EXCLUSIVE
                )
            }
            span
        }

        return Row.Builder()
            .setTitle(lot.name)
            .addText(line1)
            .addText(lot.priceHeadline)
            .setBrowsable(true)
            .setMetadata(Metadata.Builder().setPlace(place).build())
            .setOnClickListener {
                screenManager.push(
                    ParkingDetailCarScreen(
                        carContext = carContext,
                        lot = lot,
                        isFavoriteInitially = lot.id in favoriteOrder,
                        onFavoriteChanged = { refreshFavoritesFromPrefs() }
                    )
                )
            }
            .build()
    }

    private fun getMaxPlaceListItems(): Int {
        return runCatching {
            val cm = carContext.getCarService(ConstraintManager::class.java)
            cm.getContentLimit(ConstraintManager.CONTENT_LIMIT_TYPE_PLACE_LIST).coerceIn(1, 12)
        }.getOrDefault(6)
    }

    @SuppressLint("MissingPermission")
    private suspend fun getCurrentOrLastLocation(): Location? {
        val fusedClient = LocationServices.getFusedLocationProviderClient(carContext)

        val current = suspendCancellableCoroutine<Location?> { cont ->
            val cts = CancellationTokenSource()
            cont.invokeOnCancellation { cts.cancel() }
            fusedClient.getCurrentLocation(Priority.PRIORITY_HIGH_ACCURACY, cts.token)
                .addOnSuccessListener { loc -> if (cont.isActive) cont.resume(loc) }
                .addOnFailureListener { if (cont.isActive) cont.resume(null) }
        }
        if (current != null) return current

        val lastFused = suspendCancellableCoroutine<Location?> { cont ->
            fusedClient.lastLocation
                .addOnSuccessListener { loc -> if (cont.isActive) cont.resume(loc) }
                .addOnFailureListener { if (cont.isActive) cont.resume(null) }
        }
        if (lastFused != null) return lastFused

        val lm = carContext.getSystemService(Context.LOCATION_SERVICE) as? LocationManager
        return listOf(LocationManager.GPS_PROVIDER, LocationManager.NETWORK_PROVIDER)
            .mapNotNull { provider -> runCatching { lm?.getLastKnownLocation(provider) }.getOrNull() }
            .maxByOrNull { it.time }
    }
}
