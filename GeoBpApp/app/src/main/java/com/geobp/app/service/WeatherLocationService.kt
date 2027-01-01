package com.geobp.app.service

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.location.Geocoder
import android.location.Location
import android.location.LocationManager
import androidx.core.content.ContextCompat
import com.geobp.app.data.WeatherInfo
import com.google.android.gms.location.LocationServices
import com.google.android.gms.location.Priority
import com.google.android.gms.tasks.CancellationTokenSource
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.util.Locale
import java.util.concurrent.TimeUnit
import kotlin.coroutines.resume

class WeatherLocationService(private val context: Context) {

    private val client = OkHttpClient.Builder()
        .connectTimeout(8, TimeUnit.SECONDS)
        .readTimeout(8, TimeUnit.SECONDS)
        .build()

    fun hasLocationPermission(): Boolean {
        val fine = ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED
        val coarse = ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED
        return fine || coarse
    }

    suspend fun fetchCurrentWeather(): Result<WeatherInfo> = withContext(Dispatchers.IO) {
        try {
            var lat: Double? = null
            var lon: Double? = null
            var locName = ""

            // 1. Try device GPS / Network location if permission is granted
            if (hasLocationPermission()) {
                val loc = getDeviceLocation()
                if (loc != null) {
                    lat = loc.latitude
                    lon = loc.longitude
                    locName = reverseGeocode(lat, lon)
                }
            }

            // 2. Fallback to IP geolocation if GPS unavailable or permission denied
            if (lat == null || lon == null) {
                val ipGeo = fetchIpLocation()
                if (ipGeo != null) {
                    lat = ipGeo.first
                    lon = ipGeo.second
                    if (locName.isBlank()) locName = ipGeo.third
                }
            }

            if (lat == null || lon == null) {
                return@withContext Result.failure(IllegalStateException("無法取得目前位置，請開啟定位或網路"))
            }

            // 3. If Geocoder didn't yield a Chinese place name, try lightweight reverse geocode API
            if (locName.isBlank()) {
                locName = fetchOnlineReverseGeocode(lat, lon)
            }

            // 4. Query Open-Meteo for real-time local temperature
            val url = "https://api.open-meteo.com/v1/forecast" +
                "?latitude=${String.format(Locale.US, "%.4f", lat)}" +
                "&longitude=${String.format(Locale.US, "%.4f", lon)}" +
                "&current=temperature_2m,weather_code&timezone=auto"
            val req = Request.Builder().url(url).get().build()
            val body = client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) {
                    return@withContext Result.failure(IllegalStateException("氣象服務回應錯誤 (${resp.code})"))
                }
                resp.body?.string().orEmpty()
            }

            val json = JSONObject(body)
            val current = json.getJSONObject("current")
            val temp = current.getDouble("temperature_2m")
            val weatherCode = current.optInt("weather_code", 0)

            Result.success(
                WeatherInfo(
                    temperature = temp,
                    locationName = locName.ifBlank { "目前地區" },
                    weatherCode = weatherCode,
                    updatedAtMillis = System.currentTimeMillis()
                )
            )
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    @SuppressLint("MissingPermission")
    private suspend fun getDeviceLocation(): Location? {
        // Try FusedLocationProviderClient current location (short timeout)
        val fused = runCatching { LocationServices.getFusedLocationProviderClient(context) }.getOrNull()
        if (fused != null) {
            val fresh = withTimeoutOrNull(4500L) {
                suspendCancellableCoroutine<Location?> { cont ->
                    val cts = CancellationTokenSource()
                    cont.invokeOnCancellation { cts.cancel() }
                    fused.getCurrentLocation(Priority.PRIORITY_BALANCED_POWER_ACCURACY, cts.token)
                        .addOnSuccessListener { if (cont.isActive) cont.resume(it) }
                        .addOnFailureListener { if (cont.isActive) cont.resume(null) }
                }
            }
            if (fresh != null) return fresh

            val last = withTimeoutOrNull(2000L) {
                suspendCancellableCoroutine<Location?> { cont ->
                    fused.lastLocation
                        .addOnSuccessListener { if (cont.isActive) cont.resume(it) }
                        .addOnFailureListener { if (cont.isActive) cont.resume(null) }
                }
            }
            if (last != null) return last
        }

        // Fallback to Android LocationManager
        return runCatching {
            val lm = context.getSystemService(Context.LOCATION_SERVICE) as? LocationManager ?: return null
            val providers = listOf(
                LocationManager.GPS_PROVIDER,
                LocationManager.NETWORK_PROVIDER,
                LocationManager.PASSIVE_PROVIDER
            )
            providers.mapNotNull { p ->
                runCatching { lm.getLastKnownLocation(p) }.getOrNull()
            }.maxByOrNull { it.time }
        }.getOrNull()
    }

