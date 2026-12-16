package com.izzy.kart

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.view.MotionEvent
import android.view.View

/** A Tour-style badge over a wider swipe target. The drawing never changes the hit area. */
internal class SteerPadView(
    context: Context,
    private val gesture: TourGesture,
    private val changed: () -> Unit,
) : View(context) {
    private val badge = RaceControlBadge(context)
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
        val glyph = if (driftMode) RaceControlBadge.Glyph.DRIFT else RaceControlBadge.Glyph.STEER
        badge.draw(canvas, width, height, glyph, if (driftMode) "DRIFT" else "STEER", finger != -1)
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
