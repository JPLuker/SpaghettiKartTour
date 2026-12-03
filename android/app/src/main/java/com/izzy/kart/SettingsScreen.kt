package com.izzy.kart

import android.app.Activity
import android.app.Dialog
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.widget.Button
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.SeekBar
import android.widget.Switch
import android.widget.TextView
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import com.izzy.kart.GameSettings.Kind
import com.izzy.kart.GameSettings.Store
import kotlin.math.roundToInt

/**
 * The one Settings screen: touch, display, audio, gameplay and the rest of what
 * the old port menu offered, laid out for fingers. Opens over the main menu or
 * the paused race and closes back to exactly where it was.
 */
internal class SettingsScreen(private val activity: Activity, private val tour: TourSettings) {
    private val prefs = activity.getSharedPreferences("com.izzy.kart.prefs", Activity.MODE_PRIVATE)
    private val density = activity.resources.displayMetrics.density
    private fun dp(value: Int) = (value * density).toInt()
    private val yellow = Color.rgb(255, 213, 61)
    private val muted = Color.rgb(150, 170, 180)
    private val gameRunning = runCatching { NativeSettings.available() }.getOrDefault(false)
    // Native writes land a frame later, so the screen keeps its own copy.
    private val values = mutableMapOf<String, Float>()
    private var section = 0
    private lateinit var tabs: LinearLayout
    private lateinit var list: LinearLayout
    private lateinit var scroll: ScrollView

    private val reader = object : GameSettings.Values {
        override fun get(option: GameSettings.Option) = read(option)
        override fun get(key: String) = GameSettings.options().firstOrNull { it.key == key }?.let(::read) ?: 0f
    }

    fun show() {
        val dialog = Dialog(activity, android.R.style.Theme_Black_NoTitleBar_Fullscreen)
        val root = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            background = GradientDrawable(GradientDrawable.Orientation.TL_BR,
                intArrayOf(Color.rgb(15, 35, 48), Color.rgb(7, 14, 23)))
        }
        val header = LinearLayout(activity).apply { gravity = Gravity.CENTER_VERTICAL }
        val done = chip("‹  Done")
        done.setOnClickListener { dialog.dismiss() }
        header.addView(done)
        header.addView(TextView(activity).apply {
            text = "Settings"
            textSize = 24f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(Color.WHITE)
            setPadding(dp(14), 0, 0, 0)
        })
        root.addView(header, LinearLayout.LayoutParams(-1, -2))

