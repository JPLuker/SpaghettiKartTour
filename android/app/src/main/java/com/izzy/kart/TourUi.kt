package com.izzy.kart

import android.app.AlertDialog
import android.content.Context
import android.graphics.Color
import android.graphics.Rect
import android.graphics.drawable.GradientDrawable
import android.os.SystemClock
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.widget.Button
import android.widget.FrameLayout
import android.widget.LinearLayout
import androidx.core.graphics.Insets
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import com.izzy.kart.TourState.Companion as S

/**
 * Everything over the game on Android, in SpaghettiKartTour's own style: the
 * race HUD row (pause, LAP, TIME), the intro banner, Drift and Reverse, the
 * results controls, Practice Drive's prompts, and ClassicMenuView's screens.
 * The game keeps racing, scoring and rendering the world; taps go to it as
 * direct actions (TourMenu.c).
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
        fun reverse(held: Boolean) {}
        /** Space the race HUD should leave clear at each edge, in pixels of a [width]x[height] screen. */
        fun safeArea(top: Int, bottom: Int, left: Int, right: Int, width: Int, height: Int, rowY: Float)
        val driftButton: Boolean
        val driftSwipe: Boolean
    }

    private val kit = UiKit.get(context)
    private val density = context.resources.displayMetrics.density
    private fun dp(value: Int) = (value * density).toInt()
    private var insets = Insets.NONE

    val root = FrameLayout(context)
    lateinit var surface: GestureSurface
        private set

    private val raceLayer = FrameLayout(context)
    private val hud = RaceHudView(context)
    private val banner = IntroBannerView(context)
    private val pauseButton = HudPauseButton(context)
    private val driftButton = roundButton(context, "DRIFT")
    private val driftZone = DriftZone(context) { host.swipeDrift() }
    private val reverseButton = AngledButtonView(context, "REVERSE", UiKit.Style.LIGHT)
    private val genericLayer = FrameLayout(context)
    private val genericBack = chip(context, "Back")
    private val resultsNext = AngledButtonView(context, "NEXT RACE")
    private val resultsOptions = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }
    private var shownOptions = -1
    private var shownCursor = -1
    private var state = TourState(IntArray(0))
    private val menus = ClassicMenuView(context, host)
    private val coach = PracticeCoach(context, host)
    private var cups: Array<String> = emptyArray()
    private var tracks: Array<String> = emptyArray()
    private var namedCup = -2

    // Intro banner timing: shown while the race loads, gone before the countdown.
    private var bannerRace = false
    private var stagingAt = 0L
    // Reverse appears when the kart is (nearly) stopped and stays while held.
    private var reverseHeld = false
    private var slowSince = 0L
    private var fastSince = 0L

    fun attach(surface: GestureSurface) {
        this.surface = surface
        root.addView(surface, FrameLayout.LayoutParams(-1, -1))
        root.addView(hud, FrameLayout.LayoutParams(-1, -1))
        root.addView(banner, FrameLayout.LayoutParams(-1, -1))

        pauseButton.setOnClickListener { host.press(S.START) }
        root.addView(pauseButton, FrameLayout.LayoutParams(dp(PAUSE_SIZE), dp(PAUSE_SIZE), Gravity.TOP or Gravity.START))
        driftButton.contentDescription = "Drift"
        driftButton.setOnTouchListener { view, e ->
            val held = e.actionMasked != MotionEvent.ACTION_UP && e.actionMasked != MotionEvent.ACTION_CANCEL
            view.isPressed = held
            host.manualDrift(held)
            true
        }
        raceLayer.addView(driftButton, FrameLayout.LayoutParams(dp(76), dp(76), Gravity.BOTTOM or Gravity.END))
        // The swipe-drift area: beside the button, drawn only in Practice Drive.
        raceLayer.addView(driftZone, FrameLayout.LayoutParams(dp(84), dp(76), Gravity.BOTTOM or Gravity.END).apply {
            marginEnd = dp(76 + 8)
        })
        reverseButton.onHold = { held ->
            reverseHeld = held
            host.reverse(held)
        }
        raceLayer.addView(reverseButton, FrameLayout.LayoutParams(dp(156), dp(60), Gravity.BOTTOM or Gravity.START))
        root.addView(raceLayer, FrameLayout.LayoutParams(-1, -1))
        root.addView(coach.layer, FrameLayout.LayoutParams(-1, -1))

        genericBack.setOnClickListener { back() }
        genericLayer.addView(genericBack, FrameLayout.LayoutParams(-2, -2, Gravity.BOTTOM or Gravity.START))
        // Results: one obvious way on, and Time Trials' end menu as direct taps.
        resultsNext.setOnClickListener { host.press(S.A) }
        genericLayer.addView(resultsNext, FrameLayout.LayoutParams(dp(240), dp(64), Gravity.BOTTOM or Gravity.END))
        genericLayer.addView(resultsOptions, FrameLayout.LayoutParams(dp(280), -2, Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL).apply {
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
        // One top row inside the safe area: pause, then LAP, and TIME at the right.
        val size = dp(PAUSE_SIZE)
        val left = insets.left + m
        val top = insets.top + m
        (pauseButton.layoutParams as FrameLayout.LayoutParams).let {
            if (it.leftMargin != left || it.topMargin != top) {
                it.leftMargin = left
                it.topMargin = top
                pauseButton.layoutParams = it
            }
        }
        hud.rowTop = top + size * 0.08f
        hud.rowHeight = size * 0.84f
        hud.lapLeft = (left + size + dp(10)).toFloat()
        hud.timeRight = (width - insets.right - m).toFloat()
        hud.invalidate()
        banner.bannerTop = (top + size + dp(14)).toFloat()
        // The game's top group (item window) starts below the row; the bottom
        // group (place, minimap, speedometer) stays above Drift and Reverse.
        host.safeArea(top + size + dp(6), insets.bottom + m + dp(84), insets.left, insets.right, width, height, -1f)
        coach.place(top + size + dp(12), width - dp(32))
    }

    /** The swipe-drift area, in root coordinates (for tests). */
    internal fun driftZoneBounds(): Rect = Rect().also { driftZone.getHitRect(it); it.offset(raceLayer.left, raceLayer.top) }

    /** The Reverse control's state (for tests). */
    internal val reverseShown get() = reverseButton.visibility == View.VISIBLE

    fun hideAll() {
        listOf(surface, hud, banner, raceLayer, pauseButton, coach.layer, genericLayer, menus).forEach { it.visibility = View.GONE }
    }

    /** Drops held controls (pause, restart, background). */
    fun releaseHeld() {
        reverseButton.release()
        reverseHeld = false
    }

    /** Practice Drive's prompts, fed every refresh with the live steering value. */
    fun coach(next: TourState, steer: Int) {
        val label = when {
            host.driftButton && host.driftSwipe -> "Hold DRIFT, or swipe down in the lit area beside it, while you turn."
            host.driftButton -> "Hold DRIFT while you turn; let go to stop."
            else -> "Swipe down in the lit area while you turn. It lets go when you straighten out."
        }
        coach.update(next, steer, host.driftButton || host.driftSwipe, label)
        // Practice reveals where the swipe starts, and lights it when the drift registers.
        driftZone.reveal = coach.step == PracticeCoach.Step.DRIFT && next.practice
        driftZone.registered = driftZone.reveal && next.drifting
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
        hud.visibility = visible(race)
        if (race) hud.set(next.lap, next.time, next.lapTime)
        updateBanner(next, race)
        updateReverse(next, driving)

        // Either drift control, both, or neither. With the button off, the
        // (invisible) swipe area takes its corner.
        driftButton.visibility = visible(driving && host.driftButton)
        driftZone.visibility = visible(driving && host.driftSwipe)
        (driftZone.layoutParams as FrameLayout.LayoutParams).let {
            val end = if (host.driftButton) dp(76 + 8) else 0
            if (it.marginEnd != end) {
                it.marginEnd = end
                driftZone.layoutParams = it
            }
        }
        genericLayer.visibility = visible(screen == S.OTHER || screen == S.RESULTS)
        resultsNext.visibility = visible(screen == S.RESULTS && options == 0)
        resultsNext.label = if (next.mode == S.GRAND_PRIX && next.cupRace < 3) "NEXT RACE" else "CONTINUE"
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

    private fun updateBanner(next: TourState, race: Boolean) {
        val now = SystemClock.uptimeMillis()
        val loading = race && (next.raceState == S.RACE_SETUP || next.raceState == S.RACE_STAGING) && !next.started
        if (loading && !bannerRace) {
            bannerRace = true
            stagingAt = 0L
            val names = runCatching { host.names(2) }.getOrDefault(emptyArray())
            banner.title = if (next.practice) "Practice Drive" else names.getOrElse(0) { "" }
            banner.subtitle = when {
                next.practice -> "Time Trials · nothing counts"
                next.mode == S.GRAND_PRIX -> "${names.getOrElse(1) { "" }} · Race ${next.cupRace + 1}".trim(' ', '·')
                next.mode == S.TIME_TRIALS -> "Time Trials"
                else -> ""
            }
            banner.invalidate()
        }
        if (!race || next.raceState == S.RACE_IN_PROGRESS || next.raceState == 0) bannerRace = loading
        if (next.raceState == S.RACE_STAGING && stagingAt == 0L) stagingAt = now
        // Up while the race loads; gone within a moment of staging, before Lakitu counts.
        val show = loading && (stagingAt == 0L || now - stagingAt < BANNER_STAGING_MS)
        banner.visibility = visible(show && banner.title.isNotEmpty())
    }

    private fun updateReverse(next: TourState, driving: Boolean) {
        val now = SystemClock.uptimeMillis()
        if (!driving || !next.started) {
            if (reverseHeld) releaseHeld()
            reverseButton.visibility = View.GONE
            slowSince = 0L
            fastSince = 0L
            return
        }
        if (next.speed <= REVERSE_SHOW_SPEED) {
            if (slowSince == 0L) slowSince = now
            fastSince = 0L
        } else if (next.speed >= REVERSE_HIDE_SPEED) {
            if (fastSince == 0L) fastSince = now
            slowSince = 0L
        }
        val shown = reverseButton.visibility == View.VISIBLE
        val show = when {
            reverseHeld -> true
            !shown -> slowSince != 0L && now - slowSince >= REVERSE_SHOW_MS
            else -> !(fastSince != 0L && now - fastSince >= REVERSE_HIDE_MS)
        }
        reverseButton.visibility = visible(show)
    }

    private fun visible(show: Boolean) = if (show) View.VISIBLE else View.GONE

    private fun showOptions(mask: Int, cursor: Int) {
        shownOptions = mask
        shownCursor = cursor
        resultsOptions.removeAllViews()
        S.RESULT_OPTION_NAMES.forEachIndexed { n, name ->
            if (mask and (1 shl n) == 0) return@forEachIndexed
            val button = AngledButtonView(resultsOptions.context, name.uppercase(),
                if (n == cursor) UiKit.Style.PRIMARY else UiKit.Style.LIGHT)
            button.contentDescription = name
            button.setOnClickListener { host.goal(S.GOAL_RESULT_OPTION, n) }
            resultsOptions.addView(button, LinearLayout.LayoutParams(-1, dp(56)).apply { topMargin = dp(6) })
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

    private fun chip(context: Context, label: String) = Button(context).apply {
        text = label
        isAllCaps = false
        textSize = 16f
        typeface = kit.textBold
        minHeight = dp(48)
        minimumHeight = dp(48)
        setPadding(dp(18), 0, dp(18), 0)
        setTextColor(Color.WHITE)
        background = GradientDrawable().apply {
            cornerRadius = dp(24).toFloat()
            setColor(0xd9111b3a.toInt())
            setStroke(dp(2), 0xccffffff.toInt())
        }
        stateListAnimator = null
    }

    private fun roundButton(context: Context, label: String) = Button(context).apply {
        text = label
        isAllCaps = false
        textSize = 19f
        typeface = kit.display
        setTextColor(Color.WHITE)
        setPadding(0, 0, 0, 0)
        minWidth = 0
        minHeight = 0
        minimumWidth = 0
        minimumHeight = 0
        background = GradientDrawable().apply {
            shape = GradientDrawable.OVAL
            setColor(0xb3111b3a.toInt())
            setStroke(dp(2), 0xccffffff.toInt())
        }
        stateListAnimator = null
    }

    private companion object {
        const val PAUSE_SIZE = 52
        const val BANNER_STAGING_MS = 900L
        // Speedometer scale: Reverse appears at a crawl and leaves once moving.
        const val REVERSE_SHOW_SPEED = 6
        const val REVERSE_HIDE_SPEED = 14
        const val REVERSE_SHOW_MS = 400L
        const val REVERSE_HIDE_MS = 700L
    }
}
