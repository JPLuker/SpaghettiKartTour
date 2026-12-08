package com.izzy.kart

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Shader

/**
 * The menus' course pictures: a branded card per course, drawn by the app,
 * shipped in every build and shown offline from the first launch. Nothing in
 * it comes from the game, the ROM or a capture (docs/ASSETS.md): the cup's
 * colour over the brand navy, the brand's racing stripes and checker band
 * (Brand.kt), and the course and cup named in Barlow (OFL). Cards are the
 * only course pictures the menus show; there is no capture step to wait for.
 */
internal object CourseCards {
    /** Card colour by cup (0 Mushroom, 1 Flower, 2 Star, 3 Special); anything else is the brand blue. */
    fun cupColor(cup: Int): Int = when (cup) {
        0 -> Color.rgb(0xc6, 0x18, 0x34)
        1 -> Color.rgb(0xe0, 0x6c, 0x12)
        2 -> Color.rgb(0xd9, 0x9a, 0x05)
        3 -> Color.rgb(0x3b, 0x4f, 0xd6)
        else -> Brand.BLUE
    }

    /** Where [course] sits: cup (0..3) and race (0..3), or -1s for a course outside the cups (mods). */
    fun place(course: String): Pair<Int, Int> {
        val index = CourseNames.cupCourses.indexOf(course.lowercase().trim())
        return if (index < 0) -1 to -1 else index / 4 to index % 4
    }

    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val path = Path()

    /**
     * Draws [course]'s card filling [box] at [alpha] (0..255), named with
     * [cupName] (the game's own cup name; empty to leave the cup line out).
     */
    fun draw(canvas: Canvas, kit: UiKit, box: RectF, course: String, cupName: String, alpha: Int = 255) {
        if (box.width() < 2f || box.height() < 2f) return
        val (cup, race) = place(course)
        val color = cupColor(cup)
        val layer = if (alpha < 255) canvas.saveLayerAlpha(box, alpha.coerceIn(0, 255)) else canvas.save()
        canvas.clipRect(box)
        // The cup's colour sweeping into the brand navy.
        paint.style = Paint.Style.FILL
        paint.color = Color.BLACK
        paint.shader = LinearGradient(box.left, box.top, box.right, box.bottom,
            intArrayOf(color, blend(color, Brand.NAVY, 0.55f), Brand.NAVY), floatArrayOf(0f, 0.55f, 1f),
            Shader.TileMode.CLAMP)
        canvas.drawRect(box, paint)
        paint.shader = null
        // The brand's racing stripes, faint.
        paint.color = 0x14ffffff
        val stripe = box.height() * 0.09f
        var x = box.left - box.height()
        while (x < box.right) {
            path.reset()
            path.moveTo(x, box.bottom)
            path.lineTo(x + stripe, box.bottom)
            path.lineTo(x + stripe + box.height() * 0.62f, box.top)
            path.lineTo(x + box.height() * 0.62f, box.top)
            path.close()
            canvas.drawPath(path, paint)
            x += stripe * 2.8f
        }
        // The race's number, large and quiet, on the right.
        if (race >= 0) {
            kit.label(canvas, "${race + 1}", box.right - box.width() * 0.05f, box.bottom - box.height() * 0.2f,
                box.height() * 0.78f, 0x2effffff, kit.display, Paint.Align.RIGHT, shadow = false)
        }
        // The checker band along the foot.
        val band = box.height() * 0.09f
        Brand.checkerBand(canvas, box.bottom - band * 1.08f, band, box.width().toInt(), box.left, box.right)
        // Cup and race, then the course, low on the left.
        val pad = box.width() * 0.06f
        val nameSize = fitSize(kit, CourseNames.display(course), box.width() - pad * 2, box.height() * 0.2f)
        val nameBase = box.bottom - band * 1.6f - box.height() * 0.08f
        kit.label(canvas, CourseNames.display(course), box.left + pad, nameBase, nameSize, Color.WHITE, kit.display)
        val line = when {
            cupName.isNotEmpty() && race >= 0 -> "${cupName.uppercase()}  ·  RACE ${race + 1}"
            cupName.isNotEmpty() -> cupName.uppercase()
            else -> ""
        }
        if (line.isNotEmpty()) {
            kit.label(canvas, line, box.left + pad, nameBase - nameSize * 1.05f, nameSize * 0.42f, Brand.GOLD, kit.textBold)
        }
        canvas.restoreToCount(layer)
    }

    /** The largest size up to [max] at which [text] fits [width]. */
    private fun fitSize(kit: UiKit, text: String, width: Float, max: Float): Float {
        val at = kit.measure(text, max, kit.display)
        return if (at <= width || at <= 0f) max else max * width / at
    }

    private fun blend(a: Int, b: Int, t: Float): Int = Color.rgb(
        (Color.red(a) + (Color.red(b) - Color.red(a)) * t).toInt(),
        (Color.green(a) + (Color.green(b) - Color.green(a)) * t).toInt(),
        (Color.blue(a) + (Color.blue(b) - Color.blue(a)) * t).toInt())
}
