package com.bravetv.companion.remote

import android.content.Context
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.widget.LinearLayout
import android.widget.TextView
import com.bravetv.companion.data.ControlMode

enum class ToolbarAction(val icon: String, val label: String) {
    TOGGLE_MODE("🖱", "切換模式"),
    FOCUS_URL_BAR("🔍", "網址列"),
    GO_BACK("⬅", "上一頁"),
    RELOAD("🔄", "重整"),
    SWITCH_TABS("📑", "分頁"),
    SCROLL_UP("⬆", "上捲"),
    SCROLL_DOWN("⬇", "下捲"),
    OPEN_UPDATER("⚡", "更新/設定"),
    CLOSE("✕", "關閉")
}

/**
 * Floating bottom TV quick-action bar rendered inside TYPE_ACCESSIBILITY_OVERLAY.
 * Navigated directly via D-pad Left / Right / OK / Back without stealing Brave window focus.
 */
class QuickToolbarOverlay(context: Context) : LinearLayout(context) {

    private val density = resources.displayMetrics.density
    private val actions = ToolbarAction.entries.toList()
    private val itemViews = mutableListOf<LinearLayout>()
    private val titleViews = mutableListOf<TextView>()
    private var selectedIndex = 0
    private var currentMode = ControlMode.POINTER

    init {
        orientation = VERTICAL
        gravity = Gravity.CENTER_HORIZONTAL
        setPadding(dp(18), dp(14), dp(18), dp(14))

        background = GradientDrawable().apply {
            setColor(Color.argb(238, 18, 22, 34))
            cornerRadius = dp(20).toFloat()
            setStroke(dp(2), Color.parseColor("#FB542B"))
        }

        val header = TextView(context).apply {
            text = "Brave TV 遙控快捷列  •  方向鍵選擇  •  OK 執行  •  返回鍵關閉"
            setTextColor(Color.parseColor("#B8C0D4"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
            gravity = Gravity.CENTER
            setPadding(0, 0, 0, dp(10))
        }
        addView(header)

        val row = LinearLayout(context).apply {
            orientation = HORIZONTAL
            gravity = Gravity.CENTER
        }
        addView(row)

        actions.forEachIndexed { index, action ->
            val card = LinearLayout(context).apply {
                orientation = VERTICAL
                gravity = Gravity.CENTER
                setPadding(dp(12), dp(10), dp(12), dp(10))
                val lp = LayoutParams(dp(86), LayoutParams.WRAP_CONTENT).apply {
                    marginStart = dp(4)
                    marginEnd = dp(4)
                }
                layoutParams = lp
            }

            val iconTv = TextView(context).apply {
                text = action.icon
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 20f)
                gravity = Gravity.CENTER
            }

            val labelTv = TextView(context).apply {
                text = action.label
                setTextColor(Color.WHITE)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
                gravity = Gravity.CENTER
                maxLines = 1
                setPadding(0, dp(4), 0, 0)
            }

            card.addView(iconTv)
            card.addView(labelTv)
            row.addView(card)
            itemViews.add(card)
            titleViews.add(labelTv)
        }

        updateSelectionUI()
    }

    fun setMode(mode: ControlMode) {
        currentMode = mode
        val modeIndex = actions.indexOf(ToolbarAction.TOGGLE_MODE)
        if (modeIndex >= 0 && modeIndex < titleViews.size) {
            titleViews[modeIndex].text = when (mode) {
                ControlMode.POINTER -> "切跳格"
                ControlMode.SCROLL -> "切原生"
                ControlMode.PASSTHROUGH -> "切游標"
            }
        }
    }

    fun resetSelection() {
        selectedIndex = 0
        updateSelectionUI()
    }

    fun moveLeft() {
        selectedIndex = if (selectedIndex <= 0) actions.lastIndex else selectedIndex - 1
        updateSelectionUI()
    }

    fun moveRight() {
        selectedIndex = if (selectedIndex >= actions.lastIndex) 0 else selectedIndex + 1
        updateSelectionUI()
    }

    fun currentAction(): ToolbarAction = actions[selectedIndex]

    private fun updateSelectionUI() {
        itemViews.forEachIndexed { idx, view ->
            val selected = idx == selectedIndex
            view.background = GradientDrawable().apply {
                setColor(
                    if (selected) Color.parseColor("#FB542B")
                    else Color.argb(170, 36, 42, 62)
                )
                cornerRadius = dp(12).toFloat()
                if (selected) {
                    setStroke(dp(2), Color.WHITE)
                }
            }
            view.scaleX = if (selected) 1.07f else 1.0f
            view.scaleY = if (selected) 1.07f else 1.0f
        }
    }

    private fun dp(value: Int): Int = (value * density).toInt()
}
