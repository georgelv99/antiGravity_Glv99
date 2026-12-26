package com.taipeiparking.app.model

enum class City(val label: String) {
    TAIPEI("臺北市"),
    NEW_TAIPEI("新北市")
}

data class ParkingLot(
    val id: String,
    val city: City,
    val area: String,
    val name: String,
    val address: String,
    val totalCar: Int,
    /** Real-time available car spaces; < 0 means no real-time feed available. */
    val availableCar: Int,
    val payEx: String,
    val priceHeadline: String,
    val priceDetail: String?,
    val serviceTime: String,
    val latitude: Double,
    val longitude: Double,
    /** Distance from user in meters; Float.MAX_VALUE if user location is unavailable. */
    val distanceMeters: Float = Float.MAX_VALUE
) {
    val hasRealTimeCar: Boolean get() = availableCar >= 0 && totalCar > 0
    val hasDistance: Boolean get() = distanceMeters < Float.MAX_VALUE / 2f
}
