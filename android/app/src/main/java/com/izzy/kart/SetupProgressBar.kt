package com.izzy.kart

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.os.SystemClock
import android.view.View

/**
 * The setup screen's progress bar: a thick gold fill on a light track with a
 * white rim, readable on the navy panel at a glance. Indeterminate (before the
 * first real number) it runs a short gold segment along the track instead.
 */
internal class SetupProgressBar(context: Context) : View(context) {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val rect = RectF()
    var progress = 0
        set(value) { val v = value.coerceIn(0, 100); if (field != v) { field = v; invalidate() } }
    var isIndeterminate = true
        set(value) { if (field != value) { field = value; invalidate() } }

    override fun onDraw(canvas: Canvas) {
        val h = height.toFloat()
        val w = width.toFloat()
        val r = h / 2
        val rim = h * 0.12f
        paint.style = Paint.Style.FILL
        paint.color = 0x33ffffff
        rect.set(0f, 0f, w, h)
        canvas.drawRoundRect(rect, r, r, paint)
        paint.color = Brand.GOLD
        if (isIndeterminate) {
            val t = (SystemClock.uptimeMillis() % 1400) / 1400f
            val seg = w * 0.28f
            val x = -seg + (w + seg) * t
            canvas.save()
            canvas.clipRect(0f, 0f, w, h)
            rect.set(x, rim, x + seg, h - rim)
            canvas.drawRoundRect(rect, r, r, paint)
            canvas.restore()
            postInvalidateOnAnimation()
        } else if (progress > 0) {
            rect.set(rim, rim, rim + (w - 2 * rim) * progress / 100f, h - rim)
            if (rect.width() < h - 2 * rim) rect.right = rect.left + h - 2 * rim
            canvas.drawRoundRect(rect, r, r, paint)
        }
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = rim * 0.8f
        paint.color = 0xb3ffffff.toInt()
        rect.set(rim / 2, rim / 2, w - rim / 2, h - rim / 2)
        canvas.drawRoundRect(rect, r, r, paint)
    }
}
