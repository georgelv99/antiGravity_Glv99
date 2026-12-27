package com.taipeiparking.app.car

import android.Manifest
import android.annotation.SuppressLint
import android.content.ContentResolver
import android.content.Context
import android.content.pm.PackageManager
import android.location.Location
import android.location.LocationManager
import android.net.Uri
import android.os.Bundle
import android.support.v4.media.MediaBrowserCompat
import android.support.v4.media.MediaDescriptionCompat
import android.support.v4.media.session.MediaSessionCompat
import android.support.v4.media.session.PlaybackStateCompat
import androidx.annotation.DrawableRes
import androidx.core.content.ContextCompat
import androidx.media.MediaBrowserServiceCompat
import androidx.media.utils.MediaConstants
import com.google.android.gms.location.LocationServices
import com.google.android.gms.location.Priority
import com.google.android.gms.tasks.CancellationTokenSource
import com.taipeiparking.app.R
import com.taipeiparking.app.data.ParkingRepository
import com.taipeiparking.app.model.ParkingLot
import com.taipeiparking.app.ui.ParkingViewModel
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.coroutines.resume

/**
 * Android Auto sideload-friendly MediaBrowserService for Taipei/New Taipei live parking lots.
 *
 * Design guarantees:
 * 1. Works on real Android Auto head units via sideload when "Unknown sources" is enabled.
 * 2. Purely browsable (FLAG_BROWSABLE only): never requests AudioFocus, never sets
 *    MediaSession active or STATE_PLAYING, so background music players (custom player,
 *    YouTube Music, Spotify, etc.) keep playing completely uninterrupted.
 */
class ParkingMediaBrowserService : MediaBrowserServiceCompat() {

    companion object {
        private const val ROOT_ID = "parking_root"
        private const val TAB_NEARBY = "tab_nearby"
        private const val TAB_FAVORITES = "tab_favorites"
        private const val TAB_REFRESH = "tab_refresh"
        private const val LOT_PREFIX = "lot::"
        private const val LOT_REFRESH_PREFIX = "lot_refresh::"
        private const val LOT_FAV_TOGGLE_PREFIX = "lot_fav::"
        private const val LOT_PRICE_FULL_PREFIX = "lot_price::"
        private const val INFO_PREFIX = "info::"

        private const val PREFS_NAME = "taipei_parking_prefs"
        private const val KEY_FAVORITE_ORDER = "favorite_parking_order"
        private const val KEY_FAVORITE_IDS_LEGACY = "favorite_parking_ids"
        private const val ORDER_DELIMITER = "|||"

        private const val CACHE_TTL_MS = 20_000L
    }

    private lateinit var mediaSession: MediaSessionCompat
    private val repository = ParkingRepository()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val fetchMutex = Mutex()

    private var allLots: List<ParkingLot> = emptyList()
    private var nearbyLots: List<ParkingLot> = emptyList()
    private var favoriteLots: List<ParkingLot> = emptyList()
    private var favoriteOrder: List<String> = emptyList()
    private var userLat: Double? = null
    private var userLon: Double? = null
    private var lastUpdatedTime: String? = null
    private var lastFetchedAtMs: Long = 0L
    private var lastError: String? = null

    override fun onCreate() {
        super.onCreate()
        mediaSession = MediaSessionCompat(this, "TaipeiParkingMediaSession").apply {
            setCallback(NoAudioSessionCallback())
            setPlaybackState(
                PlaybackStateCompat.Builder()
                    .setState(PlaybackStateCompat.STATE_NONE, 0L, 0f)
                    .setActions(0L)
                    .build()
            )
            // Keep inactive so we never take over system audio or active media controls
            isActive = false
        }
        sessionToken = mediaSession.sessionToken
    }

    override fun onDestroy() {
        scope.cancel()
        mediaSession.release()
        super.onDestroy()
    }

