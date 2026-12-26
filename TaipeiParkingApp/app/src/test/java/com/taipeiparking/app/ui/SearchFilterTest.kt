package com.taipeiparking.app.ui

import com.taipeiparking.app.model.City
import com.taipeiparking.app.model.ParkingLot
import org.junit.Assert.assertEquals
import org.junit.Test

class SearchFilterTest {

    private fun sampleLot(
        id: String,
        city: City,
        area: String,
        name: String,
        address: String,
        avail: Int = 20,
        dist: Float = 500f
    ) = ParkingLot(
        id = id,
        city = city,
        area = area,
        name = name,
        address = address,
        totalCar = 100,
        availableCar = avail,
        payEx = "小型車計時30元",
        priceHeadline = "汽車：30元/時",
        priceDetail = null,
        serviceTime = "00-24",
        latitude = 25.04,
        longitude = 121.52,
        distanceMeters = dist
    )

    @Test
    fun normalizesTaiVariantAndMultiKeywords() {
        val lots = listOf(
            sampleLot("1", City.TAIPEI, "中正區", "臺北車站東區地下停車場", "忠孝西路", avail = 15, dist = 1200f),
            sampleLot("2", City.NEW_TAIPEI, "板橋區", "板橋車站地下停車場", "縣民大道二段", avail = 50, dist = 3000f),
            sampleLot("3", City.TAIPEI, "大安區", "大安森林公園地下停車場", "建國南路", avail = -9, dist = 800f)
        )

        val r1 = ParkingViewModel.filterParkingLots(lots, "台北車站")
        assertEquals(1, r1.size)
        assertEquals("1", r1.first().id)

        val r2 = ParkingViewModel.filterParkingLots(lots, "板橋 地下")
        assertEquals(1, r2.size)
        assertEquals("2", r2.first().id)

        val r3 = ParkingViewModel.filterParkingLots(lots, "地下")
        assertEquals(3, r3.size)
        assertEquals("1", r3[0].id)
        assertEquals("2", r3[1].id)
        assertEquals("3", r3[2].id)
    }

    @Test
    fun favoriteOrderingRespectsCustomMoves() {
        val initial = listOf("A", "B", "C")
        val movedUp = ParkingViewModel.moveFavoriteInOrder(initial, "C", -1)
        assertEquals(listOf("A", "C", "B"), movedUp)

        val movedDown = ParkingViewModel.moveFavoriteInOrder(movedUp, "A", +1)
        assertEquals(listOf("C", "A", "B"), movedDown)

        // Out-of-bounds moves are no-ops
        assertEquals(movedDown, ParkingViewModel.moveFavoriteInOrder(movedDown, "C", -1))
        assertEquals(movedDown, ParkingViewModel.moveFavoriteInOrder(movedDown, "B", +1))
    }
}
