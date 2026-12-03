package com.izzy.kart

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.view.MotionEvent
import android.view.View
import kotlin.math.abs

/**
 * The small area beside the Drift button where a downward swipe starts a drift
 * that holds itself (TourPad::latchDrift) until the kart straightens out.
 *
 * Every touch that starts here belongs to Drift: it never reaches the gesture
 * surface, so it can't also throw an item or steer. Touches that start
 * anywhere else never come here, so item flicks keep working everywhere else.
 */
internal class DriftZone(context: Context, private val onSwipe: () -> Unit) : View(context) {
    private val density = resources.displayMetrics.density
    private val chevron = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 3 * density
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
        color = 0x55ffffff
    }
    private var finger = -1
    private var startX = 0f
    private var startY = 0f
    private var fired = false

    init {
        contentDescription = "Swipe down to drift"
    }

    override fun onDraw(canvas: Canvas) {
        // A faint down chevron marks the area; the explanation lives in Controls.
        val cx = width / 2f
        val cy = height / 2f
        val s = minOf(width, height) * 0.16f
        canvas.drawPath(Path().apply {
            moveTo(cx - s, cy - s * 0.4f)
            lineTo(cx, cy + s * 0.6f)
            lineTo(cx + s, cy - s * 0.4f)
        }, chevron)
    }

    override fun performClick(): Boolean { super.performClick(); return true }

    override fun onTouchEvent(e: MotionEvent): Boolean {
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                finger = e.getPointerId(0)
                startX = e.x
                startY = e.y
                fired = false
            }
            MotionEvent.ACTION_MOVE -> {
                val i = e.findPointerIndex(finger)
                if (i >= 0 && !fired && DriftSwipe.isSwipeDown(e.getX(i) - startX, e.getY(i) - startY, density)) {
                    fired = true
                    onSwipe()
                }
            }
            MotionEvent.ACTION_UP -> {
                if (!fired && DriftSwipe.isSwipeDown(e.x - startX, e.y - startY, density)) onSwipe()
                if (!fired) performClick()
                finger = -1
            }
            MotionEvent.ACTION_CANCEL -> finger = -1
        }
        return true
    }

}

internal object DriftSwipe {
    /** Down by at least 22dp, and clearly more down than sideways. */
    fun isSwipeDown(dx: Float, dy: Float, density: Float) = dy >= 22 * density && dy > abs(dx) * 1.3f
}
