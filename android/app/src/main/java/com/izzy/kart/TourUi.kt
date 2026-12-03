package com.izzy.kart

import android.content.Context
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.core.graphics.Insets
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import com.izzy.kart.TourState.Companion as S

/**
 * Everything drawn over the game on Android: race controls, the pause sheet,
 * and touch menus for the title, mode, driver and course screens. The stock
 * menus keep running underneath; these screens only ask the game thread to
 * walk the stock cursor somewhere (see TourMenu.c), so the game stays in charge
 * of what is selected.
 */
internal class TourUi(context: Context, private val host: Host) {
    interface Host {
        fun goal(kind: Int, value: Int, confirm: Boolean = false)
        fun press(button: Int) = goal(S.GOAL_PRESS, button)
        fun choosePause(option: Int)
        fun names(kind: Int): Array<String>
        fun openSettings()
        fun manualDrift(held: Boolean)
        val touchMenus: Boolean
        val manualDrifting: Boolean
    }

    private val density = context.resources.displayMetrics.density
    private fun dp(value: Int) = (value * density).toInt()
    private val yellow = Color.rgb(255, 213, 61)
    private val ink = Color.rgb(232, 240, 243)
    private val muted = Color.rgb(150, 170, 180)
    private var insets = Insets.NONE

    val root = FrameLayout(context)
    lateinit var surface: GestureSurface
        private set

    private val raceLayer = FrameLayout(context)
    private val pauseButton = roundButton(context, "II", 44)
    private val driftButton = roundButton(context, "DRIFT", 76)
    private val genericLayer = FrameLayout(context)
    private val genericBack = chip(context, "Back")
    private val sheet = FrameLayout(context)
    private val sheetCard = LinearLayout(context)
    private val panel = FrameLayout(context)
    private val panelContent = LinearLayout(context)

    private var panelKey = ""
    private var sheetKey = ""
    private val highlight = mutableListOf<() -> Unit>()
    private var state = TourState(IntArray(0))

    fun attach(surface: GestureSurface) {
        this.surface = surface
        root.addView(surface, FrameLayout.LayoutParams(-1, -1))

        pauseButton.setOnClickListener { host.press(S.START) }
        pauseButton.contentDescription = "Pause"
        raceLayer.addView(pauseButton, FrameLayout.LayoutParams(dp(44), dp(44), Gravity.TOP or Gravity.START))
        driftButton.contentDescription = "Drift"
        driftButton.setOnTouchListener { view, e ->
            val held = e.actionMasked != MotionEvent.ACTION_UP && e.actionMasked != MotionEvent.ACTION_CANCEL
            view.isPressed = held
            host.manualDrift(held)
            true
        }
        raceLayer.addView(driftButton, FrameLayout.LayoutParams(dp(76), dp(76), Gravity.BOTTOM or Gravity.END))
        root.addView(raceLayer, FrameLayout.LayoutParams(-1, -1))

        genericBack.setOnClickListener { host.press(S.B) }
        genericLayer.addView(genericBack, FrameLayout.LayoutParams(-2, -2, Gravity.BOTTOM or Gravity.START))
        root.addView(genericLayer, FrameLayout.LayoutParams(-1, -1))

        sheet.setBackgroundColor(0x99000000.toInt())
        sheet.isClickable = true // swallow taps so they never reach the steering surface
        sheetCard.orientation = LinearLayout.VERTICAL
        sheetCard.background = rounded(Color.rgb(20, 32, 42), 22, Color.rgb(57, 77, 89))
        sheetCard.setPadding(dp(20), dp(18), dp(20), dp(14))
        sheet.addView(sheetCard, FrameLayout.LayoutParams(-1, -2, Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL))
        root.addView(sheet, FrameLayout.LayoutParams(-1, -1))

        panel.background = GradientDrawable(GradientDrawable.Orientation.TL_BR,
            intArrayOf(Color.rgb(15, 35, 48), Color.rgb(7, 14, 23)))
        panel.isClickable = true
        panelContent.orientation = LinearLayout.VERTICAL
        panel.addView(panelContent, FrameLayout.LayoutParams(-1, -1))
        root.addView(panel, FrameLayout.LayoutParams(-1, -1))

        ViewCompat.setOnApplyWindowInsetsListener(root) { _, windowInsets ->
            insets = windowInsets.getInsets(WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout())
            applyInsets()
            windowInsets
        }
        root.addOnLayoutChangeListener { _, l, t, r, b, ol, ot, or_, ob ->
            if (r - l != or_ - ol || b - t != ob - ot) panelKey = ""
        }
        hideAll()
    }

