package com.bravetv.companion.remote

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.content.Intent
import android.graphics.Path
import android.graphics.PixelFormat
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.util.Log
import android.view.Gravity
import android.view.KeyEvent
import android.view.View
import android.view.WindowManager
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import android.view.accessibility.AccessibilityWindowInfo
import com.bravetv.companion.MainActivity
import com.bravetv.companion.data.ControlMode
import com.bravetv.companion.data.PrefsStore
import com.bravetv.companion.data.RemoteSettings
import com.bravetv.companion.updater.BraveUpdaterRepository
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * AccessibilityService providing a smooth TV remote virtual mouse cursor,
 * edge auto-scrolling, and a floating quick toolbar exclusively while Brave Browser
 * is in the foreground.
 *
 * Automatically yields D-pad control whenever the TV on-screen keyboard (IME) is open
 * so users can type URLs or search queries naturally.
 */
class BraveRemoteService : AccessibilityService() {

    companion object {
        private val _serviceRunning = MutableStateFlow(false)
        val serviceRunning: StateFlow<Boolean> = _serviceRunning.asStateFlow()

        private val _lastError = MutableStateFlow<String?>(null)
        val lastError: StateFlow<String?> = _lastError.asStateFlow()

        private const val TAG = "BraveRemoteService"
        private const val TICK_MS = 16L
        private const val LONG_PRESS_OK_MS = 480L
        private const val ACCEL_RAMP_MS = 650f
        private const val EDGE_SCROLL_COOLDOWN_MS = 380L
        private const val STATUS_TOAST_MS = 1800L
    }

    private var windowManager: WindowManager? = null
    private var cursorView: CursorOverlayView? = null
    private var toolbarView: QuickToolbarOverlay? = null

    private val handler = Handler(Looper.getMainLooper())

    private var screenWidth = 1920
    private var screenHeight = 1080
    private var cursorX = 960f
    private var cursorY = 540f

    private var isBraveForeground = false
    private var isToolbarVisible = false
    private var currentMode = ControlMode.POINTER
    private var settings: RemoteSettings = RemoteSettings()

    // Active D-pad hold state for 60 FPS smooth cursor movement
    private var heldDirectionKey: Int? = null
    private var directionHoldStartMs: Long = 0L
    private var lastEdgeScrollMs: Long = 0L

    // OK / Center button long-press detection
    private var okPressed = false
    private var okLongPressTriggered = false

    private val moveTicker = object : Runnable {
        override fun run() {
            val key = heldDirectionKey ?: return
            if (!isBraveForeground || isToolbarVisible || currentMode != ControlMode.POINTER) {
                heldDirectionKey = null
                return
            }

            val elapsed = (SystemClock.uptimeMillis() - directionHoldStartMs).coerceAtLeast(0L)
            val accel = (elapsed / ACCEL_RAMP_MS).coerceIn(0f, 1f)
            val speed = settings.cursorSpeed
            val step = speed.baseStepPx + (speed.maxStepPx - speed.baseStepPx) * (accel * accel)

            var dx = 0f
            var dy = 0f
            when (key) {
                KeyEvent.KEYCODE_DPAD_UP -> dy = -step
                KeyEvent.KEYCODE_DPAD_DOWN -> dy = step
                KeyEvent.KEYCODE_DPAD_LEFT -> dx = -step
                KeyEvent.KEYCODE_DPAD_RIGHT -> dx = step
            }

            val nextX = (cursorX + dx).coerceIn(0f, (screenWidth - 1).toFloat())
            val nextY = (cursorY + dy).coerceIn(0f, (screenHeight - 1).toFloat())

            // Edge auto-scroll when pushing against top/bottom screen edge
            if (settings.edgeAutoScroll) {
                val now = SystemClock.uptimeMillis()
                val edgeMargin = screenHeight * 0.04f
                if (now - lastEdgeScrollMs >= EDGE_SCROLL_COOLDOWN_MS) {
                    if (key == KeyEvent.KEYCODE_DPAD_DOWN && cursorY >= screenHeight - edgeMargin) {
                        lastEdgeScrollMs = now
                        performScrollGesture(down = true)
                    } else if (key == KeyEvent.KEYCODE_DPAD_UP && cursorY <= edgeMargin) {
                        lastEdgeScrollMs = now
                        performScrollGesture(down = false)
                    }
                }
            }

            cursorX = nextX
            cursorY = nextY
            cursorView?.setCursorPosition(cursorX, cursorY)
            scheduleAutoHide()
            handler.postDelayed(this, TICK_MS)
        }
    }