    override fun onGetRoot(
        clientPackageName: String,
        clientUid: Int,
        rootHints: Bundle?
    ): BrowserRoot {
        val extras = Bundle().apply {
            putBoolean(MediaConstants.BROWSER_SERVICE_EXTRAS_KEY_SEARCH_SUPPORTED, false)
            putInt(
                MediaConstants.DESCRIPTION_EXTRAS_KEY_CONTENT_STYLE_BROWSABLE,
                MediaConstants.DESCRIPTION_EXTRAS_VALUE_CONTENT_STYLE_LIST_ITEM
            )
            putInt(
                MediaConstants.DESCRIPTION_EXTRAS_KEY_CONTENT_STYLE_PLAYABLE,
                MediaConstants.DESCRIPTION_EXTRAS_VALUE_CONTENT_STYLE_LIST_ITEM
            )
        }
        return BrowserRoot(ROOT_ID, extras)
    }

    override fun onLoadChildren(
        parentId: String,
        result: Result<MutableList<MediaBrowserCompat.MediaItem>>
    ) {
        when {
            parentId == ROOT_ID -> {
                result.sendResult(buildRootTabs())
            }

            parentId == TAB_NEARBY -> {
                result.detach()
                scope.launch {
                    val items = runCatching {
                        ensureDataLoaded(forceRefresh = false)
                        buildNearbyListItems()
                    }.getOrElse {
                        mutableListOf(buildInfoItem("${INFO_PREFIX}err_nearby", "載入附近車位失敗", "請點上方「重新整理」重試", R.drawable.ic_car_tab_refresh))
                    }
                    result.sendResult(items)
                }
            }

            parentId == TAB_FAVORITES -> {
                result.detach()
                scope.launch {
                    val items = runCatching {
                        ensureDataLoaded(forceRefresh = false)
                        refreshFavoritesOrderFromPrefs()
                        buildFavoriteListItems()
                    }.getOrElse {
                        mutableListOf(buildInfoItem("${INFO_PREFIX}err_fav", "載入常用車位失敗", "請點上方「重新整理」重試", R.drawable.ic_car_tab_refresh))
                    }
                    result.sendResult(items)
                }
            }

            parentId == TAB_REFRESH -> {
                result.detach()
                scope.launch {
                    val items = runCatching {
                        ensureDataLoaded(forceRefresh = true)
                        notifyChildrenChanged(TAB_NEARBY)
                        notifyChildrenChanged(TAB_FAVORITES)
                        buildNearbyListItems(justRefreshed = true)
                    }.getOrElse {
                        mutableListOf(buildInfoItem("${INFO_PREFIX}err_refresh", "更新失敗", "請確認手機網路連線後重試", R.drawable.ic_car_tab_refresh))
                    }
                    result.sendResult(items)
                }
            }

            parentId.startsWith(LOT_PREFIX) -> {
                val lotId = parentId.removePrefix(LOT_PREFIX)
                result.detach()
                scope.launch {
                    val items = runCatching {
                        ensureDataLoaded(forceRefresh = false)
                        refreshFavoritesOrderFromPrefs()
                        buildLotDetailItems(lotId, statusNote = null)
                    }.getOrElse {
                        mutableListOf(buildInfoItem("${INFO_PREFIX}err_detail", "無法顯示詳細資訊", "請返回清單並重新整理", R.drawable.ic_car_tab_refresh))
                    }
                    result.sendResult(items)
                }
            }

            parentId.startsWith(LOT_REFRESH_PREFIX) -> {
                val lotId = parentId.removePrefix(LOT_REFRESH_PREFIX)
                result.detach()
                scope.launch {
                    val items = runCatching {
                        ensureDataLoaded(forceRefresh = true)
                        refreshFavoritesOrderFromPrefs()
                        notifyChildrenChanged(TAB_NEARBY)
                        notifyChildrenChanged(TAB_FAVORITES)
                        notifyChildrenChanged("$LOT_PREFIX$lotId")
                        buildLotDetailItems(lotId, statusNote = "已重新抓取最新車位")
                    }.getOrElse {
                        mutableListOf(buildInfoItem("${INFO_PREFIX}err_lot_ref", "更新失敗", "請稍後再試", R.drawable.ic_car_tab_refresh))
                    }
                    result.sendResult(items)
                }
            }

            parentId.startsWith(LOT_FAV_TOGGLE_PREFIX) -> {
                val lotId = parentId.removePrefix(LOT_FAV_TOGGLE_PREFIX)
                result.detach()
                scope.launch {
                    val added = toggleFavorite(lotId)
                    refreshFavoritesOrderFromPrefs()
                    notifyChildrenChanged(TAB_FAVORITES)
                    notifyChildrenChanged("$LOT_PREFIX$lotId")
                    val note = if (added) "已加入常用停車場" else "已從常用停車場移除"
                    result.sendResult(buildLotDetailItems(lotId, statusNote = note))
                }
            }

            parentId.startsWith(LOT_PRICE_FULL_PREFIX) -> {
                val lotId = parentId.removePrefix(LOT_PRICE_FULL_PREFIX)
                val lot = allLots.firstOrNull { it.id == lotId }
                result.sendResult(buildPriceDetailRows(lot))
            }

            parentId.startsWith(INFO_PREFIX) -> {
                // Static info row tapped: return a gentle hint without touching audio
                result.sendResult(
                    mutableListOf(
                        buildInfoItem(
                            "${INFO_PREFIX}hint_back",
                            "請按左上角返回鍵回到清單",
                            "瀏覽停車場資訊不會中斷背景音樂播放",
                            R.drawable.ic_car_tab_nearby
                        )
                    )
                )
            }

            else -> result.sendResult(mutableListOf())
        }
    }