    private fun applyInsets() {
        val m = dp(12)
        raceLayer.setPadding(insets.left + m, insets.top + m, insets.right + m, insets.bottom + m)
        genericLayer.setPadding(insets.left + m, insets.top + m, insets.right + m, insets.bottom + m)
        sheet.setPadding(insets.left + m, insets.top + m, insets.right + m, insets.bottom + m)
        panelContent.setPadding(insets.left + dp(18), insets.top + dp(14), insets.right + dp(18), insets.bottom + dp(14))
        if (::surface.isInitialized) surface.bottomInset = insets.bottom
    }

    fun hideAll() {
        listOf(surface, raceLayer, genericLayer, sheet, panel).forEach { it.visibility = View.GONE }
        panelKey = ""
        sheetKey = ""
    }

    /** Called on the UI thread every refresh with the game's latest snapshot. */
    fun update(next: TourState, driving: Boolean) {
        state = next
        val menus = host.touchMenus
        val screen = next.screen
        val race = screen == S.RACE
        surface.visibility = visible(driving || (menus && (screen == S.OTHER || screen == S.RESULTS)))
        surface.hint = when {
            driving && !next.started -> "Drag to steer  ·  Tap or flick to use items"
            driving -> null
            screen == S.RESULTS -> "Tap to continue  ·  Swipe to move"
            else -> "Tap to select  ·  Swipe to move"
        }
        raceLayer.visibility = visible(race)
        pauseButton.visibility = visible(race)
        driftButton.visibility = visible(driving && host.manualDrifting)
        genericLayer.visibility = visible(menus && (screen == S.OTHER || screen == S.RESULTS))

        val paused = screen == S.PAUSED && menus
        sheet.visibility = visible(paused)
        if (paused) buildSheet(next.mode) else sheetKey = ""

        val menuPanel = menus && screen in setOf(S.TITLE, S.MODE_MENU, S.DRIVER, S.COURSE_MENU)
        panel.visibility = visible(menuPanel)
        if (menuPanel) {
            val key = panelKey(next)
            if (key != panelKey) {
                panelKey = key
                buildPanel(next)
            }
            highlight.forEach { it() }
        } else panelKey = ""
    }

    private fun visible(show: Boolean) = if (show) View.VISIBLE else View.GONE

    // ---- Pause sheet -------------------------------------------------------

    private fun buildSheet(mode: Int) {
        val key = "pause:$mode"
        if (key == sheetKey) return
        sheetKey = key
        sheetCard.removeAllViews()
        sheetCard.addView(text("Paused", 24f, Color.WHITE, bold = true).apply { setPadding(0, 0, 0, dp(10)) })
        S.pauseOptions(mode).forEachIndexed { index, label ->
            val button = if (index == 0) primary(label) else secondary(label)
            button.setOnClickListener { host.choosePause(index) }
            sheetCard.addView(button, LinearLayout.LayoutParams(-1, dp(52)).apply { topMargin = dp(6) })
        }
        val settings = flat("Settings")
        settings.setOnClickListener { host.openSettings() }
        sheetCard.addView(settings, LinearLayout.LayoutParams(-1, dp(48)).apply { topMargin = dp(6) })
    }

    // ---- Menu panels -------------------------------------------------------

    private fun panelKey(s: TourState): String {
        val names = if (s.screen == S.COURSE_MENU) host.names(0).joinToString("|") + host.names(1).joinToString("|") else ""
        val landscape = root.width > root.height
        return listOf(s.screen, s.step, s.mode, s.players, s.modeCount, s.subCount, s.modeColumn,
            s.cup, s.cupCount, s.courseCount, landscape, names.hashCode()).joinToString(":")
    }