    private val okLongPressRunnable = Runnable {
        if (okPressed && isBraveForeground && settings.longPressOkOpensToolbar) {
            okLongPressTriggered = true
            toggleQuickToolbar()
        }
    }

    private val autoHideRunnable = Runnable {
        if (!isToolbarVisible && heldDirectionKey == null) {
            cursorView?.fadeOutCursor()
        }
    }

    private val clearStatusRunnable = Runnable {
        cursorView?.showStatusToast(null)
    }

    override fun onServiceConnected() {
        super.onServiceConnected()
        runCatching {
            PrefsStore.init(this)
            settings = PrefsStore.getSettings(this)
            currentMode = settings.defaultControlMode

            // Must use AccessibilityService's own WindowManager so TYPE_ACCESSIBILITY_OVERLAY token is valid
            windowManager = getSystemService(WINDOW_SERVICE) as? WindowManager

            refreshScreenMetrics()
            cursorX = screenWidth / 2f
            cursorY = screenHeight / 2f

            _serviceRunning.value = true
            _lastError.value = null

            // Attach overlays slightly deferred so AccessibilityService window token is fully ready on Android 14+
            handler.post {
                runCatching {
                    setupOverlays()
                    evaluateForegroundApp()
                }.onFailure { err ->
                    Log.e(TAG, "Deferred overlay init error", err)
                    _lastError.value = err.message
                }
            }
        }.onFailure { err ->
            Log.e(TAG, "onServiceConnected error", err)
            _lastError.value = err.message
            _serviceRunning.value = true
        }
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        if (event == null) return
        runCatching {
            if (event.eventType == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED ||
                event.eventType == AccessibilityEvent.TYPE_WINDOWS_CHANGED
            ) {
                evaluateForegroundApp(event.packageName?.toString())
            }
        }.onFailure { err ->
            Log.w(TAG, "onAccessibilityEvent error", err)
        }
    }

    override fun onInterrupt() {
        deactivateOverlays()
    }

    override fun onUnbind(intent: Intent?): Boolean {
        cleanup()
        return super.onUnbind(intent)
    }

    override fun onDestroy() {
        cleanup()
        super.onDestroy()
    }

    private fun cleanup() {
        _serviceRunning.value = false
        handler.removeCallbacksAndMessages(null)
        heldDirectionKey = null
        okPressed = false
        cursorView?.let { runCatching { windowManager?.removeView(it) } }
        toolbarView?.let { runCatching { windowManager?.removeView(it) } }
        cursorView = null
        toolbarView = null
    }