    private fun buildRootTabs(): MutableList<MediaBrowserCompat.MediaItem> {
        return mutableListOf(
            buildTabItem(TAB_NEARBY, "附近空位", "依 GPS 由近到遠即時車位", R.drawable.ic_car_tab_nearby),
            buildTabItem(TAB_FAVORITES, "常用車位", "手機收藏之常用停車場", R.drawable.ic_car_tab_favorites),
            buildTabItem(TAB_REFRESH, "重新整理", "立即更新雙北即時車位", R.drawable.ic_car_tab_refresh)
        )
    }

    private fun buildNearbyListItems(justRefreshed: Boolean = false): MutableList<MediaBrowserCompat.MediaItem> {
        val items = mutableListOf<MediaBrowserCompat.MediaItem>()
        if (nearbyLots.isEmpty()) {
            val (title, subtitle) = when {
                lastError != null -> "載入失敗" to (lastError ?: "請點「重新整理」重試")
                !hasLocationPermission() -> "尚未授權定位權限" to "請先於手機開啟雙北停車空位並允許定位（仍可看「常用車位」）"
                userLat == null -> "尚未取得 GPS 定位" to "請稍後點上方「重新整理」重試"
                else -> "附近目前查無即時停車空位" to "可切換至「常用車位」查看收藏站點"
            }
            items.add(buildInfoItem("${INFO_PREFIX}empty_nearby", title, subtitle, R.drawable.ic_car_tab_nearby))
            return items
        }

        val timeSuffix = lastUpdatedTime?.let { "・更新 $it" } ?: ""
        val groupTitle = if (justRefreshed) {
            "已更新$timeSuffix・附近共 ${nearbyLots.size} 處"
        } else {
            "附近共 ${nearbyLots.size} 處$timeSuffix"
        }

        for (lot in nearbyLots) {
            items.add(buildParkingLotRow(lot, groupTitle))
        }
        return items
    }

    private fun buildFavoriteListItems(): MutableList<MediaBrowserCompat.MediaItem> {
        val items = mutableListOf<MediaBrowserCompat.MediaItem>()
        if (favoriteLots.isEmpty()) {
            val (title, subtitle) = when {
                favoriteOrder.isEmpty() -> "尚未收藏常用停車場" to "請於手機版點星號加入常用，或切換「附近空位」"
                lastError != null -> "載入失敗" to (lastError ?: "請點「重新整理」重試")
                else -> "暫無符合之常用停車場資料" to "請點上方「重新整理」重試"
            }
            items.add(buildInfoItem("${INFO_PREFIX}empty_fav", title, subtitle, R.drawable.ic_car_tab_favorites))
            return items
        }

        val timeSuffix = lastUpdatedTime?.let { "・更新 $it" } ?: ""
        val groupTitle = "常用共 ${favoriteLots.size} 處$timeSuffix"
        for (lot in favoriteLots) {
            items.add(buildParkingLotRow(lot, groupTitle))
        }
        return items
    }

