package com.bravetv.companion.remote

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.content.Intent
import android.graphics.Path
import android.graphics.PixelFormat
import android.graphics.Rect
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
 * AccessibilityService tailored specifically for Google TV Streamer (Android TV 14, leanback_only).
 *
 * Key architecture highlights:
 * 1. Hybrid Click Engine: Prioritizes AccessibilityNodeInfo hit-testing + ACTION_CLICK
 *    (works 100% natively on leanback_only devices with no touchscreen driver!), with an
 *    improved dispatchGesture fallback for canvas/video surfaces.
 * 2. Hybrid Scroll Engine: Prioritizes AccessibilityNodeInfo ACTION_SCROLL_DOWN/UP/FORWARD/BACKWARD,
 *    with dispatchGesture swipe fallback.
 * 3. Google TV Streamer 3-Key Remote Mapping: Only uses buttons that physically exist on
 *    Google TV Streamer Voice Remote (D-Pad, OK short/long press, Back short/long press).
 * 4. Automatic IME Yield: Automatically pauses D-pad interception whenever the TV soft keyboard
 *    is open so users can type URLs naturally.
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
        private const val LONG_PRESS_BACK_MS = 600L
        private const val ACCEL_RAMP_MS = 650f
        private const val EDGE_SCROLL_COOLDOWN_MS = 380L
        private const val HOVER_SCAN_INTERVAL_MS = 110L
        private const val STATUS_TOAST_MS = 2200L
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
    private var lastHoverScanMs: Long = 0L

    // OK / Center button long-press detection
    private var okPressed = false
    private var okLongPressTriggered = false

    // Back button long-press detection (always lets user escape back to BraveTV!)
    private var backPressed = false
    private var backLongPressTriggered = false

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
                        performSmartScroll(down = true)
                    } else if (key == KeyEvent.KEYCODE_DPAD_UP && cursorY <= edgeMargin) {
                        lastEdgeScrollMs = now
                        performSmartScroll(down = false)
                    }
                }
            }

            cursorX = nextX
            cursorY = nextY
            cursorView?.setCursorPosition(cursorX, cursorY)

            val nowMs = SystemClock.uptimeMillis()
            if (nowMs - lastHoverScanMs >= HOVER_SCAN_INTERVAL_MS) {
                lastHoverScanMs = nowMs
                updateHoverHighlight()
            }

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

    private val backLongPressRunnable = Runnable {
        if (backPressed && isBraveForeground) {
            backLongPressTriggered = true
            hideQuickToolbar()
            openBraveTvHome(openUpdater = false)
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

            windowManager = getSystemService(WINDOW_SERVICE) as? WindowManager

            refreshScreenMetrics()
            cursorX = screenWidth / 2f
            cursorY = screenHeight / 2f

            _serviceRunning.value = true
            _lastError.value = null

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
        backPressed = false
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
                updateHoverHighlight()
                showStatus("Brave TV：長按 OK 開快捷列  •  長按返回回主頁")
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
        backPressed = false
        handler.removeCallbacks(moveTicker)
        handler.removeCallbacks(okLongPressRunnable)
        handler.removeCallbacks(backLongPressRunnable)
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

        // Always yield D-pad & Back to TV on-screen keyboard when typing URLs or search text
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

        // 2. Back button (Google TV Streamer physical Back button):
        //    Short press = Back in Brave; Long press (0.6s) = Escape straight to BraveTV Home
        if (keyCode == KeyEvent.KEYCODE_BACK) {
            return handleBackButton(action, event.repeatCount)
        }

        // 3. Passthrough mode: D-pad works natively in Brave, but Long-press OK still opens Quick Toolbar
        if (currentMode == ControlMode.PASSTHROUGH) {
            if (keyCode == KeyEvent.KEYCODE_DPAD_CENTER || keyCode == KeyEvent.KEYCODE_ENTER) {
                return handlePassthroughOk(action, event.repeatCount)
            }
            return false
        }

        // 4. Scroll mode: D-pad smoothly scrolls webpage, OK short press switches back to Pointer, OK long press opens toolbar
        if (currentMode == ControlMode.SCROLL) {
            return handleScrollModeKey(keyCode, action, event.repeatCount)
        }

        // 5. Pointer mode (default): smooth virtual cursor + hybrid click + OK long press toolbar
        return handlePointerModeKey(keyCode, action, event.repeatCount)
    }

    private fun handleBackButton(action: Int, repeatCount: Int): Boolean {
        if (action == KeyEvent.ACTION_DOWN) {
            if (repeatCount == 0 && !backPressed) {
                backPressed = true
                backLongPressTriggered = false
                handler.removeCallbacks(backLongPressRunnable)
                handler.postDelayed(backLongPressRunnable, LONG_PRESS_BACK_MS)
            }
            return true
        } else if (action == KeyEvent.ACTION_UP) {
            handler.removeCallbacks(backLongPressRunnable)
            val wasLongPress = backLongPressTriggered
            backPressed = false
            backLongPressTriggered = false
            if (!wasLongPress) {
                performGlobalAction(GLOBAL_ACTION_BACK)
            }
            return true
        }
        return true
    }

    private fun handlePassthroughOk(action: Int, repeatCount: Int): Boolean {
        if (!settings.longPressOkOpensToolbar) return false
        if (action == KeyEvent.ACTION_DOWN) {
            if (repeatCount == 0 && !okPressed) {
                okPressed = true
                okLongPressTriggered = false
                handler.removeCallbacks(okLongPressRunnable)
                handler.postDelayed(okLongPressRunnable, LONG_PRESS_OK_MS)
            }
            return false
        } else if (action == KeyEvent.ACTION_UP) {
            handler.removeCallbacks(okLongPressRunnable)
            val consumed = okLongPressTriggered
            okPressed = false
            okLongPressTriggered = false
            return consumed
        }
        return false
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
            KeyEvent.KEYCODE_BACK, KeyEvent.KEYCODE_ESCAPE -> {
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
                    performSmartScroll(down = false)
                    scheduleAutoHide()
                }
                return true
            }
            KeyEvent.KEYCODE_DPAD_DOWN -> {
                if (action == KeyEvent.ACTION_DOWN) {
                    cursorView?.showCursor()
                    performSmartScroll(down = true)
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
                        updateHoverHighlight()
                        scheduleAutoHide()
                    }
                }
                return true
            }

            KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER -> {
                return handleOkButton(action, repeatCount, tapAction = {
                    cursorView?.showCursor()
                    performSmartClick(cursorX, cursorY)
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
            if (mode == ControlMode.POINTER) updateHoverHighlight()
            scheduleAutoHide()
        }
        showStatus("已切換：${mode.label}")
    }

    private fun openBraveTvHome(openUpdater: Boolean) {
        val intent = Intent(this, MainActivity::class.java).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
            putExtra(MainActivity.EXTRA_OPEN_UPDATER, openUpdater)
        }
        startActivity(intent)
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
                    performSmartClick(screenWidth * 0.45f, screenHeight * 0.06f)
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
                    performSmartClick(screenWidth * 0.88f, screenHeight * 0.06f)
                }
                showStatus("開啟分頁管理")
            }

            ToolbarAction.SCROLL_UP -> {
                performSmartScroll(down = false)
            }

            ToolbarAction.SCROLL_DOWN -> {
                performSmartScroll(down = true)
            }

            ToolbarAction.OPEN_UPDATER -> {
                hideQuickToolbar()
                openBraveTvHome(openUpdater = true)
            }

            ToolbarAction.CLOSE -> {
                hideQuickToolbar()
            }
        }
    }

    // ------------------------------------------------------------------------
    // Hybrid Node + Gesture Click Engine (works natively on leanback_only TVs!)
    // ------------------------------------------------------------------------

    private data class NodeHit(
        val node: AccessibilityNodeInfo,
        val bounds: Rect,
        val area: Long
    )

    private fun getBraveRootNodes(): List<AccessibilityNodeInfo> {
        val result = mutableListOf<AccessibilityNodeInfo>()
        runCatching {
            val appWindows = windows
                ?.filter { it.type == AccessibilityWindowInfo.TYPE_APPLICATION }
                ?.sortedByDescending { it.layer }
                .orEmpty()
            for (win in appWindows) {
                val root = win.root ?: continue
                if (root.packageName?.toString() == BraveUpdaterRepository.BRAVE_PACKAGE) {
                    result.add(root)
                }
            }
        }
        if (result.isEmpty()) {
            rootInActiveWindow?.let { root ->
                if (root.packageName?.toString() == BraveUpdaterRepository.BRAVE_PACKAGE) {
                    result.add(root)
                }
            }
        }
        return result
    }

    private fun isNodeActionClickable(node: AccessibilityNodeInfo): Boolean {
        if (!node.isEnabled) return false
        if (node.isClickable) return true
        return node.actionList.any { it.id == AccessibilityNodeInfo.ACTION_CLICK }
    }

    private fun findBestClickableHit(x: Int, y: Int): NodeHit? {
        val roots = getBraveRootNodes()
        var best: NodeHit? = null
        val rect = Rect()

        fun traverse(node: AccessibilityNodeInfo, depth: Int) {
            if (depth > 40 || !node.isVisibleToUser) return
            node.getBoundsInScreen(rect)
            if (rect.isEmpty || !rect.contains(x, y)) return

            if (isNodeActionClickable(node)) {
                val w = rect.width().toLong()
                val h = rect.height().toLong()
                val area = w * h
                // Skip full-screen root containers unless nothing more specific matches
                val isReasonable = area > 0L
                if (isReasonable && (best == null || area <= best!!.area)) {
                    best = NodeHit(node, Rect(rect), area)
                }
            }

            val childCount = node.childCount
            for (i in 0 until childCount) {
                val child = node.getChild(i) ?: continue
                traverse(child, depth + 1)
            }
        }

        for (root in roots) {
            traverse(root, 0)
            if (best != null) break
        }
        return best
    }

    private fun updateHoverHighlight() {
        if (!isBraveForeground || currentMode != ControlMode.POINTER || isToolbarVisible) {
            cursorView?.setHoverTarget(null)
            return
        }
        val hit = runCatching { findBestClickableHit(cursorX.toInt(), cursorY.toInt()) }.getOrNull()
        // Only draw highlight box if it isn't covering almost the entire screen
        val screenArea = screenWidth.toLong() * screenHeight.toLong()
        val showBox = hit != null && hit.area < (screenArea * 0.70).toLong()
        cursorView?.setHoverTarget(if (showBox) hit?.bounds else null)
    }

    private fun performSmartClick(x: Float, y: Float) {
        val safeX = x.coerceIn(1f, (screenWidth - 2).toFloat())
        val safeY = y.coerceIn(1f, (screenHeight - 2).toFloat())
        cursorView?.playClickRipple(safeX, safeY)

        // 1. Primary: AccessibilityNodeInfo hit-test & ACTION_CLICK (works 100% on leanback_only!)
        val hit = runCatching { findBestClickableHit(safeX.toInt(), safeY.toInt()) }.getOrNull()
        if (hit != null) {
            val target = hit.node
            if (target.isEditable || target.isFocusable) {
                runCatching { target.performAction(AccessibilityNodeInfo.ACTION_FOCUS) }
            }
            val clicked = runCatching {
                target.performAction(AccessibilityNodeInfo.ACTION_CLICK)
            }.getOrDefault(false)
            Log.d(TAG, "SmartClick node hit='${target.text}' id='${target.viewIdResourceName}' clicked=$clicked")
            if (clicked) {
                handler.postDelayed({ updateHoverHighlight() }, 250L)
                return
            }
        }

        // 2. Fallback: Gesture click with tangible micro-stroke for canvas/video elements
        Log.d(TAG, "SmartClick fallback dispatchGesture at ($safeX, $safeY)")
        performTapGesture(safeX, safeY)
    }

    private fun performSmartScroll(down: Boolean) {
        // 1. Primary: AccessibilityNodeInfo scroll action (works 100% on leanback_only!)
        val scrolled = runCatching { scrollNodeAt(cursorX.toInt(), cursorY.toInt(), down) }
            .getOrDefault(false)
        if (scrolled) {
            handler.postDelayed({ updateHoverHighlight() }, 200L)
            return
        }
        // 2. Fallback: dispatchGesture vertical swipe
        performScrollGesture(down)
    }

    private fun scrollNodeAt(x: Int, y: Int, down: Boolean): Boolean {
        val roots = getBraveRootNodes()
        var bestContaining: AccessibilityNodeInfo? = null
        var bestContainingArea = Long.MAX_VALUE
        var largestFallback: AccessibilityNodeInfo? = null
        var largestFallbackArea = 0L
        val rect = Rect()

        val preferredAction = if (down) {
            AccessibilityNodeInfo.AccessibilityAction.ACTION_SCROLL_DOWN.id
        } else {
            AccessibilityNodeInfo.AccessibilityAction.ACTION_SCROLL_UP.id
        }
        val standardAction = if (down) {
            AccessibilityNodeInfo.ACTION_SCROLL_FORWARD
        } else {
            AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD
        }

        fun canScroll(node: AccessibilityNodeInfo): Boolean {
            if (!node.isEnabled || !node.isVisibleToUser) return false
            if (node.isScrollable) return true
            return node.actionList.any { it.id == preferredAction || it.id == standardAction }
        }

        fun traverse(node: AccessibilityNodeInfo, depth: Int) {
            if (depth > 35 || !node.isVisibleToUser) return
            node.getBoundsInScreen(rect)
            if (rect.isEmpty) return

            if (canScroll(node)) {
                val area = rect.width().toLong() * rect.height().toLong()
                if (rect.contains(x, y) && area <= bestContainingArea) {
                    bestContaining = node
                    bestContainingArea = area
                }
                if (area > largestFallbackArea) {
                    largestFallback = node
                    largestFallbackArea = area
                }
            }
            for (i in 0 until node.childCount) {
                val child = node.getChild(i) ?: continue
                traverse(child, depth + 1)
            }
        }

        for (root in roots) {
            traverse(root, 0)
        }

        val target = bestContaining ?: largestFallback ?: return false
        return target.performAction(preferredAction) || target.performAction(standardAction)
    }

    private fun clickBraveNodeById(ids: List<String>): Boolean {
        val roots = getBraveRootNodes()
        for (root in roots) {
            for (id in ids) {
                val nodes = runCatching { root.findAccessibilityNodeInfosByViewId(id) }.getOrNull()
                val target = nodes?.firstOrNull { it.isVisibleToUser }
                if (target != null) {
                    if (target.isFocusable) {
                        runCatching { target.performAction(AccessibilityNodeInfo.ACTION_FOCUS) }
                    }
                    if (target.performAction(AccessibilityNodeInfo.ACTION_CLICK)) {
                        return true
                    }
                    val rect = Rect()
                    target.getBoundsInScreen(rect)
                    if (!rect.isEmpty) {
                        performTapGesture(rect.exactCenterX(), rect.exactCenterY())
                        return true
                    }
                }
            }
        }
        return false
    }

    private fun performTapGesture(x: Float, y: Float) {
        val safeX = x.coerceIn(1f, (screenWidth - 2).toFloat())
        val safeY = y.coerceIn(1f, (screenHeight - 2).toFloat())

        val path = Path().apply {
            moveTo(safeX, safeY)
            lineTo((safeX + 1f).coerceAtMost(screenWidth - 1f), (safeY + 1f).coerceAtMost(screenHeight - 1f))
        }
        val stroke = GestureDescription.StrokeDescription(path, 10L, 80L)
        val gesture = GestureDescription.Builder().addStroke(stroke).build()
        dispatchGesture(gesture, object : GestureResultCallback() {
            override fun onCancelled(gestureDescription: GestureDescription?) {
                Log.w(TAG, "Tap gesture cancelled at ($safeX, $safeY)")
            }
        }, null)
    }

    private fun performScrollGesture(down: Boolean) {
        val cx = screenWidth * 0.5f
        val startY = if (down) screenHeight * 0.72f else screenHeight * 0.28f
        val endY = if (down) screenHeight * 0.25f else screenHeight * 0.75f
        val path = Path().apply {
            moveTo(cx, startY)
            lineTo(cx, endY)
        }
        val stroke = GestureDescription.StrokeDescription(path, 10L, 280L)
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
        val stroke = GestureDescription.StrokeDescription(path, 10L, 240L)
        val gesture = GestureDescription.Builder().addStroke(stroke).build()
        dispatchGesture(gesture, null, null)
    }

    private fun performPullToRefreshGesture() {
        val cx = screenWidth * 0.5f
        val path = Path().apply {
            moveTo(cx, screenHeight * 0.20f)
            lineTo(cx, screenHeight * 0.68f)
        }
        val stroke = GestureDescription.StrokeDescription(path, 10L, 320L)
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
