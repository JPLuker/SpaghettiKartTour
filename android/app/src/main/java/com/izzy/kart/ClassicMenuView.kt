package com.izzy.kart

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.os.SystemClock
import android.view.MotionEvent
import android.view.View
import com.izzy.kart.TourState.Companion as S

/**
 * SpaghettiKartTour's own menu screens: title, Game Select, driver and course
 * pickers, and pause. They are a mobile game's screens, not the N64 menus
 * rescaled: big angled one-tap actions in Barlow, Back always top-left and
 * Settings always top-right, controls on the left in landscape and in thumb
 * reach under the scenery in portrait, over full-bleed course views from the
 * player's own game data (UiKit, CourseBackdrop).
 *
 * Every tap is a game action (TourMenu.c's direct goals): picking a mode and
 * class goes straight to driver select, Go goes straight to the course
 * screen, Start straight into the race. Nothing walks an invisible stock menu.
 */
internal class ClassicMenuView(context: Context, private val host: TourUi.Host) : View(context) {
    private val art = MenuArt.get(context)
    private val kit = UiKit.get(context)
    private val backdrop = CourseBackdrop(art)
    private val crisp = MenuArt.crisp()
    private val shade = Paint(Paint.ANTI_ALIAS_FLAG)
    private var state = TourState(IntArray(0))
    private var insets = android.graphics.Rect()
    private val targets = mutableListOf<Pair<RectF, () -> Unit>>()
    private var pressedIndex = -1
    private var cups: Array<String> = emptyArray()
    private var tracks: Array<String> = emptyArray()
    /** Game Select's second step: the mode whose classes are showing, or -1. */
    private var pickedMode = -1
    private var lastScreen = -1

    private val portrait get() = height > width
    private fun dp(v: Float) = kit.dp(v)

    /** The tappable areas from the last draw, in draw order (for tests). */
    internal fun hitTargets(): List<RectF> = targets.map { RectF(it.first) }

    fun show(next: TourState, cupNames: Array<String>, trackNames: Array<String>, safe: android.graphics.Rect) {
        if (next.screen != lastScreen) {
            pickedMode = -1
            pressedIndex = -1
            lastScreen = next.screen
        }
        state = next
        cups = cupNames
        tracks = trackNames
        insets = safe
        invalidate()
    }

    // ---- Layout ------------------------------------------------------------

    private val margin get() = dp(16f)

    /** Where a screen's controls go: left column in landscape, under the scenery in portrait. */
    private fun controlArea(): RectF = if (portrait) {
        RectF(insets.left + margin, height * 0.42f, width - insets.right - margin, height - insets.bottom - margin)
    } else {
        val w = (width * 0.42f).coerceIn(dp(300f), dp(440f))
        RectF(insets.left + margin, insets.top + dp(84f), insets.left + margin + w, height - insets.bottom - margin)
    }

    private fun target(rect: RectF, action: () -> Unit): Boolean {
        targets += rect to action
        return targets.size - 1 == pressedIndex
    }

    /** Index the next target will get, for drawing its pressed state before adding it. */
    private fun isPressedNext() = targets.size == pressedIndex

    private fun button(rect: RectF, label: String, style: UiKit.Style, sub: String? = null,
                       align: Paint.Align = Paint.Align.LEFT, canvas: Canvas, action: (() -> Unit)?) {
        val pressed = action != null && isPressedNext()
        val area = kit.angledButton(canvas, rect, label, style, pressed, sub, align)
        if (action != null) target(area, action)
    }

    /** Back top-left and Settings top-right, the same on every screen. */
    private fun chrome(canvas: Canvas, back: (() -> Unit)?) {
        val y = insets.top + margin + dp(24f)
        if (back != null) {
            val pressed = isPressedNext()
            target(kit.iconButton(canvas, insets.left + margin + dp(24f), y, UiKit.Icon.BACK, pressed), back)
        }
        val pressed = isPressedNext()
        target(kit.iconButton(canvas, width - insets.right - margin - dp(24f), y, UiKit.Icon.GEAR, pressed)) {
            host.openSettings()
        }
    }

