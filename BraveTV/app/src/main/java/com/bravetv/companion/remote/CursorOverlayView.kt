package com.bravetv.companion.remote

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.view.View
import android.view.animation.DecelerateInterpolator
import com.bravetv.companion.data.ControlMode
import com.bravetv.companion.data.CursorSize

/**
 * Full-screen transparent overlay view that renders:
 * 1. Crisp virtual mouse pointer (Pointer Mode) or scroll badge (Scroll Mode)
 * 2. Click ripple feedback animation
 * 3. Transient status banner at top-center (e.g. mode switches)
 */
class CursorOverlayView(context: Context) : View(context) {

    var cursorX: Float = 400f
    var cursorY: Float = 300f
    var controlMode: ControlMode = ControlMode.POINTER
    var cursorSize: CursorSize = CursorSize.MEDIUM

    private var cursorVisible: Boolean = false
    private var rippleProgress: Float = 1f
    private var rippleX: Float = 0f
    private var rippleY: Float = 0f
    private var statusMessage: String? = null

    private val density = resources.displayMetrics.density

    private val arrowFillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.WHITE
        style = Paint.Style.FILL
    }

    private val arrowStrokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#FB542B")
        style = Paint.Style.STROKE
        strokeWidth = 2.6f * density
        strokeJoin = Paint.Join.ROUND
        strokeCap = Paint.Cap.ROUND
    }

    private val shadowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.argb(110, 0, 0, 0)
        style = Paint.Style.FILL
    }

    private val haloPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.argb(55, 251, 84, 43)
        style = Paint.Style.FILL
    }

    private val ripplePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#FB542B")
        style = Paint.Style.STROKE
        strokeWidth = 3f * density
    }

    private val badgeBgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.argb(220, 20, 24, 38)
        style = Paint.Style.FILL
    }

    private val badgeBorderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#FB542B")
        style = Paint.Style.STROKE
        strokeWidth = 2f * density
    }

    private val badgeTextPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.WHITE
        textSize = 15f * density
        isFakeBoldText = true
        textAlign = Paint.Align.CENTER
    }

    private val scrollBadgeTextPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.WHITE
        textSize = 13f * density
        isFakeBoldText = true
        textAlign = Paint.Align.CENTER
    }

    private val pointerPath = Path()
    private val statusRect = RectF()
    private var rippleAnimator: ValueAnimator? = null

    fun setCursorPosition(x: Float, y: Float) {
        cursorX = x
        cursorY = y
        invalidate()
    }

    fun showCursor() {
        cursorVisible = true
        animate().cancel()
        alpha = 1f
        visibility = VISIBLE
        invalidate()
    }

    fun fadeOutCursor() {
        cursorVisible = false
        animate().cancel()
        animate()
            .alpha(0f)
            .setDuration(260L)
            .withEndAction {
                if (!cursorVisible && statusMessage == null) {
                    visibility = INVISIBLE
                }
            }
            .start()
    }

    fun hideImmediately() {
        cursorVisible = false
        statusMessage = null
        animate().cancel()
        alpha = 0f
        visibility = GONE
    }

    fun showStatusToast(message: String?) {
        statusMessage = message
        if (message != null) {
            animate().cancel()
            alpha = 1f
            visibility = VISIBLE
        } else if (!cursorVisible) {
            visibility = INVISIBLE
        }
        invalidate()
    }

    fun playClickRipple(x: Float, y: Float) {
        rippleX = x
        rippleY = y
        rippleAnimator?.cancel()
        rippleAnimator = ValueAnimator.ofFloat(0f, 1f).apply {
            duration = 320L
            interpolator = DecelerateInterpolator()
            addUpdateListener { anim ->
                rippleProgress = anim.animatedValue as Float
                invalidate()
            }
            start()
        }
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)

        // 1. Click ripple effect
        if (rippleProgress < 1f) {
            val maxR = (cursorSize.radiusDp * 2.4f) * density
            val currentR = maxR * rippleProgress
            ripplePaint.alpha = ((1f - rippleProgress) * 230).toInt().coerceIn(0, 255)
            canvas.drawCircle(rippleX, rippleY, currentR, ripplePaint)
        }

        // 2. Cursor or Scroll Mode indicator
        if (cursorVisible) {
            when (controlMode) {
                ControlMode.POINTER -> drawPointerCursor(canvas)
                ControlMode.SCROLL -> drawScrollIndicator(canvas)
                ControlMode.PASSTHROUGH -> Unit
            }
        }

        // 3. Transient status pill at top center
        statusMessage?.let { msg ->
            drawTopStatusPill(canvas, msg)
        }
    }

    private fun drawPointerCursor(canvas: Canvas) {
        val scale = (cursorSize.radiusDp / 14f) * density
        // Subtle glow under cursor tip
        canvas.drawCircle(cursorX + 4f * scale, cursorY + 6f * scale, 11f * scale, haloPaint)

        // Build crisp arrow pointer with tip at (cursorX, cursorY)
        pointerPath.reset()
        pointerPath.moveTo(cursorX, cursorY)
        pointerPath.lineTo(cursorX, cursorY + 24f * scale)
        pointerPath.lineTo(cursorX + 6.5f * scale, cursorY + 18.5f * scale)
        pointerPath.lineTo(cursorX + 11.5f * scale, cursorY + 27.5f * scale)
        pointerPath.lineTo(cursorX + 15.2f * scale, cursorY + 25.5f * scale)
        pointerPath.lineTo(cursorX + 10.2f * scale, cursorY + 16.5f * scale)
        pointerPath.lineTo(cursorX + 18.5f * scale, cursorY + 16.5f * scale)
        pointerPath.close()

        // Drop shadow
        canvas.save()
        canvas.translate(2f * density, 2.5f * density)
        canvas.drawPath(pointerPath, shadowPaint)
        canvas.restore()

        canvas.drawPath(pointerPath, arrowFillPaint)
        canvas.drawPath(pointerPath, arrowStrokePaint)
    }

    private fun drawScrollIndicator(canvas: Canvas) {
        val w = 124f * density
        val h = 42f * density
        val cx = (width - w / 2f - 28f * density).coerceAtLeast(w / 2f)
        val cy = (height / 2f).coerceAtLeast(h)
        statusRect.set(cx - w / 2f, cy - h / 2f, cx + w / 2f, cy + h / 2f)
        canvas.drawRoundRect(statusRect, 21f * density, 21f * density, badgeBgPaint)
        canvas.drawRoundRect(statusRect, 21f * density, 21f * density, badgeBorderPaint)
        val textY = cy - (scrollBadgeTextPaint.descent() + scrollBadgeTextPaint.ascent()) / 2f
        canvas.drawText("▲ 捲動模式 ▼", cx, textY, scrollBadgeTextPaint)
    }

    private fun drawTopStatusPill(canvas: Canvas, msg: String) {
        val textWidth = badgeTextPaint.measureText(msg)
        val padH = 22f * density
        val pillW = textWidth + padH * 2f
        val pillH = 42f * density
        val left = (width - pillW) / 2f
        val top = 28f * density
        statusRect.set(left, top, left + pillW, top + pillH)
        canvas.drawRoundRect(statusRect, 21f * density, 21f * density, badgeBgPaint)
        canvas.drawRoundRect(statusRect, 21f * density, 21f * density, badgeBorderPaint)
        val textY = top + pillH / 2f - (badgeTextPaint.descent() + badgeTextPaint.ascent()) / 2f
        canvas.drawText(msg, width / 2f, textY, badgeTextPaint)
    }
}
