package com.izzy.kart

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.os.SystemClock
import androidx.core.content.res.ResourcesCompat

/**
 * SpaghettiKartTour's own interface pieces, shared by every screen and the race
 * HUD: Barlow type, angled buttons with real pressed states, round icon
 * buttons in fixed corners and glass panels. Everything is drawn in code
 * (see docs/ASSETS.md); MK64 art comes only from the player's own game data.
 */
internal class UiKit private constructor(context: Context) {
    val density = context.resources.displayMetrics.density
    fun dp(v: Float) = v * density

    /** Barlow Condensed ExtraBold Italic: big labels. */
    val display: Typeface = font(context, R.font.barlow_condensed_extrabold_italic, Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD_ITALIC))
    /** Barlow: readable UI text. */
    val text: Typeface = font(context, R.font.barlow_regular, Typeface.SANS_SERIF)
    val textBold: Typeface = font(context, R.font.barlow_semibold, Typeface.DEFAULT_BOLD)

    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val path = Path()

    enum class Style { PRIMARY, LIGHT, GLASS, SELECTED, DISABLED }

    /**
     * An angled (parallelogram) button. [pressed] sinks it onto its shadow.
     * Returns the rectangle that should take taps (the whole slanted shape's bounds).
     */
    fun angledButton(canvas: Canvas, rect: RectF, label: String, style: Style, pressed: Boolean = false,
                     sub: String? = null, align: Paint.Align = Paint.Align.LEFT): RectF {
        val slant = rect.height() * 0.22f
        val drop = dp(4f)
        val sink = if (pressed) drop * 0.75f else 0f
        val (fill, ink, rim, shadow) = when (style) {
            Style.PRIMARY -> listOf(Brand.RED, Color.WHITE, Brand.RED_DARK, 0xff5a0d1c.toInt())
            Style.LIGHT -> listOf(Color.WHITE, Brand.NAVY, Brand.NAVY, 0xff0b1430.toInt())
            Style.GLASS -> listOf(0xd9111b3a.toInt(), Color.WHITE, 0xccffffff.toInt(), 0x99000000.toInt())
            Style.SELECTED -> listOf(Brand.GOLD, Brand.NAVY, Brand.NAVY, 0xff0b1430.toInt())
            Style.DISABLED -> listOf(0x99111b3a.toInt(), 0x80ffffff.toInt(), 0x55ffffff, 0x55000000)
        }
        fun shape(dy: Float) {
            path.reset()
            path.moveTo(rect.left + slant, rect.top + dy)
            path.lineTo(rect.right, rect.top + dy)
            path.lineTo(rect.right - slant, rect.bottom + dy)
            path.lineTo(rect.left, rect.bottom + dy)
            path.close()
        }
        paint.shader = null
        paint.style = Paint.Style.FILL
        if (!pressed) {
            paint.color = shadow
            shape(drop)
            canvas.drawPath(path, paint)
        }
        shape(sink)
        paint.color = if (pressed) darker(fill) else fill
        canvas.drawPath(path, paint)
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = dp(2f)
        paint.color = rim
        canvas.drawPath(path, paint)
        paint.style = Paint.Style.FILL

        // Label: big condensed italic; an optional line of plain text under it.
        val padX = slant + dp(14f)
        val hasSub = sub != null && rect.height() > dp(64f)
        val labelSize = rect.height() * (if (hasSub) 0.42f else 0.5f)
        paint.typeface = display
        paint.textSize = labelSize
        paint.color = ink
        paint.textAlign = align
        val maxW = rect.width() - padX * 2
        if (paint.measureText(label) > maxW) paint.textSize = labelSize * maxW / paint.measureText(label)
        val x = when (align) {
            Paint.Align.LEFT -> rect.left + padX
            Paint.Align.CENTER -> rect.centerX()
            else -> rect.right - padX
        }
        val baseline = if (hasSub) rect.top + sink + rect.height() * 0.52f
            else rect.centerY() + sink + paint.textSize * 0.36f
        canvas.drawText(label, x, baseline, paint)
        if (hasSub) {
            paint.typeface = text
            paint.textSize = rect.height() * 0.2f
            paint.alpha = 220
            canvas.drawText(sub!!, x, rect.top + sink + rect.height() * 0.8f, paint)
            paint.alpha = 255
        }
        paint.textAlign = Paint.Align.LEFT
        return RectF(rect.left, rect.top, rect.right, rect.bottom + drop)
    }

    enum class Icon { BACK, GEAR, PAUSE, TROPHY, CHAT }

    /** A round icon button: white disc, navy icon (or the reverse when pressed). Returns its tap area. */
    fun iconButton(canvas: Canvas, cx: Float, cy: Float, icon: Icon, pressed: Boolean = false, size: Float = dp(48f)): RectF {
        val r = size / 2
        paint.style = Paint.Style.FILL
        paint.color = 0x66000000
        canvas.drawCircle(cx, cy + dp(3f), r, paint)
        paint.color = if (pressed) Brand.NAVY else Color.WHITE
        canvas.drawCircle(cx, cy, r, paint)
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = dp(2f)
        paint.color = Brand.NAVY
        canvas.drawCircle(cx, cy, r - dp(1f), paint)
        drawIcon(canvas, cx, cy, size, icon, if (pressed) Color.WHITE else Brand.NAVY)
        val pad = maxOf(0f, (dp(56f) - size) / 2)
        return RectF(cx - r - pad, cy - r - pad, cx + r + pad, cy + r + pad)
    }

    fun drawIcon(canvas: Canvas, cx: Float, cy: Float, size: Float, icon: Icon, color: Int) {
        paint.color = color
        when (icon) {
            Icon.BACK -> {
                paint.style = Paint.Style.STROKE
                paint.strokeWidth = size * 0.1f
                paint.strokeCap = Paint.Cap.ROUND
                paint.strokeJoin = Paint.Join.ROUND
                path.reset()
                path.moveTo(cx + size * 0.08f, cy - size * 0.2f)
                path.lineTo(cx - size * 0.12f, cy)
                path.lineTo(cx + size * 0.08f, cy + size * 0.2f)
                canvas.drawPath(path, paint)
            }
            Icon.GEAR -> {
                paint.style = Paint.Style.FILL
                val outer = size * 0.32f
                val inner = size * 0.22f
                for (i in 0 until 8) {
                    canvas.save()
                    canvas.rotate(i * 45f, cx, cy)
                    canvas.drawRect(cx - size * 0.06f, cy - outer, cx + size * 0.06f, cy - inner, paint)
                    canvas.restore()
                }
                canvas.drawCircle(cx, cy, inner + size * 0.02f, paint)
                paint.color = if (color == Color.WHITE) Brand.NAVY else Color.WHITE
                canvas.drawCircle(cx, cy, size * 0.1f, paint)
            }
            Icon.TROPHY -> drawTrophy(canvas, cx, cy, size * 0.62f, true, paint, color)
            Icon.CHAT -> {
                paint.style = Paint.Style.FILL
                val r = size * .10f
                canvas.drawRoundRect(cx - size * .30f, cy - size * .22f,
                    cx + size * .30f, cy + size * .16f, r, r, paint)
                path.reset()
                path.moveTo(cx - size * .20f, cy + size * .10f)
                path.lineTo(cx - size * .20f, cy + size * .29f)
                path.lineTo(cx, cy + size * .10f)
                path.close()
                canvas.drawPath(path, paint)
            }
            Icon.PAUSE -> {
                paint.style = Paint.Style.FILL
                val w = size * 0.12f
                val h = size * 0.4f
                canvas.drawRoundRect(cx - w * 1.5f, cy - h / 2, cx - w * 0.5f, cy + h / 2, w * 0.3f, w * 0.3f, paint)
                canvas.drawRoundRect(cx + w * 0.5f, cy - h / 2, cx + w * 1.5f, cy + h / 2, w * 0.3f, w * 0.3f, paint)
            }
        }
        paint.style = Paint.Style.FILL
        paint.strokeCap = Paint.Cap.BUTT
    }

    /** A dark glass panel with a light rim and slanted corners. */
    fun panel(canvas: Canvas, rect: RectF) {
        val slant = dp(14f)
        path.reset()
        path.moveTo(rect.left + slant, rect.top)
        path.lineTo(rect.right, rect.top)
        path.lineTo(rect.right - slant, rect.bottom)
        path.lineTo(rect.left, rect.bottom)
        path.close()
        paint.style = Paint.Style.FILL
        paint.color = 0xcc0d1530.toInt()
        canvas.drawPath(path, paint)
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = dp(1.5f)
        paint.color = 0x66ffffff
        canvas.drawPath(path, paint)
        paint.style = Paint.Style.FILL
    }

    /**
     * A screen heading in the display face with its red tick. With [centerX] the tick and text are
     * centred on it as one group (portrait); otherwise they start at [x].
     */
    fun heading(canvas: Canvas, label: String, x: Float, baseline: Float, size: Float, color: Int = Color.WHITE,
                centerX: Float? = null) {
        paint.typeface = display
        paint.textSize = size
        @Suppress("NAME_SHADOWING")
        val x = if (centerX != null) centerX - (size * 0.32f + paint.measureText(label)) / 2 else x
        paint.color = Brand.RED
        canvas.drawRect(x, baseline - size * 0.72f, x + size * 0.14f, baseline, paint)
        paint.color = color
        paint.textAlign = Paint.Align.LEFT
        paint.setShadowLayer(dp(2f), 0f, dp(1f), 0x99000000.toInt())
        canvas.drawText(label, x + size * 0.32f, baseline, paint)
        paint.clearShadowLayer()
    }

    fun label(canvas: Canvas, value: String, x: Float, baseline: Float, size: Float, color: Int, face: Typeface = text,
              align: Paint.Align = Paint.Align.LEFT, shadow: Boolean = true) {
        paint.typeface = face
        paint.textSize = size
        paint.color = color
        paint.textAlign = align
        if (shadow) paint.setShadowLayer(dp(2f), 0f, dp(1f), 0x99000000.toInt())
        canvas.drawText(value, x, baseline, paint)
        paint.clearShadowLayer()
        paint.textAlign = Paint.Align.LEFT
    }

    fun measure(value: String, size: Float, face: Typeface = display): Float {
        paint.typeface = face
        paint.textSize = size
        return paint.measureText(value)
    }

    private fun darker(color: Int): Int = Color.argb(Color.alpha(color), Color.red(color) * 4 / 5,
        Color.green(color) * 4 / 5, Color.blue(color) * 4 / 5)

    companion object {
        @Volatile private var shared: UiKit? = null
        fun get(context: Context): UiKit = shared ?: synchronized(this) {
            shared ?: UiKit(context.applicationContext).also { shared = it }
        }

        private fun font(context: Context, id: Int, fallback: Typeface): Typeface =
            runCatching { ResourcesCompat.getFont(context, id) }.getOrNull() ?: fallback

        /** An original trophy: cup, handles, stem and base. Gold when [earned] (unless [ink] is given). */
        fun drawTrophy(canvas: Canvas, cx: Float, cy: Float, size: Float, earned: Boolean, paint: Paint, ink: Int? = null) {
            val fill = ink ?: if (earned) Color.rgb(0xf2, 0xc2, 0x30) else Color.TRANSPARENT
            val edge = ink ?: if (earned) Color.rgb(0x8a, 0x5a, 0x00) else Color.rgb(0x9a, 0xa7, 0xbd)
            val s = size / 2
            val cup = Path().apply {
                moveTo(cx - s * 0.62f, cy - s * 0.8f)
                lineTo(cx + s * 0.62f, cy - s * 0.8f)
                quadTo(cx + s * 0.6f, cy + s * 0.05f, cx, cy + s * 0.2f)
                quadTo(cx - s * 0.6f, cy + s * 0.05f, cx - s * 0.62f, cy - s * 0.8f)
                close()
            }
            paint.style = Paint.Style.FILL
            paint.color = fill
            canvas.drawPath(cup, paint)
            canvas.drawRect(cx - s * 0.12f, cy + s * 0.18f, cx + s * 0.12f, cy + s * 0.55f, paint)
            canvas.drawRect(cx - s * 0.45f, cy + s * 0.55f, cx + s * 0.45f, cy + s * 0.8f, paint)
            paint.style = Paint.Style.STROKE
            paint.strokeWidth = size * 0.06f
            paint.color = edge
            canvas.drawPath(cup, paint)
            canvas.drawArc(RectF(cx - s * 0.95f, cy - s * 0.7f, cx - s * 0.45f, cy - s * 0.1f), 90f, 180f, false, paint)
            canvas.drawArc(RectF(cx + s * 0.45f, cy - s * 0.7f, cx + s * 0.95f, cy - s * 0.1f), -90f, 180f, false, paint)
            canvas.drawRect(cx - s * 0.12f, cy + s * 0.18f, cx + s * 0.12f, cy + s * 0.55f, paint)
            canvas.drawRect(cx - s * 0.45f, cy + s * 0.55f, cx + s * 0.45f, cy + s * 0.8f, paint)
            paint.style = Paint.Style.FILL
        }

        /** The 16 race courses, best-framed first, by their preview art suffix. */
        val COURSES = listOf(
            "LuigiRaceway", "KoopaTroopaBeach", "RoyalRaceway", "MooMooFarm", "MarioRaceway", "ChocoMountain",
            "WarioStadium", "SherbetLand", "DksJungleParkway", "YoshiValley", "BowsersCastle", "BansheeBoardwalk",
            "FrappeSnowland", "ToadsTurnpike", "KalimariDesert", "RainbowRoad")
    }
}
