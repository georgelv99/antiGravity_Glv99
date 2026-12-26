package com.taipeiparking.app.data

import com.taipeiparking.app.model.City
import com.taipeiparking.app.model.ParkingLot
import com.taipeiparking.app.util.GeoUtils
import com.taipeiparking.app.util.PriceParser
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import okhttp3.Cookie
import okhttp3.CookieJar
import okhttp3.HttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import kotlin.math.abs

class ParkingRepository {

    companion object {
        // Live New Taipei City website API (same source as ntpcparking.ntpc.gov.tw/smartParking_Task/ATIS)
        private const val NTPC_LIVE_API_URL =
            "https://www.ntpcparking.ntpc.gov.tw/SmartParking_Task/api/ParkingAPI"

        // Static New Taipei OpenData used ONLY to supplement hourly fee text (PAYEX) & district name
        private const val NTPC_STATIC_BASE =
            "https://data.ntpc.gov.tw/api/datasets/b1464ef0-9c7c-4a6f-abf7-6bdf32847e68/json"
        private const val NTPC_PAGE_SIZE = 1000

        // Live Taipei City website API (same source as itaipeiparking.pma.gov.taipei)
        private const val ITAIPEI_HOME_URL = "https://itaipeiparking.pma.gov.taipei/"
        private const val ITAIPEI_GET_PARKS_FMT =
            "https://itaipeiparking.pma.gov.taipei/w1/GetParks/%s/%s/car/%d"

        // Static Taipei catalog used ONLY for remote keyword search index & baseline metadata
        private const val TAIPEI_STATIC_DESC_URL =
            "https://tcgbusfs.blob.core.windows.net/blobtcmsv/TCMSV_alldesc.json"

        const val MAX_NEARBY_RESULTS = 20

        // Taipei City approximate bounding box (with generous buffer for nearby border lots)
        private const val TAIPEI_MIN_LAT = 24.94
        private const val TAIPEI_MAX_LAT = 25.23
        private const val TAIPEI_MIN_LON = 121.43
        private const val TAIPEI_MAX_LON = 121.68

        private val districtRegex = Regex("""(?:新北市|臺北市|台北市)?([\u4e00-\u9fa5]{1,3}區)""")
        private val csrfRegex = Regex(
            """csrfToken\s*=\s*['"]([^'"]+)['"]|__RequestVerificationToken[^>]*value="([^"]+)""""
        )
    }

    private class MemoryCookieJar : CookieJar {
        private val store = ConcurrentHashMap<String, MutableList<Cookie>>()

        override fun saveFromResponse(url: HttpUrl, cookies: List<Cookie>) {
            val host = url.host
            val list = store.getOrPut(host) { mutableListOf() }
            synchronized(list) {
                for (c in cookies) {
                    list.removeAll { it.name == c.name && it.path == c.path }
                    list.add(c)
                }
            }
        }

        override fun loadForRequest(url: HttpUrl): List<Cookie> {
            val list = store[url.host] ?: return emptyList()
            synchronized(list) {
                val now = System.currentTimeMillis()
                list.removeAll { it.expiresAt < now }
                return list.toList()
            }
        }

        fun clear() {
            store.clear()
        }
    }

    private val cookieJar = MemoryCookieJar()

    private val client = OkHttpClient.Builder()
        .cookieJar(cookieJar)
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(25, TimeUnit.SECONDS)
        .build()

    private val iTaipeiAuthMutex = Mutex()

    @Volatile
    private var iTaipeiCsrfToken: String? = null

    @Volatile
    private var iTaipeiTokenFetchedAt: Long = 0L

    private data class StaticLot(
        val rawId: String,
        val city: City,
        val area: String,
        val name: String,
        val address: String,
        val totalCar: Int,
        val payEx: String,
        val serviceTime: String,
        val lat: Double,
        val lon: Double
    )

    private data class NtpcStaticExtra(
        val area: String,
        val payEx: String,
        val serviceTime: String
    )

    private data class LiveTaipeiEntry(
        val parkId: String,
        val name: String,
        val address: String,
        val payEx: String,
        val serviceTime: String,
        val lat: Double,
        val lon: Double,
        val totalCar: Int,
        val availableCar: Int
    )

    @Volatile
    private var cachedTaipeiStatic: List<StaticLot>? = null

