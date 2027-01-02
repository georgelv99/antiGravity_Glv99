package com.twsstock.app.ui.components

import java.text.NumberFormat
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.roundToLong

object FormatUtils {
    private val intFormat: NumberFormat = NumberFormat.getIntegerInstance(Locale.US)
    private val taipeiZone: ZoneId = ZoneId.of("Asia/Taipei")
    private val trashTimeFmt: DateTimeFormatter = DateTimeFormatter.ofPattern("MM/dd HH:mm")

    fun formatMoney(amount: Double, showSign: Boolean = false): String {
        val rounded = amount.roundToLong()
        val prefix = when {
            showSign && rounded > 0L -> "+"
            rounded < 0L -> "-"
            else -> ""
        }
        return "$prefix${intFormat.format(abs(rounded))}"
    }

    fun formatPrice(price: Double): String =
        String.format(Locale.US, "%,.2f", price)

    fun formatPriceCompact(price: Double): String {
        val rounded2 = kotlin.math.round(price * 100.0) / 100.0
        return if (abs(rounded2 - floor(rounded2)) < 0.0001) {
            intFormat.format(rounded2.roundToLong())
        } else {
            String.format(Locale.US, "%,.2f", rounded2).trimEnd('0').trimEnd('.')
        }
    }

    fun formatShares(shares: Double): String {
        return if (abs(shares - floor(shares)) < 0.0001) {
            intFormat.format(shares.roundToLong())
        } else {
            String.format(Locale.US, "%.4f", shares).trimEnd('0').trimEnd('.')
        }
    }

    fun formatSharesWithUnit(shares: Double): String {
        val exactStocks = (shares * 1000.0).roundToLong()
        return if (abs(shares - floor(shares)) < 0.0001 && shares >= 1.0) {
            "${intFormat.format(shares.roundToLong())} 張"
        } else {
            "${formatShares(shares)} 張 (${intFormat.format(exactStocks)}股)"
        }
    }

    fun formatPercent(pct: Double, showSign: Boolean = true): String {
        val prefix = if (showSign && pct > 0.0001) "+" else ""
        return "$prefix${String.format(Locale.US, "%.2f", pct)}%"
    }

    fun formatWeight(pct: Double): String =
        "${String.format(Locale.US, "%.1f", pct)}%"

    fun formatVolume(lots: Long): String = intFormat.format(lots)

    fun formatDeletedTime(epochMillis: Long?): String {
        if (epochMillis == null || epochMillis <= 0L) return ""
        return runCatching {
            Instant.ofEpochMilli(epochMillis).atZone(taipeiZone).format(trashTimeFmt)
        }.getOrDefault("")
    }
}
