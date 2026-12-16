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
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.SeekBar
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
 *
 * Readable on a phone (1105 playtest): its own dark, high-contrast colours
 * throughout (Android's automatic dark mode is switched off for it, so nothing
 * turns into dim text on dark cards), large type, gold headings, ON/OFF toggles
 * and choices that say which is picked, touch targets of at least 48 dp,
 * choices that wrap instead of running off the edge, and one readable column
 * in landscape. The palette's contrast is checked by SettingsScreenTest.
 */
internal class SettingsScreen(private val activity: Activity, private val tour: TourSettings) {
    private val prefs = activity.getSharedPreferences("com.izzy.kart.prefs", Activity.MODE_PRIVATE)
    private val density = activity.resources.displayMetrics.density
    private fun dp(value: Int) = (value * density).toInt()
    private val kit = UiKit.get(activity)
    private val gameRunning = runCatching { NativeSettings.available() }.getOrDefault(false)
    // Native writes land a frame later, so the screen keeps its own copy.
    private val values = mutableMapOf<String, Float>()
    private var section = 0
    private lateinit var tabs: LinearLayout
    private lateinit var list: LinearLayout
    private lateinit var scroll: ScrollView
    private var dialog: Dialog? = null
    private val testerMenuTapGate = TesterMenuTapGate()

    private val reader = object : GameSettings.Values {
        override fun get(option: GameSettings.Option) = read(option)
        override fun get(key: String) = GameSettings.options().firstOrNull { it.key == key }?.let(::read) ?: 0f
    }

    /** The screen's root while it is open (for tests and screenshots). */
    internal var root: View? = null
        private set

    fun show(initialSection: String? = null) {
        if (initialSection != null) {
            section = GameSettings.sections.indexOfFirst { it.title == initialSection }.coerceAtLeast(0)
        }
        val dialog = Dialog(activity, android.R.style.Theme_Black_NoTitleBar_Fullscreen)
        this.dialog = dialog
        val root = object : LinearLayout(activity) {
            override fun onDraw(canvas: android.graphics.Canvas) {
                if (width > 0 && height > 0) Brand.menuFallback(canvas, width, height)
            }
        }.apply {
            setWillNotDraw(false)
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(BACKGROUND)
            // Its colours are its own: Android's automatic dark mode must not repaint them.
            if (android.os.Build.VERSION.SDK_INT >= 29) isForceDarkAllowed = false
        }
        this.root = root
        // Title row: Done, then the title.
        val header = LinearLayout(activity).apply { gravity = Gravity.CENTER_VERTICAL }
        val done = chip("‹  Done", selected = false)
        done.contentDescription = "Done, close Settings"
        done.setOnClickListener { dialog.dismiss() }
        header.addView(done)
        header.addView(TextView(activity).apply {
            text = "SETTINGS"
            textSize = 34f
            typeface = kit.display
            setTextColor(LABEL)
            setPadding(dp(16), 0, 0, 0)
        })
        root.addView(header, LinearLayout.LayoutParams(-1, -2))

        root.addView(object : View(activity) {
            override fun onDraw(canvas: android.graphics.Canvas) {
                if (width > 0 && height > 0) Brand.checkerBand(canvas, 0f, height.toFloat(), width)
            }
        }, LinearLayout.LayoutParams(-1, dp(5)).apply { topMargin = dp(5) })

        // Tabs wrap onto rows, so none is cut off at the edge.
        tabs = LinearLayout(activity).apply { orientation = LinearLayout.VERTICAL }
        root.addView(tabs, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(14) })

