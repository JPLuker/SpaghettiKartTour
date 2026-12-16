package com.izzy.kart

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.os.Build
import android.view.View
import android.view.animation.LinearInterpolator

/** A small, silent gesture preview, not a gameplay video. Inactive screens do not animate. */
internal class ControlDemoView(context: Context, initialStyle: Int) : View(context) {
    private enum class Gesture(val caption: String) {
        SWIPE_STEER("Swipe the road to steer"),
        SWIPE_DRIFT("Swipe the road to drift"),
        PAD_STEER("Swipe from Steer"),
        PAD_DRIFT("Swipe from Drift"),
        HOLD_DRIFT("Hold Drift through the turn"),
        TILT_STEER("Tilt your phone to steer"),
    }

    private val kit = UiKit.get(context)
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val road = Path()
    private var frame = 0f
    private var visibleNow = false
    private val player = ValueAnimator.ofFloat(0f, 2f).apply {
        duration = 5_200L
        repeatCount = ValueAnimator.INFINITE
        interpolator = LinearInterpolator()
        addUpdateListener { frame = it.animatedValue as Float; invalidate() }
    }

    var style = initialStyle
        set(value) {
            if (field == value) return
            field = value
            refreshLabel()
            frame = 0f
            if (player.isStarted) player.currentPlayTime = 0
            invalidate()
        }

    init {
        tag = "control-demo"
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_YES
        refreshLabel()
    }

    private fun gestures() = when (style) {
        TourSettings.DRIFT_TOUR -> Gesture.SWIPE_DRIFT to Gesture.PAD_STEER
        TourSettings.DRIFT_TOUR_STEERING -> Gesture.SWIPE_STEER to Gesture.PAD_DRIFT
        TourSettings.DRIFT_TILT -> Gesture.TILT_STEER to Gesture.HOLD_DRIFT
        else -> Gesture.SWIPE_STEER to Gesture.HOLD_DRIFT
    }

    private fun refreshLabel() {
        val (first, second) = gestures()
        contentDescription = "Control demo: ${first.caption}. ${second.caption}."
    }

    override fun onVisibilityAggregated(isVisible: Boolean) {
        super.onVisibilityAggregated(isVisible)
        visibleNow = isVisible
        if (visibleNow && (Build.VERSION.SDK_INT < 26 || ValueAnimator.areAnimatorsEnabled())) {
            if (!player.isStarted) player.start()
        } else if (player.isStarted) player.cancel()
    }

    override fun onDetachedFromWindow() {
        player.cancel()
        visibleNow = false
        super.onDetachedFromWindow()
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val w = width.toFloat()
        val h = height.toFloat()
        if (w <= 0f || h <= 0f) return
        val (first, second) = gestures()
        val step = if (frame < 1f) first else second
        val time = frame % 1f
        val motion = ((time - .20f) / .52f).coerceIn(0f, 1f)
        fun fill(color: Int) { paint.color = color; paint.style = Paint.Style.FILL }
        val radius = kit.dp(10f)
        fill(0xFF111C38.toInt())
        canvas.drawRoundRect(0f, 0f, w, h, radius, radius, paint)
        val cx = w / 2f
        val top = h * .10f
        val bottom = h * .67f
        val track = minOf(w * .34f, kit.dp(132f))
        fill(0xFF304468.toInt())
        road.rewind()
        road.moveTo(cx - track * .90f, bottom)
        road.quadTo(cx - track * .52f, top, cx - track * .16f, top)
        road.lineTo(cx + track * .54f, top)
        road.quadTo(cx + track * .13f, top, cx + track * .90f, bottom)
        road.close()
        canvas.drawPath(road, paint)
        val isDrift = step in setOf(Gesture.SWIPE_DRIFT, Gesture.PAD_DRIFT, Gesture.HOLD_DRIFT)
        val kartX = cx + minOf(w * .14f, kit.dp(62f)) * motion
        val kartY = h * .41f - h * .08f * motion
        val k = kit.dp(8f)
        canvas.save()
        canvas.rotate((if (isDrift) 34f else 13f) * motion, kartX, kartY)
        fill(Brand.GOLD)
        canvas.drawRoundRect(kartX - k, kartY - k * .65f, kartX + k, kartY + k * .65f, k * .4f, k * .4f, paint)
        fill(0xFF121F3E.toInt())
        canvas.drawCircle(kartX, kartY - k * .10f, k * .32f, paint)
        canvas.restore()

        val isTilt = step == Gesture.TILT_STEER
        val fromPad = step in setOf(Gesture.PAD_STEER, Gesture.PAD_DRIFT, Gesture.HOLD_DRIFT)
        val padLabel = if (step == Gesture.PAD_STEER) "STEER" else "DRIFT"
        val startX = if (step == Gesture.HOLD_DRIFT) w * .78f else w * .42f
        val startY = if (fromPad) h * .60f else h * .49f
        if (fromPad) {
            val half = kit.dp(24f)
            val padCentre = if (step == Gesture.HOLD_DRIFT) startX else cx
            fill(0xFF64759B.toInt())
            canvas.drawRoundRect(padCentre - half, startY - kit.dp(7f), padCentre + half,
                startY + kit.dp(7f), radius, radius, paint)
            kit.label(canvas, padLabel, padCentre, startY + kit.dp(3f), kit.dp(8f),
                Color.WHITE, kit.textBold, Paint.Align.CENTER)
        }
        if (isTilt) {
            val x = w * .24f
            val y = h * .43f
            val size = kit.dp(17f)
            canvas.save()
            canvas.rotate(27f * motion, x, y)
            paint.color = 0xFFDDE7FB.toInt()
            paint.style = Paint.Style.STROKE
            paint.strokeWidth = kit.dp(2f)
            canvas.drawRoundRect(x - size * .47f, y - size, x + size * .47f, y + size,
                kit.dp(3f), kit.dp(3f), paint)
            canvas.restore()
        } else {
            val travel = if (step == Gesture.HOLD_DRIFT) 0f else minOf(w * .22f, kit.dp(88f))
            val x = startX + travel * motion
            paint.color = 0xBBBBCCFF.toInt()
            paint.strokeWidth = kit.dp(2f)
            if (travel != 0f) canvas.drawLine(startX, startY, maxOf(startX, x), startY, paint)
            fill(0xEEFFFFFF.toInt())
            canvas.drawCircle(x, startY, kit.dp(if (step == Gesture.HOLD_DRIFT) 6f else 5f), paint)
        }
        kit.label(canvas, step.caption, cx, h - kit.dp(9f), kit.dp(11f),
            Color.WHITE, kit.textBold, Paint.Align.CENTER)
    }
}
