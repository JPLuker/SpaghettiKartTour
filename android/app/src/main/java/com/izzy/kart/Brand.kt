package com.izzy.kart

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface

/**
 * SpaghettiKartTour's own identity, matching the project website: a heavy,
 * italic two-part wordmark ("SpaghettiKart" in navy with a cream offset, "Tour"
 * in white on a skewed red plate), a gold wash with racing stripes and a blue
 * checkered band. All of it is drawn here, so first-run setup ships no game art.
 */
internal object Brand {
    val NAVY = Color.rgb(0x16, 0x21, 0x48)
    val CREAM = Color.rgb(0xff, 0xfc, 0xde)
    val RED = Color.rgb(0xc6, 0x18, 0x34)
    val RED_DARK = Color.rgb(0x86, 0x14, 0x27)
    val GOLD = Color.rgb(0xff, 0xf0, 0x90)
    val BLUE = Color.rgb(0x07, 0x55, 0xbf)
    val BLUE_DARK = Color.rgb(0x09, 0x4c, 0xa9)
    val INK = Color.rgb(0x15, 0x29, 0x4a)

    private val heavy: Typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD_ITALIC)
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)

    /**
     * Draws the wordmark centred on [centerX], fitting [maxWidth]; returns the
     * height used, so callers can stack things under it.
     */
    fun wordmark(canvas: Canvas, centerX: Float, top: Float, maxWidth: Float): Float {
        paint.typeface = heavy
        paint.textAlign = Paint.Align.CENTER
        paint.textSkewX = -0.12f
        paint.letterSpacing = -0.06f
        paint.textSize = 100f
        val size = 100f * maxWidth / paint.measureText("SpaghettiKart").coerceAtLeast(1f)
        paint.textSize = size
        val first = top + size * 0.86f
        paint.color = CREAM
        canvas.drawText("SpaghettiKart", centerX + size * 0.04f, first + size * 0.05f, paint)
        paint.color = NAVY
        canvas.drawText("SpaghettiKart", centerX, first, paint)

        // "Tour" on a skewed red plate, a little larger, tucked under the first line.
        val tourSize = size * 1.1f
        paint.textSize = tourSize
        paint.letterSpacing = -0.04f
        val tourWidth = paint.measureText("Tour")
        val plateTop = first + size * 0.22f
        val plate = RectF(centerX - tourWidth / 2 - tourSize * 0.3f, plateTop, centerX + tourWidth / 2 + tourSize * 0.3f,
            plateTop + tourSize * 0.98f)
        val skew = tourSize * 0.1f
        fun plateAt(dx: Float, dy: Float, color: Int) {
            paint.color = color
            canvas.drawPath(Path().apply {
                moveTo(plate.left + skew + dx, plate.top + dy)
                lineTo(plate.right + skew + dx, plate.top + dy)
                lineTo(plate.right - skew + dx, plate.bottom + dy)
                lineTo(plate.left - skew + dx, plate.bottom + dy)
                close()
            }, paint)
        }
        plateAt(tourSize * 0.05f, tourSize * 0.07f, RED_DARK)
        plateAt(0f, 0f, RED)
        paint.color = Color.WHITE
        canvas.drawText("Tour", centerX, plate.top + tourSize * 0.8f, paint)
        paint.textSkewX = 0f
        paint.letterSpacing = 0f
        return plate.bottom + tourSize * 0.07f - top
    }

    /** The website's primary button: red, navy-edged, with a hard drop shadow. */
    fun button(canvas: Canvas, rect: RectF, label: String) {
        val r = rect.height() * 0.18f
        val drop = rect.height() * 0.09f
        paint.shader = null
        paint.style = Paint.Style.FILL
        paint.color = RED_DARK
        canvas.drawRoundRect(rect.left, rect.top + drop, rect.right, rect.bottom + drop, r, r, paint)
        paint.color = RED
        canvas.drawRoundRect(rect, r, r, paint)
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = rect.height() * 0.05f
        paint.color = RED_DARK
        canvas.drawRoundRect(rect, r, r, paint)
        paint.style = Paint.Style.FILL
        paint.typeface = heavy
        paint.textAlign = Paint.Align.CENTER
        paint.textSkewX = -0.12f
        paint.letterSpacing = 0f
        paint.textSize = rect.height() * 0.5f
        paint.color = Color.WHITE
        canvas.drawText(label, rect.centerX(), rect.centerY() + paint.textSize * 0.36f, paint)
        paint.textSkewX = 0f
    }

    /** Gold wash with diagonal racing stripes. */
    fun backdrop(canvas: Canvas, width: Int, height: Int) {
        paint.shader = null
        paint.color = GOLD
        canvas.drawRect(0f, 0f, width.toFloat(), height.toFloat(), paint)
        paint.color = 0x25ffffff
        val stripe = minOf(width, height) * 0.04f
        var x = -height.toFloat()
        while (x < width) {
            canvas.drawPath(Path().apply {
                moveTo(x, height.toFloat())
                lineTo(x + stripe, height.toFloat())
                lineTo(x + stripe + height * 0.62f, 0f)
                lineTo(x + height * 0.62f, 0f)
                close()
            }, paint)
            x += stripe * 2.6f
        }
    }

    /** The blue checkered band from the website's action bar, from [left] to [right] (default: full width). */
    fun checkerBand(canvas: Canvas, top: Float, height: Float, width: Int, left: Float = 0f, right: Float = width.toFloat()) {
        val cell = height / 2f
        var col = 0
        var x = left
        canvas.save()
        canvas.clipRect(left, top - height * 0.08f, right, top + height * 1.08f)
        while (x < right) {
            for (row in 0..1) {
                paint.color = if ((col + row) % 2 == 0) BLUE else BLUE_DARK
                canvas.drawRect(x, top + row * cell, x + cell, top + (row + 1) * cell, paint)
            }
            x += cell
            col++
        }
        paint.color = Color.WHITE
        canvas.drawRect(left, top - height * 0.08f, right, top, paint)
        canvas.drawRect(left, top + height, right, top + height * 1.08f, paint)
        canvas.restore()
    }

    /** A sky-to-gold fade behind the title's race picture. */
    fun skyFade(canvas: Canvas, rect: RectF) {
        paint.shader = LinearGradient(0f, rect.top, 0f, rect.bottom, Color.rgb(0x8d, 0xc7, 0xe4), GOLD, Shader.TileMode.CLAMP)
        canvas.drawRect(rect, paint)
        paint.shader = null
    }

    /** Small-print credits, kept separate from the mark. */
    fun credits(canvas: Canvas, centerX: Float, baseline: Float, size: Float, color: Int = INK) {
        paint.typeface = Typeface.DEFAULT
        paint.textAlign = Paint.Align.CENTER
        paint.textSize = size
        paint.color = color
        val lines = listOf(
            "Unofficial fan project built on SpaghettiKart by HarbourMasters",
            "and its Android port. Mario Kart 64 is a trademark of Nintendo.",
            "Not affiliated with or endorsed by Nintendo.")
        lines.forEachIndexed { i, line -> canvas.drawText(line, centerX, baseline + i * size * 1.35f, paint) }
    }
}