    @Suppress("DEPRECATION")
    private fun reverseGeocode(lat: Double, lon: Double): String {
        return runCatching {
            if (!Geocoder.isPresent()) return ""
            val geocoder = Geocoder(context, Locale.TRADITIONAL_CHINESE)
            val list = geocoder.getFromLocation(lat, lon, 1)
            val addr = list?.firstOrNull() ?: return ""
            val admin = addr.adminArea.orEmpty().trim()
            val subAdmin = addr.subAdminArea.orEmpty().trim()
            val locality = addr.locality.orEmpty().trim()
            val subLocality = addr.subLocality.orEmpty().trim()

            // Typical Taiwan address: adminArea="臺北市" or "新北市", locality/subLocality="信義區"/"板橋區"
            val city = when {
                admin.isNotEmpty() -> admin
                subAdmin.isNotEmpty() -> subAdmin
                else -> locality
            }
            val district = when {
                subLocality.isNotEmpty() && subLocality != city -> subLocality
                locality.isNotEmpty() && locality != city -> locality
                else -> ""
            }
            listOf(city, district).filter { it.isNotEmpty() }.joinToString(" ")
        }.getOrDefault("")
    }

    private fun fetchOnlineReverseGeocode(lat: Double, lon: Double): String {
        return runCatching {
            val url = "https://api.bigdatacloud.net/data/reverse-geocode-client" +
                "?latitude=${String.format(Locale.US, "%.4f", lat)}" +
                "&longitude=${String.format(Locale.US, "%.4f", lon)}" +
                "&localityLanguage=zh-Hant"
            val req = Request.Builder().url(url).get().build()
            val body = client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return ""
                resp.body?.string().orEmpty()
            }
            val obj = JSONObject(body)
            val city = obj.optString("principalSubdivision", "").ifBlank { obj.optString("city", "") }
            val locality = obj.optString("locality", "")
            listOf(city, locality)
                .map { it.trim() }
                .filter { it.isNotEmpty() }
                .distinct()
                .joinToString(" ")
        }.getOrDefault("")
    }

    private fun fetchIpLocation(): Triple<Double, Double, String>? {
        // Primary: geojs.io
        runCatching {
            val req = Request.Builder().url("https://get.geojs.io/v1/ip/geo.json").get().build()
            client.newCall(req).execute().use { resp ->
                if (resp.isSuccessful) {
                    val obj = JSONObject(resp.body?.string().orEmpty())
                    val lat = obj.optString("latitude").toDoubleOrNull()
                    val lon = obj.optString("longitude").toDoubleOrNull()
                    val city = obj.optString("city", "").ifBlank { obj.optString("region", "") }
                    if (lat != null && lon != null) return Triple(lat, lon, city)
                }
            }
        }
        // Secondary: ipwho.is
        runCatching {
            val req = Request.Builder().url("https://ipwho.is/").get().build()
            client.newCall(req).execute().use { resp ->
                if (resp.isSuccessful) {
                    val obj = JSONObject(resp.body?.string().orEmpty())
                    if (obj.optBoolean("success", false)) {
                        val lat = obj.optDouble("latitude", Double.NaN)
                        val lon = obj.optDouble("longitude", Double.NaN)
                        val city = obj.optString("city", "").ifBlank { obj.optString("region", "") }
                        if (!lat.isNaN() && !lon.isNaN()) return Triple(lat, lon, city)
                    }
                }
            }
        }
        return null
    }
}