        scroll = ScrollView(activity).apply { isVerticalScrollBarEnabled = true }
        list = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(0, 0, 0, dp(24))
        }
        scroll.addView(list)
        root.addView(scroll, LinearLayout.LayoutParams(-1, 0, 1f).apply { topMargin = dp(6) })

        ViewCompat.setOnApplyWindowInsetsListener(root) { view, insets ->
            val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout())
            // One readable column: on a wide (landscape) screen the content stays at most
            // COLUMN_DP wide, centred, instead of stretching lines across the whole width.
            val width = view.width.takeIf { it > 0 } ?: activity.resources.displayMetrics.widthPixels
            val spare = ((width - bars.left - bars.right - dp(COLUMN_DP)) / 2).coerceAtLeast(0)
            view.setPadding(bars.left + dp(18) + spare, bars.top + dp(12), bars.right + dp(18) + spare, bars.bottom + dp(8))
            insets
        }
        root.addOnLayoutChangeListener { v, l, _, r, _, ol, _, or, _ ->
            if (r - l != or - ol) v.post { ViewCompat.requestApplyInsets(v) }
        }
        dialog.setContentView(root)
        dialog.window?.setLayout(WindowManager.LayoutParams.MATCH_PARENT, WindowManager.LayoutParams.MATCH_PARENT)
        dialog.setOnDismissListener { (activity as? MainActivity)?.onSettingsChanged() }
        buildTabs()
        buildSection()
        dialog.show()
    }

    private fun showTesterMenu() {
        if (BuildConfig.TESTER_FEED_URL.isBlank()) return
        val game = activity as? MainActivity
        val ready = game?.canPreviewTrophy() == true
        val menu = android.app.AlertDialog.Builder(activity, R.style.TourDialog)
            .setTitle("Tester tools")
            .setMessage(if (ready) "Preview the trophy ceremony without playing or saving a cup."
                else "Open Settings from the title screen to preview the trophy ceremony.")
            .setNegativeButton("Close", null)
        if (ready && game != null) {
            menu.setPositiveButton("Preview trophy ceremony") { _, _ ->
                dialog?.dismiss()
                game.previewTrophy()
            }
        }
        menu.show()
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
        val flow = FlowRow(activity, dp(8), dp(8))
        GameSettings.sections.forEachIndexed { index, s ->
            val title = if (s.title == "Data" && gameRunning && GameSettings.modifiedRules(::read).isNotEmpty())
                "Data · saved settings" else s.title
            val tab = chip(title, selected = index == section)
            tab.contentDescription = "$title settings" + if (index == section) ", selected" else ""
            tab.setOnClickListener { showSection(index) }
            flow.addView(tab)
        }
        tabs.addView(flow, LinearLayout.LayoutParams(-1, -2))
    }

    /** Opens one section (a tab tap; tests and screenshots go through here too). */
    internal fun showSection(index: Int) {
        section = index.coerceIn(0, GameSettings.sections.size - 1)
        buildTabs()
        buildSection()
        scroll.scrollTo(0, 0)
    }

    private fun buildSection() {
        list.removeAllViews()
        if (GameSettings.sections[section].title == "Credits") {
            list.addView(object : View(activity) {
                override fun onDraw(canvas: android.graphics.Canvas) {
                    val w = minOf(width * .82f, dp(270).toFloat())
                    Brand.wordmark(resources, canvas, width / 2f, (height - Brand.wordmarkHeight(w)) / 2f, w)
                }
            }.apply { contentDescription = "Spaghetti Kart Tour" }, LinearLayout.LayoutParams(-1, dp(90)))
        }
        for (entry in GameSettings.sections[section].entries) {
            when (entry) {
                is GameSettings.Option -> if (entry.shownIf?.invoke(reader) != false) list.addView(row(entry))
                is GameSettings.Credit -> list.addView(LinearLayout(activity).apply {
                    orientation = LinearLayout.VERTICAL
                    setPadding(dp(10), dp(12), dp(10), dp(8))
                    addView(text(entry.name, 22f, HEADING).apply { typeface = kit.display })
                    entry.person?.let { name ->
                        addView(text(name, 20f, LABEL, bold = true).apply {
                            setPadding(0, dp(10), 0, dp(6))
                            if (BuildConfig.TESTER_FEED_URL.isNotBlank() && name == "Joseph Luker") {
                                minHeight = dp(48)
                                gravity = Gravity.CENTER_VERTICAL
                                setOnClickListener {
                                    if (testerMenuTapGate.tap()) showTesterMenu()
                                }
                            }
                        })
                    }
                    addView(text(entry.detail, 17f, HELP).apply { setPadding(0, dp(6), 0, 0) })
                    entry.asset?.let { path ->
                        val roll = activity.assets.open(path).bufferedReader().use { it.readText() }
                        for (group in roll.trim().split("\n\n")) {
                            val lines = group.lines()
                            addView(text(lines.first(), 18f, LABEL, bold = true).apply { setPadding(0, dp(12), 0, 0) })
                            if (lines.size > 1) addView(text(lines.drop(1).joinToString("\n"), 17f, HELP))
                        }
                    }
                })
                is GameSettings.Link -> if (entry.label !in setOf("Tester access", "Check for updates") || BuildConfig.TESTER_FEED_URL.isNotBlank()) list.addView(link(entry))
                is GameSettings.Header -> if (entry.label != "Tester updates" || BuildConfig.TESTER_FEED_URL.isNotBlank()) list.addView(text(entry.label.uppercase(), 17f, HEADING).apply {
                    typeface = kit.display
                    letterSpacing = 0.06f
                    setPadding(dp(4), dp(20), 0, dp(8))
                })
            }
        }
        if (GameSettings.sections[section].title == "Credits") {
            list.addView(text("License notices", 24f, HEADING, bold = true))
            for (file in activity.assets.list("licenses").orEmpty().sorted()) {
                list.addView(text(file.removeSuffix(".txt"), 20f, LABEL, bold = true).apply {
                    setPadding(0, dp(18), 0, dp(6))
                })
                activity.assets.open("licenses/$file").bufferedReader().use { reader ->
                    // Short text views allow Android to draw long notices as they enter the viewport.
                    reader.lineSequence().chunked(32).forEach { lines ->
                        list.addView(text(lines.joinToString("\n") { it.trim() }, 16f, HELP))
                    }
                }
            }
        }
        if (GameSettings.sections[section].title == "Data" && gameRunning) {
            val active = GameSettings.modifiedRules(::read)
            if (active.isNotEmpty()) {
                list.addView(text("Saved port settings", 22f, HEADING).apply { typeface = kit.display }, 0)
                active.forEachIndexed { index, option ->
                    val value = read(option)
                    val label = if (option.kind == Kind.TOGGLE) (if (value != 0f) "On" else "Off") else format(option, value)
                    list.addView(link(GameSettings.Link("${option.label} · $label",
                        "Restore this saved setting to its original value.") {
                        write(option, option.default)
                        buildSection()
                        false
                    }), index + 1)
                }
            }
        }
    }

    private fun card(): LinearLayout = LinearLayout(activity).apply {
        orientation = LinearLayout.VERTICAL
        background = rounded(CARD, 14, CARD_EDGE)
        setPadding(dp(18), dp(16), dp(18), dp(16))
        layoutParams = LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(12) }
    }

    private fun texts(parent: LinearLayout, option: GameSettings.Option, value: String?) {
        val top = LinearLayout(activity).apply { gravity = Gravity.CENTER_VERTICAL }
        top.addView(text(option.label, 19f, LABEL, bold = true), LinearLayout.LayoutParams(0, -2, 1f))
        if (value != null) top.addView(text(value, 18f, VALUE, bold = true).apply {
            tag = "value"
            setPadding(dp(12), 0, 0, 0)
        })
        parent.addView(top)
        details(parent, option)
    }

    private fun details(parent: LinearLayout, option: GameSettings.Option) {
        option.help?.let {
            parent.addView(text(it, 16f, HELP).apply {
                setPadding(0, dp(6), 0, 0)
                setLineSpacing(0f, 1.15f)
            }, LinearLayout.LayoutParams(-1, -2))
        }
        val note = when {
            option.native && !gameRunning -> "Available once the game is running."
            else -> option.note
        }
        note?.let { parent.addView(text(it, 15f, NOTE, bold = true).apply { setPadding(0, dp(6), 0, 0) }) }
    }

    private fun row(option: GameSettings.Option): View {
        val card = card()
        val enabled = !option.native || gameRunning
        when (option.kind) {
            Kind.TOGGLE -> {
                val line = LinearLayout(activity).apply { gravity = Gravity.CENTER_VERTICAL }
                val labels = LinearLayout(activity).apply { orientation = LinearLayout.VERTICAL }
                labels.addView(text(option.label, 19f, LABEL, bold = true), LinearLayout.LayoutParams(-1, -2))
                line.addView(labels, LinearLayout.LayoutParams(0, -2, 1f))
                val toggle = OnOff(activity, option.label, read(option) != 0f) { on ->
                    write(option, if (on) 1f else 0f)
                    if (dependents(option)) list.post { buildSection() }
                }
                toggle.isEnabled = enabled
                line.addView(toggle, LinearLayout.LayoutParams(-2, -2).apply { marginStart = dp(14) })
                card.addView(line, LinearLayout.LayoutParams(-1, -2))
                // Keep the control with its label, but give the explanation the full card width.
                details(card, option)
                card.setOnClickListener { if (enabled) toggle.performClick() }
            }
            Kind.SLIDER -> {
                texts(card, option, format(option, read(option)))
                val steps = ((option.max - option.min) / option.step).roundToInt()
                val bar = SeekBar(activity).apply {
                    progressTintList = android.content.res.ColorStateList.valueOf(VALUE)
                    thumbTintList = android.content.res.ColorStateList.valueOf(VALUE)
                    progressBackgroundTintList = android.content.res.ColorStateList.valueOf(HELP)
                    minimumHeight = dp(48)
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
                            (seekBar.tag as? View)?.visibility = if (value != option.default) View.VISIBLE else View.GONE
                        }
                        override fun onStartTrackingTouch(seekBar: SeekBar) {}
                        override fun onStopTrackingTouch(seekBar: SeekBar) {
                            if (dependents(option)) list.post { buildSection() }
                        }
                    })
                }
                val sliderRow = LinearLayout(activity).apply { gravity = Gravity.CENTER_VERTICAL }
                sliderRow.addView(bar, LinearLayout.LayoutParams(0, dp(48), 1f))
                // Reset to the default (shown only when it differs).
                val reset = chip("Reset", selected = false).apply {
                    visibility = if (read(option) != option.default) View.VISIBLE else View.GONE
                    isEnabled = enabled
                    setOnClickListener {
                        write(option, option.default)
                        bar.progress = ((option.default - option.min) / option.step).roundToInt().coerceIn(0, steps)
                        card.findViewWithTag<TextView>("value")?.text = format(option, option.default)
                        visibility = View.GONE
                        if (dependents(option)) list.post { buildSection() }
                    }
                }
                bar.tag = reset
                sliderRow.addView(reset, LinearLayout.LayoutParams(-2, -2).apply { marginStart = dp(8) })
                card.addView(sliderRow)
            }
            Kind.CHOICE -> {
                texts(card, option, null)
                val current = read(option).toInt()
                val controlStyle = option.key == "driftStyle"
                val tourInspired = controlStyle && current in TourSettings.DRIFT_TOUR..TourSettings.DRIFT_TOUR_STEERING
                val displayed = if (tourInspired) TourSettings.DRIFT_TOUR_STEERING else current
                val choices = if (option.choices.any { it.first == displayed }) option.choices
                    else option.choices + (current to if (option.key == "soundMode" && current == 2)
                        "Legacy Surround (stereo-encoded)" else "Current ($current)")
                // The choices wrap onto as many rows as they need: none runs off the edge.
                val chips = FlowRow(activity, dp(8), dp(8))
                choices.forEach { (value, label) ->
                    val selected = value == displayed
                    val chip = chip(label, selected)
                    chip.isEnabled = enabled
                    chip.contentDescription = "${option.label}: $label" + if (selected) ", selected" else ""
                    chip.setOnClickListener {
                        if (!controlStyle || !selected) write(option, value.toFloat())
                        buildSection()
                    }
                    chips.addView(chip)
                }
                card.addView(chips, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(12) })
                if (tourInspired) {
                    card.addView(text("Road swipe", 16f, HELP, bold = true).apply { setPadding(0, dp(12), 0, 0) })
                    val focus = FlowRow(activity, dp(8), dp(8))
                    listOf(TourSettings.DRIFT_TOUR_STEERING to "Steering",
                        TourSettings.DRIFT_TOUR to "Drifting").forEach { (value, label) ->
                        val picked = value == current
                        focus.addView(chip(label, picked).apply {
                            isEnabled = enabled
                            contentDescription = "Tour: $label" + if (picked) ", selected" else ""
                            setOnClickListener {
                                write(option, value.toFloat())
                                buildSection()
                            }
                        })
                    }
                    card.addView(focus, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(8) })
                }
                if (controlStyle) {
                    card.addView(ControlPreviewView(activity, current),
                        LinearLayout.LayoutParams(-1, dp(116)).apply { topMargin = dp(10) })
                }
            }
        }
        if (!enabled) card.alpha = .7f
        return card
    }

    private fun link(entry: GameSettings.Link): View {
        val card = card()
        val top = LinearLayout(activity).apply { gravity = Gravity.CENTER_VERTICAL }
        top.addView(text(entry.label, 19f, LABEL, bold = true), LinearLayout.LayoutParams(0, -2, 1f))
        top.addView(text("›", 28f, VALUE, bold = true).apply { setPadding(dp(12), 0, 0, 0) })
        card.addView(top)
        entry.help?.let { card.addView(text(it, 16f, HELP).apply { setPadding(0, dp(6), 0, 0); setLineSpacing(0f, 1.15f) }) }
        card.minimumHeight = dp(56)
        card.isClickable = true
        card.background = android.graphics.drawable.RippleDrawable(
            android.content.res.ColorStateList.valueOf(0x33ffffff), rounded(CARD, 14, CARD_EDGE), null)
        card.setOnClickListener { if (entry.open(activity)) dialog?.dismiss() }
        return card
    }

    private fun dependents(option: GameSettings.Option) =
        GameSettings.sections[section].entries.any { it is GameSettings.Option && it.shownIf != null && it !== option }

    private fun format(option: GameSettings.Option, value: Float): String = when {
        option.percent -> "${(value * 100).roundToInt()}%"
        option.step >= 1f -> value.roundToInt().toString() + option.unit
        else -> "%.2f".format(value)
    }

    private fun text(value: String, size: Float, color: Int, bold: Boolean = false) = TextView(activity).apply {
        text = value
        textSize = size
        setTextColor(color)
        typeface = if (bold) kit.textBold else kit.text
    }

    private fun rounded(fill: Int, radius: Int, stroke: Int?, strokeDp: Int = 1) = GradientDrawable().apply {
        val cut = dp(minOf(radius, 10)).toFloat()
        cornerRadii = floatArrayOf(cut, cut, 0f, 0f, cut, cut, 0f, 0f)
        setColor(fill)
        if (stroke != null) setStroke(dp(strokeDp), stroke)
    }

    // Preserve native Button text layout, focus and semantics over Game Select's actual angled artwork.
    private fun raceButton(selected: Boolean) = object : GradientDrawable() {
        init { setColor(if (selected) SELECTED else CARD) }
        override fun draw(canvas: android.graphics.Canvas) {
            val box = android.graphics.RectF(bounds)
            box.inset(dp(2).toFloat(), dp(2).toFloat())
            box.bottom -= dp(4)
            kit.angledButton(canvas, box, "", if (selected) UiKit.Style.SELECTED else UiKit.Style.GLASS,
                android.R.attr.state_pressed in state)
        }
        override fun isStateful() = true
        override fun onStateChange(stateSet: IntArray): Boolean {
            invalidateSelf()
            return true
        }
    }

    /** A tab or choice: picked is solid gold with a tick; the rest are outlined. 48 dp tall at least. */
    private fun chip(label: String, selected: Boolean) = Button(activity).apply {
        text = if (selected) "✓  $label" else label
        isAllCaps = false
        textSize = 17f
        typeface = kit.display
        minHeight = dp(48)
        minimumHeight = dp(48)
        minWidth = dp(48)
        minimumWidth = dp(48)
        setPadding(dp(16), dp(8), dp(16), dp(8))
        setTextColor(if (selected) SELECTED_INK else LABEL)
        background = raceButton(selected)
        stateListAnimator = null
        isSelected = selected
    }

    companion object {
        // The palette. Every text colour is checked against CARD and BACKGROUND (SettingsScreenTest).
        val BACKGROUND = Color.rgb(0x0b, 0x15, 0x30)
        val CARD = Color.rgb(0x16, 0x24, 0x4a)
        val CARD_EDGE = Color.rgb(0x33, 0x4a, 0x80)
        val LABEL = Color.WHITE
        val HELP = Color.rgb(0xdc, 0xe5, 0xf5)
        val HEADING = Color.rgb(0xff, 0xe2, 0x7a)
        val VALUE = Color.rgb(0xff, 0xe2, 0x7a)
        val NOTE = Color.rgb(0xff, 0xd2, 0x7a)
        val SELECTED = Brand.GOLD
        val SELECTED_INK = Color.rgb(0x0b, 0x15, 0x30)
        val OUTLINE = Color.rgb(0xb4, 0xc4, 0xe4)
        /** Widest the content column gets (landscape, tablets). */
        const val COLUMN_DP = 760
    }

    /** ON / OFF, said in words and colour: on is solid gold, off is outlined. Reads as a switch to TalkBack. */
    private inner class OnOff(context: android.content.Context, label: String, on: Boolean,
                              private val changed: (Boolean) -> Unit) : Button(context) {
        var on = on
            private set

        init {
            isAllCaps = false
            textSize = 17f
            typeface = kit.textBold
            minHeight = dp(48)
            minimumHeight = dp(48)
            minWidth = dp(88)
            minimumWidth = dp(88)
            setPadding(dp(14), dp(8), dp(14), dp(8))
            stateListAnimator = null
            contentDescription = label
            setOnClickListener { set(!this.on); changed(this.on) }
            ViewCompat.setAccessibilityDelegate(this, object : androidx.core.view.AccessibilityDelegateCompat() {
                override fun onInitializeAccessibilityNodeInfo(host: View,
                                                               info: androidx.core.view.accessibility.AccessibilityNodeInfoCompat) {
                    super.onInitializeAccessibilityNodeInfo(host, info)
                    info.className = "android.widget.Switch"
                    info.isCheckable = true
                    info.isChecked = this@OnOff.on
                }
            })
            set(on)
        }

        fun set(value: Boolean) {
            on = value
            text = if (value) "ON" else "OFF"
            setTextColor(if (value) SELECTED_INK else LABEL)
            background = raceButton(value)
            isSelected = value
        }
    }
}

