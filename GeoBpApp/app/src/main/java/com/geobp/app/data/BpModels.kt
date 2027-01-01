package com.geobp.app.data

enum class MedStatus(
    val code: String,
    val shortLabel: String,
    val sheetLabel: String
) {
    NONE("NONE", "沒吃藥", "沒吃藥"),
    HALF("HALF", "半顆", "吃藥(半顆)"),
    FULL("FULL", "整顆", "吃藥(整顆)");

    val isTaken: Boolean
        get() = this != NONE

    companion object {
        fun fromString(raw: String?): MedStatus {
            val s = raw?.trim()?.lowercase().orEmpty()
            if (s.isEmpty()) return NONE
            return when {
                s.contains("半") || s == "half" || s == "0.5" || s == "½" -> HALF
                s.contains("沒") || s.contains("未") || s == "none" || s == "no" || s == "false" || s == "0" || s == "無" || s == "否" -> NONE
                s.contains("整") || s.contains("全") || s.contains("1顆") || s.contains("吃") || s.contains("服") ||
                    s == "full" || s == "yes" || s == "true" || s == "1" || s == "有" || s == "是" -> FULL
                else -> NONE
            }
        }
    }
}

data class BpRecord(
    val id: String,
    val timestamp: String,
    val date: String,
    val time: String,
    val sys: Int,
    val dia: Int,
    val hr: Int,
    val medStatus: MedStatus = MedStatus.NONE,
    val temperature: Double? = null,
    val locationName: String = "",
    val note: String = ""
)

data class ThresholdConfig(
    val sysMax: Int = 130,
    val sysMin: Int = 90,
    val diaMax: Int = 80,
    val diaMin: Int = 60
)

data class WeatherInfo(
    val temperature: Double,
    val locationName: String,
    val weatherCode: Int = 0,
    val updatedAtMillis: Long = System.currentTimeMillis()
) {
    val weatherEmoji: String
        get() = when (weatherCode) {
            0 -> "☀️"
            1, 2 -> "🌤️"
            3 -> "☁️"
            45, 48 -> "🌫️"
            51, 53, 55, 56, 57 -> "🌦️"
            61, 63, 65, 66, 67, 80, 81, 82 -> "🌧️"
            71, 73, 75, 77, 85, 86 -> "❄️"
            95, 96, 99 -> "⛈️"
            else -> "🌡️"
        }
}

data class ImportResult(
    val importedCount: Int,
    val skippedCount: Int,
    val totalRead: Int
)
