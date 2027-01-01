package com.geobp.app.data

import android.content.Context

class AppPreferences(context: Context) {
    private val prefs = context.getSharedPreferences("geobp_prefs", Context.MODE_PRIVATE)

    fun getThemeKey(): String = prefs.getString(KEY_THEME, "blue") ?: "blue"

    fun setThemeKey(key: String) {
        prefs.edit().putString(KEY_THEME, key).apply()
    }

    fun getThresholdConfig(): ThresholdConfig = ThresholdConfig(
        sysMax = prefs.getInt(KEY_SYS_MAX, 130),
        sysMin = prefs.getInt(KEY_SYS_MIN, 90),
        diaMax = prefs.getInt(KEY_DIA_MAX, 80),
        diaMin = prefs.getInt(KEY_DIA_MIN, 60)
    )

    fun setThresholdConfig(config: ThresholdConfig) {
        prefs.edit()
            .putInt(KEY_SYS_MAX, config.sysMax)
            .putInt(KEY_SYS_MIN, config.sysMin)
            .putInt(KEY_DIA_MAX, config.diaMax)
            .putInt(KEY_DIA_MIN, config.diaMin)
            .apply()
    }

    fun getCachedWeather(): WeatherInfo? {
        if (!prefs.contains(KEY_WEATHER_TEMP)) return null
        val temp = prefs.getFloat(KEY_WEATHER_TEMP, Float.NaN)
        if (temp.isNaN()) return null
        return WeatherInfo(
            temperature = temp.toDouble(),
            locationName = prefs.getString(KEY_WEATHER_LOC, "").orEmpty(),
            weatherCode = prefs.getInt(KEY_WEATHER_CODE, 0),
            updatedAtMillis = prefs.getLong(KEY_WEATHER_UPDATED, 0L)
        )
    }

    fun setCachedWeather(info: WeatherInfo) {
        prefs.edit()
            .putFloat(KEY_WEATHER_TEMP, info.temperature.toFloat())
            .putString(KEY_WEATHER_LOC, info.locationName)
            .putInt(KEY_WEATHER_CODE, info.weatherCode)
            .putLong(KEY_WEATHER_UPDATED, info.updatedAtMillis)
            .apply()
    }

    companion object {
        private const val KEY_THEME = "theme_key"
        private const val KEY_SYS_MAX = "sys_max"
        private const val KEY_SYS_MIN = "sys_min"
        private const val KEY_DIA_MAX = "dia_max"
        private const val KEY_DIA_MIN = "dia_min"
        private const val KEY_WEATHER_TEMP = "weather_temp"
        private const val KEY_WEATHER_LOC = "weather_loc"
        private const val KEY_WEATHER_CODE = "weather_code"
        private const val KEY_WEATHER_UPDATED = "weather_updated"
    }
}