/** Lays its children out left to right, wrapping onto new rows; [gap] between, [rowGap] between rows. */
internal class FlowRow(context: android.content.Context, private val gap: Int, private val rowGap: Int) :
    android.view.ViewGroup(context) {
    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val maxWidth = View.MeasureSpec.getSize(widthMeasureSpec) - paddingLeft - paddingRight
        var x = 0
        var rowHeight = 0
        var height = 0
        val childSpec = View.MeasureSpec.makeMeasureSpec(maxWidth, View.MeasureSpec.AT_MOST)
        for (i in 0 until childCount) {
            val child = getChildAt(i)
            if (child.visibility == View.GONE) continue
            child.measure(childSpec, View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED))
            if (x > 0 && x + child.measuredWidth > maxWidth) {
                height += rowHeight + rowGap
                x = 0
                rowHeight = 0
            }
            x += child.measuredWidth + gap
            rowHeight = maxOf(rowHeight, child.measuredHeight)
        }
        height += rowHeight
        setMeasuredDimension(View.MeasureSpec.getSize(widthMeasureSpec), height + paddingTop + paddingBottom)
    }

    override fun onLayout(changed: Boolean, l: Int, t: Int, r: Int, b: Int) {
        val maxWidth = r - l - paddingLeft - paddingRight
        var x = 0
        var y = paddingTop
        var rowHeight = 0
        for (i in 0 until childCount) {
            val child = getChildAt(i)
            if (child.visibility == View.GONE) continue
            if (x > 0 && x + child.measuredWidth > maxWidth) {
                y += rowHeight + rowGap
                x = 0
                rowHeight = 0
            }
            child.layout(paddingLeft + x, y, paddingLeft + x + child.measuredWidth, y + child.measuredHeight)
            x += child.measuredWidth + gap
            rowHeight = maxOf(rowHeight, child.measuredHeight)
        }
    }
}
