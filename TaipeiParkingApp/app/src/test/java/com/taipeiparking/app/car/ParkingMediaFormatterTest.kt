package com.taipeiparking.app.car

import com.taipeiparking.app.model.City
import com.taipeiparking.app.model.ParkingLot
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ParkingMediaFormatterTest {

    private fun sampleLot(
        available: Int,
        total: Int = 200,
        distance: Float = 350f,
        priceHeadline: String = "40元/時"
    ) = ParkingLot(
        id = "TAIPEI_001",
        city = City.TAIPEI,
        area = "信義區",
        name = "松壽廣場地下停車場",
        address = "臺北市信義區松壽路1號",
        totalCar = total,
        availableCar = available,
        payEx = "計時40元",
        priceHeadline = priceHeadline,
        priceDetail = "平日40元/時，假日50元/時",
        serviceTime = "00:00~24:00",
        latitude = 25.035,
        longitude = 121.567,
        distanceMeters = distance
    )

    @Test
    fun badgeSpecFor_assignsGreenOrangeRedGrayCorrectly() {
        val green = ParkingMediaFormatter.badgeSpecFor(sampleLot(available = 42))
        assertEquals(BadgeColor.GREEN, green.color)
        assertEquals("42", green.primaryText)
        assertEquals("空位", green.subText)

        val orange = ParkingMediaFormatter.badgeSpecFor(sampleLot(available = 6))
        assertEquals(BadgeColor.ORANGE, orange.color)
        assertEquals("6", orange.primaryText)
        assertEquals("偏少", orange.subText)

        val red = ParkingMediaFormatter.badgeSpecFor(sampleLot(available = 0))
        assertEquals(BadgeColor.RED, red.color)
        assertEquals("滿", red.primaryText)
        assertEquals("full", red.pathToken)

        val gray = ParkingMediaFormatter.badgeSpecFor(sampleLot(available = -1, total = 100))
        assertEquals(BadgeColor.GRAY, gray.color)
        assertEquals("無", gray.primaryText)
        assertEquals("na", gray.pathToken)

        val big = ParkingMediaFormatter.badgeSpecFor(sampleLot(available = 1250, total = 1500))
        assertEquals(BadgeColor.GREEN, big.color)
        assertEquals("999+", big.primaryText)
        assertEquals("999plus", big.pathToken)
    }

    @Test
    fun parseBadgePath_validatesStrictlyAndRejectsTraversal() {
        val parsed = ParkingMediaFormatter.parseBadgePath("orange", "8")
        assertEquals(BadgeColor.ORANGE, parsed?.color)
        assertEquals("8", parsed?.primaryText)
        assertEquals("偏少", parsed?.subText)

        val full = ParkingMediaFormatter.parseBadgePath("red", "full")
        assertEquals(BadgeColor.RED, full?.color)
        assertEquals("滿", full?.primaryText)

        assertNull(ParkingMediaFormatter.parseBadgePath("purple", "10"))
        assertNull(ParkingMediaFormatter.parseBadgePath("green", "../etc"))
        assertNull(ParkingMediaFormatter.parseBadgePath("green", "12345"))
        assertNull(ParkingMediaFormatter.parseBadgePath(null, "10"))
    }

    @Test
    fun formatLotSubtitle_includesDistanceStatusAndPrice() {
        val sub = ParkingMediaFormatter.formatLotSubtitle(sampleLot(available = 42, total = 446, distance = 350f))
        assertEquals("350 公尺 · 剩 42/446 格 · 40元/時", sub)

        val fullSub = ParkingMediaFormatter.formatLotSubtitle(sampleLot(available = 0, total = 280, distance = 1200f))
        assertEquals("1.20 公里 · 已滿 0/280 · 40元/時", fullSub)
    }
}
