package com.taipeiparking.app.car

import com.taipeiparking.app.model.ParkingLot
import com.taipeiparking.app.util.GeoUtils

enum class BadgeColor(val token: String) {
    GREEN("green"),
    ORANGE("orange"),
    RED("red"),
    GRAY("gray")
}

data class BadgeSpec(
    val color: BadgeColor,
    val primaryText: String,
    val subText: String,
    val pathToken: String
)

object ParkingMediaFormatter {

    fun badgeSpecFor(lot: ParkingLot): BadgeSpec {
        return when {
            !lot.hasRealTimeCar -> BadgeSpec(
                color = BadgeColor.GRAY,
                primaryText = "無",
                subText = "無即時",
                pathToken = "na"
            )
            lot.availableCar <= 0 -> BadgeSpec(
                color = BadgeColor.RED,
                primaryText = "滿",
                subText = "0 格",
                pathToken = "full"
            )
            lot.availableCar <= 10 -> BadgeSpec(
                color = BadgeColor.ORANGE,
                primaryText = lot.availableCar.toString(),
                subText = "偏少",
                pathToken = lot.availableCar.toString()
            )
            lot.availableCar > 999 -> BadgeSpec(
                color = BadgeColor.GREEN,
                primaryText = "999+",
                subText = "空位",
                pathToken = "999plus"
            )
            else -> BadgeSpec(
                color = BadgeColor.GREEN,
                primaryText = lot.availableCar.toString(),
                subText = "空位",
                pathToken = lot.availableCar.toString()
            )
        }
    }

    /**
     * Strictly validates and parses content provider badge URI segments:
     * content://com.taipeiparking.app.carbadge/badge/{colorToken}/{labelToken}
     */
    fun parseBadgePath(colorToken: String?, labelToken: String?): BadgeSpec? {
        val color = BadgeColor.entries.firstOrNull { it.token == colorToken } ?: return null
        val token = labelToken ?: return null
        return when {
            token == "na" -> BadgeSpec(BadgeColor.GRAY, "無", "無即時", "na")
            token == "full" -> BadgeSpec(BadgeColor.RED, "滿", "0 格", "full")
            token == "999plus" -> BadgeSpec(BadgeColor.GREEN, "999+", "空位", "999plus")
            token.matches(Regex("""^\d{1,3}$""")) -> {
                val sub = when (color) {
                    BadgeColor.ORANGE -> "偏少"
                    BadgeColor.RED -> "0 格"
                    BadgeColor.GRAY -> "無即時"
                    BadgeColor.GREEN -> "空位"
                }
                BadgeSpec(color, token, sub, token)
            }
            else -> null
        }
    }

    fun formatLotSubtitle(lot: ParkingLot): String {
        val parts = mutableListOf<String>()
        if (lot.hasDistance) {
            parts.add(GeoUtils.formatDistance(lot.distanceMeters))
        }
        val status = when {
            !lot.hasRealTimeCar -> "總 ${lot.totalCar} 格（無即時）"
            lot.availableCar <= 0 -> "已滿 0/${lot.totalCar}"
            lot.availableCar <= 10 -> "剩 ${lot.availableCar}/${lot.totalCar}（偏少）"
            else -> "剩 ${lot.availableCar}/${lot.totalCar} 格"
        }
        parts.add(status)
        if (lot.priceHeadline.isNotBlank()) {
            parts.add(lot.priceHeadline)
        }
        return parts.joinToString(" · ")
    }

    fun formatAvailabilityDetailTitle(lot: ParkingLot): String {
        return when {
            !lot.hasRealTimeCar -> "總汽車格 ${lot.totalCar} 格（暫無即時車位）"
            lot.availableCar <= 0 -> "已滿（0 / ${lot.totalCar} 格）"
            lot.availableCar <= 10 -> "剩餘 ${lot.availableCar} / ${lot.totalCar} 格（車位偏少）"
            else -> "剩餘 ${lot.availableCar} / ${lot.totalCar} 格（尚有空位）"
        }
    }

    fun formatLocationDetailTitle(lot: ParkingLot): String {
        val region = "${lot.city.label} ${lot.area}".trim()
        return if (lot.hasDistance) {
            "$region · 距離約 ${GeoUtils.formatDistance(lot.distanceMeters)}"
        } else {
            region.ifBlank { "停車場位置" }
        }
    }
}
