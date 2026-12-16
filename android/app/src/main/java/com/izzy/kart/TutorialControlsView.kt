package com.izzy.kart

import android.content.Context
import android.view.Gravity
import android.view.View
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView

/** The real countdown waits at red for this choice. It does not change Settings. */
internal class TutorialControlsView(
    context: Context, select: (Int) -> Unit, leave: () -> Unit,
) : FrameLayout(context) {
    private val kit = UiKit.get(context)
    private fun dp(n: Int) = kit.dp(n.toFloat()).toInt()

    init {
        tag = "tutorial-controls"
        visibility = View.GONE
        setBackgroundColor(0x99081020.toInt())
        isClickable = true // Don't hand touches outside the picker to the race.
        val panel = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(8), dp(8), dp(8), dp(8))
        }
        panel.addView(TextView(context).apply {
            text = "Choose your controls"
            gravity = Gravity.CENTER
            textSize = 26f
            typeface = kit.display
            setTextColor(android.graphics.Color.WHITE)
        }, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(10) })
        listOf(
            listOf(TourSettings.DRIFT_CLASSIC to "SIGNATURE", TourSettings.DRIFT_TOUR_STEERING to "TOUR · STEERING"),
            listOf(TourSettings.DRIFT_TOUR to "TOUR · DRIFTING", TourSettings.DRIFT_TILT to "TILT"),
        ).forEach { choices ->
            val row = LinearLayout(context).apply { orientation = LinearLayout.HORIZONTAL }
            choices.forEach { (style, title) ->
                row.addView(AngledButtonView(context, title, UiKit.Style.LIGHT).apply {
                    tag = style
                    setOnClickListener { select(style) }
                }, LinearLayout.LayoutParams(0, dp(62), 1f).apply { setMargins(dp(4), dp(4), dp(4), dp(4)) })
            }
            panel.addView(row, LinearLayout.LayoutParams(-1, -2))
        }
        panel.addView(AngledButtonView(context, "EXIT TUTORIAL", UiKit.Style.GLASS).apply {
            tag = "exit-tutorial"
            setOnClickListener { leave() }
        }, LinearLayout.LayoutParams(dp(162), dp(48)).apply {
            gravity = Gravity.CENTER_HORIZONTAL
            topMargin = dp(8)
        })
        addView(object : ScrollView(context) {
            override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
                val w = minOf(MeasureSpec.getSize(widthMeasureSpec), dp(520))
                super.onMeasure(MeasureSpec.makeMeasureSpec(w, MeasureSpec.EXACTLY), heightMeasureSpec)
            }
        }.apply {
            isFillViewport = false
            addView(panel, android.widget.FrameLayout.LayoutParams(-1, -2))
        }, LayoutParams(-1, -2, Gravity.CENTER))
    }
}