    private fun scheduleBackdrop(delay: Long) {
        if (delay >= 0) postInvalidateDelayed(delay)
    }

    // ---- Drawing -----------------------------------------------------------

    override fun onDraw(canvas: Canvas) {
        targets.clear()
        when (state.screen) {
            S.INTRO -> intro(canvas)
            S.TITLE -> title(canvas)
            S.MODE_MENU -> gameSelect(canvas)
            S.DRIVER -> driverSelect(canvas)
            S.COURSE_MENU -> courseSelect(canvas)
            S.PAUSED -> pause(canvas)
        }
    }

    /** Our opening mark in place of the startup logos, with credits kept apart from it. */
    private fun intro(canvas: Canvas) {
        Brand.backdrop(canvas, width, height)
        val markW = minOf(width * 0.82f, height * 1.1f)
        val markTop = height * 0.36f - Brand.wordmarkHeight(markW) / 2f
        val markH = Brand.wordmark(resources, canvas, width / 2f, markTop, markW)
        Brand.checkerBand(canvas, markTop + markH + markW * 0.06f, markW * 0.07f, width)
        val credit = minOf(width, height) / 38f
        Brand.credits(canvas, width / 2f, height - insets.bottom - credit * 4.6f, credit)
        targets += RectF(0f, 0f, width.toFloat(), height.toFloat()) to { host.press(S.A) }
    }

    /** Title: one composed shot from the player's game, the wordmark, one big Play, the gear. */
    private fun title(canvas: Canvas) {
        backdrop.fixed = "LuigiRaceway"
        backdrop.draw(canvas, width, height, 0x22000000)
        val markW = if (portrait) width * 0.78f else minOf(width * 0.4f, height * 0.85f)
        val playW = if (portrait) width * 0.66f else minOf(width * 0.32f, dp(360f))
        val playH = dp(72f)
        val cx: Float
        val playTop: Float
        if (portrait) {
            Brand.wordmark(resources, canvas, width / 2f, insets.top + height * 0.08f, markW)
            cx = width / 2f
            playTop = height - insets.bottom - playH - height * 0.1f
        } else {
            cx = insets.left + margin + dp(8f) + markW / 2f
            Brand.wordmark(resources, canvas, cx, insets.top + height * 0.12f, markW)
            playTop = height - insets.bottom - playH - height * 0.14f
        }
        val stripeW = playW * 1.3f
        Brand.checkerBand(canvas, playTop + playH * 0.3f, playH * 0.4f, 0, cx - stripeW / 2, cx + stripeW / 2)
        button(RectF(cx - playW / 2, playTop, cx + playW / 2, playTop + playH), "PLAY", UiKit.Style.PRIMARY,
            align = Paint.Align.CENTER, canvas = canvas) { host.press(S.A) }
        chrome(canvas, back = null)
    }

