package com.izzy.kart

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.view.MotionEvent
import android.view.View

/**
 * The held item as a touch control, at the right safe edge just above Drift.
 * The game draws its own item window (frame, roulette, icon) inside these
 * bounds (MainActivity.setItemBox, render_objects.c), so the box keeps the
 * game's look; this view only takes the touches and flashes while pressed.
 *
 * A gesture that starts inside the box is judged once when it lifts
 * (ItemGesture): tap uses the item, swipe up throws it forward, swipe down
 * throws it behind, where the item can be thrown that way. It is a direct
 * child of the overlay's root with only its own bounds, so a second finger can
 * use it while the first keeps steering, and a steering drag that slides over
 * it stays with the steering surface (Android keeps a pointer with the view it
 * went down on). With nothing in the box it takes no touches at all.
 */
internal class ItemBoxView(context: Context, private val onItem: (Int) -> Unit) : View(context) {
    private val gesture = ItemGesture()
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val box = RectF()
    private var pressed = false
    /** Something is in the box (or rolling): only then are touches taken. */
    var armed = false
        set(value) {
            field = value
            if (!value) cancel()
        }

    init {
        contentDescription = "Item: tap to use, swipe up to throw forward, swipe down to throw behind"
    }

    fun cancel() {
        gesture.cancel()
        if (pressed) {
            pressed = false
            invalidate()
        }
    }

    override fun performClick(): Boolean { super.performClick(); return true }

    override fun onTouchEvent(e: MotionEvent): Boolean {
        val i = e.actionIndex
        val id = e.getPointerId(i)
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN, MotionEvent.ACTION_POINTER_DOWN -> {
                if (!armed && !gesture.tracking()) return false
                gesture.down(id, e.getX(i), e.getY(i), e.eventTime, minOf(width, height).toFloat())
                pressed = gesture.tracking()
                invalidate()
            }
            MotionEvent.ACTION_MOVE -> for (n in 0 until e.pointerCount) gesture.move(e.getPointerId(n), e.getX(n), e.getY(n))
            MotionEvent.ACTION_UP, MotionEvent.ACTION_POINTER_UP -> {
                val direction = gesture.up(id, e.getX(i), e.getY(i), e.eventTime)
                if (!gesture.tracking() && pressed) {
                    pressed = false
                    invalidate()
                }
                if (direction != ItemGesture.NONE) {
                    performClick()
                    onItem(direction)
                }
            }
            MotionEvent.ACTION_CANCEL -> cancel()
        }
        return true
    }

    override fun onDraw(canvas: Canvas) {
        if (!pressed) return
        val inset = width * 0.04f
        box.set(inset, inset, width - inset, height - inset)
        paint.style = Paint.Style.FILL
        paint.color = 0x33ffffff
        canvas.drawRoundRect(box, width * 0.12f, width * 0.12f, paint)
    }
}