    private fun buildParkingLotRow(
        lot: ParkingLot,
        groupTitle: String
    ): MediaBrowserCompat.MediaItem {
        val extras = Bundle().apply {
            putString(MediaConstants.DESCRIPTION_EXTRAS_KEY_CONTENT_STYLE_GROUP_TITLE, groupTitle)
            putInt(
                MediaConstants.DESCRIPTION_EXTRAS_KEY_CONTENT_STYLE_BROWSABLE,
                MediaConstants.DESCRIPTION_EXTRAS_VALUE_CONTENT_STYLE_LIST_ITEM
            )
        }
        val desc = MediaDescriptionCompat.Builder()
            .setMediaId("$LOT_PREFIX${lot.id}")
            .setTitle(lot.name)
            .setSubtitle(ParkingMediaFormatter.formatLotSubtitle(lot))
            .setIconUri(ParkingBadgeProvider.buildBadgeUri(lot))
            .setExtras(extras)
            .build()
        return MediaBrowserCompat.MediaItem(desc, MediaBrowserCompat.MediaItem.FLAG_BROWSABLE)
    }

    private fun buildLotDetailItems(
        lotId: String,
        statusNote: String?
    ): MutableList<MediaBrowserCompat.MediaItem> {
        val lot = allLots.firstOrNull { it.id == lotId }
            ?: return mutableListOf(
                buildInfoItem(
                    "${INFO_PREFIX}missing_$lotId",
                    "找不到此停車場資料",
                    "請返回清單並點「重新整理」",
                    R.drawable.ic_car_tab_refresh
                )
            )

        val groupTitle = buildString {
            append(lot.name)
            if (statusNote != null) {
                append("・$statusNote")
            } else if (lastUpdatedTime != null) {
                append("・更新 $lastUpdatedTime")
            }
        }

        val items = mutableListOf<MediaBrowserCompat.MediaItem>()

        // 1. Live availability row (with matching red/orange/green badge!)
        val availExtras = Bundle().apply {
            putString(MediaConstants.DESCRIPTION_EXTRAS_KEY_CONTENT_STYLE_GROUP_TITLE, groupTitle)
        }
        val availSub = buildString {
            append("即時汽車空位")
            if (lastUpdatedTime != null) append(" · 最後更新 $lastUpdatedTime")
            append("（點下方可立即重抓）")
        }
        items.add(
            MediaBrowserCompat.MediaItem(
                MediaDescriptionCompat.Builder()
                    .setMediaId("${LOT_REFRESH_PREFIX}${lot.id}")
                    .setTitle(ParkingMediaFormatter.formatAvailabilityDetailTitle(lot))
                    .setSubtitle(availSub)
                    .setIconUri(ParkingBadgeProvider.buildBadgeUri(lot))
                    .setExtras(availExtras)
                    .build(),
                MediaBrowserCompat.MediaItem.FLAG_BROWSABLE
            )
        )

        // 2. Car price headline & detail
        val priceDetail = lot.priceDetail?.takeIf { it.isNotBlank() } ?: "無補充費率說明"
        items.add(
            buildDetailRow(
                mediaId = "${LOT_PRICE_FULL_PREFIX}${lot.id}",
                title = lot.priceHeadline.ifBlank { "依現場公告計費" },
                subtitle = priceDetail,
                iconRes = R.drawable.ic_car_info_price,
                groupTitle = groupTitle
            )
        )

        // 3. Location & address
        items.add(
            buildDetailRow(
                mediaId = "${INFO_PREFIX}addr_${lot.id}",
                title = ParkingMediaFormatter.formatLocationDetailTitle(lot),
                subtitle = lot.address.ifBlank { "無地址資料" },
                iconRes = R.drawable.ic_car_tab_nearby,
                groupTitle = groupTitle
            )
        )

        // 4. Service hours
        if (lot.serviceTime.isNotBlank()) {
            items.add(
                buildDetailRow(
                    mediaId = "${INFO_PREFIX}time_${lot.id}",
                    title = "營業時間",
                    subtitle = lot.serviceTime,
                    iconRes = R.drawable.ic_car_info_time,
                    groupTitle = groupTitle
                )
            )
        }

        // 5. Refresh single lot / live feed action
        items.add(
            buildDetailRow(
                mediaId = "${LOT_REFRESH_PREFIX}${lot.id}",
                title = "立即更新此站車位",
                subtitle = "重新向雙北官網抓取最新剩餘格數",
                iconRes = R.drawable.ic_car_tab_refresh,
                groupTitle = "快速操作"
            )
        )

        // 6. Toggle favorite action (synced with phone app)
        val isFav = lot.id in favoriteOrder
        items.add(
            buildDetailRow(
                mediaId = "${LOT_FAV_TOGGLE_PREFIX}${lot.id}",
                title = if (isFav) "移出常用停車場" else "加入常用停車場",
                subtitle = if (isFav) "目前已在「常用車位」清單中" else "加入後會同步顯示於手機與車機常用清單",
                iconRes = R.drawable.ic_car_tab_favorites,
                groupTitle = "快速操作"
            )
        )

        return items
    }

