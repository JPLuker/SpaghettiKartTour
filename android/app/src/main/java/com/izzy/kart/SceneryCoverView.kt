package com.izzy.kart

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.view.MotionEvent
import android.view.View

/**
 * Covers the screen while the first-run scenery pass (SceneryPass) visits a
 * few courses for the title's pictures: the brand background and wordmark,
 * what is happening, real progress (courses done of courses to do), and Skip.
 * Opaque and touch-absorbing, so neither the muted runs nor the controls
 * under it are ever seen or touched.
 */
internal class SceneryCoverView(context: Context, private val onSkip: () -> Unit) : View(context) {
    private val kit = UiKit.get(context)
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val skip = RectF()
    private var skipDown = false
    var insetTop = 0
    var insetBottom = 0
    var progress = 0f
        set(value) { if (field != value) { field = value; invalidate() } }
    var detail = ""
        set(value) { if (field != value) { field = value; invalidate() } }

    init {
        contentDescription = "Getting course pictures for the title screen"
    }

    override fun onDraw(canvas: Canvas) {
        Brand.backdrop(canvas, width, height)
        val w = width.toFloat()
        val portrait = height > width
        val cardW = minOf(w - kit.dp(48f), kit.dp(460f))
        val left = (w - cardW) / 2
        val markW = minOf(cardW, height * (if (portrait) 0.5f else 0.7f))
        val markH = Brand.wordmarkHeight(markW)
        val blockH = markH + kit.dp(28f) + kit.dp(96f)
        var y = maxOf(insetTop + kit.dp(24f), (height - blockH) / 2f - kit.dp(24f))
        Brand.wordmark(resources, canvas, w / 2, y, markW)
        y += markH + kit.dp(28f)
        kit.label(canvas, "Setting the scene", w / 2, y + kit.dp(24f), kit.dp(24f), Color.WHITE, kit.display,
            Paint.Align.CENTER)
        y += kit.dp(36f)
        kit.label(canvas, "Getting course pictures from your game for the title screen", w / 2, y + kit.dp(16f),
            kit.dp(14f), 0xd9ffffff.toInt(), kit.text, Paint.Align.CENTER)
        y += kit.dp(32f)
        // Progress bar: white track, gold fill, a clear percentage under it.
        val barH = kit.dp(12f)
        paint.style = Paint.Style.FILL
        paint.color = 0x40ffffff
        val track = RectF(left, y, left + cardW, y + barH)
        canvas.drawRoundRect(track, barH / 2, barH / 2, paint)
        paint.color = Brand.GOLD
        val fill = RectF(left, y, left + cardW * progress.coerceIn(0f, 1f), y + barH)
        if (fill.width() > 0f) canvas.drawRoundRect(fill, barH / 2, barH / 2, paint)
        y += barH + kit.dp(22f)
        kit.label(canvas, detail, w / 2, y, kit.dp(15f), Color.WHITE, kit.textBold, Paint.Align.CENTER)

        // Skip, low and centred.
        val skipW = kit.dp(160f)
        val skipH = kit.dp(52f)
        val skipTop = height - insetBottom - kit.dp(32f) - skipH
        skip.set(w / 2 - skipW / 2, skipTop, w / 2 + skipW / 2, skipTop + skipH)
        kit.angledButton(canvas, skip, "SKIP", UiKit.Style.LIGHT, skipDown, null, Paint.Align.CENTER)
    }

    override fun performClick(): Boolean { super.performClick(); return true }

    override fun onTouchEvent(e: MotionEvent): Boolean {
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> { skipDown = skip.contains(e.x, e.y); invalidate() }
            MotionEvent.ACTION_UP -> {
                val hit = skipDown && skip.contains(e.x, e.y)
                skipDown = false
                invalidate()
                if (hit) { performClick(); onSkip() }
            }
            MotionEvent.ACTION_CANCEL -> { skipDown = false; invalidate() }
        }
        return true // nothing underneath is touchable while the pass runs
    }
}