    private fun buildPanel(s: TourState) {
        highlight.clear()
        panelContent.removeAllViews()
        when (s.screen) {
            S.TITLE -> titlePanel()
            S.MODE_MENU -> modePanel(s)
            S.DRIVER -> driverPanel(s)
            S.COURSE_MENU -> coursePanel(s)
        }
    }

    private fun header(title: String, subtitle: String?, back: Boolean) {
        val row = LinearLayout(panelContent.context).apply { gravity = Gravity.CENTER_VERTICAL }
        if (back) {
            val backButton = chip(row.context, "‹  Back")
            backButton.setOnClickListener { host.press(S.B) }
            row.addView(backButton)
        }
        val titles = LinearLayout(row.context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(if (back) dp(12) else 0, 0, 0, 0)
        }
        titles.addView(text("SPAGHETTI KART  /  TOUR", 11f, yellow, bold = true).apply { letterSpacing = .12f })
        titles.addView(text(title, 26f, Color.WHITE, bold = true))
        subtitle?.let { titles.addView(text(it, 14f, muted)) }
        row.addView(titles, LinearLayout.LayoutParams(0, -2, 1f))
        val gear = chip(row.context, "⚙")
        gear.contentDescription = "Settings"
        gear.setOnClickListener { host.openSettings() }
        row.addView(gear)
        panelContent.addView(row, LinearLayout.LayoutParams(-1, -2))
    }

    private fun footer(label: String?, enabled: Boolean = true, action: () -> Unit) {
        if (label == null) return
        val button = primary(label)
        button.isEnabled = enabled
        button.alpha = if (enabled) 1f else .45f
        button.setOnClickListener { action() }
        panelContent.addView(button, LinearLayout.LayoutParams(-1, dp(56)).apply { topMargin = dp(12) })
    }

