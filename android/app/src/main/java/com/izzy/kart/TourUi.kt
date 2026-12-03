package com.izzy.kart

import android.content.Context
import android.graphics.Color
import android.graphics.Rect
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.widget.Button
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
        fun safeArea(top: Int, bottom: Int, left: Int, right: Int, width: Int, height: Int)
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
    private val pauseButton = roundButton(context, "II", 44)
    private val driftButton = roundButton(context, "DRIFT", 76)
    private val driftZone = DriftZone(context) { host.swipeDrift() }
    private val genericLayer = FrameLayout(context)
    private val genericBack = chip(context, "Back")
    private val menus = ClassicMenuView(context, host)
    private var cups: Array<String> = emptyArray()
    private var tracks: Array<String> = emptyArray()
    private var namedCup = -2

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
        // Beside the button, inside the strip the HUD already keeps clear.
        raceLayer.addView(driftZone, FrameLayout.LayoutParams(dp(84), dp(76), Gravity.BOTTOM or Gravity.END).apply {
            marginEnd = dp(76 + 8)
        })
        root.addView(raceLayer, FrameLayout.LayoutParams(-1, -1))

        genericBack.setOnClickListener { host.press(S.B) }
        genericLayer.addView(genericBack, FrameLayout.LayoutParams(-2, -2, Gravity.BOTTOM or Gravity.START))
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
        // The HUD starts below the status area and the pause control's row, and
        // its bottom group (place, minimap, speedometer) stays above the gesture
        // area and the Drift button.
        host.safeArea(insets.top + m + dp(48), insets.bottom + m + dp(84), insets.left, insets.right,
            root.width, root.height)
    }

    /** The swipe-drift area, in root coordinates (for tests). */
    internal fun driftZoneBounds(): Rect = Rect().also { driftZone.getHitRect(it); it.offset(raceLayer.left, raceLayer.top) }

    fun hideAll() {
        listOf(surface, raceLayer, genericLayer, menus).forEach { it.visibility = View.GONE }
    }

    /** Called on the UI thread every refresh with the game's latest snapshot. */
    fun update(next: TourState, driving: Boolean) {
        val screen = next.screen
        val race = screen == S.RACE
        surface.visibility = visible(driving || screen == S.OTHER || screen == S.RESULTS)
        raceLayer.visibility = visible(race)
        driftButton.visibility = visible(driving && host.driftButton)
        driftZone.visibility = visible(driving && host.driftButton && host.driftSwipe)
        genericLayer.visibility = visible(screen == S.OTHER || screen == S.RESULTS)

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
}