    /** Game Select: two big one-tap actions, then the class (or Begin / Records). */
    private fun gameSelect(canvas: Canvas) {
        backdrop.fixed = null
        scheduleBackdrop(backdrop.draw(canvas, width, height))
        val area = controlArea()
        chrome(canvas) { if (pickedMode >= 0) { pickedMode = -1; invalidate() } else host.press(S.B) }
        val modes = (0 until state.modeCount).map { state.modeId(it) }
            .filter { it == S.GRAND_PRIX || it == S.TIME_TRIALS }
            .ifEmpty { listOf(S.GRAND_PRIX, S.TIME_TRIALS) }
        val bigH = if (portrait) dp(88f) else dp(84f)
        val gap = dp(14f)
        if (pickedMode < 0) {
            val total = modes.size * bigH + (modes.size - 1) * gap + dp(44f)
            var y = area.bottom - total
            kit.heading(canvas, "Choose a race", area.left, y + dp(26f), dp(28f))
            y += dp(44f)
            modes.forEach { mode ->
                val (name, sub) = when (mode) {
                    S.GRAND_PRIX -> "GRAND PRIX" to "Four races, one cup"
                    else -> "TIME TRIALS" to "Race the clock and your ghost"
                }
                val style = if (mode == S.GRAND_PRIX) UiKit.Style.PRIMARY else UiKit.Style.LIGHT
                button(RectF(area.left, y, area.right, y + bigH), name, style, sub, canvas = canvas) {
                    pickedMode = mode
                    pressedIndex = -1
                    invalidate()
                }
                y += bigH + gap
            }
        } else {
            val options = if (pickedMode == S.GRAND_PRIX) {
                listOf("50CC" to "Relaxed", "100CC" to "Quicker", "150CC" to "Full speed") +
                    (if (state.extraUnlocked) listOf("MIRROR" to "150cc, flipped") else emptyList())
            } else {
                listOf("BEGIN" to "Pick a driver and course", "RECORDS" to "Best times and ghosts")
            }
            val rowH = if (portrait) dp(64f) else dp(58f)
            val rowGap = dp(10f)
            val total = options.size * rowH + (options.size - 1) * rowGap + dp(44f)
            var y = area.bottom - total
            kit.heading(canvas, if (pickedMode == S.GRAND_PRIX) "Grand Prix" else "Time Trials", area.left, y + dp(26f), dp(28f))
            y += dp(44f)
            options.forEachIndexed { index, (name, sub) ->
                val style = if (name == "150CC" || name == "BEGIN") UiKit.Style.PRIMARY else UiKit.Style.LIGHT
                val mode = pickedMode
                button(RectF(area.left, y, area.right, y + rowH), name, style, sub, canvas = canvas) {
                    host.goal(S.GOAL_START, mode * 16 + index)
                    // The game moves on; coming back to Game Select starts from the two modes.
                    pickedMode = -1
                }
                y += rowH + rowGap
            }
        }
    }

