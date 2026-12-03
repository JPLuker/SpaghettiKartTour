package com.izzy.kart

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.view.MotionEvent
import android.view.View
import kotlin.math.abs

internal class GestureSurface(
    context: Context,
    private val gesture: TourGesture,
    private val driving: () -> Boolean,
    private val send: (Int) -> Unit,
    private val menuAction: (Int) -> Unit
) : View(context) {
    private val ink = Paint(Paint.ANTI_ALIAS_FLAG)
    private val density = resources.displayMetrics.density
    private var originX = -1f
    private var originY = 0f
    private var marker = 0f
    /** Short instruction drawn along the bottom edge; null hides it. */
    var hint: String? = null
        set(value) { if (field != value) { field = value; invalidate() } }
    /** Space to keep clear of system bars and cutouts, in pixels. */
    var bottomInset = 0
    fun clear() { originX = -1f; invalidate() }

    override fun onDraw(canvas: Canvas) {
        hint?.let {
            val baseline = height - bottomInset - 18 * density
            ink.textAlign = Paint.Align.CENTER
            ink.textSize = 14 * density
            ink.color = Color.WHITE
            ink.setShadowLayer(3 * density, 0f, density, Color.BLACK)
            canvas.drawText(it, width / 2f, baseline, ink)
            ink.clearShadowLayer()
        }
        if (driving() && originX >= 0f) {
            val radius = 28 * density
            val y = (originY - 52 * density).coerceAtLeast(radius)
            ink.color = 0xca17202a.toInt()
            canvas.drawRoundRect(originX - radius, y - 8*density, originX + radius, y + 8*density, 8*density, 8*density, ink)
            ink.color = 0xffffd548.toInt()
            canvas.drawCircle(originX + marker * radius, y, 7*density, ink)
        }
    }

    override fun performClick(): Boolean { super.performClick(); return true }
    override fun onTouchEvent(e: MotionEvent): Boolean {
        val scale = minOf(width, height).coerceAtLeast(1).toFloat()
        val i = e.actionIndex
        val id = e.getPointerId(i)
        val x = e.getX(i)
        val y = e.getY(i)
        var item = TourGesture.NONE
        if (driving()) {
            when (e.actionMasked) {
                MotionEvent.ACTION_DOWN, MotionEvent.ACTION_POINTER_DOWN -> {
                    gesture.down(id, x / scale, y / scale)
                    if (gesture.isSteering(id)) { originX = x; originY = y }
                }
                MotionEvent.ACTION_MOVE -> for (n in 0 until e.pointerCount) gesture.move(e.getPointerId(n), e.getX(n) / scale)
                MotionEvent.ACTION_UP, MotionEvent.ACTION_POINTER_UP -> {
                    if (gesture.isSteering(id)) { gesture.move(id, x / scale); originX = -1f }
                    item = gesture.up(id, y / scale)
                }
                MotionEvent.ACTION_CANCEL -> { gesture.reset(); clear() }
            }
            marker = gesture.steer / 80f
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
        invalidate()
        return true
    }
}
