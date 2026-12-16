package com.izzy.kart

import android.app.Activity
import android.app.Dialog
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.WindowManager
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat

/** The offline progress screen for Local Achievements, in the Settings screen's style. */
internal class AchievementsScreen(private val activity: Activity, private val unlocked: Set<String>) {
    private val kit = UiKit.get(activity)
    private val density = activity.resources.displayMetrics.density
    private fun dp(v: Int) = (v * density).toInt()
    private val paper = Color.rgb(0xff, 0xfe, 0xfa)
    private val line = Color.rgb(0xcf, 0xda, 0xeb)
    private val muted = Color.rgb(0x3b, 0x52, 0x75)

    fun show() {
        val dialog = Dialog(activity, android.R.style.Theme_Light_NoTitleBar_Fullscreen)
        val root = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(paper)
        }
        val header = LinearLayout(activity).apply { gravity = Gravity.CENTER_VERTICAL }
        header.addView(Button(activity).apply {
            text = "‹ Done"
            isAllCaps = false
            typeface = kit.textBold
            setTextColor(Brand.NAVY)
            background = GradientDrawable().apply {
                cornerRadius = dp(22).toFloat()
                setColor(Color.WHITE)
                setStroke(dp(1), Brand.NAVY)
            }
            stateListAnimator = null
            setOnClickListener { dialog.dismiss() }
        })
        header.addView(text("Achievements", 26f, Brand.NAVY).apply {
            typeface = kit.display
            setPadding(dp(14), 0, 0, 0)
        })
        root.addView(header)
        val total = AchievementRules.ALL.size
        val have = AchievementRules.ALL.count { it.id in unlocked }
        root.addView(text("$have of $total unlocked · Local Achievements stay on this phone", 14f, muted).apply {
            setPadding(dp(4), dp(8), 0, dp(4))
        })

        val list = LinearLayout(activity).apply { orientation = LinearLayout.VERTICAL }
        AchievementRules.ALL.groupBy { it.group }.forEach { (group, items) ->
            list.addView(text(group.uppercase(), 15f, Brand.RED).apply {
                typeface = kit.display
                setPadding(dp(4), dp(14), 0, dp(6))
            })
            items.forEach { a -> list.addView(row(a, a.id in unlocked)) }
        }
        root.addView(ScrollView(activity).apply { addView(list) }, LinearLayout.LayoutParams(-1, 0, 1f))

        ViewCompat.setOnApplyWindowInsetsListener(root) { view, insets ->
            val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout())
            view.setPadding(bars.left + dp(16), bars.top + dp(10), bars.right + dp(16), bars.bottom + dp(8))
            insets
        }
        dialog.setContentView(root)
        dialog.window?.setLayout(WindowManager.LayoutParams.MATCH_PARENT, WindowManager.LayoutParams.MATCH_PARENT)
        dialog.show()
    }

    private fun row(a: Achievement, done: Boolean) = LinearLayout(activity).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
        setPadding(dp(14), dp(10), dp(14), dp(10))
        background = GradientDrawable().apply {
            cornerRadius = dp(12).toFloat()
            setColor(if (done) Color.WHITE else 0xfff3f5f9.toInt())
            setStroke(dp(1), if (done) Brand.GOLD else line)
        }
        layoutParams = LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(8) }
        addView(TrophyBadge(activity, done), LinearLayout.LayoutParams(dp(40), dp(40)).apply { marginEnd = dp(12) })
        val texts = LinearLayout(activity).apply { orientation = LinearLayout.VERTICAL }
        texts.addView(text(a.title, 17f, if (done) Brand.NAVY else muted).apply { typeface = kit.textBold })
        texts.addView(text(a.description, 14f, muted))
        addView(texts, LinearLayout.LayoutParams(0, -2, 1f))
        contentDescription = (if (done) "Unlocked: " else "Locked: ") + a.title
    }

    private fun text(value: String, size: Float, color: Int) = TextView(activity).apply {
        text = value
        textSize = size
        typeface = kit.text
        setTextColor(color)
    }
}

/** An original trophy mark: gold when earned, outline when not. */
internal class TrophyBadge(context: android.content.Context, private val earned: Boolean) : android.view.View(context) {
    private val paint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG)
    override fun onDraw(canvas: android.graphics.Canvas) {
        UiKit.drawTrophy(canvas, width / 2f, height / 2f, minOf(width, height).toFloat(), earned, paint)
    }
}