    /** Driver select: the eight drivers from the player's game, then Go. */
    private fun driverSelect(canvas: Canvas) {
        backdrop.fixed = null
        scheduleBackdrop(backdrop.draw(canvas, width, height, 0x77000000))
        chrome(canvas) { host.press(S.B) }
        val area = controlArea()
        val chosen = state.gridCursor
        val columns = 4
        val goH = dp(64f)
        val nameH = dp(22f)
        val gap = dp(10f)
        val cell = minOf((area.width() - gap * (columns - 1)) / columns,
            (area.height() - goH - dp(56f) - gap * 2 - nameH * 2) / 2)
        val gridW = cell * columns + gap * (columns - 1)
        val gridH = (cell + nameH) * 2 + gap
        val top = area.bottom - goH - dp(18f) - gridH
        kit.heading(canvas, "Choose your driver", area.left, top - dp(16f), dp(26f))
        val left = area.left + (area.width() - gridW) / 2
        for (slot in 1..8) {
            val index = slot - 1
            val x = left + (index % columns) * (cell + gap)
            val y = top + (index / columns) * (cell + nameH + gap)
            val rect = RectF(x, y, x + cell, y + cell)
            val selected = chosen == slot
            val pressed = isPressedNext()
            shade.style = Paint.Style.FILL
            shade.color = if (selected) Brand.GOLD else 0xcc0d1530.toInt()
            canvas.drawRoundRect(rect, dp(10f), dp(10f), shade)
            val frameIndex = if (selected) (SystemClock.uptimeMillis() / 70 % 17).toInt() else 0
            val face = art.selection("%s_face_%02d".format(FACE_NAMES[index], frameIndex))
                ?: art.selection("%s_face_00".format(FACE_NAMES[index]))
            val inset = dp(4f) + if (pressed) dp(2f) else 0f
            val faceRect = RectF(rect.left + inset, rect.top + inset, rect.right - inset, rect.bottom - inset)
            if (face != null) {
                canvas.drawBitmap(face, null, faceRect, crisp)
            } else {
                shade.color = S.DRIVER_COLORS[index]
                canvas.drawOval(faceRect, shade)
                kit.label(canvas, S.DRIVERS[index].take(1), faceRect.centerX(), faceRect.centerY() + cell * 0.14f,
                    cell * 0.4f, Brand.NAVY, kit.display, Paint.Align.CENTER, shadow = false)
            }
            shade.style = Paint.Style.STROKE
            shade.strokeWidth = dp(if (selected) 3f else 1.5f)
            shade.color = if (selected) Brand.NAVY else 0x66ffffff
            canvas.drawRoundRect(rect, dp(10f), dp(10f), shade)
            shade.style = Paint.Style.FILL
            kit.label(canvas, S.DRIVERS[index], rect.centerX(), rect.bottom + nameH * 0.8f, minOf(nameH * 0.8f, cell * 0.2f),
                if (selected) Brand.GOLD else Color.WHITE, kit.textBold, Paint.Align.CENTER)
            target(RectF(rect.left, rect.top, rect.right, rect.bottom + nameH)) {
                if (state.gridCursor == slot) host.goal(S.GOAL_DRIVER_START, slot)
                else host.goal(S.GOAL_DRIVER, slot, confirm = false)
            }
        }
        val goTop = area.bottom - goH
        if (chosen in 1..8) {
            val name = S.DRIVERS[chosen - 1]
            button(RectF(area.left, goTop, area.right, goTop + goH), "GO", UiKit.Style.PRIMARY,
                "$name · ${S.DRIVER_WEIGHT[chosen - 1]}", canvas = canvas) { host.goal(S.GOAL_DRIVER_START, chosen) }
        } else {
            button(RectF(area.left, goTop, area.right, goTop + goH), "PICK A DRIVER", UiKit.Style.DISABLED,
                canvas = canvas, action = null)
        }
    }

    /** Course select: cups as one-tap buttons, the cup's courses, then Start. */
    private fun courseSelect(canvas: Canvas) {
        val gp = state.mode == S.GRAND_PRIX
        val count = minOf(state.cupCount, cups.size).coerceAtLeast(0)
        val courseCount = if (state.courseCount > 0) minOf(state.courseCount, tracks.size) else tracks.size
        val focus = tracks.getOrNull(if (gp) 0 else state.course.coerceIn(0, (courseCount - 1).coerceAtLeast(0)))
        backdrop.fixed = focus?.let { previewName(it) } ?: UiKit.COURSES.first()
        backdrop.draw(canvas, width, height, 0x66000000)
        chrome(canvas) { host.press(S.B) }
        val area = controlArea()
        val cupH = dp(52f)
        val rowH = dp(40f)
        val startH = dp(64f)
        val gap = dp(10f)
        val cupRows = (count + 1) / 2
        val listH = courseCount * (rowH + dp(6f))
        val total = dp(44f) + cupRows * (cupH + gap) + dp(8f) + listH + gap + startH
        var y = (area.bottom - total).coerceAtLeast(area.top)
        kit.heading(canvas, if (gp) "Choose a cup" else "Choose a course", area.left, y + dp(26f), dp(26f))
        y += dp(44f)
        val colW = (area.width() - gap) / 2
        for (i in 0 until count) {
            val x = area.left + (i % 2) * (colW + gap)
            val cy = y + (i / 2) * (cupH + gap)
            val name = cups[i].uppercase().removeSuffix(" CUP")
            button(RectF(x, cy, x + colW, cy + cupH), name, if (state.cup == i) UiKit.Style.SELECTED else UiKit.Style.GLASS,
                canvas = canvas) { host.goal(S.GOAL_CUP, i, confirm = false) }
        }
        y += cupRows * (cupH + gap) + dp(8f)
        for (i in 0 until courseCount) {
            val rect = RectF(area.left, y, area.right, y + rowH)
            val selected = !gp && state.course == i
            if (gp) {
                kit.panel(canvas, rect)
                kit.label(canvas, "${i + 1}", rect.left + dp(24f), rect.centerY() + dp(7f), dp(20f), Brand.GOLD, kit.display)
                kit.label(canvas, tracks[i], rect.left + dp(52f), rect.centerY() + dp(6f), dp(17f), Color.WHITE, kit.textBold)
            } else {
                button(rect, tracks[i].uppercase(), if (selected) UiKit.Style.SELECTED else UiKit.Style.GLASS,
                    canvas = canvas) { host.goal(S.GOAL_COURSE, i, confirm = false) }
            }
            y += rowH + dp(6f)
        }
        y += gap
        val cup = state.cup.coerceAtLeast(0)
        val course = if (gp) 0 else state.course.coerceAtLeast(0)
        button(RectF(area.left, y, area.right, y + startH), if (gp) "START CUP" else "START", UiKit.Style.PRIMARY,
            focus, canvas = canvas) { host.goal(S.GOAL_COURSE_START, cup * 16 + course) }
    }

