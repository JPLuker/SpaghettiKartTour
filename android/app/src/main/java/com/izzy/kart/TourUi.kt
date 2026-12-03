package com.izzy.kart

import android.content.Context
import android.app.AlertDialog
import android.graphics.Color
import android.graphics.Rect
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.widget.Button
import android.widget.LinearLayout
import android.widget.FrameLayout
import androidx.core.graphics.Insets
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import com.izzy.kart.TourState.Companion as S

/**
 * Everything over the game on Android: the race's pause and Drift controls,
 * and ClassicMenuView, which draws the title, menus and pause screen with the
 * game's own art. The stock menus keep running underneath; touches set their
 * state directly (see TourMenu.c), so the game stays in charge of selection.
 */
internal class TourUi(context: Context, private val host: Host) {
    interface Host {
        fun goal(kind: Int, value: Int, confirm: Boolean = false)
        fun press(button: Int) = goal(S.GOAL_PRESS, button)
        fun choosePause(option: Int)
        fun names(kind: Int): Array<String>
        fun openSettings()
        fun manualDrift(held: Boolean)
        fun swipeDrift()
        /** Space the race HUD should leave clear at each edge, in pixels of a [width]x[height] screen. */
        fun safeArea(top: Int, bottom: Int, left: Int, right: Int, width: Int, height: Int, rowY: Float)
        val driftButton: Boolean
        val driftSwipe: Boolean
    }

    private val density = context.resources.displayMetrics.density
    private fun dp(value: Int) = (value * density).toInt()
    private var insets = Insets.NONE

    val root = FrameLayout(context)
    lateinit var surface: GestureSurface
        private set

