package com.izzy.kart

import android.app.AlertDialog
import android.content.Context
import android.graphics.Color
import android.graphics.Rect
import android.graphics.drawable.GradientDrawable
import android.os.SystemClock
import android.view.Gravity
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
        /** Rocket start: held during the countdown, the accelerator; nothing after GO. */
        fun rev(held: Boolean) {}
        fun openAchievements() {}
        /** Opt-in race log (RaceLog.kt): share it, and add the app's own steps to it. */
        fun shareRaceLog() {}
        fun raceNote(note: String) {}
        /** The item box was used: tap 0, swipe up 1, swipe down -1 (ItemGesture). */
        fun useItem(direction: Int) {}
        /** First-run course pictures: the player chose Skip. */
        fun skipScenery() {}
        /** The item box's place, as fractions of the screen; the game draws its item window there. */
        fun itemBoxPlaced(left: Float, top: Float, right: Float, bottom: Float) {}
        val raceDiagnostics: Boolean get() = false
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

    /**
     * The bottom-right driving controls. They are direct children of [root],
     * each with only its own bounds, never inside a full-screen layer: a
     * full-screen parent that already holds the Drift finger is handed every
     * later finger that lands anywhere on screen (Android's split-touch rule
     * for a pointer inside a group that is already a target). The steering
     * finger then went to the Drift button instead of the steering surface,
     * and lifting the Drift finger arrived as a POINTER_UP, so the drift held
     * until the last finger lifted.
     */
    private val raceControls get() = listOf<View>(reverseButton, driftButton, driftZone, itemBox)
    private val hud = RaceHudView(context)
    private val banner = IntroBannerView(context)
    private val pauseButton = HudPauseButton(context)
    private val driftButton = HudControlView(context, HudControlView.Icon.DRIFT, "DRIFT")
    private val driftZone = DriftZone(context) { host.swipeDrift() }
    private val reverseButton = HudControlView(context, HudControlView.Icon.REVERSE, "REVERSE")
    /**
     * The held item, at the right safe edge just above Drift: the game draws
     * its own item window inside it, and a gesture starting in it uses the
     * item (ItemBoxView). Its own bounds only, like Drift and Reverse.
     */
    private val itemBox = ItemBoxView(context) { direction -> host.useItem(direction) }
    /**
     * Countdown lights only: hold to rev, the game's own rocket start, timed by
     * the player against Lakitu's lights (revving too early spins out, as in
     * the game). It appears with the first light and is gone at GO, when the
     * accelerator is automatic. Bottom centre, away from Drift and Reverse.
     */
    private val revButton = AngledButtonView(context, "REV", UiKit.Style.LIGHT).apply {
        onHold = { held -> host.rev(held) }
        contentDescription = "Rev for a rocket start"
    }
    private val genericLayer = FrameLayout(context)
    private val genericBack = chip(context, "Back")
    private val resultsNext = AngledButtonView(context, "NEXT RACE")
    /** Grand Prix results in the app's own layout, over the stock split screens (ResultsView). */
    private val resultsView = ResultsView(context)
    private var resultsNamed = false
    /** Results only, and only with Race diagnostics on: top-right, clear of Back and Next Race. */
    private val resultsShare = chip(context, "Share Race Log")
    private val resultsOptions = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }
    private var shownOptions = -1
    /** NEXT RACE was tapped on this results screen. */
    private var nextRequested = false
    private var shownCursor = -1
    private var state = TourState(IntArray(0))
    private val menus = ClassicMenuView(context, host)
    private val coach = PracticeCoach(context, host)
    private val unlockToast = UnlockToastView(context).apply { visibility = View.GONE }
    private val sceneryCover = SceneryCoverView(context) { host.skipScenery() }.apply { visibility = View.GONE }
    private var cups: Array<String> = emptyArray()
    private var tracks: Array<String> = emptyArray()
    private var namedCup = -2

    // Intro banner timing: shown while the race loads, gone before the countdown.
    private var bannerRace = false
    private var stagingAt = 0L
    // Reverse appears when the kart is (nearly) stopped and stays while held.
    private var reverseHeld = false

    fun attach(surface: GestureSurface) {
        this.surface = surface
        root.addView(surface, FrameLayout.LayoutParams(-1, -1))
        root.addView(hud, FrameLayout.LayoutParams(-1, -1))
        root.addView(banner, FrameLayout.LayoutParams(-1, -1))

        pauseButton.setOnClickListener { host.press(S.START) }
        root.addView(pauseButton, FrameLayout.LayoutParams(dp(PAUSE_SIZE), dp(PAUSE_SIZE), Gravity.TOP or Gravity.START))
        driftButton.onHold = { held -> host.manualDrift(held) }
        // Bottom-right cluster, each control with its own hit area: Reverse
        // fixed in the corner, Drift above it, and the (invisible) swipe-drift
        // area to Drift's left with a clear gap, so a thumb aimed at one can't
        // start another.
        reverseButton.onHold = { held ->
            reverseHeld = held
            host.reverse(held)
        }
        root.addView(reverseButton, FrameLayout.LayoutParams(dp(REVERSE_W), dp(REVERSE_H), Gravity.BOTTOM or Gravity.RIGHT))
        root.addView(driftButton, FrameLayout.LayoutParams(dp(DRIFT), dp(DRIFT), Gravity.BOTTOM or Gravity.RIGHT))
        root.addView(driftZone, FrameLayout.LayoutParams(dp(84), dp(DRIFT), Gravity.BOTTOM or Gravity.RIGHT))
        root.addView(itemBox, FrameLayout.LayoutParams(dp(ITEM_W), dp(ITEM_H), Gravity.BOTTOM or Gravity.RIGHT))
        placeControls(dp(10))
        root.addView(revButton, FrameLayout.LayoutParams(dp(200), dp(64), Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL))
        root.addView(coach.layer, FrameLayout.LayoutParams(-1, -1))

        genericBack.setOnClickListener { back() }
        // Back top-left, where it is on every menu. At the bottom-left it sat on
        // the results' big place; the bottom row is Next Race's alone.
        genericLayer.addView(genericBack, FrameLayout.LayoutParams(-2, -2, Gravity.TOP or Gravity.START))
        // Results: one obvious way on, and Time Trials' end menu as direct taps.
        resultsNext.setOnClickListener {
            if (state.mode == S.GRAND_PRIX && state.resultsPhase == S.RESULTS_ADVANCING) return@setOnClickListener
            if (state.mode == S.GRAND_PRIX) {
                // A direct action: the game moves on as soon as its results are
                // ready (TourMenu.c, next_race_step), exactly once however often
                // it is asked. The label says so at once, and refresh() repeats
                // the request while the results stay up, so a request can't be
                // lost in the bridge's single goal slot.
                host.raceNote(if (nextRequested) "Next Race tapped again" else "Next Race tapped, cup race ${state.cupRace + 1}")
                // The first tap sends at once; more taps ride the same request
                // (resent at most every NEXT_RESEND_MS while the results stay up).
                if (!nextRequested) {
                    nextRequested = true
                    nextSentAt = 0L
                }
                sendNextRace()
            } else {
                host.press(S.A)
            }
        }
        genericLayer.addView(resultsNext, FrameLayout.LayoutParams(dp(NEXT_W), dp(NEXT_H), Gravity.BOTTOM or Gravity.END))
        resultsShare.setOnClickListener { host.shareRaceLog() }
        genericLayer.addView(resultsShare, FrameLayout.LayoutParams(-2, -2, Gravity.TOP or Gravity.END))
        genericLayer.addView(resultsOptions, FrameLayout.LayoutParams(dp(280), -2, Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL).apply {
            bottomMargin = dp(64)
        })
        // Under every results control: the app's own Grand Prix results.
        root.addView(resultsView, FrameLayout.LayoutParams(-1, -1))
        root.addView(genericLayer, FrameLayout.LayoutParams(-1, -1))

        root.addView(menus, FrameLayout.LayoutParams(-1, -1))
        root.addView(unlockToast, FrameLayout.LayoutParams(-1, -1))
        root.addView(sceneryCover, FrameLayout.LayoutParams(-1, -1))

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
        placeControls(m)
        // Rev sits over the road a fifth of the way up, clear of the bottom HUD
        // group (place, minimap) and of Drift and Reverse in the corner.
        (revButton.layoutParams as? FrameLayout.LayoutParams)?.let {
            val bottom = insets.bottom + maxOf(m, root.height / 5)
            if (it.bottomMargin != bottom) {
                it.bottomMargin = bottom
                revButton.layoutParams = it
            }
        }
        genericLayer.setPadding(insets.left + m, insets.top + m, insets.right + m, insets.bottom + m)
        resultsView.insets = Rect(insets.left, insets.top, insets.right, insets.bottom)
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
        // The game's top group starts below the row; the bottom group (place,
        // minimap, speedometer) stays above Drift and Reverse, and in portrait
        // above the item box too. In landscape the box is beside the lifted
        // minimap instead (TourMinimap.h, tour_minimap_x): there is no height
        // to stack them.
        val portrait = height > width
        val cluster = dp(REVERSE_H + CLUSTER_GAP + DRIFT)
        val clear = cluster + if (portrait) dp(ITEM_GAP + ITEM_H) else 0
        host.safeArea(top + size + dp(6), insets.bottom + m + clear + dp(8), insets.left,
            insets.right, width, height, -1f)
        // The item window is drawn by the game where the box is.
        val boxRight = width - (insets.right + m)
        val boxBottom = height - (insets.bottom + m + cluster + dp(ITEM_GAP))
        host.itemBoxPlaced((boxRight - dp(ITEM_W)) / width.toFloat(), (boxBottom - dp(ITEM_H)) / height.toFloat(),
            boxRight / width.toFloat(), boxBottom / height.toFloat())
        coach.place(top + size + dp(12), width - dp(32))
    }

    /** Reverse in the safe bottom-right corner, Drift above it, the swipe area to Drift's left. */
    private fun placeControls(m: Int) {
        fun set(view: View, bottom: Int, right: Int) {
            val lp = view.layoutParams as FrameLayout.LayoutParams
            if (lp.bottomMargin != bottom || lp.rightMargin != right) {
                lp.bottomMargin = bottom
                lp.rightMargin = right
                view.layoutParams = lp
            }
        }
        val bottom = insets.bottom + m
        val right = insets.right + m
        set(reverseButton, bottom, right)
        set(driftButton, bottom + dp(REVERSE_H + CLUSTER_GAP), right + dp((REVERSE_W - DRIFT) / 2))
        set(driftZone, bottom + dp(REVERSE_H + CLUSTER_GAP), right + dp((REVERSE_W - DRIFT) / 2 + DRIFT + ZONE_GAP))
        set(itemBox, bottom + dp(REVERSE_H + CLUSTER_GAP + DRIFT + ITEM_GAP), right)
    }

    /** The swipe-drift area, in root coordinates (for tests). */
    internal fun driftZoneBounds(): Rect = Rect().also { driftZone.getHitRect(it) }

    /** The Reverse control's state and place (for tests). */
    internal val reverseShown get() = reverseButton.visibility == View.VISIBLE
    internal fun reverseBounds(): Rect = Rect().also { reverseButton.getHitRect(it) }
    internal fun driftButtonBounds(): Rect = Rect().also { driftButton.getHitRect(it) }
    internal fun itemBoxBounds(): Rect = Rect().also { itemBox.getHitRect(it) }
    internal val itemBoxShown get() = itemBox.visibility == View.VISIBLE
    internal val revShown get() = revButton.visibility == View.VISIBLE

    fun hideAll() {
        (listOf(surface, hud, banner, pauseButton, coach.layer, resultsView, genericLayer, menus, revButton) + raceControls).forEach { it.visibility = View.GONE }
    }

    /** Drops held controls (pause, restart, background). */
    fun releaseHeld() {
        revButton.release()
        reverseButton.release()
        driftButton.release()
        itemBox.cancel()
        reverseHeld = false
    }

    /** Practice Drive's prompts, fed every refresh with the live steering value. */
    fun coach(next: TourState, steer: Int) {
        val label = when {
            host.driftButton && host.driftSwipe -> "Hold DRIFT, or swipe down in the lit area beside it, while you turn."
            host.driftButton -> "Hold DRIFT while you turn; let go to stop."
            else -> "Swipe down in the lit area while you turn. It lets go when you straighten out."
        }
        coach.driftCenter(driftButton.left + driftButton.width / 2f, driftButton.top + driftButton.height / 2f)
        coach.itemCenter(itemBox.left + itemBox.width / 2f, itemBox.top + itemBox.height / 2f, itemBox.height.toFloat())
        coach.update(next, steer, host.driftButton || host.driftSwipe, label)
        // Practice reveals where the swipe starts, and lights it when the drift registers.
        driftZone.reveal = coach.step == PracticeCoach.Step.DRIFT && next.practice
        driftZone.registered = driftZone.reveal && next.drifting
    }

    /** The game has reached its first menu since the app started. */
    private var startedUp = false

    private var nextSentAt = 0L
    /** Next Race's request, sent at most every [NEXT_RESEND_MS] while the results are up. */
    private fun sendNextRace() {
        val now = SystemClock.uptimeMillis()
        if (nextSentAt != 0L && now - nextSentAt < NEXT_RESEND_MS) return
        nextSentAt = now
        host.goal(S.GOAL_NEXT_RACE, 0)
    }

    fun itemGesture(direction: Int) = coach.itemGesture(direction)

    /**
     * The first-run scenery pass's cover (SceneryPass): shown over everything
     * with its progress while [detail] is non-null, gone otherwise.
     */
    fun scenery(progress: Float, detail: String?) {
        sceneryCover.visibility = visible(detail != null)
        if (detail == null) return
        sceneryCover.insetTop = insets.top
        sceneryCover.insetBottom = insets.bottom
        sceneryCover.progress = progress
        sceneryCover.detail = detail
    }

    internal val sceneryShown get() = sceneryCover.visibility == View.VISIBLE

    /** Achievement unlocks to announce, once each, outside races. */
    fun announce(unlocks: List<Achievement>) = unlockToast.queue(unlocks)

    /** Called on the UI thread every refresh with the game's latest snapshot. */
    fun update(reported: TourState, driving: Boolean) {
        // Until the game has shown its first menu (the title), it is still
        // starting: hold the branded intro screen, never a black screen with
        // a lone Back over whatever the engine has (not) drawn yet.
        if (reported.screen != S.OTHER && reported.screen != S.INTRO) startedUp = true
        val next = if (!startedUp && reported.screen == S.OTHER) STARTING else reported
        menus.loading = !startedUp
        val screen = next.screen
        val race = screen == S.RACE
        state = next
        val options = if (screen == S.RESULTS) next.resultOptions else 0
        // Grand Prix results are the app's own screen (ResultsView) with its
        // own buttons; the game's state says which (TourNextRace.h).
        val grandPrixResults = screen == S.RESULTS && next.mode == S.GRAND_PRIX && !next.practice
        val phase = if (grandPrixResults) next.resultsPhase else S.RESULTS_NONE
        val lost = phase == S.RESULTS_LOST
        // On results the buttons are the controls; the swipe/tap layer only
        // stays for the stock sub-screens without buttons (ghost saving), never
        // on Grand Prix results, where a stray tap would be a stock A.
        surface.visibility = visible(driving || screen == S.OTHER || (screen == S.RESULTS && options == 0 && !grandPrixResults))
        pauseButton.visibility = visible(race)
        // The game's own course intro (Grand Prix) has the top of the screen
        // until the first countdown light: LAP and TIME wait; Pause stays.
        val stockIntro = race && next.mode == S.GRAND_PRIX && !next.practice && !next.started && next.lights == 0
        hud.visibility = visible(race && !stockIntro)
        if (race) hud.set(next.lap, next.time, next.lapTime)
        updateBanner(next, race)
        unlockToast.allowed = screen != S.RACE && screen != S.PAUSED
        unlockToast.topInset = insets.top + dp(12)
        updateReverse(driving)
        updateRev(driving, next)

        // Either drift control, both, or neither. Neither moves: the swipe
        // area keeps its own place even when the button is off.
        driftButton.visibility = visible(driving && host.driftButton)
        driftZone.visibility = visible(driving && host.driftSwipe)
        itemBox.visibility = visible(driving)
        itemBox.armed = driving && next.heldItem != 0
        genericLayer.visibility = visible(screen == S.OTHER || screen == S.RESULTS)
        updateResults(next, screen, grandPrixResults, phase, options)
        resultsShare.visibility = visible(screen == S.RESULTS && host.raceDiagnostics)
        // On Grand Prix results, Back ends the cup: it says so, and asks first.
        // A lost race has its own QUIT CUP button instead.
        val backLabel = if (grandPrixResults) "Quit Cup" else "Back"
        if (genericBack.text != backLabel) genericBack.text = backLabel
        genericBack.visibility = visible(!lost)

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

    /**
     * Results controls. Grand Prix: NEXT RACE can be tapped from the moment
     * the race ends; the tap is remembered and the game moves on once, when
     * its scoreboard is ready (TourMenu.c). The button only says LOADING once
     * the game has actually started moving on. A lost race gets RETRY and
     * QUIT CUP, the game's own two choices. Time Trials: its end menu as taps.
     */
    private fun updateResults(next: TourState, screen: Int, grandPrixResults: Boolean, phase: Int, options: Int) {
        val lost = phase == S.RESULTS_LOST
        val advancing = phase == S.RESULTS_ADVANCING
        if (screen != S.RESULTS && nextRequested) nextRequested = false
        // Resent while waiting, in case one was lost in the bridge's single
        // goal slot; never once the game is moving on.
        if (nextRequested && !advancing) sendNextRace()

        // The app's own results once the game's scoreboard is up; during the
        // finish camera the race itself stays on screen.
        val showResults = grandPrixResults && phase != S.RESULTS_FINISHING
        if (!grandPrixResults) resultsNamed = false
        if (showResults && !resultsNamed) {
            resultsNamed = true
            val names = runCatching { host.names(2) }.getOrDefault(emptyArray())
            resultsView.course = names.getOrElse(0) { "" }
            resultsView.cup = names.getOrElse(1) { "" }
        }
        resultsView.visibility = visible(showResults)
        if (showResults) {
            resultsView.actionsHeight = dp(if (lost) LOST_H else NEXT_H) + dp(12)
            resultsView.show(next)
        }

        resultsNext.visibility = visible(if (grandPrixResults) !lost else screen == S.RESULTS && options == 0)
        val waiting = grandPrixResults && (phase == S.RESULTS_FINISHING || phase == S.RESULTS_COUNTING)
        resultsNext.label = when {
            advancing -> "LOADING…"
            next.mode == S.GRAND_PRIX && next.cupRace < 3 -> "NEXT RACE"
            else -> "CONTINUE"
        }
        resultsNext.sub = when {
            !waiting -> null
            nextRequested -> "Starts when the points are in"
            phase == S.RESULTS_FINISHING -> "Race finishing"
            else -> "Counting points"
        }
        resultsNext.style = if (waiting || advancing) UiKit.Style.LIGHT else UiKit.Style.PRIMARY
        resultsNext.isEnabled = !advancing
        resultsNext.contentDescription = listOfNotNull(resultsNext.label, resultsNext.sub).joinToString(", ")

        resultsOptions.visibility = visible(options != 0)
        if (options != shownOptions || next.resultCursor != shownCursor || lost != shownLost) {
            showOptions(options, next.resultCursor, lost)
        }
    }

    private fun updateBanner(next: TourState, race: Boolean) {
        val now = SystemClock.uptimeMillis()
        val loading = race && (next.raceState == S.RACE_SETUP || next.raceState == S.RACE_STAGING) && !next.started
        if (loading && !bannerRace) {
            bannerRace = true
            stagingAt = 0L
            val names = runCatching { host.names(2) }.getOrDefault(emptyArray())
            banner.title = if (next.practice) "Practice Drive" else CourseNames.display(names.getOrElse(0) { "" })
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
        // Grand Prix keeps the game's own course intro (letterbox, cup and
        // course name) over the grid and drive-in, so no second banner there.
        val stockIntro = next.mode == S.GRAND_PRIX && !next.practice
        val show = loading && !stockIntro && (stagingAt == 0L || now - stagingAt < BANNER_STAGING_MS)
        banner.visibility = visible(show && banner.title.isNotEmpty())
    }

    /**
     * REV: from Lakitu's first light until the race starts at GO, never during
     * the course intro. It stays through the green light's few frames up to
     * start_race so a held rev is never cut short before the game's own
     * rocket-start check (player_controller.c) is done with it.
     */
    private fun updateRev(driving: Boolean, next: TourState) {
        val countdown = driving && !next.started && next.raceState == S.RACE_STAGING && next.lights >= 1
        if (!countdown && revButton.visibility == View.VISIBLE) revButton.release()
        revButton.visibility = visible(countdown)
    }

    private fun updateReverse(driving: Boolean) {
        if (!driving && reverseHeld) releaseHeld()
        reverseButton.visibility = visible(driving)
        // Shown from the grid so the thumb learns where it is; dimmed until GO, when it starts to act.
        reverseButton.dimmed = !state.started
    }

    private fun visible(show: Boolean) = if (show) View.VISIBLE else View.GONE

    private var shownLost = false

    private fun showOptions(mask: Int, cursor: Int, lost: Boolean) {
        shownOptions = mask
        shownCursor = cursor
        shownLost = lost
        resultsOptions.removeAllViews()
        // A lost Grand Prix race: the game's Retry and Quit as one row of two
        // labelled buttons at the bottom, Retry first and lit. Quitting ends
        // the cup, so it asks first; the choice itself is the game's.
        resultsOptions.orientation = if (lost) LinearLayout.HORIZONTAL else LinearLayout.VERTICAL
        (resultsOptions.layoutParams as? FrameLayout.LayoutParams)?.let {
            val room = root.width - insets.left - insets.right - dp(20)
            val width = if (lost) minOf(dp(LOST_W), room).coerceAtLeast(dp(240)) else dp(280)
            val bottom = if (lost) 0 else dp(64)
            if (it.width != width || it.bottomMargin != bottom) {
                it.width = width
                it.bottomMargin = bottom
                resultsOptions.layoutParams = it
            }
        }
        S.RESULT_OPTION_NAMES.forEachIndexed { n, name ->
            if (mask and (1 shl n) == 0) return@forEachIndexed
            val label = if (lost && n == S.RESULT_QUIT) "Quit Cup" else name
            val lit = if (lost) n == S.RESULT_RETRY else n == cursor
            val button = AngledButtonView(resultsOptions.context, label.uppercase(),
                if (lit) UiKit.Style.PRIMARY else UiKit.Style.LIGHT)
            button.contentDescription = label
            button.setOnClickListener {
                if (lost && n == S.RESULT_QUIT) confirmLostQuit() else host.goal(S.GOAL_RESULT_OPTION, n)
            }
            val params = if (lost) {
                LinearLayout.LayoutParams(0, dp(LOST_H), 1f).apply { if (resultsOptions.childCount > 0) leftMargin = dp(12) }
            } else {
                LinearLayout.LayoutParams(-1, dp(56)).apply { topMargin = dp(6) }
            }
            resultsOptions.addView(button, params)
        }
    }

    private fun confirmLostQuit() {
        AlertDialog.Builder(root.context).setTitle("Quit this cup?")
            .setMessage("You'll go back to Game Select and this cup's points are lost. Trophies, records and ghosts " +
                "already saved stay saved.")
            .setPositiveButton("Quit Cup") { _, _ -> host.goal(S.GOAL_RESULT_OPTION, S.RESULT_QUIT) }
            .setNegativeButton("Keep playing", null)
            .show()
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
            // A lost Grand Prix race: Back is QUIT CUP, which asks first.
            s.mode == S.GRAND_PRIX && !s.practice && s.resultsPhase == S.RESULTS_LOST -> confirmLostQuit()
            s.resultOptions and (1 shl S.RESULT_QUIT) != 0 -> host.goal(S.GOAL_RESULT_OPTION, S.RESULT_QUIT)
            s.mode == S.GRAND_PRIX && s.cupRace < 3 -> confirmQuit("Quit this cup?",
                "You'll go back to Game Select and this cup's progress and points are lost. Trophies, records and " +
                    "ghosts already saved stay saved.")
            s.mode == S.GRAND_PRIX && !s.practice -> confirmQuit("Quit this cup?",
                "You'll go back to Game Select without the cup's final result. Tap Continue instead to finish the cup.")
            else -> confirmQuit("Back to Game Select?", "Records and ghosts already saved stay saved.")
        }
    }

    private fun confirmQuit(title: String, message: String) {
        AlertDialog.Builder(root.context).setTitle(title).setMessage(message)
            .setPositiveButton(if (state.mode == S.GRAND_PRIX) "Quit Cup" else "Quit") { _, _ -> host.goal(S.GOAL_QUIT, 0) }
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

    internal companion object {
        const val PAUSE_SIZE = 52
        const val NEXT_RESEND_MS = 500L
        const val BANNER_STAGING_MS = 900L
        /** Stand-in snapshot while the game starts: the branded intro screen. */
        private val STARTING = TourState(IntArray(TourState.SLOT_COUNT).also { it[TourState.SCREEN] = S.INTRO })
        // Bottom-right cluster, in dp.
        const val REVERSE_W = 132
        const val REVERSE_H = 56
        const val DRIFT = 76
        const val CLUSTER_GAP = 14
        const val ZONE_GAP = 24
        // The item box above Drift, at the right safe edge, in dp: the stock
        // item window's 5:4, about 1.75x its old size on a Pixel in landscape.
        const val ITEM_W = 136
        const val ITEM_H = 108
        const val ITEM_GAP = 18
        // Results actions, in dp.
        const val NEXT_W = 260
        const val NEXT_H = 76
        const val LOST_W = 440
        const val LOST_H = 64
    }
}
