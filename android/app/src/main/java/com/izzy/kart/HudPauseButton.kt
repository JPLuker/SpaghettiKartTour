package com.izzy.kart

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.view.View

/**
 * The race's pause control, drawn like the shipped HUD rather than as a
 * floating chip: the two-bar icon in the HUD's white with a black outline and
 * drop shadow, on the item window's translucent dark plate with a white rim.
 * The view itself is the touch target (48dp or more); the art sits inside it.
 */
internal class HudPauseButton(context: Context) : View(context) {
    private val density = resources.displayMetrics.density
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val rect = RectF()

    init {
        contentDescription = "Pause"
        isClickable = true
        isFocusable = true
    }

    override fun onDraw(canvas: Canvas) {
        val size = minOf(width, height).toFloat()
        val plate = size * 0.84f
        val left = (width - plate) / 2f
        val top = (height - plate) / 2f
        val corner = plate * 0.2f
        val pressed = isPressed

        // Plate: like the item window, dark and translucent with a light rim.
        paint.style = Paint.Style.FILL
        paint.color = if (pressed) 0xcc1b2a4a.toInt() else 0x8c000000.toInt()
        rect.set(left, top, left + plate, top + plate)
        canvas.drawRoundRect(rect, corner, corner, paint)
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = 2.5f * density
        paint.color = Color.WHITE
        canvas.drawRoundRect(rect, corner, corner, paint)

        // Two bars: black shadow, black outline, white fill (the HUD's lettering).
        val barW = plate * 0.16f
        val barH = plate * 0.48f
        val gap = plate * 0.14f
        val barTop = top + (plate - barH) / 2f
        val shadow = 1.5f * density
        for (i in 0..1) {
            val x = left + plate / 2f + (if (i == 0) -gap / 2f - barW else gap / 2f)
            paint.style = Paint.Style.FILL
            paint.color = Color.BLACK
            rect.set(x - shadow + shadow * 2, barTop - shadow + shadow * 2, x + barW + shadow * 2, barTop + barH + shadow * 2)
            canvas.drawRoundRect(rect, barW * 0.3f, barW * 0.3f, paint)
            rect.set(x - shadow, barTop - shadow, x + barW + shadow, barTop + barH + shadow)
            canvas.drawRoundRect(rect, barW * 0.3f, barW * 0.3f, paint)
            paint.color = Color.WHITE
            rect.set(x, barTop, x + barW, barTop + barH)
            canvas.drawRoundRect(rect, barW * 0.25f, barW * 0.25f, paint)
        }
    }

    override fun drawableStateChanged() {
        super.drawableStateChanged()
        invalidate()
    }
}
