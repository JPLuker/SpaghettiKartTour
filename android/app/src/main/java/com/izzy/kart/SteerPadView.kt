package com.izzy.kart

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.view.MotionEvent
import android.view.View

/** A Tour-style badge over a wider swipe target. The drawing never changes the hit area. */
internal class SteerPadView(
    context: Context,
    private val gesture: TourGesture,
    private val changed: () -> Unit,
) : View(context) {
    private val kit = UiKit.get(context)
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val arc = RectF()
    private val arrow = Path()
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
        val cx = width / 2f
        val cy = height / 2f
        val diameter = minOf(kit.dp(52f), width * 0.8f, height * 0.8f)
        if (diameter <= 0f) return
        val r = diameter / 2f
        val active = finger != -1
        val ink = if (active) Brand.NAVY else Color.WHITE

        // Same dark glass and gold feedback as the other racing controls.
        paint.style = Paint.Style.FILL
        paint.color = 0x7a090d1b
        canvas.drawCircle(cx, cy + kit.dp(2f), r, paint)
        paint.color = if (active) Brand.GOLD else 0x960e1730.toInt()
        canvas.drawCircle(cx, cy, r, paint)
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = kit.dp(1.45f)
        paint.color = if (active) Brand.NAVY else 0xd6ffffff.toInt()
        canvas.drawCircle(cx, cy, r - kit.dp(0.75f), paint)

        val iconY = cy - r * 0.26f
        paint.color = ink
        paint.strokeWidth = r * 0.1f
        paint.strokeCap = Paint.Cap.ROUND
        paint.strokeJoin = Paint.Join.ROUND
        arrow.reset()
        if (driftMode) {
            // A sweeping turn arrow, matching the drift symbol elsewhere in the HUD.
            val a = r * 0.35f
            arc.set(cx - a, iconY - a, cx + a, iconY + a)
            canvas.drawArc(arc, 140f, 232f, false, paint)
            val x = cx + a
            arrow.moveTo(x - r * 0.19f, iconY - r * 0.06f)
            arrow.lineTo(x, iconY + r * 0.18f)
            arrow.lineTo(x + r * 0.17f, iconY - r * 0.06f)
        } else {
            val x0 = cx - r * 0.43f
            val x1 = cx + r * 0.43f
            val arm = r * 0.18f
            canvas.drawLine(x0, iconY, x1, iconY, paint)
            arrow.moveTo(x0 + arm, iconY - arm); arrow.lineTo(x0, iconY); arrow.lineTo(x0 + arm, iconY + arm)
            arrow.moveTo(x1 - arm, iconY - arm); arrow.lineTo(x1, iconY); arrow.lineTo(x1 - arm, iconY + arm)
        }
        canvas.drawPath(arrow, paint)
        kit.label(canvas, if (driftMode) "DRIFT" else "STEER", cx, cy + r * 0.55f, r * 0.47f,
            ink, kit.display, Paint.Align.CENTER, shadow = !active)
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
