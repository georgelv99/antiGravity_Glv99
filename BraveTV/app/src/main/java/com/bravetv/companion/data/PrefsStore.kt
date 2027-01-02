package com.bravetv.companion.data

import android.content.Context
import android.content.SharedPreferences
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray
import org.json.JSONObject

enum class CursorSpeed(val label: String, val baseStepPx: Float, val maxStepPx: Float) {
    SLOW("慢速（精準）", 8f, 22f),
    MEDIUM("中速（推薦）", 12f, 34f),
    FAST("快速（靈敏）", 18f, 48f)
}

enum class CursorSize(val label: String, val radiusDp: Float) {
    SMALL("小", 10f),
    MEDIUM("中（推薦）", 14f),
    LARGE("大（高辨識）", 19f)
}

enum class ControlMode(val label: String) {
    POINTER("游標模式"),
    SCROLL("跳格捲動模式"),
    PASSTHROUGH("原生模式")
}

data class RemoteSettings(
    val cursorSpeed: CursorSpeed = CursorSpeed.MEDIUM,
    val cursorSize: CursorSize = CursorSize.MEDIUM,
    val autoHideSeconds: Int = 5, // 0 = never hide
    val edgeAutoScroll: Boolean = true,
    val longPressOkOpensToolbar: Boolean = true,
    val defaultControlMode: ControlMode = ControlMode.POINTER
)

data class QuickBookmark(
    val id: String,
    val title: String,
    val url: String
)

object PrefsStore {
    private const val PREF_NAME = "bravetv_prefs"
    private const val KEY_SPEED = "cursor_speed"
    private const val KEY_SIZE = "cursor_size"
    private const val KEY_AUTO_HIDE = "auto_hide_seconds"
    private const val KEY_EDGE_SCROLL = "edge_auto_scroll"
    private const val KEY_LONG_PRESS_TOOLBAR = "long_press_toolbar"
    private const val KEY_DEFAULT_MODE = "default_control_mode"
    private const val KEY_BOOKMARKS = "quick_bookmarks"

    private val defaultBookmarks = listOf(
        QuickBookmark("google", "Google 搜尋", "https://www.google.com"),
        QuickBookmark("youtube", "YouTube（無廣告）", "https://m.youtube.com"),
        QuickBookmark("twitch", "Twitch 實況", "https://www.twitch.tv"),
        QuickBookmark("wikipedia", "維基百科", "https://zh.wikipedia.org"),
        QuickBookmark("yahoo_tw", "Yahoo 奇摩", "https://tw.yahoo.com"),
        QuickBookmark("github", "Brave 更新發布頁", "https://github.com/brave/brave-browser/releases/latest")
    )

    private val _settingsFlow = MutableStateFlow(RemoteSettings())
    val settingsFlow: StateFlow<RemoteSettings> = _settingsFlow.asStateFlow()

    private val _bookmarksFlow = MutableStateFlow(defaultBookmarks)
    val bookmarksFlow: StateFlow<List<QuickBookmark>> = _bookmarksFlow.asStateFlow()

    @Volatile
    private var initialized = false

    private fun prefs(context: Context): SharedPreferences =
        context.applicationContext.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)

    fun init(context: Context) {
        if (initialized) return
        synchronized(this) {
            if (initialized) return
            val p = prefs(context)
            _settingsFlow.value = readSettings(p)
            _bookmarksFlow.value = readBookmarks(p)
            initialized = true
        }
    }

    fun getSettings(context: Context): RemoteSettings {
        init(context)
        return _settingsFlow.value
    }

    fun updateSettings(context: Context, transform: (RemoteSettings) -> RemoteSettings) {
        init(context)
        val updated = transform(_settingsFlow.value)
        _settingsFlow.value = updated
        prefs(context).edit()
            .putString(KEY_SPEED, updated.cursorSpeed.name)
            .putString(KEY_SIZE, updated.cursorSize.name)
            .putInt(KEY_AUTO_HIDE, updated.autoHideSeconds)
            .putBoolean(KEY_EDGE_SCROLL, updated.edgeAutoScroll)
            .putBoolean(KEY_LONG_PRESS_TOOLBAR, updated.longPressOkOpensToolbar)
            .putString(KEY_DEFAULT_MODE, updated.defaultControlMode.name)
            .apply()
    }

    fun addBookmark(context: Context, title: String, rawUrl: String) {
        init(context)
        val cleanTitle = title.trim().ifEmpty { rawUrl.trim() }
        val cleanUrl = normalizeUrl(rawUrl)
        val newItem = QuickBookmark(
            id = "bm_${System.currentTimeMillis()}",
            title = cleanTitle,
            url = cleanUrl
        )
        val updated = _bookmarksFlow.value + newItem
        saveBookmarks(context, updated)
    }

    fun removeBookmark(context: Context, id: String) {
        init(context)
        val updated = _bookmarksFlow.value.filterNot { it.id == id }
        saveBookmarks(context, updated)
    }

    fun resetBookmarks(context: Context) {
        init(context)
        saveBookmarks(context, defaultBookmarks)
    }

    private fun saveBookmarks(context: Context, list: List<QuickBookmark>) {
        _bookmarksFlow.value = list
        val arr = JSONArray()
        list.forEach { bm ->
            arr.put(
                JSONObject().apply {
                    put("id", bm.id)
                    put("title", bm.title)
                    put("url", bm.url)
                }
            )
        }
        prefs(context).edit().putString(KEY_BOOKMARKS, arr.toString()).apply()
    }

    private fun readSettings(p: SharedPreferences): RemoteSettings {
        val speed = p.getString(KEY_SPEED, null)?.let { runCatching { CursorSpeed.valueOf(it) }.getOrNull() }
            ?: CursorSpeed.MEDIUM
        val size = p.getString(KEY_SIZE, null)?.let { runCatching { CursorSize.valueOf(it) }.getOrNull() }
            ?: CursorSize.MEDIUM
        val autoHide = p.getInt(KEY_AUTO_HIDE, 5)
        val edgeScroll = p.getBoolean(KEY_EDGE_SCROLL, true)
        val longPress = p.getBoolean(KEY_LONG_PRESS_TOOLBAR, true)
        val mode = p.getString(KEY_DEFAULT_MODE, null)?.let { runCatching { ControlMode.valueOf(it) }.getOrNull() }
            ?: ControlMode.POINTER
        return RemoteSettings(
            cursorSpeed = speed,
            cursorSize = size,
            autoHideSeconds = autoHide,
            edgeAutoScroll = edgeScroll,
            longPressOkOpensToolbar = longPress,
            defaultControlMode = mode
        )
    }

    private fun readBookmarks(p: SharedPreferences): List<QuickBookmark> {
        val raw = p.getString(KEY_BOOKMARKS, null) ?: return defaultBookmarks
        return runCatching {
            val arr = JSONArray(raw)
            buildList {
                for (i in 0 until arr.length()) {
                    val obj = arr.getJSONObject(i)
                    add(
                        QuickBookmark(
                            id = obj.optString("id", "bm_$i"),
                            title = obj.optString("title", "書籤"),
                            url = obj.optString("url", "https://www.google.com")
                        )
                    )
                }
            }
        }.getOrDefault(defaultBookmarks)
    }

    fun normalizeUrl(raw: String): String {
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) return "https://www.google.com"
        return if (trimmed.startsWith("http://", ignoreCase = true) ||
            trimmed.startsWith("https://", ignoreCase = true)
        ) {
            trimmed
        } else {
            "https://$trimmed"
        }
    }
}
