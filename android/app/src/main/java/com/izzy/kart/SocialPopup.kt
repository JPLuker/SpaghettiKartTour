package com.izzy.kart

import android.app.Activity
import android.app.AlertDialog
import android.graphics.Color
import android.view.Gravity
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.core.view.ViewCompat

/** Title-screen community shortcuts. Bug reporting stays in Settings > Help. */
internal class SocialPopup(
    private val activity: Activity,
    private val open: (CommunityLink) -> Unit = { it.open(activity) },
) {
    fun dialog(): AlertDialog {
        val kit = UiKit.get(activity)
        fun dp(value: Int) = kit.dp(value.toFloat()).toInt()
        val body = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(18), dp(14), dp(18), dp(14))
        }
        val title = TextView(activity).apply {
            text = "Social"
            textSize = 33f
            typeface = kit.display
            setTextColor(Color.WHITE)
            gravity = Gravity.CENTER
            ViewCompat.setAccessibilityHeading(this, true)
        }
        body.addView(title, LinearLayout.LayoutParams(-1, -2))
        val scroll = ScrollView(activity).apply {
            addView(body, android.widget.FrameLayout.LayoutParams(-1, -2))
            ViewCompat.setAccessibilityPaneTitle(this, "Social")
        }
        val dialog = AlertDialog.Builder(activity, R.style.TourDialog).setView(scroll).create()
        fun button(label: String, tagValue: String, style: UiKit.Style, click: () -> Unit) {
            val view = AngledButtonView(activity, label, style).apply {
                tag = tagValue
                setOnClickListener { click() }
            }
            body.addView(view, LinearLayout.LayoutParams(-1, dp(50)).apply { topMargin = dp(6) })
        }
        button("Join Discord", "social-discord", UiKit.Style.PRIMARY) {
            dialog.dismiss()
            open(CommunityLink.DISCORD)
        }
        button("View on GitHub", "social-github", UiKit.Style.GLASS) {
            dialog.dismiss()
            open(CommunityLink.GITHUB)
        }
        button("Close", "social-close", UiKit.Style.GLASS) { dialog.dismiss() }
        return dialog
    }
}