    @Volatile
    private var cachedNtpcStaticExtras: Map<String, NtpcStaticExtra>? = null

    data class FetchResult(
        val allLots: List<ParkingLot>,
        val nearbyLots: List<ParkingLot>,
        val warnings: List<String>
    )

    suspend fun fetchAllParkingLots(
        userLat: Double?,
        userLon: Double?,
        favoriteIds: List<String> = emptyList(),
        forceReloadStatic: Boolean = false
    ): FetchResult = withContext(Dispatchers.IO) {
        val warnings = mutableListOf<String>()

        coroutineScope {
            // 1. Fetch live NTPC ParkingAPI + cached NTPC static PAYEX extras in parallel
            val ntpcLiveDeferred = async {
                runCatching { fetchNtpcLive() }
                    .onFailure { warnings.add("新北市即時車位載入失敗") }
                    .getOrDefault(emptyList())
            }

            val ntpcExtrasDeferred = async {
                runCatching {
                    if (!forceReloadStatic && cachedNtpcStaticExtras != null) {
                        cachedNtpcStaticExtras!!
                    } else {
                        fetchNtpcStaticExtras().also { cachedNtpcStaticExtras = it }
                    }
                }.getOrDefault(emptyMap())
            }

            // 2. Fetch Taipei static catalog (cached once per session for search & favorite coordinates)
            val taipeiStaticDeferred = async {
                runCatching {
                    if (!forceReloadStatic && cachedTaipeiStatic != null) {
                        cachedTaipeiStatic!!
                    } else {
                        fetchTaipeiStatic().also { cachedTaipeiStatic = it }
                    }
                }.onFailure {
                    warnings.add("臺北市停車場基本資料載入失敗")
                }.getOrDefault(emptyList())
            }

            // 3. Fetch live Taipei parks near user GPS immediately (parallel with above!)
            val taipeiNearUserDeferred = async {
                if (userLat != null && userLon != null && isNearTaipei(userLat, userLon)) {
                    runCatching { fetchTaipeiLiveNearUser(userLat, userLon) }
                        .onFailure { warnings.add("臺北市即時車位載入失敗") }
                        .getOrDefault(emptyMap())
                } else {
                    emptyMap()
                }
            }

            val ntpcLiveRaw = ntpcLiveDeferred.await()
            val ntpcExtras = ntpcExtrasDeferred.await()
            val taipeiStatic = taipeiStaticDeferred.await()
            val taipeiLiveMap = HashMap(taipeiNearUserDeferred.await())

            // 4. Also fetch live Taipei availability for any favorited Taipei lots not yet covered
            val favTaipeiRawIds = favoriteIds
                .filter { it.startsWith("${City.TAIPEI.name}_") }
                .map { it.removePrefix("${City.TAIPEI.name}_") }
                .filter { it !in taipeiLiveMap }
                .toSet()

            if (favTaipeiRawIds.isNotEmpty()) {
                val favStaticLots = taipeiStatic.filter { it.rawId in favTaipeiRawIds }
                if (favStaticLots.isNotEmpty()) {
                    val clusters = clusterCoordinates(favStaticLots.map { it.lat to it.lon })
                    val extraLive = runCatching { fetchTaipeiLiveAtPoints(clusters) }
                        .getOrDefault(emptyMap())
                    taipeiLiveMap.putAll(extraLive)
                }
            }

            val allLots = ArrayList<ParkingLot>(ntpcLiveRaw.size + taipeiStatic.size + 64)

            // Merge NTPC live lots (100% live from ntpcparking.ntpc.gov.tw)
            for (raw in ntpcLiveRaw) {
                val extra = ntpcExtras[raw.rawId]
                val area = extra?.area?.takeIf { it.isNotBlank() }
                    ?: districtRegex.find(raw.address)?.groupValues?.getOrNull(1)
                    ?: ""
                val effectivePayEx = chooseBestNtpcPayEx(raw.payEx, extra?.payEx)
                val parsed = PriceParser.parse(effectivePayEx)
                val dist = if (userLat != null && userLon != null) {
                    GeoUtils.distanceMeters(userLat, userLon, raw.lat, raw.lon)
                } else {
                    Float.MAX_VALUE
                }
                allLots.add(
                    ParkingLot(
                        id = "${City.NEW_TAIPEI.name}_${raw.rawId}",
                        city = City.NEW_TAIPEI,
                        area = area,
                        name = raw.name,
                        address = raw.address,
                        totalCar = raw.totalCar,
                        availableCar = raw.availableCar,
                        payEx = effectivePayEx,
                        priceHeadline = parsed.headline,
                        priceDetail = parsed.detail,
                        serviceTime = extra?.serviceTime?.takeIf { it.isNotBlank() } ?: raw.serviceTime,
                        latitude = raw.lat,
                        longitude = raw.lon,
                        distanceMeters = dist
                    )
                )
            }

            // Merge Taipei lots: live values from itaipeiparking.pma.gov.taipei override static catalog
            val seenTaipeiIds = HashSet<String>(taipeiStatic.size + taipeiLiveMap.size)
            for (staticLot in taipeiStatic) {
                seenTaipeiIds.add(staticLot.rawId)
                val live = taipeiLiveMap[staticLot.rawId]
                val totalCar = live?.totalCar?.takeIf { it > 0 } ?: staticLot.totalCar
                if (totalCar <= 0) continue
                val availCar = live?.availableCar ?: -9
                val payEx = live?.payEx?.takeIf { it.isNotBlank() } ?: staticLot.payEx
                val lat = live?.lat ?: staticLot.lat
                val lon = live?.lon ?: staticLot.lon
                val parsed = PriceParser.parse(payEx)
                val dist = if (userLat != null && userLon != null) {
                    GeoUtils.distanceMeters(userLat, userLon, lat, lon)
                } else {
                    Float.MAX_VALUE
                }
                allLots.add(
                    ParkingLot(
                        id = "${City.TAIPEI.name}_${staticLot.rawId}",
                        city = City.TAIPEI,
                        area = staticLot.area,
                        name = live?.name?.takeIf { it.isNotBlank() } ?: staticLot.name,
                        address = live?.address?.takeIf { it.isNotBlank() } ?: staticLot.address,
                        totalCar = totalCar,
                        availableCar = availCar,
                        payEx = payEx,
                        priceHeadline = parsed.headline,
                        priceDetail = parsed.detail,
                        serviceTime = live?.serviceTime?.takeIf { it.isNotBlank() } ?: staticLot.serviceTime,
                        latitude = lat,
                        longitude = lon,
                        distanceMeters = dist
                    )
                )
            }

            // Include any new Taipei lots returned by live API that weren't in the static catalog
            for ((rawId, live) in taipeiLiveMap) {
                if (rawId in seenTaipeiIds || live.totalCar <= 0) continue
                val parsed = PriceParser.parse(live.payEx)
                val area = districtRegex.find(live.address)?.groupValues?.getOrNull(1) ?: ""
                val dist = if (userLat != null && userLon != null) {
                    GeoUtils.distanceMeters(userLat, userLon, live.lat, live.lon)
                } else {
                    Float.MAX_VALUE
                }
                allLots.add(
                    ParkingLot(
                        id = "${City.TAIPEI.name}_$rawId",
                        city = City.TAIPEI,
                        area = area,
                        name = live.name,
                        address = live.address,
                        totalCar = live.totalCar,
                        availableCar = live.availableCar,
                        payEx = live.payEx,
                        priceHeadline = parsed.headline,
                        priceDetail = parsed.detail,
                        serviceTime = live.serviceTime,
                        latitude = live.lat,
                        longitude = live.lon,
                        distanceMeters = dist
                    )
                )
            }

            val nearby = if (userLat != null && userLon != null) {
                allLots
                    .asSequence()
                    .filter { it.hasRealTimeCar }
                    .sortedBy { it.distanceMeters }
                    .take(MAX_NEARBY_RESULTS)
                    .toList()
            } else {
                emptyList()
            }

            FetchResult(allLots = allLots, nearbyLots = nearby, warnings = warnings)
        }
    }