    /** Pause: the race stays frozen behind; one panel of direct actions. */
    private fun pause(canvas: Canvas) {
        shade.color = 0x99000000.toInt()
        canvas.drawRect(0f, 0f, width.toFloat(), height.toFloat(), shade)
        val options = S.pauseOptions(state.mode).map { it.uppercase() } + "SETTINGS"
        val rowH = dp(58f)
        val gap = dp(10f)
        val panelW = minOf(width - insets.left - insets.right - margin * 2, dp(380f))
        val panelH = dp(64f) + options.size * (rowH + gap) + dp(10f)
        val left = (width - panelW) / 2
        val top = ((height - panelH) / 2).coerceAtLeast(insets.top + margin)
        kit.panel(canvas, RectF(left, top, left + panelW, top + panelH))
        kit.heading(canvas, "Paused", left + dp(22f), top + dp(44f), dp(30f))
        var y = top + dp(64f)
        options.forEachIndexed { index, label ->
            val style = when {
                index == 0 -> UiKit.Style.PRIMARY
                index == options.lastIndex -> UiKit.Style.GLASS
                else -> UiKit.Style.LIGHT
            }
            button(RectF(left + dp(18f), y, left + panelW - dp(18f), y + rowH), label, style, canvas = canvas) {
                if (index == options.lastIndex) host.openSettings() else host.choosePause(index)
            }
            y += rowH + gap
        }
    }

    private fun previewName(course: String): String? {
        val key = course.lowercase().filter { it.isLetterOrDigit() }
        return UiKit.COURSES.firstOrNull { it.lowercase() == key }
    }

    // ---- Touch ---------------------------------------------------------------

    override fun onTouchEvent(event: MotionEvent): Boolean {
        val hit = targets.indexOfLast { it.first.contains(event.x, event.y) }
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> { pressedIndex = hit; invalidate() }
            MotionEvent.ACTION_MOVE -> if (hit != pressedIndex && pressedIndex >= 0) { pressedIndex = -1; invalidate() }
            MotionEvent.ACTION_UP -> {
                val was = pressedIndex
                pressedIndex = -1
                invalidate()
                if (hit >= 0 && hit == was) {
                    performClick()
                    targets[hit].second()
                }
            }
            MotionEvent.ACTION_CANCEL -> { pressedIndex = -1; invalidate() }
        }
        return true
    }

    override fun performClick(): Boolean { super.performClick(); return true }

    companion object {
        private val FACE_NAMES = listOf("mario", "luigi", "peach", "toad", "yoshi", "donkeykong", "wario", "bowser")
    }
}
