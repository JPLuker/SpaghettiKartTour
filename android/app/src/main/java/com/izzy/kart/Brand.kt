package com.izzy.kart

import android.content.res.Resources
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface

/** The approved logo and shared interface styling. No ROM art is used for the logo. */
internal object Brand {
    val NAVY = Color.rgb(0x16, 0x21, 0x48)
    /** The menu fallback's colour about two thirds down the screen (title seam). */
    val NAVY_DEEP = Color.rgb(0x0f, 0x22, 0x4e)
    val CREAM = Color.rgb(0xff, 0xfc, 0xde)
    val RED = Color.rgb(0xc6, 0x18, 0x34)
    val RED_DARK = Color.rgb(0x86, 0x14, 0x27)
    val GOLD = Color.rgb(0xff, 0xf0, 0x90)
    val BLUE = Color.rgb(0x07, 0x55, 0xbf)
    val BLUE_DARK = Color.rgb(0x09, 0x4c, 0xa9)
    val INK = Color.rgb(0x15, 0x29, 0x4a)

    private val heavy: Typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD_ITALIC)
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)

    private val wordmarkPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private var wordmarkBitmap: Bitmap? = null
    private val wordmarkSource = Rect()
    private val wordmarkDestination = RectF()

    // Match the site's stacked crop, excluding the asset's transparent padding.
    fun wordmarkHeight(maxWidth: Float): Float = maxWidth * 485f / 2084f

    /** Draws the approved wordmark at the given width and returns the height used. */
    fun wordmark(resources: Resources, canvas: Canvas, centerX: Float, top: Float, maxWidth: Float): Float {
        val height = wordmarkHeight(maxWidth)
        val bitmap = wordmarkBitmap ?: BitmapFactory.decodeResource(
            resources, R.drawable.tour_wordmark, BitmapFactory.Options().apply { inScaled = false }
        )?.also {
            wordmarkSource.set(46 * it.width / 2172, 155 * it.height / 724,
                2130 * it.width / 2172, 640 * it.height / 724)
            wordmarkBitmap = it
        } ?: return height
        wordmarkDestination.set(centerX - maxWidth / 2f, top, centerX + maxWidth / 2f, top + height)
        canvas.drawBitmap(bitmap, wordmarkSource, wordmarkDestination, wordmarkPaint)
        return height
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
        paint.style = Paint.Style.FILL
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

    /** The same moving flag on the launcher, the engine's intro and race menus. */
    fun racingFlag(canvas: Canvas, width: Int, height: Int, millis: Long, animated: Boolean) {
        canvas.drawColor(NAVY)
        val cell = minOf(width, height) / 7f
        if (cell <= 0f) return
        val phase = if (animated) (millis % 12000L) * (2.0 * Math.PI / 12000.0) else 0.0
        val path = Path()
        paint.shader = null
        paint.style = Paint.Style.FILL
        paint.color = 0xff203458.toInt()
        fun offset(x: Float) = (kotlin.math.sin(x / (cell * 2.4) + phase) * cell * .25).toFloat()
        for (row in -1..(height / cell).toInt() + 1) for (col in 0..(width / cell).toInt()) {
            if (((row + col) and 1) != 0) continue
            val x = col * cell
            val y = row * cell
            val a = offset(x)
            val b = offset(x + cell)
            path.reset()
            path.moveTo(x, y + a)
            path.lineTo(x + cell, y + b)
            path.lineTo(x + cell, y + cell + b)
            path.lineTo(x, y + cell + a)
            path.close()
            canvas.drawPath(path, paint)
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

    /**
     * The menus' backdrop before any course has been captured: deep blue with
     * faint diagonal racing stripes and a checker accent near the bottom.
     */
    fun menuFallback(canvas: Canvas, width: Int, height: Int) {
        // A shader keeps the paint's alpha. The stripes below leave it at 6%,
        // which made every later fallback nearly transparent and let the
        // engine's stock menus show through. Always start fully opaque.
        paint.style = Paint.Style.FILL
        paint.color = Color.BLACK
        paint.shader = LinearGradient(0f, 0f, width * 0.3f, height.toFloat(),
            Color.rgb(0x0b, 0x2a, 0x63), Color.rgb(0x12, 0x1a, 0x3a), Shader.TileMode.CLAMP)
        canvas.drawRect(0f, 0f, width.toFloat(), height.toFloat(), paint)
        paint.shader = null
        paint.color = 0x0fffffff
        val stripe = minOf(width, height) * 0.05f
        var x = -height.toFloat()
        while (x < width) {
            canvas.drawPath(Path().apply {
                moveTo(x, height.toFloat())
                lineTo(x + stripe, height.toFloat())
                lineTo(x + stripe + height * 0.62f, 0f)
                lineTo(x + height * 0.62f, 0f)
                close()
            }, paint)
            x += stripe * 3.2f
        }
    }

    /** A sky-to-gold fade behind the title's race picture. */
    fun skyFade(canvas: Canvas, rect: RectF) {
        paint.style = Paint.Style.FILL
        paint.color = Color.BLACK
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
