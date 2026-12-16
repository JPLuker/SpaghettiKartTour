package com.izzy.kart

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.os.SystemClock
import android.view.View

/** Displayed by LauncherActivity before the native game activity has started. */
internal class ColdLaunchView(
    context: Context,
    private val now: () -> Long = SystemClock::uptimeMillis,
    private val motion: () -> Boolean = {
        android.os.Build.VERSION.SDK_INT < 26 || android.animation.ValueAnimator.areAnimatorsEnabled()
    },
) : View(context) {
    private val kit = UiKit.get(context)

    init {
        tag = "cold-launch-flag"
        contentDescription = "Loading Spaghetti Kart Tour"
        isClickable = true
    }

    override fun onDraw(canvas: Canvas) {
        val animated = motion()
        Brand.racingFlag(canvas, width, height, now(), animated)
        val markW = minOf(width * .82f, height * 1.1f)
        val top = height * .36f - Brand.wordmarkHeight(markW) / 2f
        val markH = Brand.wordmark(resources, canvas, width / 2f, top, markW)
        kit.label(canvas, "Loading…", width / 2f, top + markH + markW * .14f, kit.dp(16f),
            Color.WHITE, kit.textBold, Paint.Align.CENTER)
        if (animated) postInvalidateDelayed(48L)
    }
}
