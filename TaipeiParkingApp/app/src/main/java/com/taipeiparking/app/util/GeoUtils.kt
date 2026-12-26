package com.taipeiparking.app.util

import android.location.Location
import kotlin.math.*

object GeoUtils {
    /**
     * Converts TWD97 (TM2, EPSG:3826, central meridian 121°E) coordinates to WGS84 (latitude, longitude).
     */
    fun twd97ToWgs84(x: Double, y: Double): Pair<Double, Double>? {
        if (x < 100000.0 || x > 450000.0 || y < 2400000.0 || y > 2900000.0) {
            return null
        }
        val a = 6378137.0
        val b = 6356752.314245
        val lon0 = Math.toRadians(121.0)
        val k0 = 0.9999
        val dx = 250000.0

        val e = sqrt(1.0 - (b * b) / (a * a))
        val e2 = e * e / (1.0 - e * e)

        val xAdj = x - dx
        val m = y / k0
        val mu = m / (a * (1.0 - e.pow(2) / 4.0 - 3.0 * e.pow(4) / 64.0 - 5.0 * e.pow(6) / 256.0))
        val e1 = (1.0 - sqrt(1.0 - e * e)) / (1.0 + sqrt(1.0 - e * e))

        val j1 = 3.0 * e1 / 2.0 - 27.0 * e1.pow(3) / 32.0
        val j2 = 21.0 * e1.pow(2) / 16.0 - 55.0 * e1.pow(4) / 32.0
        val j3 = 151.0 * e1.pow(3) / 96.0
        val j4 = 1097.0 * e1.pow(4) / 512.0

        val fp = mu + j1 * sin(2.0 * mu) + j2 * sin(4.0 * mu) + j3 * sin(6.0 * mu) + j4 * sin(8.0 * mu)

        val c1 = e2 * cos(fp).pow(2)
        val t1 = tan(fp).pow(2)
        val r1 = a * (1.0 - e * e) / (1.0 - e * e * sin(fp).pow(2)).pow(1.5)
        val n1 = a / sqrt(1.0 - e * e * sin(fp).pow(2))
        val d = xAdj / (n1 * k0)

        val q1 = n1 * tan(fp) / r1
        val q2 = d * d / 2.0
        val q3 = (5.0 + 3.0 * t1 + 10.0 * c1 - 4.0 * c1 * c1 - 9.0 * e2) * d.pow(4) / 24.0
        val q4 = (61.0 + 90.0 * t1 + 298.0 * c1 + 45.0 * t1 * t1 - 3.0 * c1 * c1 - 252.0 * e2) * d.pow(6) / 720.0
        val latRad = fp - q1 * (q2 - q3 + q4)

        val q5 = d
        val q6 = (1.0 + 2.0 * t1 + c1) * d.pow(3) / 6.0
        val q7 = (5.0 - 2.0 * c1 + 28.0 * t1 - 3.0 * c1 * c1 + 8.0 * e2 + 24.0 * t1 * t1) * d.pow(5) / 120.0
        val lonRad = lon0 + (q5 - q6 + q7) / cos(fp)

        val lat = Math.toDegrees(latRad)
        val lon = Math.toDegrees(lonRad)
        if (lat < 21.5 || lat > 26.0 || lon < 119.0 || lon > 123.0) {
            return null
        }
        return lat to lon
    }

    fun distanceMeters(lat1: Double, lon1: Double, lat2: Double, lon2: Double): Float {
        val result = FloatArray(1)
        Location.distanceBetween(lat1, lon1, lat2, lon2, result)
        return result[0]
    }

    fun formatDistance(meters: Float): String {
        return if (meters < 1000f) {
            "${meters.roundToInt()} 公尺"
        } else {
            String.format("%.2f 公里", meters / 1000f)
        }
    }
}