    private fun titlePanel() {
        val body = LinearLayout(panelContent.context).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
        }
        body.addView(text("SPAGHETTI KART", 15f, yellow, bold = true).apply {
            letterSpacing = .2f
            gravity = Gravity.CENTER
        })
        body.addView(text("TOUR", 64f, Color.WHITE, bold = true).apply {
            typeface = Typeface.create("sans-serif-condensed", Typeface.BOLD_ITALIC)
            gravity = Gravity.CENTER
        })
        body.addView(text("Tap anywhere to start", 18f, ink).apply {
            gravity = Gravity.CENTER
            setPadding(0, dp(28), 0, 0)
        })
        val gear = chip(body.context, "⚙  Settings")
        gear.setOnClickListener { host.openSettings() }
        body.addView(gear, LinearLayout.LayoutParams(-2, -2).apply {
            gravity = Gravity.CENTER_HORIZONTAL
            topMargin = dp(36)
        })
        body.setOnClickListener { host.press(S.A) }
        panelContent.addView(body, LinearLayout.LayoutParams(-1, 0, 1f))
    }

    private fun modePanel(s: TourState) {
        val sub = s.step == S.MAIN_SUB || s.step == S.MAIN_SUB_BACK
        val ok = s.step == S.MAIN_OK || s.step == S.MAIN_OK_BACK
        val mode = s.modeId(s.modeColumn)
        header(if (sub || ok) S.MODE_NAMES[mode] ?: "Mode" else "Choose a mode",
            if (sub) "Pick a class" else if (ok) "Ready when you are" else null, back = true)

        val scroll = ScrollView(panelContent.context).apply { isFillViewport = true }
        val list = LinearLayout(scroll.context).apply { orientation = LinearLayout.VERTICAL }
        scroll.addView(list)

        // Players: the base game's VS and Battle need two or more.
        list.addView(text("Players", 13f, muted, bold = true).apply { setPadding(0, dp(14), 0, dp(6)) })
        val players = LinearLayout(list.context)
        for (n in 1..4) {
            val option = tile(players.context, "${n}P", null, null)
            option.setOnClickListener { host.goal(S.GOAL_PLAYERS, n) }
            highlight += { mark(option, state.players == n, false) }
            players.addView(option, LinearLayout.LayoutParams(0, dp(52), 1f).apply { marginEnd = if (n < 4) dp(8) else 0 })
        }
        list.addView(players)

        list.addView(text("Mode", 13f, muted, bold = true).apply { setPadding(0, dp(16), 0, dp(6)) })
        val modes = LinearLayout(list.context).apply {
            orientation = if (root.width > root.height) LinearLayout.HORIZONTAL else LinearLayout.VERTICAL
        }
        for (column in 0 until s.modeCount) {
            val id = s.modeId(column)
            val option = tile(modes.context, S.MODE_NAMES[id] ?: "Mode", S.MODE_BLURBS[id], null)
            option.setOnClickListener { host.goal(S.GOAL_MODE, column, confirm = true) }
            highlight += {
                val chosen = state.step != S.MAIN_PLAYERS && state.modeColumn == column
                mark(option, chosen, chosen && state.step != S.MAIN_MODE)
            }
            val params = if (modes.orientation == LinearLayout.HORIZONTAL)
                LinearLayout.LayoutParams(0, dp(96), 1f).apply { marginEnd = dp(8) }
            else LinearLayout.LayoutParams(-1, dp(84)).apply { bottomMargin = dp(8) }
            modes.addView(option, params)
        }
        list.addView(modes)

        if ((sub || ok) && mode != S.BATTLE) {
            list.addView(text(if (mode == S.TIME_TRIALS) "Time Trials" else "Class", 13f, muted, bold = true)
                .apply { setPadding(0, dp(16), 0, dp(6)) })
            val classes = LinearLayout(list.context)
            val names = S.classNames(mode, s.subCount)
            names.forEachIndexed { index, label ->
                val option = tile(classes.context, label, null, null)
                option.setOnClickListener { host.goal(S.GOAL_SUB, index, confirm = true) }
                highlight += { mark(option, state.subColumn == index, ok && state.subColumn == index) }
                classes.addView(option, LinearLayout.LayoutParams(0, dp(60), 1f)
                    .apply { marginEnd = if (index < names.lastIndex) dp(8) else 0 })
            }
            list.addView(classes)
        }

        if (s.step == S.MAIN_PLAYERS) {
            val links = LinearLayout(list.context).apply { setPadding(0, dp(18), 0, 0) }
            val options = flat("Game options")
            options.setOnClickListener { host.press(S.L) }
            val data = flat("Records")
            data.setOnClickListener { host.press(S.R) }
            links.addView(options, LinearLayout.LayoutParams(0, dp(48), 1f))
            links.addView(data, LinearLayout.LayoutParams(0, dp(48), 1f))
            list.addView(links)
        }
        panelContent.addView(scroll, LinearLayout.LayoutParams(-1, 0, 1f))

        when {
            ok -> footer("Start") { host.press(S.A) }
            sub -> footer("Choose ${S.classNames(mode, s.subCount).getOrElse(s.subColumn) { "" }}") {
                host.goal(S.GOAL_SUB, state.subColumn, confirm = true)
            }
            else -> footer("Choose ${S.MODE_NAMES[mode] ?: "mode"}") {
                host.goal(S.GOAL_MODE, state.modeColumn, confirm = true)
            }
        }
    }

    private fun driverPanel(s: TourState) {
        header("Choose your driver", "Tap a driver, then continue", back = true)
        val landscape = root.width > root.height
        val columns = if (landscape) 4 else 2
        val grid = LinearLayout(panelContent.context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(0, dp(12), 0, 0)
        }
        for (row in 0 until 8 / columns) {
            val line = LinearLayout(grid.context)
            for (col in 0 until columns) {
                val slot = row * columns + col + 1
                val index = slot - 1
                val option = tile(line.context, S.DRIVERS[index], S.DRIVER_WEIGHT[index], S.DRIVER_COLORS[index])
                option.setOnClickListener {
                    val already = state.gridCursor == slot
                    host.goal(S.GOAL_DRIVER, slot, confirm = already)
                }
                highlight += {
                    val cursor = state.gridCursor == slot
                    mark(option, cursor, cursor && (state.gridSelected || state.step != S.DRIVER_GRID))
                }
                line.addView(option, LinearLayout.LayoutParams(0, -1, 1f).apply {
                    marginEnd = if (col < columns - 1) dp(8) else 0
                })
            }
            grid.addView(line, LinearLayout.LayoutParams(-1, 0, 1f).apply { bottomMargin = dp(8) })
        }
        panelContent.addView(grid, LinearLayout.LayoutParams(-1, 0, 1f))
        val picked = s.gridSelected || s.step != S.DRIVER_GRID
        val name = S.DRIVERS.getOrElse(s.gridCursor - 1) { "driver" }
        when {
            s.step != S.DRIVER_GRID -> footer("Continue with $name") { host.press(S.A) }
            picked -> footer("Waiting for the other players", enabled = false) {}
            else -> footer("Choose $name") { host.goal(S.GOAL_DRIVER, state.gridCursor, confirm = true) }
        }
    }

    private fun coursePanel(s: TourState) {
        val cups = host.names(0)
        val tracks = host.names(1)
        val gp = s.mode == S.GRAND_PRIX
        val listing = s.step == S.COURSE_LIST || s.step == S.COURSE_BATTLE ||
            (s.step == S.COURSE_OK && !gp)
        val ok = s.step == S.COURSE_OK
        val cupName = cups.getOrElse(s.cup) { "Cup" }
        header(if (listing) cupName else "Choose a cup",
            if (gp) "Four races in a row" else if (listing) "Pick a course" else null, back = true)

        val scroll = ScrollView(panelContent.context).apply { isFillViewport = true }
        val list = LinearLayout(scroll.context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(0, dp(12), 0, 0)
        }
        scroll.addView(list)
        val landscape = root.width > root.height
        val columns = if (landscape) 3 else 2

        if (!listing && s.step != S.COURSE_BATTLE) {
            val count = s.cupCount.coerceAtMost(cups.size)
            var line: LinearLayout? = null
            for (index in 0 until count) {
                if (index % columns == 0) {
                    line = LinearLayout(list.context)
                    list.addView(line, LinearLayout.LayoutParams(-1, dp(if (landscape) 92 else 108)).apply { bottomMargin = dp(8) })
                }
                val option = tile(list.context, cups[index], null, null)
                option.setOnClickListener { host.goal(S.GOAL_CUP, index, confirm = true) }
                highlight += { mark(option, state.cup == index, ok && state.cup == index) }
                line!!.addView(option, LinearLayout.LayoutParams(0, -1, 1f).apply { marginEnd = dp(8) })
            }
            val remainder = count % columns
            if (remainder != 0) repeat(columns - remainder) {
                line?.addView(View(list.context), LinearLayout.LayoutParams(0, -1, 1f).apply { marginEnd = dp(8) })
            }
            if (gp && ok) {
                list.addView(text("Courses", 13f, muted, bold = true).apply { setPadding(0, dp(12), 0, dp(4)) })
                tracks.forEachIndexed { i, track -> list.addView(text("${i + 1}.  $track", 16f, ink).apply {
                    setPadding(0, dp(4), 0, dp(4))
                }) }
            }
        } else {
            (if (s.courseCount > 0) tracks.take(s.courseCount) else tracks.toList()).forEachIndexed { index, track ->
                val option = tile(list.context, track, null, null)
                option.setOnClickListener { host.goal(S.GOAL_COURSE, index, confirm = true) }
                highlight += { mark(option, state.course == index, ok && state.course == index) }
                list.addView(option, LinearLayout.LayoutParams(-1, dp(72)).apply { bottomMargin = dp(8) })
            }
        }
        panelContent.addView(scroll, LinearLayout.LayoutParams(-1, 0, 1f))

        when {
            ok -> footer("Race!") { host.press(S.A) }
            listing -> footer("Choose ${tracks.getOrElse(s.course) { "course" }}") {
                host.goal(S.GOAL_COURSE, state.course, confirm = true)
            }
            else -> footer(if (gp) "Choose $cupName" else "Open $cupName") {
                host.goal(S.GOAL_CUP, state.cup, confirm = true)
            }
        }
    }

    // ---- Small view helpers ------------------------------------------------

    private fun text(value: String, size: Float, color: Int, bold: Boolean = false) =
        TextView(panelContent.context).apply {
            text = value
            textSize = size
            setTextColor(color)
            if (bold) typeface = Typeface.DEFAULT_BOLD
        }

    private fun rounded(fill: Int, radius: Int, stroke: Int? = null, strokeWidth: Int = 1) = GradientDrawable().apply {
        cornerRadius = dp(radius).toFloat()
        setColor(fill)
        if (stroke != null) setStroke(dp(strokeWidth), stroke)
    }

    /** A selectable card. Its accent bar, if any, is original UI art, not game art. */
    private fun tile(context: Context, title: String, subtitle: String?, accent: Int?): LinearLayout =
        LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            isClickable = true
            isFocusable = true
            setPadding(dp(10), dp(8), dp(10), dp(8))
            if (accent != null) {
                addView(TextView(context).apply {
                    text = title.take(1)
                    textSize = 30f
                    gravity = Gravity.CENTER
                    typeface = Typeface.DEFAULT_BOLD
                    setTextColor(if (Color.luminance(accent) > .6f) Color.rgb(30, 30, 30) else Color.WHITE)
                    background = GradientDrawable().apply {
                        shape = GradientDrawable.OVAL
                        setColor(accent)
                    }
                }, LinearLayout.LayoutParams(dp(58), dp(58)).apply { bottomMargin = dp(8) })
            }
            addView(TextView(context).apply {
                text = title
                textSize = 18f
                gravity = Gravity.CENTER
                typeface = Typeface.DEFAULT_BOLD
                setTextColor(Color.WHITE)
                tag = "title"
            })
            if (subtitle != null) addView(TextView(context).apply {
                text = subtitle
                textSize = 12f
                gravity = Gravity.CENTER
                setTextColor(muted)
            })
            mark(this, false, false)
        }

    /** cursor: the stock menu's cursor is here. picked: it has been confirmed. */
    private fun mark(view: View, cursor: Boolean, picked: Boolean) {
        val fill = when {
            picked -> Color.rgb(74, 62, 14)
            cursor -> Color.rgb(36, 56, 70)
            else -> Color.rgb(24, 39, 51)
        }
        val stroke = if (cursor || picked) yellow else Color.rgb(57, 77, 89)
        view.background = rounded(fill, 16, stroke, if (cursor || picked) 3 else 1)
        view.isSelected = cursor
        (view as? ViewGroup)?.findViewWithTag<TextView>("title")?.let {
            val base = it.text.toString().removeSuffix("  ✓")
            it.text = if (picked) "$base  ✓" else base
        }
    }

    private fun primary(label: String) = Button(panelContent.context).apply {
        text = label
        isAllCaps = false
        textSize = 17f
        typeface = Typeface.DEFAULT_BOLD
        setTextColor(Color.BLACK)
        background = rounded(yellow, 16)
        stateListAnimator = null
    }

    private fun secondary(label: String) = Button(panelContent.context).apply {
        text = label
        isAllCaps = false
        textSize = 16f
        setTextColor(Color.WHITE)
        background = rounded(Color.rgb(36, 56, 70), 16, Color.rgb(57, 77, 89))
        stateListAnimator = null
    }

    private fun flat(label: String) = Button(panelContent.context).apply {
        text = label
        isAllCaps = false
        textSize = 15f
        setTextColor(yellow)
        background = null
        stateListAnimator = null
    }

    private fun chip(context: Context, label: String) = Button(context).apply {
        text = label
        isAllCaps = false
        textSize = 15f
        minWidth = dp(48)
        minHeight = dp(44)
        minimumWidth = dp(48)
        minimumHeight = dp(44)
        setPadding(dp(14), 0, dp(14), 0)
        setTextColor(Color.WHITE)
        background = rounded(0xcc17202a.toInt(), 22, Color.rgb(57, 77, 89))
        stateListAnimator = null
    }

    private fun roundButton(context: Context, label: String, size: Int) = Button(context).apply {
        text = label
        isAllCaps = false
        textSize = if (size < 60) 15f else 14f
        typeface = Typeface.DEFAULT_BOLD
        setTextColor(Color.WHITE)
        setPadding(0, 0, 0, 0)
        minWidth = 0
        minHeight = 0
        minimumWidth = 0
        minimumHeight = 0
        background = GradientDrawable().apply {
            shape = GradientDrawable.OVAL
            setColor(0x9917202a.toInt())
            setStroke(dp(2), 0x66ffffff)
        }
        backgroundTintList = null
        stateListAnimator = null
    }
}