    private val raceLayer = FrameLayout(context)
    private val pauseButton = HudPauseButton(context)
    private val driftButton = roundButton(context, "DRIFT", 76)
    private val driftZone = DriftZone(context) { host.swipeDrift() }
    private val genericLayer = FrameLayout(context)
    private val genericBack = chip(context, "Back")
    private val resultsNext = bigButton(context, "Next Race")
    private val resultsOptions = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }
    private var shownOptions = -1
    private var shownCursor = -1
    private var state = TourState(IntArray(0))
    private val menus = ClassicMenuView(context, host)
    private val coach = PracticeCoach(context, host)
    private var cups: Array<String> = emptyArray()
    private var tracks: Array<String> = emptyArray()
    private var namedCup = -2

    fun attach(surface: GestureSurface) {
        this.surface = surface
        root.addView(surface, FrameLayout.LayoutParams(-1, -1))

        pauseButton.setOnClickListener { host.press(S.START) }
        // Placed by applyInsets, in line with the game's LAP and TIME.
        root.addView(pauseButton, FrameLayout.LayoutParams(dp(PAUSE_SIZE), dp(PAUSE_SIZE), Gravity.TOP or Gravity.START))
        driftButton.contentDescription = "Drift"
        driftButton.setOnTouchListener { view, e ->
            val held = e.actionMasked != MotionEvent.ACTION_UP && e.actionMasked != MotionEvent.ACTION_CANCEL
            view.isPressed = held
            host.manualDrift(held)
            true
        }
        raceLayer.addView(driftButton, FrameLayout.LayoutParams(dp(76), dp(76), Gravity.BOTTOM or Gravity.END))
        // Beside the button, inside the strip the HUD already keeps clear.
        raceLayer.addView(driftZone, FrameLayout.LayoutParams(dp(84), dp(76), Gravity.BOTTOM or Gravity.END).apply {
            marginEnd = dp(76 + 8)
        })
        root.addView(raceLayer, FrameLayout.LayoutParams(-1, -1))
        root.addView(coach.layer, FrameLayout.LayoutParams(-1, -1))

        genericBack.setOnClickListener { back() }
        genericLayer.addView(genericBack, FrameLayout.LayoutParams(-2, -2, Gravity.BOTTOM or Gravity.START))
        // Results: one obvious way on, and Time Trials' end menu as direct taps.
        resultsNext.setOnClickListener { host.press(S.A) }
        genericLayer.addView(resultsNext, FrameLayout.LayoutParams(-2, dp(56), Gravity.BOTTOM or Gravity.END))
        genericLayer.addView(resultsOptions, FrameLayout.LayoutParams(dp(260), -2, Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL).apply {
            bottomMargin = dp(64)
        })
        root.addView(genericLayer, FrameLayout.LayoutParams(-1, -1))

        root.addView(menus, FrameLayout.LayoutParams(-1, -1))

        ViewCompat.setOnApplyWindowInsetsListener(root) { _, windowInsets ->
            insets = windowInsets.getInsets(WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout())
            applyInsets()
            windowInsets
        }
        root.addOnLayoutChangeListener { _, _, _, _, _, _, _, _, _ -> applyInsets() }
        hideAll()
    }

    private fun applyInsets() {
        val m = dp(10)
        raceLayer.setPadding(insets.left + m, insets.top + m, insets.right + m, insets.bottom + m)
        genericLayer.setPadding(insets.left + m, insets.top + m, insets.right + m, insets.bottom + m)
        val width = root.width
        val height = root.height
        if (width <= 0 || height <= 0) return
        // One top row: pause, LAP and TIME share a baseline inside the safe
        // area. The bottom group (place, minimap, speedometer) stays above the
        // gesture area and the Drift button.
        val row = HudRow.layout(width, height, insets.left, insets.top, m, dp(PAUSE_SIZE))
        (pauseButton.layoutParams as FrameLayout.LayoutParams).let {
            if (it.leftMargin != row.pauseLeft || it.topMargin != row.pauseTop) {
                it.leftMargin = row.pauseLeft
                it.topMargin = row.pauseTop
                pauseButton.layoutParams = it
            }
        }
        host.safeArea(row.safeTop, insets.bottom + m + dp(84), insets.left, insets.right, width, height, row.rowY)
        coach.place(row.pauseTop + row.pauseSize + dp(12), width - dp(32))
    }

    /** The swipe-drift area, in root coordinates (for tests). */
    internal fun driftZoneBounds(): Rect = Rect().also { driftZone.getHitRect(it); it.offset(raceLayer.left, raceLayer.top) }

    fun hideAll() {
        listOf(surface, raceLayer, pauseButton, coach.layer, genericLayer, menus).forEach { it.visibility = View.GONE }
    }

    /** Practice Drive's prompts, fed every refresh with the live steering value. */
    fun coach(next: TourState, steer: Int) {
        val label = when {
            host.driftButton && host.driftSwipe -> "Hold DRIFT, or swipe down on SWIPE, while you turn."
            host.driftButton -> "Hold DRIFT while you turn; let go to stop."
            else -> "Swipe down on DRIFT while you turn. It lets go when you straighten out."
        }
        coach.update(next, steer, host.driftButton || host.driftSwipe, label)
    }

    fun itemGesture(direction: Int) = coach.itemGesture(direction)

    /** Called on the UI thread every refresh with the game's latest snapshot. */
    fun update(next: TourState, driving: Boolean) {
        val screen = next.screen
        val race = screen == S.RACE
        state = next
        val options = if (screen == S.RESULTS) next.resultOptions else 0
        // On results the buttons are the controls; the swipe/tap layer only
        // stays for the stock sub-screens without buttons (ghost saving).
        surface.visibility = visible(driving || screen == S.OTHER || (screen == S.RESULTS && options == 0))
        raceLayer.visibility = visible(race)
        pauseButton.visibility = visible(race)
        // Either drift control, both, or neither. With the button off, the
        // swipe area takes its corner and says DRIFT itself.
        driftButton.visibility = visible(driving && host.driftButton)
        driftZone.visibility = visible(driving && host.driftSwipe)
        driftZone.label = if (host.driftButton) "SWIPE" else "DRIFT"
        (driftZone.layoutParams as FrameLayout.LayoutParams).let {
            val end = if (host.driftButton) dp(76 + 8) else 0
            if (it.marginEnd != end) {
                it.marginEnd = end
                driftZone.layoutParams = it
            }
        }
        genericLayer.visibility = visible(screen == S.OTHER || screen == S.RESULTS)
        resultsNext.visibility = visible(screen == S.RESULTS && options == 0)
        resultsNext.text = if (next.mode == S.GRAND_PRIX && next.cupRace < 3) "Next Race" else "Continue"
        resultsOptions.visibility = visible(options != 0)
        if (options != shownOptions || next.resultCursor != shownCursor) showOptions(options, next.resultCursor)

        val classic = screen in setOf(S.INTRO, S.TITLE, S.MODE_MENU, S.DRIVER, S.COURSE_MENU, S.PAUSED)
        menus.visibility = visible(classic)
        if (classic) {
            if (screen == S.COURSE_MENU && (namedCup != next.cup || cups.isEmpty())) {
                cups = host.names(0)
                tracks = host.names(1)
                namedCup = next.cup
            } else if (screen != S.COURSE_MENU) namedCup = -2
            menus.show(next, cups, tracks, Rect(insets.left, insets.top, insets.right, insets.bottom))
        }
    }

    private fun visible(show: Boolean) = if (show) View.VISIBLE else View.GONE

    private fun showOptions(mask: Int, cursor: Int) {
        shownOptions = mask
        shownCursor = cursor
        resultsOptions.removeAllViews()
        S.RESULT_OPTION_NAMES.forEachIndexed { n, name ->
            if (mask and (1 shl n) == 0) return@forEachIndexed
            val button = bigButton(resultsOptions.context, name, primary = n == cursor)
            button.setOnClickListener { host.goal(S.GOAL_RESULT_OPTION, n) }
            resultsOptions.addView(button, LinearLayout.LayoutParams(-1, dp(52)).apply { topMargin = dp(8) })
        }
    }

    /**
     * Back on screens the touch menus don't draw. Results: leave for Game
     * Select, asking first in the middle of a cup; Time Trials' end menu has
     * its own Quit. Anything else: the stock B.
     */
    fun back() {
        val s = state
        when {
            s.screen != S.RESULTS -> host.press(S.B)
            s.resultOptions and (1 shl S.RESULT_QUIT) != 0 -> host.goal(S.GOAL_RESULT_OPTION, S.RESULT_QUIT)
            s.mode == S.GRAND_PRIX && s.cupRace < 3 -> confirmQuit("Quit this cup?",
                "You'll go back to Game Select and this cup ends. Trophies, records and ghosts already saved stay saved.")
            else -> confirmQuit("Back to Game Select?", "Records and ghosts already saved stay saved.")
        }
    }

    private fun confirmQuit(title: String, message: String) {
        AlertDialog.Builder(root.context).setTitle(title).setMessage(message)
            .setPositiveButton("Quit") { _, _ -> host.goal(S.GOAL_QUIT, 0) }
            .setNegativeButton("Keep playing", null)
            .show()
    }

    private fun bigButton(context: Context, label: String, primary: Boolean = true) = Button(context).apply {
        text = label
        isAllCaps = false
        textSize = 18f
        typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD_ITALIC)
        setTextColor(if (primary) Color.WHITE else Brand.NAVY)
        setPadding(dp(24), 0, dp(24), 0)
        stateListAnimator = null
        background = GradientDrawable().apply {
            cornerRadius = dp(10).toFloat()
            setColor(if (primary) Brand.RED else Color.WHITE)
            setStroke(dp(2), if (primary) Brand.RED_DARK else Brand.NAVY)
        }
    }

    private fun chip(context: Context, label: String) = Button(context).apply {
        text = label
        isAllCaps = false
        textSize = 15f
        minHeight = dp(44)
        minimumHeight = dp(44)
        setPadding(dp(14), 0, dp(14), 0)
        setTextColor(Color.WHITE)
        background = GradientDrawable().apply {
            cornerRadius = dp(22).toFloat()
            setColor(0xcc17202a.toInt())
        }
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
        stateListAnimator = null
    }

    private companion object {
        const val PAUSE_SIZE = 52
    }
}
