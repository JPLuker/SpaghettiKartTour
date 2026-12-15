package com.izzy.kart

import android.content.Context
import android.view.MotionEvent
import android.view.View
import kotlin.math.abs

/**
 * Invisible touch layer over the game. While racing it turns drags into
 * steering (items have their own box, ItemBoxView); on the stock screens the touch menus
 * don't replace (results, options) a swipe moves and a tap confirms.
 *
 * It draws nothing: steering feedback is the kart itself and the road guide
 * (TourGuide.c), and instructions live in Settings › Controls, not over the track.
 */
internal class GestureSurface(
    context: Context,
    internal val gesture: TourGesture,
    private val driving: () -> Boolean,
    private val send: (Int) -> Unit,
    private val menuAction: (Int) -> Unit
) : View(context) {
    private val density = resources.displayMetrics.density
    private var originX = -1f
    private var originY = 0f

    init {
        setWillNotDraw(true)
    }

    fun clear() { originX = -1f }

    override fun performClick(): Boolean { super.performClick(); return true }

    override fun onTouchEvent(e: MotionEvent): Boolean {
        val scale = minOf(width, height).coerceAtLeast(1).toFloat()
        val i = e.actionIndex
        val id = e.getPointerId(i)
        val x = e.getX(i)
        val y = e.getY(i)
        var item = TourGesture.NONE
        if (driving()) {
            val t = e.eventTime
            when (e.actionMasked) {
                MotionEvent.ACTION_DOWN, MotionEvent.ACTION_POINTER_DOWN -> gesture.down(id, x / scale, y / scale, t)
                MotionEvent.ACTION_MOVE -> for (n in 0 until e.pointerCount) {
                    // Batched samples too, so steering follows the finger exactly.
                    for (h in 0 until e.historySize) {
                        gesture.move(e.getPointerId(n), e.getHistoricalX(n, h) / scale, e.getHistoricalY(n, h) / scale,
                            e.getHistoricalEventTime(h))
                    }
                    gesture.move(e.getPointerId(n), e.getX(n) / scale, e.getY(n) / scale, t)
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_POINTER_UP -> {
                    if (gesture.isSteering(id)) gesture.move(id, x / scale, y / scale, t)
                    item = gesture.up(id, x / scale, y / scale, t)
                }
                MotionEvent.ACTION_CANCEL -> gesture.cancelSurface()
            }
            send(item)
        } else when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> { originX = x; originY = y }
            MotionEvent.ACTION_CANCEL -> clear()
            MotionEvent.ACTION_UP -> if (originX >= 0f) {
                val dx = x - originX
                val dy = y - originY
                val button = when {
                    maxOf(abs(dx), abs(dy)) < 20 * density -> { performClick(); 0x8000 }
                    abs(dx) > abs(dy) -> if (dx > 0) 0x0100 else 0x0200
                    else -> if (dy > 0) 0x0400 else 0x0800
                }
                menuAction(button)
                clear()
            }
        }
        return true
    }
}