    private fun buildPriceDetailRows(lot: ParkingLot?): MutableList<MediaBrowserCompat.MediaItem> {
        if (lot == null) {
            return mutableListOf(buildInfoItem("${INFO_PREFIX}no_price", "無費率資料", "", R.drawable.ic_car_info_price))
        }
        val items = mutableListOf<MediaBrowserCompat.MediaItem>()
        items.add(
            buildDetailRow(
                mediaId = "${INFO_PREFIX}price_head_${lot.id}",
                title = lot.priceHeadline.ifBlank { "依現場公告計費" },
                subtitle = "汽車主要費率",
                iconRes = R.drawable.ic_car_info_price,
                groupTitle = "${lot.name}・完整費率"
            )
        )
        val fullText = (lot.priceDetail ?: lot.payEx).trim()
        if (fullText.isNotBlank()) {
            // Split into readable 40-char chunks for car screen legibility
            val chunks = fullText.split(Regex("""[。\n；;]+"""))
                .map { it.trim() }
                .filter { it.isNotEmpty() }
                .ifEmpty { listOf(fullText) }
            chunks.forEachIndexed { idx, line ->
                items.add(
                    buildDetailRow(
                        mediaId = "${INFO_PREFIX}price_line_${lot.id}_$idx",
                        title = line,
                        subtitle = "費率說明 ${idx + 1}/${chunks.size}",
                        iconRes = R.drawable.ic_car_info_price,
                        groupTitle = "${lot.name}・完整費率"
                    )
                )
            }
        }
        return items
    }

    private fun buildTabItem(
        mediaId: String,
        title: String,
        subtitle: String,
        @DrawableRes iconRes: Int
    ): MediaBrowserCompat.MediaItem {
        val extras = Bundle().apply {
            putInt(
                MediaConstants.DESCRIPTION_EXTRAS_KEY_CONTENT_STYLE_BROWSABLE,
                MediaConstants.DESCRIPTION_EXTRAS_VALUE_CONTENT_STYLE_LIST_ITEM
            )
        }
        val desc = MediaDescriptionCompat.Builder()
            .setMediaId(mediaId)
            .setTitle(title)
            .setSubtitle(subtitle)
            .setIconUri(drawableResUri(iconRes))
            .setExtras(extras)
            .build()
        return MediaBrowserCompat.MediaItem(desc, MediaBrowserCompat.MediaItem.FLAG_BROWSABLE)
    }

    private fun buildDetailRow(
        mediaId: String,
        title: String,
        subtitle: String,
        @DrawableRes iconRes: Int,
        groupTitle: String
    ): MediaBrowserCompat.MediaItem {
        val extras = Bundle().apply {
            putString(MediaConstants.DESCRIPTION_EXTRAS_KEY_CONTENT_STYLE_GROUP_TITLE, groupTitle)
        }
        val desc = MediaDescriptionCompat.Builder()
            .setMediaId(mediaId)
            .setTitle(title)
            .setSubtitle(subtitle)
            .setIconUri(drawableResUri(iconRes))
            .setExtras(extras)
            .build()
        return MediaBrowserCompat.MediaItem(desc, MediaBrowserCompat.MediaItem.FLAG_BROWSABLE)
    }

