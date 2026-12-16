package com.izzy.kart

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.view.MotionEvent
import android.view.View

/**
 * Tour-style drift's small Steer control, bottom left: drag along it for
 * ordinary turns, the same drag-to-stick feel (and sensitivity) as steering
 * anywhere in the default controls. The road itself is for drifting then
 * (TourGesture.tourDrift).
 *
 * A direct child of the race root with only its own bounds, like Drift and
 * Reverse, so its finger never reaches the surface and a drift finger never
 * reaches it. The finger may leave the control while it steers.
 */
internal class SteerPadView(
    context: Context,
    private val gesture: TourGesture,
    private val changed: () -> Unit,
) : View(context) {
    private val kit = UiKit.get(context)
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private var finger = -1

    var driftMode = false
        set(value) {
            if (field == value) return
            release()
            field = value
            contentDescription = if (value) "Drift" else "Steer"
            invalidate()
        }

    init {
        isClickable = true
        contentDescription = "Steer"
    }

    /** Normalizes like the gesture surface: by the screen's short side. */
    private fun scale(): Float {
        val parent = parent as? View
        val w = parent?.width ?: width
        val h = parent?.height ?: height
        return minOf(w, h).coerceAtLeast(1).toFloat()
    }

    override fun onDraw(canvas: Canvas) {
        val inset = kit.dp(2f)
        val rect = RectF(inset, inset, width - inset, height - inset)
        val radius = rect.height() / 2
        paint.style = Paint.Style.FILL
        paint.color = 0xb30e1730.toInt()
        canvas.drawRoundRect(rect, radius, radius, paint)
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = kit.dp(2f)
        paint.color = if (finger != -1) Brand.GOLD else 0xccffffff.toInt()
        canvas.drawRoundRect(rect, radius, radius, paint)
        // Chevrons at both ends, the knob where the stick is.
        val cy = rect.centerY()
        val arm = kit.dp(7f)
        paint.strokeCap = Paint.Cap.ROUND
        val l = rect.left + radius * 0.7f
        val r = rect.right - radius * 0.7f
        canvas.drawLine(l + arm, cy - arm, l, cy, paint); canvas.drawLine(l, cy, l + arm, cy + arm, paint)
        canvas.drawLine(r - arm, cy - arm, r, cy, paint); canvas.drawLine(r, cy, r - arm, cy + arm, paint)
        kit.label(canvas, if (driftMode) "DRIFT" else "STEER", rect.centerX(), cy + kit.dp(4.5f), kit.dp(13f), Color.WHITE, kit.textBold,
            Paint.Align.CENTER, shadow = true)
        // The knob, a ring over the label, where the stick is.
        val travel = rect.width() / 2 - radius
        val knobX = rect.centerX() + travel * gesture.padSteer() / 80f
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = kit.dp(3f)
        paint.color = if (finger != -1) Brand.GOLD else Color.WHITE
        canvas.drawCircle(knobX, cy, radius * 0.7f, paint)
    }

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(e: MotionEvent): Boolean {
        val scale = scale()
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                finger = e.getPointerId(0)
                gesture.padDown(finger, e.getX(0) / scale, e.getY(0) / scale)
            }
            MotionEvent.ACTION_MOVE -> {
                val i = e.findPointerIndex(finger)
                if (i >= 0) {
                    for (h in 0 until e.historySize) gesture.padMove(finger,
                        e.getHistoricalX(i, h) / scale, e.getHistoricalY(i, h) / scale)
                    gesture.padMove(finger, e.getX(i) / scale, e.getY(i) / scale)
                }
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> release()
            MotionEvent.ACTION_POINTER_UP -> if (e.getPointerId(e.actionIndex) == finger) release()
            // A second finger on the control does nothing; only the first controls the pad.
            else -> return true
        }
        changed()
        invalidate()
        return true
    }

    /** Lets go of the control (pause, restart, rotation, background, leaving the race). */
    fun release() {
        if (finger == -1) return
        gesture.padUp(finger)
        finger = -1
        invalidate()
    }
}
