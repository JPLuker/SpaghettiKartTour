package com.izzy.kart

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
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
        color = 0xccffffff.toInt()
    }
    private val outline = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 2 * density
        color = 0x99ffffff.toInt()
        pathEffect = android.graphics.DashPathEffect(floatArrayOf(6 * density, 4 * density), 0f)
    }
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0x5517202a }
    private val text = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.WHITE
        textAlign = Paint.Align.CENTER
        typeface = UiKit.get(context).textBold
        textSize = 12 * density
        setShadowLayer(2 * density, 0f, density, Color.BLACK)
    }

    /**
     * Need for Speed mobile style: in a race the area draws nothing. Practice
     * Drive reveals it ([reveal]) with "Swipe ↓ to drift", and lights it
     * ([registered]) the moment the game reports the drift.
     */
    var reveal = false
        set(value) { if (field != value) { field = value; invalidate() } }
    var registered = false
        set(value) { if (field != value) { field = value; invalidate() } }

    private var finger = -1
    private var startX = 0f
    private var startY = 0f
    private var fired = false

    init {
        contentDescription = "Swipe down to drift"
    }

    override fun onDraw(canvas: Canvas) {
        if (!reveal) return
        val inset = 2 * density
        val r = 14 * density
        fill.color = if (registered) 0xcc2f9e44.toInt() else 0x8817202a.toInt()
        canvas.drawRoundRect(inset, inset, width - inset, height - inset, r, r, fill)
        canvas.drawRoundRect(inset, inset, width - inset, height - inset, r, r, outline)
        text.textSize = 12 * density
        canvas.drawText(if (registered) "DRIFTING" else "Swipe ↓", width / 2f, height * 0.3f, text)
        if (!registered) canvas.drawText("to drift", width / 2f, height * 0.48f, text)
        val cx = width / 2f
        val s = minOf(width, height) * 0.11f
        for (k in 0..1) {
            val cy = height * 0.64f + k * s * 0.9f
            canvas.drawPath(Path().apply {
                moveTo(cx - s, cy - s * 0.4f)
                lineTo(cx, cy + s * 0.4f)
                lineTo(cx + s, cy - s * 0.4f)
            }, chevron)
        }
        postInvalidateDelayed(100)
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
    /** Down by at least 28dp, and clearly more down than sideways (a thumb resting or rolling doesn't count). */
    fun isSwipeDown(dx: Float, dy: Float, density: Float) = dy >= 28 * density && dy > abs(dx) * 1.5f
}
