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
 * results controls, Tutorial's prompts, and ClassicMenuView's screens.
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
        fun openSocial() {}
        fun manualDrift(held: Boolean)
        fun swipeDrift()
        fun pedal(held: Boolean, wantsReverse: Boolean = false) {}
        /** Rocket start: held during the countdown, the accelerator; nothing after GO. */
        fun rev(held: Boolean) {}
        fun openAchievements() {}
        /** Opt-in race log (RaceLog.kt): share it, and add the app's own steps to it. */
        fun shareRaceLog() {}
        fun raceNote(note: String) {}
        /** The item box was used: tap 0, swipe up 1, swipe down -1 (ItemGesture). */
        fun useItem(direction: Int) {}
        /** The item box's place, as fractions of the screen; the game draws its item window there. */
        fun itemBoxPlaced(left: Float, top: Float, right: Float, bottom: Float) {}
        /** Where the game's minimap goes (its top-left), as fractions of the screen. */
        fun minimapPlaced(left: Float, top: Float) {}
        val raceDiagnostics: Boolean get() = false
        /** Space the race HUD should leave clear at each edge, in pixels of a [width]x[height] screen. */
        fun safeArea(top: Int, bottom: Int, left: Int, right: Int, width: Int, height: Int, rowY: Float)
        val driftButton: Boolean
        val driftSwipe: Boolean
        /**
         * Tour-style drift (Settings › Controls): a horizontal swipe on the road
         * drifts, the small Steer control turns, and neither Drift control shows.
         */
        val tourDrift: Boolean get() = false
        val tourSteering: Boolean get() = false
        val tiltSelected: Boolean get() = false
        val tiltActive: Boolean get() = false
        val tutorialControlChoice: Int? get() = null
        fun chooseTutorialControls(style: Int) {}

        /** The Steer control moved (Tour-style drift): send the new steering. */
        fun steerChanged() {}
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
    private val raceControls get() = listOf<View>(reverseButton, driftButton, driftZone, itemBox, steerPad)
    /** Tour-style drift's Steer control, bottom left (made in [attach], from the surface's gesture). */
    private lateinit var steerPad: SteerPadView
    private val hud = RaceHudView(context)
    /** Time Trials: each lap's delta to the best comparable run (Splits.kt). */
    private val splitBadge = SplitBadgeView(context)
    private val splits = SplitTracker(SplitBook(PrefsSplitStore(context))) {
        runCatching { host.names(2) }.getOrDefault(emptyArray()).getOrElse(0) { "" }
    }
    private var splitShownAt = 0L
    private var splitShown: SplitTracker.Delta? = null
    private val banner = IntroBannerView(context)
    private val pauseButton = HudPauseButton(context)
    private val driftButton = HudControlView(context, HudControlView.Icon.DRIFT, "DRIFT")
    private val driftZone = DriftZone(context) { host.swipeDrift() }
    private val reverseButton = HudControlView(context, HudControlView.Icon.REVERSE, "BRAKE")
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
        tachometer = true
        onHold = { held -> host.rev(held) }
        contentDescription = "Rev"
    }
    private val genericLayer = FrameLayout(context)
    private val genericBack = chip(context, "Back")
    private val resultsNext = AngledButtonView(context, "NEXT RACE")
    /** Quick Race results only: back to course select, keeping driver, class and rules. */
    private val resultsChange = AngledButtonView(context, "CHANGE TRACK", UiKit.Style.LIGHT)
    /** Grand Prix results in the app's own layout, over the stock split screens (ResultsView). */
    private val resultsView = ResultsView(context)
    private var resultsNamed = false
    /** Results only, and only with Race diagnostics on: top-right, clear of Back and Next Race. */
    private val resultsShare = chip(context, "Share Race Log")
    private val resultsOptions = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }
    private var shownOptions = -1
    /** When NEXT RACE was last tapped (0: not on these results). */
    private var nextTappedAt = 0L
    private var shownCursor = -1
    private var state = TourState(IntArray(0))
    private val menus = ClassicMenuView(context, host)
    private var versionOverlay: VersionNotice.Overlay? = null

    fun showVersionNotes(notice: VersionNotice, style: Int = TourSettings.DRIFT_CLASSIC, onClose: () -> Unit) {
        if (versionOverlay != null) return
        val previousAccessibility = menus.importantForAccessibility
        val overlay = notice.overlay(root.context, style) {
            clearVersionNotes()
            menus.importantForAccessibility = previousAccessibility
            onClose()
        }
        versionOverlay = overlay
        menus.importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS
        root.addView(overlay, FrameLayout.LayoutParams(-1, -1))
        placeVersionNotes()
        overlay.requestFocus()
    }

    private fun placeVersionNotes() {
        versionOverlay?.setPadding(insets.left + dp(20), insets.top + dp(12),
            insets.right + dp(20), insets.bottom + dp(12))
    }

    fun versionNotesBack(): Boolean {
        val overlay = versionOverlay ?: return false
        overlay.back()
        return true
    }

    fun clearVersionNotes() {
        versionOverlay?.let(root::removeView)
        versionOverlay = null
    }
    private val coach = PracticeCoach(context, host)
    private val tutorialPicker = TutorialControlsView(context, host::chooseTutorialControls) {
        host.goal(S.GOAL_QUIT, 0)
    }
    internal val tutorialPickerShowing get() = tutorialPicker.visibility == View.VISIBLE
    private val unlockToast = UnlockToastView(context).apply { visibility = View.GONE }
    private var cups: Array<String> = emptyArray()
    private var tracks: Array<String> = emptyArray()
    private var namedCup = -2

    // Intro banner timing: shown while the race loads, gone before the countdown.
    private var bannerRace = false
    private var stagingAt = 0L

    fun attach(surface: GestureSurface) {
        this.surface = surface
        steerPad = SteerPadView(root.context, surface.gesture) { host.steerChanged() }
        root.addView(surface, FrameLayout.LayoutParams(-1, -1))
        root.addView(hud, FrameLayout.LayoutParams(-1, -1))
        root.addView(banner, FrameLayout.LayoutParams(-1, -1))
        root.addView(splitBadge, FrameLayout.LayoutParams(-1, -1))

        pauseButton.setOnClickListener { host.press(S.START) }
        root.addView(pauseButton, FrameLayout.LayoutParams(dp(PAUSE_SIZE), dp(PAUSE_SIZE), Gravity.TOP or Gravity.START))
        driftButton.onHold = { held -> host.manualDrift(held) }
        // Bottom-right cluster, each control with its own hit area: Reverse
        // fixed in the corner, Drift above it, and the (invisible) swipe-drift
        // area to Drift's left with a clear gap, so a thumb aimed at one can't
        // start another.
        reverseButton.onHold = { held ->
            host.pedal(held)
            coach.pedalGesture(held, wantsReverse = false)
        }
        reverseButton.onQuickRepeat = {
            host.pedal(true, wantsReverse = true)
            coach.pedalGesture(true, wantsReverse = true)
        }
        root.addView(reverseButton, FrameLayout.LayoutParams(dp(REVERSE_W), dp(REVERSE_H), Gravity.BOTTOM or Gravity.RIGHT))
        root.addView(driftButton, FrameLayout.LayoutParams(dp(DRIFT), dp(DRIFT), Gravity.BOTTOM or Gravity.RIGHT))
        root.addView(driftZone, FrameLayout.LayoutParams(dp(84), dp(DRIFT), Gravity.BOTTOM or Gravity.RIGHT))
        root.addView(itemBox, FrameLayout.LayoutParams(dp(ITEM_W), dp(ITEM_H), Gravity.BOTTOM or Gravity.RIGHT))
        root.addView(steerPad, FrameLayout.LayoutParams(dp(STEER_W), dp(STEER_H), Gravity.BOTTOM or Gravity.LEFT))
        placeControls(dp(10))
        root.addView(revButton, FrameLayout.LayoutParams(dp(104), dp(70), Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL))
        root.addView(coach.layer, FrameLayout.LayoutParams(-1, -1))

        genericBack.setOnClickListener { back() }
        // Back top-left, where it is on every menu. At the bottom-left it sat on
        // the results' big place; the bottom row is Next Race's alone.
        genericLayer.addView(genericBack, FrameLayout.LayoutParams(-2, -2, Gravity.TOP or Gravity.START))
        // Results: one obvious way on, and Time Trials' end menu as direct taps.
        resultsNext.setOnClickListener {
            if (state.quickRace) {
                quickRaceChoice(S.GOAL_QUICK_RETRY)
            } else if (state.mode == S.GRAND_PRIX) {
                // Only ever shown when the game's results wait for the player
                // (RESULTS_READY), so this one tap moves on at once (TourMenu.c,
                // next_race_tap). Nothing is queued or repeated.
                if (state.resultsPhase != S.RESULTS_READY || nextTappedAt != 0L) return@setOnClickListener
                nextTappedAt = SystemClock.uptimeMillis()
                host.raceNote("Next Race tapped, cup race ${state.cupRace + 1}")
                host.goal(S.GOAL_NEXT_RACE, 0)
                resultsNext.visibility = View.GONE
            } else {
                host.press(S.A)
            }
        }
        genericLayer.addView(resultsNext, FrameLayout.LayoutParams(dp(NEXT_W), dp(NEXT_H), Gravity.BOTTOM or Gravity.END))
        resultsChange.setOnClickListener { quickRaceChoice(S.GOAL_QUICK_COURSE) }
        resultsChange.contentDescription = "Change Track"
        resultsChange.visibility = View.GONE
        genericLayer.addView(resultsChange, FrameLayout.LayoutParams(dp(NEXT_W), dp(NEXT_H), Gravity.BOTTOM or Gravity.START))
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
        root.addView(tutorialPicker, FrameLayout.LayoutParams(-1, -1))

        ViewCompat.setOnApplyWindowInsetsListener(root) { _, windowInsets ->
            insets = windowInsets.getInsets(WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout())
            applyInsets()
            windowInsets
        }
        root.addOnLayoutChangeListener { _, _, _, _, _, _, _, _, _ -> applyInsets() }
        hideAll()
    }

    private fun applyInsets() {
        placeVersionNotes()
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
        tutorialPicker.setPadding(insets.left + m, insets.top + m, insets.right + m, insets.bottom + m)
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
        splitBadge.badgeTop = (top + size + dp(10)).toFloat()
        hud.lapLeft = (left + size + dp(10)).toFloat()
        hud.timeRight = (width - insets.right - m).toFloat()
        hud.invalidate()
        banner.bannerTop = (top + size + dp(14)).toFloat()
        // The minimap at the left, under Pause and LAP (TourMinimap.h): the
        // right edge is Item, Drift and Reverse's.
        host.minimapPlaced(left / width.toFloat(), (top + size + dp(MINIMAP_GAP)) / height.toFloat())
        // The game's bottom group (speedometer) stays above the right column.
        val portrait = height > width
        val cluster = dp(REVERSE_H + CLUSTER_GAP + DRIFT)
        val clear = cluster + if (portrait) itemGap + itemH else 0
        host.safeArea(top + size + dp(6), insets.bottom + m + clear + dp(8), insets.left,
            insets.right, width, height, -1f)
        // The item window is drawn by the game where the box is.
        val boxRight = width - (insets.right + m)
        val boxBottom = height - (insets.bottom + m + cluster + itemGap)
        host.itemBoxPlaced((boxRight - itemW) / width.toFloat(), (boxBottom - itemH) / height.toFloat(),
            boxRight / width.toFloat(), boxBottom / height.toFloat())
        coach.place(top + size + dp(12), width - dp(32))
    }

    // The item box's size and its gap above Drift, in pixels (placeControls).
    private var itemW = 0
    private var itemH = 0
    private var itemGap = 0

    /**
     * The right column, bottom up: Reverse in the safe bottom-right corner,
     * Drift above it (the swipe area to Drift's left), the item box on top.
     * Portrait has the height for the full-size box; landscape has its own,
     * smaller box and gap, fitted to the height left under the top row so it
     * never reaches Pause, LAP or TIME.
     */
    private fun placeControls(m: Int) {
        val portrait = root.height >= root.width
        itemGap = dp(if (portrait) ITEM_GAP else ITEM_GAP_LANDSCAPE)
        itemW = dp(if (portrait) ITEM_W else ITEM_W_LANDSCAPE)
        itemH = dp(if (portrait) ITEM_H else ITEM_H_LANDSCAPE)
        if (!portrait && root.height > 0) {
            val room = root.height - (insets.top + m + dp(PAUSE_SIZE) + dp(MINIMAP_GAP)) - (insets.bottom + m) -
                dp(REVERSE_H + CLUSTER_GAP + DRIFT) - itemGap
            if (room < itemH) {
                itemH = maxOf(room, dp(ITEM_H_MIN))
                itemW = itemH * ITEM_W / ITEM_H
            }
        }
        (itemBox.layoutParams as? FrameLayout.LayoutParams)?.let {
            if (it.width != itemW || it.height != itemH) {
                it.width = itemW
                it.height = itemH
                itemBox.layoutParams = it
            }
        }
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
        set(itemBox, bottom + dp(REVERSE_H + CLUSTER_GAP + DRIFT) + itemGap, right)
        // Tour's swipe button sits near bottom center. On narrow screens it sits just
        // above Reverse, where either thumb can reach it without covering another control.
        (steerPad.layoutParams as FrameLayout.LayoutParams).let {
            val width = root.width
            if (width <= 0) return@let
            val safeLeft = insets.left + m
            val safeRight = width - right
            val reverseLeft = safeRight - dp(REVERSE_W + 12)
            val raised = portrait || reverseLeft - safeLeft < dp(STEER_W + 8)
            val end = maxOf(safeLeft + 1, if (raised) safeRight else reverseLeft)
            val padWidth = dp(STEER_W).coerceAtMost(end - safeLeft)
            val left = ((safeLeft + safeRight - padWidth) / 2).coerceIn(safeLeft, end - padWidth)
            val padBottom = bottom + if (raised) dp(REVERSE_H + 6) else dp(8)
            if (it.bottomMargin != padBottom || it.leftMargin != left || it.width != padWidth) {
                it.bottomMargin = padBottom
                it.leftMargin = left
                it.width = padWidth
                steerPad.layoutParams = it
            }
        }
    }

    /** The swipe-drift area, in root coordinates (for tests). */
    internal fun driftZoneBounds(): Rect = Rect().also { driftZone.getHitRect(it) }

    /** The Reverse control's state and place (for tests). */
    internal val reverseShown get() = reverseButton.visibility == View.VISIBLE
    internal val reverseCaption get() = reverseButton.caption
    internal fun reverseBounds(): Rect = Rect().also { reverseButton.getHitRect(it) }
    internal fun driftButtonBounds(): Rect = Rect().also { driftButton.getHitRect(it) }
    internal fun steerPadBounds(): Rect = Rect().also { steerPad.getHitRect(it) }
    internal val steerPadShown get() = steerPad.visibility == View.VISIBLE
    internal val driftButtonShown get() = driftButton.visibility == View.VISIBLE
    internal val driftZoneShown get() = driftZone.visibility == View.VISIBLE
    internal fun itemBoxBounds(): Rect = Rect().also { itemBox.getHitRect(it) }
    internal val itemBoxShown get() = itemBox.visibility == View.VISIBLE
    /** Tutorial's current lesson (for tests). */
    internal val coachStep get() = coach.step
    internal val itemCount get() = itemBox.count
    /** The top row's laid-out panels (for tests): LAP, place, TIME. */
    internal fun hudRow(): Triple<android.graphics.RectF, android.graphics.RectF, android.graphics.RectF> {
        hud.layoutRow()
        return Triple(hud.lapRect, hud.placeRect, hud.timeRect)
    }
    internal val revShown get() = revButton.visibility == View.VISIBLE

    fun hideAll() {
        (listOf(surface, hud, banner, splitBadge, pauseButton, coach.layer, resultsView, genericLayer, menus, revButton, tutorialPicker) + raceControls).forEach { it.visibility = View.GONE }
    }

    /** Drops held controls (pause, restart, background). */
    fun releaseHeld() {
        revButton.release()
        reverseButton.release()
        driftButton.release()
        steerPad.release()
        itemBox.cancel()
    }

    /** Tutorial's prompts, fed every refresh with the live steering value. */
    fun coach(next: TourState, steer: Int) {
        val label = when {
            host.tourDrift -> "Swipe the road left or right to drift. Keep your finger down to adjust the slide, then lift to exit."
            host.tourSteering -> "Start on DRIFT and slide left or right. Keep holding to drift; lift to exit."
            host.tiltSelected -> if (host.tiltActive) "Hold DRIFT as you tilt into a turn. Lift to exit."
                else "Hold DRIFT as you turn. Lift to exit."
            host.driftButton && host.driftSwipe -> "Hold DRIFT, or swipe down in the lit area beside it, while you turn."
            host.driftButton -> "Hold DRIFT while you turn; let go to stop."
            else -> "Swipe down in the lit area while you turn. It lets go when you straighten out."
        }
        coach.revCenter(revButton.left + revButton.width / 2f, revButton.top + revButton.height / 2f)
        val driftTarget = if (host.tourSteering) steerPad else driftButton
        coach.driftCenter(driftTarget.left + driftTarget.width / 2f, driftTarget.top + driftTarget.height / 2f)
        coach.brakeCenter(reverseButton.left + reverseButton.width / 2f, reverseButton.top + reverseButton.height / 2f)
        coach.itemCenter(itemBox.left + itemBox.width / 2f, itemBox.top + itemBox.height / 2f, itemBox.height.toFloat())
        coach.steerCenter(steerPad.left + steerPad.width / 2f, steerPad.top + steerPad.height / 2f, steerPad.width.toFloat())
        coach.tourDrift = host.tourDrift
        coach.tiltActive = host.tiltActive
        coach.update(next, steer, host.tourDrift || host.tourSteering || host.tiltSelected || host.driftButton || host.driftSwipe, label)
        if (tutorialPickerShowing) coach.layer.visibility = View.GONE
        // Practice reveals where the swipe starts, and lights it when the drift registers.
        driftZone.reveal = coach.step == PracticeCoach.Step.DRIFT && next.practice && !host.tourDrift && !host.tourSteering && !host.tiltSelected
        driftZone.registered = driftZone.reveal && next.drifting
    }

    /** The game has reached its first menu since the app started. */
    private var startedUp = false

    fun itemGesture(direction: Int) = coach.itemGesture(direction)

    /** Achievement unlocks to announce, once each, outside races. */
    fun announce(unlocks: List<Achievement>) = unlockToast.queue(unlocks)

    /** Called on the UI thread every refresh with the game's latest snapshot. */
    fun update(reported: TourState, driving: Boolean, holdStartup: Boolean = false) {
        // Until the game has shown its first menu (the title), it is still
        // starting: hold the branded intro screen, never a black screen with
        // a lone Back over whatever the engine has (not) drawn yet.
        if (reported.screen != S.OTHER && reported.screen != S.INTRO) startedUp = true
        val next = if (holdStartup || (!startedUp && reported.screen == S.OTHER)) STARTING else reported
        menus.loading = holdStartup || !startedUp
        val screen = next.screen
        val race = screen == S.RACE
        state = next
        tutorialPicker.visibility = visible(next.practice && race && !next.started &&
            next.raceState == S.RACE_STAGING && next.lights == 1 && host.tutorialControlChoice == null)
        val options = if (screen == S.RESULTS) next.resultOptions else 0
        // Grand Prix results are the app's own screen (ResultsView) with its
        // own buttons; the game's state says which (TourNextRace.h).
        val grandPrixResults = screen == S.RESULTS && next.mode == S.GRAND_PRIX && !next.practice
        val phase = if (grandPrixResults) next.resultsPhase else S.RESULTS_NONE
        val lost = phase == S.RESULTS_LOST
        // On results the buttons are the controls; the swipe/tap layer only
        // stays for the stock sub-screens without buttons (ghost saving), never
        // on Grand Prix results, where a stray tap would be a stock A.
        // Tutorial on its way in: the menus' loading cover holds the whole screen.
        val practiceLoading = next.practiceLoading && !race
        surface.visibility = visible(!practiceLoading &&
            (driving || screen == S.OTHER || screen == S.PODIUM || (screen == S.RESULTS && options == 0 && !grandPrixResults)))
        pauseButton.visibility = visible(race)
        // The course intro (Grand Prix) has the top of the screen
        // until the first countdown light: LAP and TIME wait; Pause stays.
        val stockIntro = race && next.mode == S.GRAND_PRIX && !next.practice && !next.started && next.lights == 0
        val finishing = grandPrixResults && phase == S.RESULTS_FINISHING
        hud.visibility = visible(race && !stockIntro)
        if (race) hud.set(next.lap, next.time, next.lapTime,
            if (next.mode == S.GRAND_PRIX && !next.practice) next.place else 0)
        updateBanner(next, race)
        updateSplits(next)
        unlockToast.allowed = screen != S.RACE && screen != S.PAUSED
        unlockToast.topInset = insets.top + dp(12)
        updateReverse(driving)
        updateRev(driving, next)

        // Either drift control, both, or neither. Neither moves: the swipe
        // area keeps its own place even when the button is off.
        // Tour-style drift has neither: the road is the drift control, and the
        // Steer control turns.
        val usesSwipePad = host.tourDrift || host.tourSteering
        driftButton.visibility = visible(driving && !usesSwipePad && (host.tiltSelected || host.driftButton))
        driftZone.visibility = visible(driving && host.driftSwipe && !usesSwipePad && !host.tiltSelected)
        if (!driving || !usesSwipePad) steerPad.release()
        steerPad.driftMode = host.tourSteering
        steerPad.visibility = visible(driving && usesSwipePad)
        // The item control is there while something can still be used (orbiting
        // triple shells and a trailing bunch included) or the roulette spins,
        // and takes touches only when there is something to use.
        // Tutorial: no item control until its item lesson begins, whatever the game reports.
        val itemsOpen = !next.practice || coach.itemsOpen
        val usable = next.usableItem != 0 && itemsOpen
        itemBox.visibility = visible(driving && itemsOpen && (usable || next.itemRolling))
        itemBox.armed = driving && usable
        itemBox.count = if (driving && usable) next.itemCount else 0
        // Keep the real track and red light visible, but don't stack the
        // normal intro text, REV or race controls behind the control picker.
        if (tutorialPickerShowing) {
            (listOf(hud, banner, pauseButton, revButton) + raceControls).forEach { it.visibility = View.GONE }
        }
        genericLayer.visibility = visible(!practiceLoading && (screen == S.OTHER || screen == S.PODIUM || screen == S.RESULTS && !finishing))
        updateResults(next, screen, grandPrixResults, phase, options)
        resultsShare.visibility = visible(screen == S.RESULTS && host.raceDiagnostics)
        // On Grand Prix results, Back ends the cup: it says so, and asks first.
        // A lost race has its own QUIT CUP button instead.
        val backLabel = if (grandPrixResults && !next.quickRace) "Quit Cup" else "Back"
        if (genericBack.text != backLabel) genericBack.text = backLabel
        genericBack.visibility = visible(!lost)

        val classic = practiceLoading || screen in setOf(S.INTRO, S.TITLE, S.MODE_MENU, S.DRIVER, S.COURSE_MENU, S.PAUSED)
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
     * Results controls. Grand Prix: no button while the game finishes the race
     * and counts the points (it does both on its own); NEXT RACE (CONTINUE
     * after the cup's last race) appears only once the game's results wait for
     * the player, and one tap moves on. A lost race gets RETRY and QUIT CUP,
     * the game's own two choices. Time Trials: its end menu as taps.
     */
    private fun updateResults(next: TourState, screen: Int, grandPrixResults: Boolean, phase: Int, options: Int) {
        val lost = phase == S.RESULTS_LOST
        val ready = phase == S.RESULTS_READY
        // A tap is offered again only if, a moment later, the game is somehow
        // still waiting on the same results (the tap never reached it).
        if (!ready || SystemClock.uptimeMillis() - nextTappedAt > NEXT_REOFFER_MS) nextTappedAt = 0L

        // Keep one transparent results overlay above the native finish camera.
        val showResults = grandPrixResults && phase in S.RESULTS_FINISHING..S.RESULTS_LOST
        if (!grandPrixResults && resultsNamed) {
            resultsNamed = false
            resultsView.leave()
        }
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

        resultsNext.visibility = visible(
            if (grandPrixResults) ready && nextTappedAt == 0L else screen == S.RESULTS && options == 0)
        // Quick Race: Race Again and Change Track side by side, each half the
        // row at most, gone together after either is tapped.
        val quick = grandPrixResults && next.quickRace
        resultsChange.visibility = visible(quick && ready && nextTappedAt == 0L)
        if (quick) {
            // The root's width: the results layer may only just have become
            // visible and not been laid out yet (width 0).
            val row = root.width - genericLayer.paddingLeft - genericLayer.paddingRight
            val w = if (row > 0) minOf(dp(NEXT_W), (row - dp(QUICK_GAP)) / 2) else dp(NEXT_W)
            for (b in listOf(resultsNext, resultsChange)) {
                val lp = b.layoutParams as FrameLayout.LayoutParams
                if (lp.width != w) { lp.width = w; b.layoutParams = lp }
            }
        } else (resultsNext.layoutParams as? FrameLayout.LayoutParams)?.let {
            if (it.width != dp(NEXT_W)) { it.width = dp(NEXT_W); resultsNext.layoutParams = it }
        }
        resultsNext.label = when {
            next.quickRace -> "RACE AGAIN"
            next.mode == S.GRAND_PRIX && next.cupRace < 3 -> "NEXT RACE"
            else -> "CONTINUE"
        }
        resultsNext.sub = null
        resultsNext.style = UiKit.Style.PRIMARY
        resultsNext.isEnabled = true
        resultsNext.contentDescription = resultsNext.label

        resultsOptions.visibility = visible(options != 0)
        if (options != shownOptions || next.resultCursor != shownCursor || lost != shownLost) {
            showOptions(options, next.resultCursor, lost)
        }
    }

    /**
     * Quick Race results: Race Again or Change Track, once. Only while the
     * game's results wait (RESULTS_READY) and nothing was tapped yet; both
     * buttons go at once, so a second tap on either can't send a second goal.
     */
    private fun quickRaceChoice(goal: Int) {
        if (state.resultsPhase != S.RESULTS_READY || nextTappedAt != 0L) return
        nextTappedAt = SystemClock.uptimeMillis()
        host.goal(goal, 0)
        resultsNext.visibility = View.GONE
        resultsChange.visibility = View.GONE
    }

    /**
     * Time Trials: after each lap, "LAP n  -0.42 AHEAD" (or BEHIND) against
     * the best complete run on this course under the same rules, for a few
     * seconds, on the race and on the results it ends in. Nothing without a
     * comparable run.
     */
    private fun updateSplits(next: TourState) {
        splits.update(next)
        val latest = splits.latest
        val now = SystemClock.uptimeMillis()
        if (latest !== splitShown) {
            splitShown = latest
            splitShownAt = now
        }
        val onScreen = next.screen == S.RACE || next.screen == S.RESULTS
        val show = latest != null && onScreen && now - splitShownAt < SPLIT_SHOW_MS
        splitBadge.delta = if (show) latest else null
        splitBadge.visibility = visible(show)
    }

    /** The split badge's text while it shows (for tests), else null. */
    internal val splitText get() = if (splitBadge.visibility == View.VISIBLE) splitBadge.delta?.text else null

    private fun updateBanner(next: TourState, race: Boolean) {
        val now = SystemClock.uptimeMillis()
        val loading = race && (next.raceState == S.RACE_SETUP || next.raceState == S.RACE_STAGING) && !next.started
        if (loading && !bannerRace) {
            bannerRace = true
            stagingAt = 0L
            val names = runCatching { host.names(2) }.getOrDefault(emptyArray())
            banner.title = if (next.practice) "Tutorial" else CourseNames.display(names.getOrElse(0) { "" })
            banner.subtitle = when {
                next.practice -> "Nothing counts toward records"
                next.quickRace -> "Quick Race"
                next.mode == S.GRAND_PRIX -> names.getOrElse(1) { "" }
                next.mode == S.TIME_TRIALS -> "Time Trials"
                else -> ""
            }
            banner.invalidate()
        }
        if (!race || next.raceState == S.RACE_IN_PROGRESS || next.raceState == 0) bannerRace = loading
        if (next.raceState == S.RACE_STAGING && stagingAt == 0L) stagingAt = now
        // Leave the cinematic camera intact. Show only this compact title over it,
        // then clear it on Lakitu's first light before REV and the racing HUD.
        val grandPrix = next.mode == S.GRAND_PRIX && !next.practice
        val show = loading && if (grandPrix) next.lights == 0
            else stagingAt == 0L || now - stagingAt < BANNER_STAGING_MS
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
        if (!driving || !state.started) reverseButton.release()
        reverseButton.visibility = visible(driving)
        // Shown from the grid so the thumb learns where it is; dimmed until GO, when it starts to act.
        reverseButton.dimmed = !state.started
        val label = if (driving && state.started && state.backingUp) "Reverse" else "Brake"
        reverseButton.caption = label.uppercase()
        val description = if (label == "Brake") "Brake. Double-tap and hold to reverse." else "Reverse"
        if (reverseButton.contentDescription != description) reverseButton.contentDescription = description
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
        quitDialog("Quit this cup?",
            "You'll go back to Game Select and lose this cup's points. Saved trophies, records and ghosts stay saved.", "Quit Cup") {
            host.goal(S.GOAL_RESULT_OPTION, S.RESULT_QUIT)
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
            s.screen == S.MODE_MENU && menus.gameSelectBack() -> Unit
            s.screen == S.PODIUM -> host.goal(S.GOAL_EXIT_PODIUM, 0)
            s.screen != S.RESULTS -> host.press(S.B)
            s.quickRace -> host.goal(S.GOAL_QUIT, 0)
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
        quitDialog(title, message, if (state.mode == S.GRAND_PRIX) "Quit Cup" else "Quit") { host.goal(S.GOAL_QUIT, 0) }
    }

    private var quitPrompt: AlertDialog? = null
    private fun quitDialog(title: String, message: String, action: String, confirm: () -> Unit) {
        if (quitPrompt?.isShowing == true) return
        val dialog = AlertDialog.Builder(root.context, R.style.TourDialog).setTitle(title).setMessage(message)
            .setNegativeButton("Keep playing", null)
            .setPositiveButton(action, null).create()
        quitPrompt = dialog
        dialog.setOnDismissListener { quitPrompt = null }
        dialog.show()
        dialog.findViewById<android.widget.TextView>(android.R.id.message)?.apply {
            typeface = kit.text
            textSize = 18f
            setTextColor(android.graphics.Color.WHITE)
        }
        for (which in listOf(AlertDialog.BUTTON_NEGATIVE, AlertDialog.BUTTON_POSITIVE)) {
            dialog.getButton(which).apply {
                typeface = kit.display
                textSize = 18f
                setTextColor(Brand.GOLD)
                minHeight = dp(48)
            }
        }
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
            it.isEnabled = false
            dialog.dismiss()
            confirm()
        }
    }

    private fun chip(context: Context, label: String) = Button(context).apply {
        text = label
        isAllCaps = false
        textSize = 16f
        typeface = kit.textBold
        minHeight = dp(48)
        minimumHeight = dp(48)
        setPadding(dp(18), 0, dp(18), 0)
        setTextColor(android.graphics.Color.WHITE)
        background = GradientDrawable().apply {
            cornerRadius = dp(24).toFloat()
            setColor(0xd9111b3a.toInt())
            setStroke(dp(2), 0xccffffff.toInt())
        }
        stateListAnimator = null
    }

    internal companion object {
        const val PAUSE_SIZE = 52
        const val NEXT_REOFFER_MS = 1500L
        const val BANNER_STAGING_MS = 900L
        const val SPLIT_SHOW_MS = 3500L
        /** Stand-in snapshot while the game starts: the branded intro screen. */
        private val STARTING = TourState(IntArray(TourState.SLOT_COUNT).also { it[TourState.SCREEN] = S.INTRO })
        // Bottom-right cluster, in dp.
        const val REVERSE_W = 132
        const val REVERSE_H = 56
        const val DRIFT = 76
        const val CLUSTER_GAP = 14
        const val ZONE_GAP = 24
        // Tour-style drift's Steer control, bottom left, in dp.
        const val STEER_W = 208
        const val STEER_H = 72
        // The item box above Drift, at the right safe edge, in dp: the stock
        // item window's 5:4, about 1.75x its old size on a Pixel in landscape.
        const val ITEM_W = 136
        const val ITEM_H = 108
        const val ITEM_GAP = 18
        // Landscape's own: a little smaller, closer to Drift.
        const val ITEM_W_LANDSCAPE = 126
        const val ITEM_H_LANDSCAPE = 100
        const val ITEM_GAP_LANDSCAPE = 12
        const val ITEM_H_MIN = 80
        /** Below the top row, to the minimap's top edge. */
        const val MINIMAP_GAP = 12
        // Results actions, in dp.
        const val NEXT_W = 260
        const val NEXT_H = 76
        const val QUICK_GAP = 12
        const val LOST_W = 440
        const val LOST_H = 64
    }
}
