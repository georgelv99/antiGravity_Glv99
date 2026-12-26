package com.taipeiparking.app.util

data class ParsedPrice(
    val headline: String,
    val detail: String?
)

object PriceParser {
    private val hourlyRegex = Regex("""(\d+)\s*元?\s*/\s*(?:小時|時|hr|H)""")
    private val timedRegex = Regex("""計時\s*[：:]?\s*(\d+)\s*元""")
    private val halfHourRegex = Regex("""(\d+)\s*元?\s*/\s*(?:半小時|30分鐘|30分)""")
    private val perTimeRegex = Regex("""計次\s*[：:]?\s*(\d+)\s*元|(\d+)\s*元\s*/\s*次""")
    private val carLabelRegex = Regex("""小型車|汽車|小客車|自小客""")
    private val otherVehicleRegex = Regex("""機車|大型重機|大型重型機車|重機|大客車|大型車|大貨車|遊覽車|聯結車|自行車|腳踏車""")
    private val monthlyLabelRegex = Regex("""月租|季租|年租|半年租|元\s*/\s*月|元\s*/\s*季|元\s*/\s*年""")
    private val nonFreeContextRegex = Regex("""前\s*\d+\s*分鐘免費|分鐘內免費|免費停車區|免收停車費|身障.*免費|身心障礙.*免費|離場.*免費""")

    private val detailTriggerKeywords = listOf(
        "平日", "假日", "例假日", "國定假日", "週一", "週五", "週六", "週日",
        "夜間", "日間", "時段", "尖峰", "離峰", "最高", "上限",
        "月租", "季租", "機車", "大客車", "大型車", "重機", "半小時", "~", "至"
    )

    private enum class VehicleContext { UNKNOWN, CAR, OTHER }
    private enum class BillingMode { UNKNOWN, HOURLY, PER_TIME, MONTHLY }

    fun parse(rawPayEx: String?): ParsedPrice {
        val cleaned = rawPayEx?.trim()?.replace("\r\n", "\n")?.replace("\r", "\n") ?: ""
        if (cleaned.isBlank()) {
            return ParsedPrice("價格：依現場公告", null)
        }

        // Split into clauses, including inline transitions after a price or before 月租/季租/年租
        val normalized = cleaned
            .replace(
                Regex("""(元(?:/(?:小時|時|半小時|30分鐘|30分|次))?)\s*[、/\s]+\s*(?=機車|大客車|大型車|大貨車|遊覽車|聯結車|自行車|腳踏車|小型車|汽車)"""),
                "$1，"
            )
            .replace(Regex("""(?<!^)(?=月租|季租|年租|半年租)"""), "，")
        val clauses = normalized.split(Regex("""[。;；\n，,]"""))
            .map { it.trim() }
            .filter { it.isNotEmpty() }

        var vehicle = VehicleContext.UNKNOWN
        var mode = BillingMode.UNKNOWN

        val carHourlyPrices = mutableListOf<Int>()
        val carPerTimePrices = mutableListOf<Int>()
        var carFree = false

        for (clause in clauses) {
            // Check vehicle context transition.
            // Note: "小型車(含大型重型機車)" or "小型車、大型重型機車" counts as CAR.
            val hasCarLabel = carLabelRegex.containsMatchIn(clause)
            val hasOtherLabel = otherVehicleRegex.containsMatchIn(clause)

            if (hasCarLabel) {
                vehicle = VehicleContext.CAR
                // A new vehicle header resets monthly/per-time lock unless specified on this clause
                mode = BillingMode.UNKNOWN
            } else if (hasOtherLabel) {
                vehicle = VehicleContext.OTHER
                mode = BillingMode.UNKNOWN
                continue
            }

            if (vehicle == VehicleContext.OTHER) {
                continue
            }

            // Detect billing mode on this clause
            when {
                monthlyLabelRegex.containsMatchIn(clause) -> {
                    mode = BillingMode.MONTHLY
                    continue
                }
                clause.contains("計時") ||
                    hourlyRegex.containsMatchIn(clause) ||
                    halfHourRegex.containsMatchIn(clause) -> {
                    mode = BillingMode.HOURLY
                }
                clause.contains("計次") || perTimeRegex.containsMatchIn(clause) -> {
                    mode = BillingMode.PER_TIME
                }
            }

            if (mode == BillingMode.MONTHLY) {
                continue
            }

            // Extract hourly prices for car
            var foundHourlyInClause = false
            hourlyRegex.findAll(clause).forEach { m ->
                m.groupValues[1].toIntOrNull()?.let {
                    if (it in 1..2000) {
                        carHourlyPrices.add(it)
                        foundHourlyInClause = true
                    }
                }
            }
            if (!foundHourlyInClause) {
                timedRegex.findAll(clause).forEach { m ->
                    m.groupValues[1].toIntOrNull()?.let {
                        if (it in 1..2000) {
                            carHourlyPrices.add(it)
                            foundHourlyInClause = true
                        }
                    }
                }
            }
            if (!foundHourlyInClause) {
                halfHourRegex.findAll(clause).forEach { m ->
                    m.groupValues[1].toIntOrNull()?.let {
                        if (it in 1..1000) {
                            carHourlyPrices.add(it * 2)
                            foundHourlyInClause = true
                        }
                    }
                }
            }

            // Extract per-time price for car if no hourly found
            if (!foundHourlyInClause && mode == BillingMode.PER_TIME) {
                perTimeRegex.findAll(clause).forEach { m ->
                    val v = m.groupValues.drop(1).firstOrNull { it.isNotBlank() }?.toIntOrNull()
                    if (v != null && v in 1..2000) {
                        carPerTimePrices.add(v)
                    }
                }
            }

            // Check genuine car-free lot (not "入場前10分鐘免費")
            if (clause.contains("免費") && !nonFreeContextRegex.containsMatchIn(clause)) {
                carFree = true
            }
        }

        val distinctHourly = carHourlyPrices.distinct().sorted()
        val distinctPerTime = carPerTimePrices.distinct().sorted()

        val headline = when {
            distinctHourly.size == 1 -> "汽車：${distinctHourly.first()}元/時"
            distinctHourly.size > 1 -> "汽車：${distinctHourly.first()}~${distinctHourly.last()}元/時"
            distinctPerTime.size == 1 -> "汽車：${distinctPerTime.first()}元/次"
            distinctPerTime.size > 1 -> "汽車：${distinctPerTime.first()}~${distinctPerTime.last()}元/次"
            carFree -> "汽車：免費"
            else -> "汽車：依費率說明"
        }

        val hasExtraInfo = distinctHourly.size > 1 ||
            distinctPerTime.size > 1 ||
            detailTriggerKeywords.any { cleaned.contains(it) } ||
            cleaned.length > 18 ||
            (distinctHourly.isEmpty() && distinctPerTime.isEmpty())

        val detail = if (hasExtraInfo) cleaned else null

        return ParsedPrice(headline = headline, detail = detail)
    }
}
