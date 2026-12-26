package com.taipeiparking.app.car

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.text.SpannableString
import android.text.Spanned
import androidx.car.app.CarContext
import androidx.car.app.CarToast
import androidx.car.app.Screen
import androidx.car.app.model.Action
import androidx.car.app.model.CarColor
import androidx.car.app.model.ForegroundCarColorSpan
import androidx.car.app.model.Pane
import androidx.car.app.model.PaneTemplate
import androidx.car.app.model.Row
import androidx.car.app.model.Template
import com.taipeiparking.app.model.ParkingLot
import com.taipeiparking.app.util.GeoUtils

class ParkingDetailCarScreen(
    carContext: CarContext,
    private val lot: ParkingLot,
    isFavoriteInitially: Boolean,
    private val onFavoriteChanged: () -> Unit
) : Screen(carContext) {

    companion object {
        private const val PREFS_NAME = "taipei_parking_prefs"
        private const val KEY_FAVORITE_ORDER = "favorite_parking_order"
        private const val ORDER_DELIMITER = "|||"
    }

    private var isFavorite = isFavoriteInitially

    override fun onGetTemplate(): Template {
        val statusColor = when {
            !lot.hasRealTimeCar -> CarColor.DEFAULT
            lot.availableCar <= 0 -> CarColor.RED
            lot.availableCar <= 10 -> CarColor.YELLOW
            else -> CarColor.GREEN
        }

        val availText = when {
            !lot.hasRealTimeCar -> "總汽車格 ${lot.totalCar} 格（暫無即時車位）"
            lot.availableCar <= 0 -> "已滿（0 / ${lot.totalCar} 格）"
            lot.availableCar <= 10 -> "剩餘 ${lot.availableCar} / ${lot.totalCar} 格（車位偏少）"
            else -> "剩餘 ${lot.availableCar} / ${lot.totalCar} 格（尚有空位）"
        }

        val styledAvail = SpannableString(availText).apply {
            if (statusColor != CarColor.DEFAULT) {
                setSpan(
                    ForegroundCarColorSpan.create(statusColor),
                    0,
                    availText.length,
                    Spanned.SPAN_EXCLUSIVE_EXCLUSIVE
                )
            }
        }

        val paneBuilder = Pane.Builder()
            .addRow(
                Row.Builder()
                    .setTitle("汽車剩餘車位")
                    .addText(styledAvail)
                    .build()
            )
            .addRow(
                Row.Builder()
                    .setTitle(lot.priceHeadline)
                    .apply {
                        val detail = lot.priceDetail?.takeIf { it.isNotBlank() }
                        if (detail != null) {
                            addText(detail.take(80))
                        }
                    }
                    .build()
            )
            .addRow(
                Row.Builder()
                    .setTitle("${lot.city.label} ${lot.area}".trim())
                    .apply {
                        if (lot.address.isNotBlank()) {
                            addText(lot.address)
                        }
                        if (lot.hasDistance) {
                            addText("距離約 ${GeoUtils.formatDistance(lot.distanceMeters)}")
                        }
                    }
                    .build()
            )
            .addAction(
                Action.Builder()
                    .setTitle("開始導航")
                    .setBackgroundColor(CarColor.BLUE)
                    .setOnClickListener { startNavigation() }
                    .build()
            )
            .addAction(
                Action.Builder()
                    .setTitle(if (isFavorite) "取消常用" else "加入常用")
                    .setOnClickListener { toggleFavorite() }
                    .build()
            )

        return PaneTemplate.Builder(paneBuilder.build())
            .setTitle(lot.name)
            .setHeaderAction(Action.BACK)
            .build()
    }

    private fun startNavigation() {
        val uri = Uri.parse(
            "geo:0,0?q=${lot.latitude},${lot.longitude}(${Uri.encode(lot.name)})"
        )
        val navIntent = Intent(CarContext.ACTION_NAVIGATE, uri)
        runCatching {
            carContext.startCarApp(navIntent)
        }.onFailure {
            CarToast.makeText(carContext, "無法啟動車機導航 App", CarToast.LENGTH_SHORT).show()
        }
    }

    private fun toggleFavorite() {
        val prefs = carContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val raw = prefs.getString(KEY_FAVORITE_ORDER, "") ?: ""
        val current = if (raw.isBlank()) mutableListOf()
        else raw.split(ORDER_DELIMITER).filter { it.isNotBlank() }.toMutableList()

        if (isFavorite) {
            current.removeAll { it == lot.id }
            isFavorite = false
            CarToast.makeText(carContext, "已移出常用停車場", CarToast.LENGTH_SHORT).show()
        } else {
            if (lot.id !in current) current.add(lot.id)
            isFavorite = true
            CarToast.makeText(carContext, "已加入常用停車場", CarToast.LENGTH_SHORT).show()
        }

        prefs.edit()
            .putString(KEY_FAVORITE_ORDER, current.joinToString(ORDER_DELIMITER))
            .apply()

        onFavoriteChanged()
        invalidate()
    }
}
