package com.izzy.kart

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF

/** Shared appearance only. The views keep their own touch regions and gestures. */
internal class RaceControlBadge(context: Context) {
    enum class Glyph { DRIFT, STEER, BRAKE, REVERSE }

    private val kit = UiKit.get(context)
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val path = Path()
    private val arc = RectF()

    fun draw(canvas: Canvas, width: Int, height: Int, glyph: Glyph, caption: String, pressed: Boolean) {
        val diameter = minOf(kit.dp(48f), width - kit.dp(5f), height - kit.dp(5f))
        if (diameter <= 0f) return
        val r = diameter / 2f * if (pressed) .96f else 1f
        val cx = width / 2f
        val cy = height / 2f
        val ink = if (pressed) Brand.NAVY else Color.WHITE
        paint.style = Paint.Style.FILL
        paint.color = 0x7a090d1b
        canvas.drawCircle(cx, cy + kit.dp(2f), r, paint)
        paint.color = if (pressed) Brand.GOLD else 0x960e1730.toInt()
        canvas.drawCircle(cx, cy, r, paint)
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = kit.dp(1.45f)
        paint.color = if (pressed) Brand.NAVY else 0xd6ffffff.toInt()
        canvas.drawCircle(cx, cy, r - kit.dp(.75f), paint)

        val y = cy - r * .23f
        paint.color = ink
        paint.strokeWidth = r * .105f
        paint.strokeCap = Paint.Cap.ROUND
        paint.strokeJoin = Paint.Join.ROUND
        path.reset()
        when (glyph) {
            Glyph.DRIFT -> {
                val turn = r * .35f
                arc.set(cx - turn, y - turn, cx + turn, y + turn)
                canvas.drawArc(arc, 140f, 232f, false, paint)
                path.moveTo(cx + turn - r * .19f, y - r * .06f)
                path.lineTo(cx + turn, y + r * .18f)
                path.lineTo(cx + turn + r * .17f, y - r * .06f)
            }
            Glyph.STEER -> {
                val left = cx - r * .43f
                val right = cx + r * .43f
                val arm = r * .18f
                canvas.drawLine(left, y, right, y, paint)
                path.moveTo(left + arm, y - arm); path.lineTo(left, y); path.lineTo(left + arm, y + arm)
                path.moveTo(right - arm, y - arm); path.lineTo(right, y); path.lineTo(right - arm, y + arm)
            }
            Glyph.BRAKE -> {
                // Brake pedal, distinct from the reverse arrow and the drift curve.
                val x = r * .31f
                val h = r * .27f
                arc.set(cx - x, y - h, cx + x, y + h)
                canvas.drawRoundRect(arc, r * .08f, r * .08f, paint)
                canvas.drawLine(cx - r * .12f, y - r * .10f, cx - r * .12f, y + r * .10f, paint)
                canvas.drawLine(cx + r * .12f, y - r * .10f, cx + r * .12f, y + r * .10f, paint)
            }
            Glyph.REVERSE -> {
                path.moveTo(cx + r * .36f, y - r * .30f)
                path.lineTo(cx - r * .03f, y - r * .30f)
                path.quadTo(cx - r * .29f, y - r * .30f, cx - r * .29f, y)
                path.lineTo(cx - r * .29f, y + r * .30f)
                path.moveTo(cx - r * .47f, y + r * .10f)
                path.lineTo(cx - r * .29f, y + r * .30f)
                path.lineTo(cx - r * .11f, y + r * .10f)
            }
        }
        canvas.drawPath(path, paint)

        paint.typeface = kit.display
        paint.textSize = r * .47f
        val maxWidth = r * 1.57f
        val measured = paint.measureText(caption)
        val textSize = if (measured > maxWidth) paint.textSize * maxWidth / measured else paint.textSize
        kit.label(canvas, caption, cx, cy + r * .55f, textSize, ink, kit.display,
            Paint.Align.CENTER, shadow = !pressed)
    }
}