    /**
     * Hydrates live availability from itaipeiparking.pma.gov.taipei for specific Taipei parking lots
     * (used when searching remote Taipei locations or newly favoriting a Taipei lot).
     */
    suspend fun fetchLiveTaipeiUpdatesForLots(lots: List<ParkingLot>): Map<String, Pair<Int, Int>> =
        withContext(Dispatchers.IO) {
            val taipeiTargets = lots.filter { it.city == City.TAIPEI }
            if (taipeiTargets.isEmpty()) return@withContext emptyMap()

            val clusters = clusterCoordinates(
                taipeiTargets.map { it.latitude to it.longitude },
                maxClusters = 5
            )
            val liveMap = runCatching { fetchTaipeiLiveAtPoints(clusters) }
                .getOrDefault(emptyMap())

            val result = HashMap<String, Pair<Int, Int>>(liveMap.size)
            for ((rawId, entry) in liveMap) {
                result["${City.TAIPEI.name}_$rawId"] = entry.availableCar to entry.totalCar
            }
            result
        }

    private fun chooseBestNtpcPayEx(liveFare: String, staticPayEx: String?): String {
        val staticClean = staticPayEx?.trim().orEmpty()
        val liveClean = liveFare.trim()
        if (staticClean.isBlank()) return liveClean
        if (liveClean.isBlank()) return staticClean
        val liveHasHourly = liveClean.contains("時") || liveClean.contains("計時")
        val staticHasHourly = staticClean.contains("時") || staticClean.contains("計時") || staticClean.contains("免費")
        return if (!liveHasHourly && staticHasHourly) {
            staticClean
        } else {
            liveClean
        }
    }

