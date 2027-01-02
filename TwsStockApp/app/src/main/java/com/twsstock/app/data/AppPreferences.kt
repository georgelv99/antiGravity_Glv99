package com.twsstock.app.data

import android.content.Context

class AppPreferences(context: Context) {
    private val prefs = context.getSharedPreferences("tws_stock_prefs", Context.MODE_PRIVATE)

    fun getTotalCapital(): Double {
        val raw = prefs.getString(KEY_TOTAL_CAPITAL, null) ?: return DEFAULT_CAPITAL
        return raw.toDoubleOrNull()?.coerceAtLeast(0.0) ?: DEFAULT_CAPITAL
    }

    fun setTotalCapital(value: Double) {
        prefs.edit().putString(KEY_TOTAL_CAPITAL, value.coerceAtLeast(0.0).toString()).apply()
    }

    fun getStrategyNotes(): String =
        prefs.getString(KEY_STRATEGY_NOTES, DEFAULT_NOTES) ?: DEFAULT_NOTES

    fun setStrategyNotes(notes: String) {
        val current = getStrategyNotes()
        val editor = prefs.edit().putString(KEY_STRATEGY_NOTES, notes)
        if (current != notes && current.isNotBlank()) {
            editor.putString(KEY_PREV_STRATEGY_NOTES, current)
        }
        editor.apply()
    }

    fun getPreviousStrategyNotes(): String? =
        prefs.getString(KEY_PREV_STRATEGY_NOTES, null)

    fun getIncludeNotesInCopy(): Boolean =
        prefs.getBoolean(KEY_INCLUDE_NOTES, false)

    fun setIncludeNotesInCopy(include: Boolean) {
        prefs.edit().putBoolean(KEY_INCLUDE_NOTES, include).apply()
    }

    fun getThemeId(): String =
        prefs.getString(KEY_THEME_ID, "ivory_gold") ?: "ivory_gold"

    fun setThemeId(id: String) {
        prefs.edit().putString(KEY_THEME_ID, id).apply()
    }

    fun getFontScale(): FontScaleOption =
        FontScaleOption.fromKey(prefs.getString(KEY_FONT_SCALE, FontScaleOption.LARGE.key))

    fun setFontScale(option: FontScaleOption) {
        prefs.edit().putString(KEY_FONT_SCALE, option.key).apply()
    }

    fun getAutoRefresh(): AutoRefreshOption =
        AutoRefreshOption.fromSeconds(prefs.getInt(KEY_AUTO_REFRESH_SEC, AutoRefreshOption.SEC_30.seconds))

    fun setAutoRefresh(option: AutoRefreshOption) {
        prefs.edit().putInt(KEY_AUTO_REFRESH_SEC, option.seconds).apply()
    }

    companion object {
        const val DEFAULT_CAPITAL = 1_000_000.0
        const val DEFAULT_NOTES = "以18日線跟50日線，輔以MACD判斷多空。"

        private const val KEY_TOTAL_CAPITAL = "total_capital"
        private const val KEY_STRATEGY_NOTES = "strategy_notes"
        private const val KEY_PREV_STRATEGY_NOTES = "prev_strategy_notes"
        private const val KEY_INCLUDE_NOTES = "include_notes"
        private const val KEY_THEME_ID = "theme_id"
        private const val KEY_FONT_SCALE = "font_scale"
        private const val KEY_AUTO_REFRESH_SEC = "auto_refresh_sec"
    }
}