        tabs = LinearLayout(activity)
        root.addView(HorizontalScrollView(activity).apply {
            isHorizontalScrollBarEnabled = false
            addView(tabs)
        }, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(10) })

        if (!gameRunning) {
            root.addView(TextView(activity).apply {
                text = "Game settings can be changed once the game is running. Touch and display options work now."
                textSize = 13f
                setTextColor(muted)
                setPadding(0, dp(8), 0, 0)
            })
        }

        scroll = ScrollView(activity)
        list = LinearLayout(activity).apply { orientation = LinearLayout.VERTICAL }
        scroll.addView(list)
        root.addView(scroll, LinearLayout.LayoutParams(-1, 0, 1f).apply { topMargin = dp(8) })

        ViewCompat.setOnApplyWindowInsetsListener(root) { view, insets ->
            val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout())
            view.setPadding(bars.left + dp(18), bars.top + dp(14), bars.right + dp(18), bars.bottom + dp(10))
            insets
        }
        dialog.setContentView(root)
        dialog.window?.setLayout(WindowManager.LayoutParams.MATCH_PARENT, WindowManager.LayoutParams.MATCH_PARENT)
        dialog.setOnDismissListener { (activity as? MainActivity)?.onSettingsChanged() }
        buildTabs()
        buildSection()
        dialog.show()
    }

    // ---- Values --------------------------------------------------------------

    private fun read(option: GameSettings.Option): Float = values.getOrPut(option.key) {
        when (option.store) {
            Store.PREF_BOOL -> if (prefs.getBoolean(option.key, option.default != 0f)) 1f else 0f
            Store.PREF_INT -> prefs.getInt(option.key, option.default.toInt()).toFloat()
            Store.CVAR_INT -> if (gameRunning) NativeSettings.get(option.key, NativeSettings.INT, option.default) else option.default
            Store.CVAR_FLOAT -> if (gameRunning) NativeSettings.get(option.key, NativeSettings.FLOAT, option.default) else option.default
            Store.SOUND_MODE -> if (gameRunning) NativeSettings.get("", NativeSettings.SOUND_MODE, option.default) else option.default
        }
    }

    private fun write(option: GameSettings.Option, value: Float) {
        values[option.key] = value
        when (option.store) {
            Store.PREF_BOOL -> prefs.edit().putBoolean(option.key, value != 0f).apply()
            Store.PREF_INT -> prefs.edit().putInt(option.key, value.toInt()).apply()
            Store.CVAR_INT -> NativeSettings.set(option.key, NativeSettings.INT, value)
            Store.CVAR_FLOAT -> NativeSettings.set(option.key, NativeSettings.FLOAT, value)
            Store.SOUND_MODE -> NativeSettings.set("", NativeSettings.SOUND_MODE, value)
        }
        if (option.key == "orientation") tour.orient()
        (activity as? MainActivity)?.onSettingsChanged()
    }

    // ---- Layout ------------------------------------------------------------

    private fun buildTabs() {
        tabs.removeAllViews()
        GameSettings.sections.forEachIndexed { index, s ->
            val tab = chip(s.title)
            tab.background = rounded(if (index == section) yellow else 0xcc17202a.toInt(), 20,
                if (index == section) null else Color.rgb(57, 77, 89))
            tab.setTextColor(if (index == section) Color.BLACK else Color.WHITE)
            tab.setOnClickListener {
                section = index
                buildTabs()
                buildSection()
                scroll.scrollTo(0, 0)
            }
            tabs.addView(tab, LinearLayout.LayoutParams(-2, -2).apply { marginEnd = dp(8) })
        }
    }

    private fun buildSection() {
        list.removeAllViews()
        for (entry in GameSettings.sections[section].entries) {
            when (entry) {
                is GameSettings.Option -> if (entry.shownIf?.invoke(reader) != false) list.addView(row(entry))
                is GameSettings.Link -> list.addView(link(entry))
            }
        }
    }

    private fun card(): LinearLayout = LinearLayout(activity).apply {
        orientation = LinearLayout.VERTICAL
        background = rounded(Color.rgb(24, 39, 51), 16, Color.rgb(57, 77, 89))
        setPadding(dp(16), dp(12), dp(16), dp(12))
        layoutParams = LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(8) }
    }

    private fun texts(parent: LinearLayout, option: GameSettings.Option, value: String?) {
        val top = LinearLayout(activity).apply { gravity = Gravity.CENTER_VERTICAL }
        top.addView(text(option.label, 17f, Color.WHITE, bold = true), LinearLayout.LayoutParams(0, -2, 1f))
        if (value != null) top.addView(text(value, 15f, yellow).apply { tag = "value" })
        parent.addView(top)
        option.help?.let { parent.addView(text(it, 13f, muted)) }
        val note = when {
            option.native && !gameRunning -> "Available once the game is running."
            else -> option.note
        }
        note?.let { parent.addView(text(it, 12f, Color.rgb(255, 196, 120))) }
    }

    private fun row(option: GameSettings.Option): View {
        val card = card()
        val enabled = !option.native || gameRunning
        when (option.kind) {
            Kind.TOGGLE -> {
                val line = LinearLayout(activity).apply { gravity = Gravity.CENTER_VERTICAL }
                val labels = LinearLayout(activity).apply { orientation = LinearLayout.VERTICAL }
                texts(labels, option, null)
                line.addView(labels, LinearLayout.LayoutParams(0, -2, 1f))
                val toggle = Switch(activity).apply {
                    isChecked = read(option) != 0f
                    isEnabled = enabled
                    contentDescription = option.label
                    setOnCheckedChangeListener { _, on ->
                        write(option, if (on) 1f else 0f)
                        if (dependents(option)) list.post { buildSection() }
                    }
                }
                line.addView(toggle)
                card.addView(line)
                card.setOnClickListener { if (enabled) toggle.toggle() }
            }
            Kind.SLIDER -> {
                texts(card, option, format(option, read(option)))
                val steps = ((option.max - option.min) / option.step).roundToInt()
                val bar = SeekBar(activity).apply {
                    max = steps
                    progress = ((read(option) - option.min) / option.step).roundToInt().coerceIn(0, steps)
                    isEnabled = enabled
                    contentDescription = option.label
                    setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                        override fun onProgressChanged(seekBar: SeekBar, progress: Int, fromUser: Boolean) {
                            if (!fromUser) return
                            val value = option.min + progress * option.step
                            card.findViewWithTag<TextView>("value")?.text = format(option, value)
                            write(option, value)
                        }
                        override fun onStartTrackingTouch(seekBar: SeekBar) {}
                        override fun onStopTrackingTouch(seekBar: SeekBar) {
                            if (dependents(option)) list.post { buildSection() }
                        }
                    })
                }
                card.addView(bar, LinearLayout.LayoutParams(-1, dp(44)))
            }
            Kind.CHOICE -> {
                texts(card, option, null)
                val current = read(option).toInt()
                val choices = if (option.choices.any { it.first == current }) option.choices
                    else option.choices + (current to "Current ($current)")
                val chips = LinearLayout(activity)
                val holder = HorizontalScrollView(activity).apply {
                    isHorizontalScrollBarEnabled = false
                    addView(chips)
                }
                choices.forEach { (value, label) ->
                    val selected = value == current
                    val chip = chip(label)
                    chip.isEnabled = enabled
                    chip.alpha = if (enabled) 1f else .5f
                    chip.background = rounded(if (selected) yellow else 0xcc17202a.toInt(), 20,
                        if (selected) null else Color.rgb(57, 77, 89))
                    chip.setTextColor(if (selected) Color.BLACK else Color.WHITE)
                    chip.setOnClickListener {
                        write(option, value.toFloat())
                        buildSection()
                    }
                    chips.addView(chip, LinearLayout.LayoutParams(-2, -2).apply { marginEnd = dp(8) })
                }
                card.addView(holder, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(8) })
            }
        }
        if (!enabled) card.alpha = .6f
        return card
    }

    private fun link(entry: GameSettings.Link): View {
        val card = card()
        card.addView(text(entry.label, 17f, Color.WHITE, bold = true))
        entry.help?.let { card.addView(text(it, 13f, muted)) }
        card.isClickable = true
        card.setOnClickListener { entry.open(activity) }
        return card
    }

    private fun dependents(option: GameSettings.Option) =
        GameSettings.sections[section].entries.any { it is GameSettings.Option && it.shownIf != null && it !== option }

    private fun format(option: GameSettings.Option, value: Float): String = when {
        option.percent -> "${(value * 100).roundToInt()}%"
        option.step >= 1f -> value.roundToInt().toString()
        else -> "%.2f".format(value)
    }

    private fun text(value: String, size: Float, color: Int, bold: Boolean = false) = TextView(activity).apply {
        text = value
        textSize = size
        setTextColor(color)
        if (bold) typeface = Typeface.DEFAULT_BOLD
    }

    private fun rounded(fill: Int, radius: Int, stroke: Int?) = GradientDrawable().apply {
        cornerRadius = dp(radius).toFloat()
        setColor(fill)
        if (stroke != null) setStroke(dp(1), stroke)
    }

    private fun chip(label: String) = Button(activity).apply {
        text = label
        isAllCaps = false
        textSize = 15f
        minHeight = dp(44)
        minimumHeight = dp(44)
        setPadding(dp(16), 0, dp(16), 0)
        setTextColor(Color.WHITE)
        background = rounded(0xcc17202a.toInt(), 20, Color.rgb(57, 77, 89))
        stateListAnimator = null
    }
}