    private fun isNearTaipei(lat: Double, lon: Double): Boolean {
        return lat in TAIPEI_MIN_LAT..TAIPEI_MAX_LAT && lon in TAIPEI_MIN_LON..TAIPEI_MAX_LON
    }

    private fun clusterCoordinates(
        points: List<Pair<Double, Double>>,
        radiusMeters: Float = 750f,
        maxClusters: Int = 8
    ): List<Pair<Double, Double>> {
        val centers = mutableListOf<Pair<Double, Double>>()
        for ((lat, lon) in points) {
            val covered = centers.any { (cLat, cLon) ->
                GeoUtils.distanceMeters(lat, lon, cLat, cLon) <= radiusMeters
            }
            if (!covered) {
                centers.add(lat to lon)
                if (centers.size >= maxClusters) break
            }
        }
        return centers
    }

    private suspend fun fetchTaipeiLiveNearUser(
        userLat: Double,
        userLon: Double
    ): Map<String, LiveTaipeiEntry> {
        val merged = HashMap<String, LiveTaipeiEntry>()
        merged.putAll(fetchTaipeiLiveAtPoint(userLat, userLon))

        // GetParks covers ~1 km radius; if fewer than 20 live lots nearby, also probe ~1.3 km N/S/E/W
        val liveCount = merged.values.count { it.availableCar >= 0 && it.totalCar > 0 }
        if (liveCount < MAX_NEARBY_RESULTS) {
            val dLat = 0.012 // ~1.33 km
            val dLon = 0.013 // ~1.31 km
            val offsets = listOf(
                (userLat + dLat) to userLon,
                (userLat - dLat) to userLon,
                userLat to (userLon + dLon),
                userLat to (userLon - dLon)
            ).filter { (lat, lon) -> isNearTaipei(lat, lon) }

            if (offsets.isNotEmpty()) {
                merged.putAll(fetchTaipeiLiveAtPoints(offsets))
            }
        }
        return merged
    }

    private suspend fun fetchTaipeiLiveAtPoints(
        points: List<Pair<Double, Double>>
    ): Map<String, LiveTaipeiEntry> = coroutineScope {
        ensureITaipeiToken(forceRefresh = false)
        val merged = HashMap<String, LiveTaipeiEntry>()
        val jobs = points.map { (lat, lon) ->
            async { runCatching { fetchTaipeiLiveAtPoint(lat, lon) }.getOrDefault(emptyMap()) }
        }
        for (part in jobs.awaitAll()) {
            merged.putAll(part)
        }
        merged
    }

    private suspend fun fetchTaipeiLiveAtPoint(
        lat: Double,
        lon: Double
    ): Map<String, LiveTaipeiEntry> = coroutineScope {
        ensureITaipeiToken(forceRefresh = false)
        // SelectType 1 = 公營/公有路外停車場, SelectType 2 = 民營路外停車場
        val publicJob = async { fetchITaipeiParksList(lat, lon, selectType = 1) }
        val privateJob = async { fetchITaipeiParksList(lat, lon, selectType = 2) }

        val map = HashMap<String, LiveTaipeiEntry>()
        for (entry in privateJob.await()) {
            map[entry.parkId] = entry
        }
        for (entry in publicJob.await()) {
            map[entry.parkId] = entry
        }
        map
    }