    private fun buildInfoItem(
        mediaId: String,
        title: String,
        subtitle: String,
        @DrawableRes iconRes: Int
    ): MediaBrowserCompat.MediaItem {
        val desc = MediaDescriptionCompat.Builder()
            .setMediaId(mediaId)
            .setTitle(title)
            .setSubtitle(subtitle)
            .setIconUri(drawableResUri(iconRes))
            .build()
        return MediaBrowserCompat.MediaItem(desc, MediaBrowserCompat.MediaItem.FLAG_BROWSABLE)
    }

    private fun drawableResUri(@DrawableRes resId: Int): Uri {
        return Uri.Builder()
            .scheme(ContentResolver.SCHEME_ANDROID_RESOURCE)
            .authority(resources.getResourcePackageName(resId))
            .appendPath(resources.getResourceTypeName(resId))
            .appendPath(resources.getResourceEntryName(resId))
            .build()
    }

    private suspend fun ensureDataLoaded(forceRefresh: Boolean) {
        fetchMutex.withLock {
            val now = System.currentTimeMillis()
            val isFresh = allLots.isNotEmpty() && (now - lastFetchedAtMs) < CACHE_TTL_MS
            if (!forceRefresh && isFresh) return

            favoriteOrder = readFavoriteOrder()
            val location = if (hasLocationPermission()) getCurrentOrLastLocation() else null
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
                lastUpdatedTime = SimpleDateFormat("HH:mm", Locale.TAIWAN).format(Date())
                lastFetchedAtMs = System.currentTimeMillis()
                lastError = null
            } catch (e: Exception) {
                lastError = "無法連線至雙北停車 API，請點「重新整理」重試"
            }
        }
    }

    private fun readFavoriteOrder(): List<String> {
        val prefs = getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val raw = prefs.getString(KEY_FAVORITE_ORDER, null)
        return if (raw != null) {
            if (raw.isBlank()) emptyList()
            else raw.split(ORDER_DELIMITER).filter { it.isNotBlank() }.distinct()
        } else {
            prefs.getStringSet(KEY_FAVORITE_IDS_LEGACY, emptySet())?.toList() ?: emptyList()
        }
    }

    private fun refreshFavoritesOrderFromPrefs() {
        favoriteOrder = readFavoriteOrder()
        favoriteLots = ParkingViewModel.computeFavoriteLots(allLots, favoriteOrder)
    }

    private fun toggleFavorite(lotId: String): Boolean {
        val prefs = getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val current = readFavoriteOrder().toMutableList()
        val added = if (lotId in current) {
            current.removeAll { it == lotId }
            false
        } else {
            current.add(lotId)
            true
        }
        prefs.edit()
            .putString(KEY_FAVORITE_ORDER, current.joinToString(ORDER_DELIMITER))
            .apply()
        return added
    }

    private fun hasLocationPermission(): Boolean {
        val fine = ContextCompat.checkSelfPermission(
            this, Manifest.permission.ACCESS_FINE_LOCATION
        ) == PackageManager.PERMISSION_GRANTED
        val coarse = ContextCompat.checkSelfPermission(
            this, Manifest.permission.ACCESS_COARSE_LOCATION
        ) == PackageManager.PERMISSION_GRANTED
        return fine || coarse
    }

    @SuppressLint("MissingPermission")
    private suspend fun getCurrentOrLastLocation(): Location? {
        val fusedClient = LocationServices.getFusedLocationProviderClient(this)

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

        val lm = getSystemService(Context.LOCATION_SERVICE) as? LocationManager
        return listOf(LocationManager.GPS_PROVIDER, LocationManager.NETWORK_PROVIDER)
            .mapNotNull { provider -> runCatching { lm?.getLastKnownLocation(provider) }.getOrNull() }
            .maxByOrNull { it.time }
    }

    /**
     * Intentionally ignores all playback commands so Android Auto's "auto-play" or
     * stray taps can never hijack AudioFocus or pause the user's music player.
     */
    private class NoAudioSessionCallback : MediaSessionCompat.Callback() {
        override fun onPlay() = Unit
        override fun onPlayFromMediaId(mediaId: String?, extras: Bundle?) = Unit
        override fun onPlayFromSearch(query: String?, extras: Bundle?) = Unit
        override fun onPause() = Unit
        override fun onStop() = Unit
        override fun onSkipToNext() = Unit
        override fun onSkipToPrevious() = Unit
    }
}