    private fun refreshScreenMetrics() {
        runCatching {
            val wm = windowManager
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R && wm != null) {
                val bounds = wm.currentWindowMetrics.bounds
                if (bounds.width() > 0 && bounds.height() > 0) {
                    screenWidth = bounds.width()
                    screenHeight = bounds.height()
                    return
                }
            }
            val resDm = resources.displayMetrics
            if (resDm.widthPixels > 0 && resDm.heightPixels > 0) {
                screenWidth = resDm.widthPixels
                screenHeight = resDm.heightPixels
            }
        }.onFailure { err ->
            Log.w(TAG, "refreshScreenMetrics fallback", err)
        }
    }

    private fun setupOverlays() {
        val wm = windowManager ?: return
        if (cursorView == null) {
            val cursor = CursorOverlayView(this).apply {
                cursorSize = settings.cursorSize
                controlMode = currentMode
                setCursorPosition(cursorX, cursorY)
                hideImmediately()
            }
            val cursorParams = WindowManager.LayoutParams(
                WindowManager.LayoutParams.MATCH_PARENT,
                WindowManager.LayoutParams.MATCH_PARENT,
                WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                    WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
                    WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                    WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
                PixelFormat.TRANSLUCENT
            ).apply {
                gravity = Gravity.TOP or Gravity.START
            }
            runCatching {
                wm.addView(cursor, cursorParams)
                cursorView = cursor
            }.onFailure { err ->
                Log.e(TAG, "Failed to attach cursor overlay", err)
                _lastError.value = "游標圖層建立失敗: ${err.message}"
            }
        }

        if (toolbarView == null) {
            val toolbar = QuickToolbarOverlay(this).apply {
                visibility = View.GONE
                setMode(currentMode)
            }
            val toolbarParams = WindowManager.LayoutParams(
                WindowManager.LayoutParams.WRAP_CONTENT,
                WindowManager.LayoutParams.WRAP_CONTENT,
                WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                    WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
                    WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
                PixelFormat.TRANSLUCENT
            ).apply {
                gravity = Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL
                y = (36 * resources.displayMetrics.density).toInt()
            }
            runCatching {
                wm.addView(toolbar, toolbarParams)
                toolbarView = toolbar
            }.onFailure { err ->
                Log.e(TAG, "Failed to attach toolbar overlay", err)
            }
        }
    }

    private fun evaluateForegroundApp(hintPackage: String? = null) {
        // Refresh settings live in case user adjusted speed/size in BraveTV
        settings = PrefsStore.getSettings(this)
        cursorView?.cursorSize = settings.cursorSize

        val activePkg = detectActiveApplicationPackage(hintPackage)
        val nowBrave = activePkg == BraveUpdaterRepository.BRAVE_PACKAGE

        if (nowBrave && !isBraveForeground) {
            isBraveForeground = true
            refreshScreenMetrics()
            cursorX = cursorX.coerceIn(0f, (screenWidth - 1).toFloat())
            cursorY = cursorY.coerceIn(0f, (screenHeight - 1).toFloat())
            currentMode = settings.defaultControlMode
            cursorView?.controlMode = currentMode
            toolbarView?.setMode(currentMode)
            cursorView?.setCursorPosition(cursorX, cursorY)
            if (currentMode != ControlMode.PASSTHROUGH) {
                cursorView?.showCursor()
                showStatus("Brave TV：${currentMode.label}（長按 OK 開快捷列）")
                scheduleAutoHide()
            }
        } else if (!nowBrave && isBraveForeground) {
            isBraveForeground = false
            deactivateOverlays()
        }
    }

    private fun detectActiveApplicationPackage(hintPackage: String?): String? {
        val rootPkg = rootInActiveWindow?.packageName?.toString()
        if (!rootPkg.isNullOrBlank() && rootPkg != "android" && !rootPkg.contains("inputmethod")) {
            return rootPkg
        }
        // Inspect interactive windows to find the top application window (ignoring IME/system bars)
        val topAppWindow = runCatching {
            windows
                ?.filter { it.type == AccessibilityWindowInfo.TYPE_APPLICATION }
                ?.maxByOrNull { it.layer }
                ?.root
                ?.packageName
                ?.toString()
        }.getOrNull()
        if (!topAppWindow.isNullOrBlank()) return topAppWindow
        return hintPackage
    }

    private fun isSoftKeyboardOpen(): Boolean {
        return runCatching {
            windows?.any { it.type == AccessibilityWindowInfo.TYPE_INPUT_METHOD } == true
        }.getOrDefault(false)
    }

    private fun deactivateOverlays() {
        heldDirectionKey = null
        okPressed = false
        handler.removeCallbacks(moveTicker)
        handler.removeCallbacks(okLongPressRunnable)
        handler.removeCallbacks(autoHideRunnable)
        hideQuickToolbar()
        cursorView?.hideImmediately()
    }

    override fun onKeyEvent(event: KeyEvent): Boolean {
        return runCatching {
            handleIncomingKeyEvent(event)
        }.getOrDefault(false)
    }

    private fun handleIncomingKeyEvent(event: KeyEvent): Boolean {
        if (!isBraveForeground) return false

        // Always yield D-pad to the TV on-screen keyboard when typing URLs or search text
        if (isSoftKeyboardOpen()) {
            heldDirectionKey = null
            handler.removeCallbacks(moveTicker)
            return false
        }

        val keyCode = event.keyCode
        val action = event.action

        // 1. Handle Quick Toolbar navigation when toolbar is open
        if (isToolbarVisible) {
            return handleToolbarKey(keyCode, action)
        }

        // 2. Shortcut keys to open Quick Toolbar from any mode
        if (keyCode == KeyEvent.KEYCODE_MENU ||
            keyCode == KeyEvent.KEYCODE_INFO ||
            keyCode == KeyEvent.KEYCODE_BOOKMARK
        ) {
            if (action == KeyEvent.ACTION_DOWN && event.repeatCount == 0) {
                toggleQuickToolbar()
            }
            return true
        }

        // 3. Play/Pause quick-cycles Pointer <-> Scroll mode when not in Passthrough
        if (keyCode == KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE && currentMode != ControlMode.PASSTHROUGH) {
            if (action == KeyEvent.ACTION_DOWN && event.repeatCount == 0) {
                val next = if (currentMode == ControlMode.POINTER) ControlMode.SCROLL else ControlMode.POINTER
                switchControlMode(next)
            }
            return true
        }

        // 4. Dedicated page scroll keys (Channel Up/Down, Page Up/Down, Rewind/FF)
        if (keyCode == KeyEvent.KEYCODE_CHANNEL_UP ||
            keyCode == KeyEvent.KEYCODE_PAGE_UP ||
            keyCode == KeyEvent.KEYCODE_MEDIA_REWIND
        ) {
            if (action == KeyEvent.ACTION_DOWN) performScrollGesture(down = false)
            return true
        }
        if (keyCode == KeyEvent.KEYCODE_CHANNEL_DOWN ||
            keyCode == KeyEvent.KEYCODE_PAGE_DOWN ||
            keyCode == KeyEvent.KEYCODE_MEDIA_FAST_FORWARD
        ) {
            if (action == KeyEvent.ACTION_DOWN) performScrollGesture(down = true)
            return true
        }

        // 5. Passthrough mode: let Brave handle D-pad natively, except long-press OK for toolbar
        if (currentMode == ControlMode.PASSTHROUGH) {
            return false
        }

        // 6. Scroll mode: Up/Down smoothly scrolls webpage, Left/Right scrolls horizontally
        if (currentMode == ControlMode.SCROLL) {
            return handleScrollModeKey(keyCode, action, event.repeatCount)
        }

        // 7. Pointer mode: smooth virtual mouse cursor + tap + long-press OK toolbar
        return handlePointerModeKey(keyCode, action, event.repeatCount)
    }

    private fun handleToolbarKey(keyCode: Int, action: Int): Boolean {
        if (action != KeyEvent.ACTION_DOWN) return true
        when (keyCode) {
            KeyEvent.KEYCODE_DPAD_LEFT -> toolbarView?.moveLeft()
            KeyEvent.KEYCODE_DPAD_RIGHT -> toolbarView?.moveRight()
            KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER -> {
                val act = toolbarView?.currentAction() ?: ToolbarAction.CLOSE
                executeToolbarAction(act)
            }
            KeyEvent.KEYCODE_BACK, KeyEvent.KEYCODE_MENU, KeyEvent.KEYCODE_ESCAPE -> {
                hideQuickToolbar()
            }
        }
        return true
    }

    private fun handleScrollModeKey(keyCode: Int, action: Int, repeatCount: Int): Boolean {
        when (keyCode) {
            KeyEvent.KEYCODE_DPAD_UP -> {
                if (action == KeyEvent.ACTION_DOWN) {
                    cursorView?.showCursor()
                    performScrollGesture(down = false)
                    scheduleAutoHide()
                }
                return true
            }
            KeyEvent.KEYCODE_DPAD_DOWN -> {
                if (action == KeyEvent.ACTION_DOWN) {
                    cursorView?.showCursor()
                    performScrollGesture(down = true)
                    scheduleAutoHide()
                }
                return true
            }
            KeyEvent.KEYCODE_DPAD_LEFT -> {
                if (action == KeyEvent.ACTION_DOWN) {
                    performHorizontalSwipe(swipeLeft = false)
                }
                return true
            }
            KeyEvent.KEYCODE_DPAD_RIGHT -> {
                if (action == KeyEvent.ACTION_DOWN) {
                    performHorizontalSwipe(swipeLeft = true)
                }
                return true
            }
            KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER -> {
                return handleOkButton(action, repeatCount, tapAction = {
                    switchControlMode(ControlMode.POINTER)
                })
            }
        }
        return false
    }

    private fun handlePointerModeKey(keyCode: Int, action: Int, repeatCount: Int): Boolean {
        when (keyCode) {
            KeyEvent.KEYCODE_DPAD_UP,
            KeyEvent.KEYCODE_DPAD_DOWN,
            KeyEvent.KEYCODE_DPAD_LEFT,
            KeyEvent.KEYCODE_DPAD_RIGHT -> {
                if (action == KeyEvent.ACTION_DOWN) {
                    cursorView?.showCursor()
                    if (heldDirectionKey != keyCode) {
                        heldDirectionKey = keyCode
                        directionHoldStartMs = SystemClock.uptimeMillis()
                        handler.removeCallbacks(moveTicker)
                        handler.post(moveTicker)
                    }
                    scheduleAutoHide()
                } else if (action == KeyEvent.ACTION_UP) {
                    if (heldDirectionKey == keyCode) {
                        heldDirectionKey = null
                        handler.removeCallbacks(moveTicker)
                        scheduleAutoHide()
                    }
                }
                return true
            }

            KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER -> {
                return handleOkButton(action, repeatCount, tapAction = {
                    cursorView?.showCursor()
                    performTapGesture(cursorX, cursorY)
                    scheduleAutoHide()
                })
            }
        }
        return false
    }

    private fun handleOkButton(action: Int, repeatCount: Int, tapAction: () -> Unit): Boolean {
        if (action == KeyEvent.ACTION_DOWN) {
            if (repeatCount == 0 && !okPressed) {
                okPressed = true
                okLongPressTriggered = false
                if (settings.longPressOkOpensToolbar) {
                    handler.removeCallbacks(okLongPressRunnable)
                    handler.postDelayed(okLongPressRunnable, LONG_PRESS_OK_MS)
                }
            }
            return true
        } else if (action == KeyEvent.ACTION_UP) {
            handler.removeCallbacks(okLongPressRunnable)
            val wasLongPress = okLongPressTriggered
            okPressed = false
            okLongPressTriggered = false
            if (!wasLongPress) {
                tapAction()
            }
            return true
        }
        return true
    }

    private fun toggleQuickToolbar() {
        if (isToolbarVisible) {
            hideQuickToolbar()
        } else {
            showQuickToolbar()
        }
    }

    private fun showQuickToolbar() {
        heldDirectionKey = null
        handler.removeCallbacks(moveTicker)
        handler.removeCallbacks(autoHideRunnable)
        isToolbarVisible = true
        toolbarView?.setMode(currentMode)
        toolbarView?.resetSelection()
        toolbarView?.visibility = View.VISIBLE
    }

    private fun hideQuickToolbar() {
        isToolbarVisible = false
        toolbarView?.visibility = View.GONE
        if (isBraveForeground && currentMode != ControlMode.PASSTHROUGH) {
            scheduleAutoHide()
        }
    }

    private fun switchControlMode(mode: ControlMode) {
        currentMode = mode
        cursorView?.controlMode = mode
        toolbarView?.setMode(mode)
        if (mode == ControlMode.PASSTHROUGH) {
            cursorView?.fadeOutCursor()
        } else {
            cursorView?.showCursor()
            scheduleAutoHide()
        }
        showStatus("已切換：${mode.label}")
    }

    private fun executeToolbarAction(action: ToolbarAction) {
        when (action) {
            ToolbarAction.TOGGLE_MODE -> {
                val next = when (currentMode) {
                    ControlMode.POINTER -> ControlMode.SCROLL
                    ControlMode.SCROLL -> ControlMode.PASSTHROUGH
                    ControlMode.PASSTHROUGH -> ControlMode.POINTER
                }
                hideQuickToolbar()
                switchControlMode(next)
            }

            ToolbarAction.FOCUS_URL_BAR -> {
                hideQuickToolbar()
                val clicked = clickBraveNodeById(
                    listOf(
                        "com.brave.browser:id/url_bar",
                        "com.brave.browser:id/search_box_text",
                        "com.brave.browser:id/location_bar"
                    )
                )
                if (!clicked) {
                    // Fallback tap near top address bar center
                    performTapGesture(screenWidth * 0.45f, screenHeight * 0.06f)
                }
                showStatus("已開啟網址列")
            }

            ToolbarAction.GO_BACK -> {
                hideQuickToolbar()
                performGlobalAction(GLOBAL_ACTION_BACK)
            }

            ToolbarAction.RELOAD -> {
                hideQuickToolbar()
                val clicked = clickBraveNodeById(
                    listOf(
                        "com.brave.browser:id/refresh_button",
                        "com.brave.browser:id/reload_button"
                    )
                )
                if (!clicked) {
                    // Pull-to-refresh swipe gesture from upper middle down
                    performPullToRefreshGesture()
                }
                showStatus("重新整理網頁")
            }

            ToolbarAction.SWITCH_TABS -> {
                hideQuickToolbar()
                val clicked = clickBraveNodeById(
                    listOf(
                        "com.brave.browser:id/tab_switcher_button"
                    )
                )
                if (!clicked) {
                    performTapGesture(screenWidth * 0.88f, screenHeight * 0.06f)
                }
                showStatus("開啟分頁管理")
            }

            ToolbarAction.SCROLL_UP -> {
                performScrollGesture(down = false)
            }

            ToolbarAction.SCROLL_DOWN -> {
                performScrollGesture(down = true)
            }

            ToolbarAction.OPEN_UPDATER -> {
                hideQuickToolbar()
                val intent = Intent(this, MainActivity::class.java).apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
                    putExtra(MainActivity.EXTRA_OPEN_UPDATER, true)
                }
                startActivity(intent)
            }

            ToolbarAction.CLOSE -> {
                hideQuickToolbar()
            }
        }
    }

    private fun clickBraveNodeById(ids: List<String>): Boolean {
        val root = rootInActiveWindow ?: return false
        for (id in ids) {
            val nodes = runCatching { root.findAccessibilityNodeInfosByViewId(id) }.getOrNull()
            val target = nodes?.firstOrNull { it.isVisibleToUser }
            if (target != null) {
                if (target.isClickable && target.performAction(AccessibilityNodeInfo.ACTION_CLICK)) {
                    return true
                }
                val rect = android.graphics.Rect()
                target.getBoundsInScreen(rect)
                if (!rect.isEmpty) {
                    performTapGesture(rect.exactCenterX(), rect.exactCenterY())
                    return true
                }
            }
        }
        return false
    }

    private fun performTapGesture(x: Float, y: Float) {
        val safeX = x.coerceIn(1f, (screenWidth - 2).toFloat())
        val safeY = y.coerceIn(1f, (screenHeight - 2).toFloat())
        cursorView?.playClickRipple(safeX, safeY)

        val path = Path().apply {
            moveTo(safeX, safeY)
        }
        val stroke = GestureDescription.StrokeDescription(path, 0L, 45L)
        val gesture = GestureDescription.Builder().addStroke(stroke).build()
        dispatchGesture(gesture, null, null)
    }

    private fun performScrollGesture(down: Boolean) {
        val cx = screenWidth * 0.5f
        val startY = if (down) screenHeight * 0.72f else screenHeight * 0.28f
        val endY = if (down) screenHeight * 0.25f else screenHeight * 0.75f
        val path = Path().apply {
            moveTo(cx, startY)
            lineTo(cx, endY)
        }
        val stroke = GestureDescription.StrokeDescription(path, 0L, 240L)
        val gesture = GestureDescription.Builder().addStroke(stroke).build()
        dispatchGesture(gesture, null, null)
    }

    private fun performHorizontalSwipe(swipeLeft: Boolean) {
        val cy = screenHeight * 0.5f
        val startX = if (swipeLeft) screenWidth * 0.7f else screenWidth * 0.3f
        val endX = if (swipeLeft) screenWidth * 0.3f else screenWidth * 0.7f
        val path = Path().apply {
            moveTo(startX, cy)
            lineTo(endX, cy)
        }
        val stroke = GestureDescription.StrokeDescription(path, 0L, 220L)
        val gesture = GestureDescription.Builder().addStroke(stroke).build()
        dispatchGesture(gesture, null, null)
    }

    private fun performPullToRefreshGesture() {
        val cx = screenWidth * 0.5f
        val path = Path().apply {
            moveTo(cx, screenHeight * 0.20f)
            lineTo(cx, screenHeight * 0.68f)
        }
        val stroke = GestureDescription.StrokeDescription(path, 0L, 320L)
        val gesture = GestureDescription.Builder().addStroke(stroke).build()
        dispatchGesture(gesture, null, null)
    }

    private fun showStatus(message: String) {
        handler.removeCallbacks(clearStatusRunnable)
        cursorView?.showStatusToast(message)
        handler.postDelayed(clearStatusRunnable, STATUS_TOAST_MS)
    }

    private fun scheduleAutoHide() {
        handler.removeCallbacks(autoHideRunnable)
        val secs = settings.autoHideSeconds
        if (secs > 0) {
            handler.postDelayed(autoHideRunnable, secs * 1000L)
        }
    }
}