    private suspend fun ensureITaipeiToken(forceRefresh: Boolean): String {
        val now = System.currentTimeMillis()
        val existing = iTaipeiCsrfToken
        if (!forceRefresh && existing != null && (now - iTaipeiTokenFetchedAt) < 10 * 60 * 1000L) {
            return existing
        }
        return iTaipeiAuthMutex.withLock {
            val recheck = iTaipeiCsrfToken
            if (!forceRefresh && recheck != null && (System.currentTimeMillis() - iTaipeiTokenFetchedAt) < 10 * 60 * 1000L) {
                return@withLock recheck
            }
            if (forceRefresh) {
                cookieJar.clear()
            }
            val req = Request.Builder()
                .url(ITAIPEI_HOME_URL)
                .header("User-Agent", "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36")
                .build()
            val html = client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) throw IllegalStateException("iTaipei home HTTP ${resp.code}")
                resp.body?.string() ?: ""
            }
            val match = csrfRegex.find(html)
            val token = match?.groupValues?.drop(1)?.firstOrNull { it.isNotBlank() }
                ?: throw IllegalStateException("Unable to read iTaipei CSRF token")
            iTaipeiCsrfToken = token
            iTaipeiTokenFetchedAt = System.currentTimeMillis()
            token
        }
    }

    private suspend fun fetchITaipeiParksList(
        lat: Double,
        lon: Double,
        selectType: Int
    ): List<LiveTaipeiEntry> {
        val url = String.format(
            java.util.Locale.US,
            ITAIPEI_GET_PARKS_FMT,
            String.format(java.util.Locale.US, "%.5f", lon),
            String.format(java.util.Locale.US, "%.5f", lat),
            selectType
        )

        var token = ensureITaipeiToken(forceRefresh = false)
        var body = executeITaipeiGet(url, token)
        if (body == null) {
            // Token/session may have expired -> refresh once and retry
            token = ensureITaipeiToken(forceRefresh = true)
            body = executeITaipeiGet(url, token) ?: return emptyList()
        }

        val arr = JSONArray(body)
        val result = ArrayList<LiveTaipeiEntry>(arr.length())
        for (i in 0 until arr.length()) {
            val obj = arr.optJSONObject(i) ?: continue
            val parkId = obj.optString("parkId").trim()
            val name = obj.optString("parkName").trim()
            if (parkId.isEmpty() || name.isEmpty()) continue
            val pLat = obj.optDouble("lat", Double.NaN)
            val pLon = obj.optDouble("lon", Double.NaN)
            if (pLat.isNaN() || pLon.isNaN() || abs(pLat) < 1.0) continue
            val totalCar = obj.optInt("carTotalNum", 0)
            val availCar = obj.optInt("carRemainderNum", -9)
            result.add(
                LiveTaipeiEntry(
                    parkId = parkId,
                    name = name,
                    address = obj.optString("address").takeUnless { it == "null" }?.trim().orEmpty(),
                    payEx = obj.optString("payex").takeUnless { it == "null" }?.trim().orEmpty(),
                    serviceTime = obj.optString("servicetime").takeUnless { it == "null" }?.trim().orEmpty(),
                    lat = pLat,
                    lon = pLon,
                    totalCar = totalCar,
                    availableCar = availCar
                )
            )
        }
        return result
    }

    private fun executeITaipeiGet(url: String, csrfToken: String): String? {
        val req = Request.Builder()
            .url(url)
            .header("Accept", "application/json")
            .header("Content-Type", "application/json")
            .header("X-CSRF-TOKEN", csrfToken)
            .header("Referer", ITAIPEI_HOME_URL)
            .header("User-Agent", "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36")
            .build()
        client.newCall(req).execute().use { resp ->
            if (resp.code == 400 || resp.code == 401 || resp.code == 403) {
                return null
            }
            if (!resp.isSuccessful) {
                throw IllegalStateException("iTaipei HTTP ${resp.code}")
            }
            return resp.body?.string() ?: "[]"
        }
    }

    private data class NtpcLiveRaw(
        val rawId: String,
        val name: String,
        val address: String,
        val totalCar: Int,
        val availableCar: Int,
        val payEx: String,
        val serviceTime: String,
        val lat: Double,
        val lon: Double
    )

    private fun fetchNtpcLive(): List<NtpcLiveRaw> {
        val body = httpGet(NTPC_LIVE_API_URL)
        val arr = JSONArray(body)
        val result = ArrayList<NtpcLiveRaw>(arr.length())
        for (i in 0 until arr.length()) {
            val obj = arr.optJSONObject(i) ?: continue
            val id = obj.optString("ID").trim()
            val name = obj.optString("Name").takeUnless { it.isBlank() || it == "null" }
                ?: obj.optString("Position").trim()
            if (id.isEmpty() || name.isEmpty()) continue

            // NTPC ParkingAPI uses X = latitude, Y = longitude
            val lat = obj.optDouble("X", Double.NaN)
            val lon = obj.optDouble("Y", Double.NaN)
            if (lat.isNaN() || lon.isNaN() || lat < 21.5 || lat > 26.0 || lon < 119.0 || lon > 123.0) {
                continue
            }

            val totalCar = obj.optInt("TotalSpaces", 0)
            if (totalCar <= 0) continue

            val availCar = if (obj.isNull("AvailableSpaces")) {
                -9
            } else {
                obj.optInt("AvailableSpaces", -9)
            }

            val address = obj.optString("Address").takeUnless { it == "null" }?.trim().orEmpty()
            val fareDesc = obj.optString("FareDescription").takeUnless { it == "null" }?.trim().orEmpty()

            result.add(
                NtpcLiveRaw(
                    rawId = id,
                    name = name.trim(),
                    address = address,
                    totalCar = totalCar,
                    availableCar = availCar,
                    payEx = fareDesc,
                    serviceTime = "24HR",
                    lat = lat,
                    lon = lon
                )
            )
        }
        return result
    }

    private fun fetchNtpcStaticExtras(): Map<String, NtpcStaticExtra> {
        val map = HashMap<String, NtpcStaticExtra>(1500)
        var page = 0
        while (page < 10) {
            val body = httpGet("$NTPC_STATIC_BASE?page=$page&size=$NTPC_PAGE_SIZE")
            val arr = JSONArray(body)
            if (arr.length() == 0) break
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                val id = obj.optString("ID").trim()
                if (id.isEmpty()) continue
                map[id] = NtpcStaticExtra(
                    area = obj.optString("AREA").trim(),
                    payEx = obj.optString("PAYEX").trim(),
                    serviceTime = obj.optString("SERVICETIME").trim()
                )
            }
            if (arr.length() < NTPC_PAGE_SIZE) break
            page++
        }
        return map
    }

    private fun fetchTaipeiStatic(): List<StaticLot> {
        val body = httpGet(TAIPEI_STATIC_DESC_URL)
        val root = JSONObject(body)
        val parks = root.optJSONObject("data")?.optJSONArray("park") ?: return emptyList()
        val result = ArrayList<StaticLot>(parks.length())
        for (i in 0 until parks.length()) {
            val obj = parks.optJSONObject(i) ?: continue
            val id = obj.optString("id").trim()
            val name = obj.optString("name").trim()
            if (id.isEmpty() || name.isEmpty()) continue
            val x = obj.optString("tw97x").toDoubleOrNull() ?: continue
            val y = obj.optString("tw97y").toDoubleOrNull() ?: continue
            val latLon = GeoUtils.twd97ToWgs84(x, y) ?: continue
            val totalCar = obj.optInt("totalcar", 0)
            if (totalCar <= 0) continue
            result.add(
                StaticLot(
                    rawId = id,
                    city = City.TAIPEI,
                    area = obj.optString("area").trim(),
                    name = name,
                    address = obj.optString("address").trim(),
                    totalCar = totalCar,
                    payEx = obj.optString("payex").trim(),
                    serviceTime = obj.optString("serviceTime").trim(),
                    lat = latLon.first,
                    lon = latLon.second
                )
            )
        }
        return result
    }

    private fun httpGet(url: String): String {
        val req = Request.Builder()
            .url(url)
            .header("Accept", "application/json")
            .header("Cache-Control", "no-cache")
            .build()
        client.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) {
                throw IllegalStateException("HTTP ${resp.code} for $url")
            }
            return resp.body?.string() ?: ""
        }
    }
}
