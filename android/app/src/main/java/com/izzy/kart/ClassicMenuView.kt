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
    private val scenes = SceneStore.get(context)
    private val backdrop = CourseBackdrop(scenes)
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

    /**
     * Where a screen's controls go: a left column in landscape; in portrait a
     * centred column below the Back/Settings row, inside the safe area.
     */
    private fun controlArea(): RectF = if (portrait) {
        val w = minOf(width - insets.left - insets.right - margin * 2, dp(520f))
        val left = insets.left + (width - insets.left - insets.right - w) / 2
        RectF(left, insets.top + dp(84f), left + w, height - insets.bottom - margin)
    } else {
        val w = (width * 0.42f).coerceIn(dp(300f), dp(440f))
        RectF(insets.left + margin, insets.top + dp(84f), insets.left + margin + w, height - insets.bottom - margin)
    }

    /**
     * Top of a control group [total] tall. The group is placed as a whole:
     * centred in landscape; in portrait just above centre, so it isn't left
     * floating low with a big empty field over it, and stays in thumb reach.
     */
    private fun groupTop(area: RectF, total: Float): Float {
        val spare = (area.height() - total).coerceAtLeast(0f)
        return area.top + spare * (if (portrait) 0.45f else 0.5f)
    }

    /** Headings start the column in landscape and are centred over it in portrait. */
    private fun heading(canvas: Canvas, label: String, area: RectF, baseline: Float, size: Float) =
        kit.heading(canvas, label, area.left, baseline, size, centerX = if (portrait) area.centerX() else null)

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

    /** Achievements, beside Settings on the title and Game Select (registered last, so other targets keep their order). */
    private fun achievementsButton(canvas: Canvas) {
        val y = insets.top + margin + dp(24f)
        val x = width - insets.right - margin - dp(24f) - dp(60f)
        val pressed = isPressedNext()
        target(kit.iconButton(canvas, x, y, UiKit.Icon.TROPHY, pressed)) { host.openAchievements() }
    }

    private fun scheduleBackdrop(delay: Long) {
        if (delay >= 0) postInvalidateDelayed(delay)
    }

    // ---- Drawing -----------------------------------------------------------

    override fun onDraw(canvas: Canvas) {
        targets.clear()
        // Every menu screen owns the whole display: an opaque base first, so
        // whatever the engine is still rendering underneath (its stock menus)
        // can never show through, even if a backdrop draws partly or not at all.
        // Pause alone keeps the frozen race visible behind its panel.
        if (state.screen != S.PAUSED) canvas.drawColor(Brand.NAVY)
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
        // A captured scene (Luigi Raceway first, else any raced course), or the bright brand wash.
        val shot = UiKit.COURSES.firstOrNull { scenes.has(it, portrait) && scenes.usable(it, portrait) }
            ?: UiKit.COURSES.firstOrNull { scenes.usable(it, !portrait) }
        if (shot != null) {
            backdrop.fixed = shot
            backdrop.draw(canvas, width, height, 0x22000000)
        } else {
            Brand.backdrop(canvas, width, height)
        }
        val area = controlArea()
        val markW = if (portrait) area.width() * 0.92f else minOf(area.width(), height * 0.8f)
        val markH = Brand.wordmarkHeight(markW)
        val playW = if (portrait) area.width() * 0.72f else area.width() * 0.8f
        val playH = dp(72f)
        val gap = if (portrait) height * 0.12f else dp(40f)
        val top = groupTop(area, markH + gap + playH)
        val cx = area.centerX()
        Brand.wordmark(resources, canvas, cx, top, markW)
        val playTop = top + markH + gap
        val stripeW = playW * 1.3f
        Brand.checkerBand(canvas, playTop + playH * 0.3f, playH * 0.4f, 0, cx - stripeW / 2, cx + stripeW / 2)
        button(RectF(cx - playW / 2, playTop, cx + playW / 2, playTop + playH), "PLAY", UiKit.Style.PRIMARY,
            align = Paint.Align.CENTER, canvas = canvas) { host.press(S.A) }
        chrome(canvas, back = null)
        achievementsButton(canvas)
    }

    /** Game Select: Grand Prix, Time Trials and Practice Drive, then the class (or Begin / Records). */
    private fun gameSelect(canvas: Canvas) {
        backdrop.fixed = null
        scheduleBackdrop(backdrop.draw(canvas, width, height))
        val area = controlArea()
        chrome(canvas) { if (pickedMode >= 0) { pickedMode = -1; invalidate() } else host.press(S.B) }
        val modes = (0 until state.modeCount).map { state.modeId(it) }
            .filter { it == S.GRAND_PRIX || it == S.TIME_TRIALS }
            .ifEmpty { listOf(S.GRAND_PRIX, S.TIME_TRIALS) }
        val headH = dp(48f)
        if (pickedMode < 0) {
            val bigH = dp(88f)
            val gap = dp(14f)
            val practiceH = dp(72f)
            val total = headH + modes.size * (bigH + gap) + practiceH
            var y = groupTop(area, total)
            heading(canvas, "Choose a race", area, y + dp(30f), dp(30f))
            y += headH
            modes.forEach { mode ->
                val (name, sub) = when (mode) {
                    S.GRAND_PRIX -> "GRAND PRIX" to "Four races, one cup"
                    else -> "TIME TRIALS" to "Race the clock and your ghost"
                }
                val style = if (mode == S.GRAND_PRIX) UiKit.Style.PRIMARY else UiKit.Style.LIGHT
                button(RectF(area.left, y, area.right, y + bigH), name, style, sub, Paint.Align.CENTER, canvas) {
                    pickedMode = mode
                    pressedIndex = -1
                    invalidate()
                }
                y += bigH + gap
            }
            // Its own entry, right under Time Trials: a short guided drive where nothing counts.
            button(RectF(area.left, y, area.right, y + practiceH), "PRACTICE DRIVE", UiKit.Style.GLASS,
                "Learn steering, drifting and items", Paint.Align.CENTER, canvas) { host.goal(S.GOAL_PRACTICE, 0) }
            achievementsButton(canvas)
        } else {
            val options = if (pickedMode == S.GRAND_PRIX) {
                listOf("50CC" to "Relaxed", "100CC" to "Quicker", "150CC" to "Full speed") +
                    (if (state.extraUnlocked) listOf("MIRROR" to "150cc, flipped") else emptyList())
            } else {
                listOf("BEGIN" to "Pick a driver and course", "RECORDS" to "Best times and ghosts")
            }
            val rowH = dp(72f)
            val rowGap = dp(12f)
            val total = headH + options.size * rowH + (options.size - 1) * rowGap
            var y = groupTop(area, total)
            heading(canvas, if (pickedMode == S.GRAND_PRIX) "Grand Prix" else "Time Trials", area, y + dp(30f), dp(30f))
            y += headH
            options.forEachIndexed { index, (name, sub) ->
                val style = if (name == "150CC" || name == "BEGIN") UiKit.Style.PRIMARY else UiKit.Style.LIGHT
                val mode = pickedMode
                button(RectF(area.left, y, area.right, y + rowH), name, style, sub, Paint.Align.CENTER, canvas) {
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
        scheduleBackdrop(backdrop.draw(canvas, width, height, 0x55000000))
        chrome(canvas) { host.press(S.B) }
        val area = controlArea()
        val chosen = state.gridCursor
        val columns = 4
        val headH = dp(48f)
        val goH = dp(76f)
        val nameH = dp(30f)
        val gap = dp(12f)
        val cell = minOf((area.width() - gap * (columns - 1)) / columns, dp(112f),
            (area.height() - headH - goH - gap * 3 - nameH * 2) / 2)
        val gridW = cell * columns + gap * (columns - 1)
        val gridH = (cell + nameH) * 2 + gap
        val top = groupTop(area, headH + gridH + gap * 2 + goH)
        heading(canvas, "Choose your driver", area, top + dp(30f), dp(28f))
        val gridTop = top + headH
        val left = area.left + (area.width() - gridW) / 2
        for (slot in 1..8) {
            val index = slot - 1
            val x = left + (index % columns) * (cell + gap)
            val y = gridTop + (index / columns) * (cell + nameH + gap)
            val rect = RectF(x, y, x + cell, y + cell)
            val selected = chosen == slot
            val pressed = isPressedNext()
            shade.style = Paint.Style.FILL
            shade.color = if (selected) Brand.GOLD else 0xcc0d1530.toInt()
            canvas.drawRoundRect(rect, dp(12f), dp(12f), shade)
            val frameIndex = if (selected) (SystemClock.uptimeMillis() / 70 % 17).toInt() else 0
            val face = art.selection("%s_face_%02d".format(FACE_NAMES[index], frameIndex))
                ?: art.selection("%s_face_00".format(FACE_NAMES[index]))
            val inset = dp(6f) + if (pressed) dp(2f) else 0f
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
            canvas.drawRoundRect(rect, dp(12f), dp(12f), shade)
            shade.style = Paint.Style.FILL
            val nameSize = minOf(dp(16f), cell * 0.17f)
            kit.label(canvas, S.DRIVERS[index], rect.centerX(), rect.bottom + dp(8f) + nameSize, nameSize,
                if (selected) Brand.GOLD else Color.WHITE, kit.textBold, Paint.Align.CENTER)
            target(RectF(rect.left, rect.top, rect.right, rect.bottom + nameH)) {
                if (state.gridCursor == slot) host.goal(S.GOAL_DRIVER_START, slot)
                else host.goal(S.GOAL_DRIVER, slot, confirm = false)
            }
        }
        val goTop = gridTop + gridH + gap * 2
        val goW = minOf(area.width(), dp(420f))
        val goRect = RectF(area.centerX() - goW / 2, goTop, area.centerX() + goW / 2, goTop + goH)
        if (chosen in 1..8) {
            button(goRect, "GO", UiKit.Style.PRIMARY, "${S.DRIVERS[chosen - 1]} · ${S.DRIVER_WEIGHT[chosen - 1]}",
                Paint.Align.CENTER, canvas) { host.goal(S.GOAL_DRIVER_START, chosen) }
        } else {
            button(goRect, "PICK A DRIVER", UiKit.Style.DISABLED, align = Paint.Align.CENTER, canvas = canvas, action = null)
        }
    }

    /**
     * Cup picker: the four cups as icons, one preview of the selected cup, its
     * four courses as one list, and one centred Start. All three refer to the
     * same cup; Start goes straight into the race.
     */
    private fun courseSelect(canvas: Canvas) {
        val gp = state.mode == S.GRAND_PRIX
        val count = minOf(state.cupCount, cups.size, 4).coerceAtLeast(0)
        val courseCount = if (state.courseCount > 0) minOf(state.courseCount, tracks.size) else tracks.size
        val selectedCourse = if (gp) 0 else state.course.coerceIn(0, (courseCount - 1).coerceAtLeast(0))
        val focus = tracks.getOrNull(selectedCourse)
        val focusScene = focus?.let { previewName(it) }
        // Landscape: the selected course is the full-bleed backdrop. Portrait: it gets its own card.
        backdrop.fixed = if (!portrait) focusScene ?: "" else null
        backdrop.draw(canvas, width, height, 0x55000000)
        chrome(canvas) { host.press(S.B) }
        val area = controlArea()
        val headH = dp(48f)
        val gap = dp(14f)
        val cupCell = minOf((area.width() - gap * 3) / 4, if (portrait) dp(96f) else dp(78f))
        val cupLabelH = dp(24f)
        val rowH = if (portrait) dp(44f) else dp(36f)
        val previewH = if (portrait) minOf(area.width() * 9f / 16f, height * 0.24f) else 0f
        val startH = dp(72f)
        val total = headH + cupCell + cupLabelH + gap + (if (portrait) previewH + gap else 0f) +
            courseCount * rowH + gap + startH
        var y = groupTop(area, total)
        heading(canvas, if (gp) "Choose a cup" else "Choose a course", area, y + dp(30f), dp(28f))
        y += headH

        // Four cup icons from the player's game, the selected one framed in gold.
        val cupsW = cupCell * count + gap * (count - 1).coerceAtLeast(0)
        var x = area.centerX() - cupsW / 2
        for (i in 0 until count) {
            val rect = RectF(x, y, x + cupCell, y + cupCell)
            val selected = state.cup == i
            val pressed = isPressedNext()
            shade.style = Paint.Style.FILL
            shade.color = if (selected) Brand.GOLD else 0xcc0d1530.toInt()
            canvas.drawRoundRect(rect, dp(12f), dp(12f), shade)
            val icon = cupTexture(cups[i])
            val inset = dp(8f) + if (pressed) dp(2f) else 0f
            val iconRect = RectF(rect.left + inset, rect.top + inset, rect.right - inset, rect.bottom - inset)
            if (icon != null) {
                MenuArt.drawContain(canvas, icon, iconRect, crisp)
            } else {
                kit.label(canvas, cups[i].take(1), iconRect.centerX(), iconRect.centerY() + cupCell * 0.16f, cupCell * 0.46f,
                    if (selected) Brand.NAVY else Color.WHITE, kit.display, Paint.Align.CENTER, shadow = false)
            }
            shade.style = Paint.Style.STROKE
            shade.strokeWidth = dp(if (selected) 3f else 1.5f)
            shade.color = if (selected) Brand.NAVY else 0x66ffffff
            canvas.drawRoundRect(rect, dp(12f), dp(12f), shade)
            shade.style = Paint.Style.FILL
            kit.label(canvas, cups[i].removeSuffix(" Cup").removeSuffix(" CUP"), rect.centerX(), rect.bottom + dp(18f),
                dp(14f), if (selected) Brand.GOLD else Color.WHITE, kit.textBold, Paint.Align.CENTER)
            target(RectF(rect.left, rect.top, rect.right, rect.bottom + cupLabelH)) { host.goal(S.GOAL_CUP, i, confirm = false) }
            x += cupCell + gap
        }
        y += cupCell + cupLabelH + gap

        // Portrait: one preview of the selected cup (its first course, or the chosen one).
        if (portrait) {
            val card = RectF(area.left, y, area.right, y + previewH)
            val scene = focus?.let { scenes.scene(it, true) }
            canvas.save()
            canvas.clipRect(card)
            if (scene != null) {
                MenuArt.drawCover(canvas, scene, android.graphics.Rect(card.left.toInt(), card.top.toInt(),
                    card.right.toInt(), card.bottom.toInt()), smooth)
            } else {
                // Not raced yet: the cup's own icon on the brand panel, never a stretched preview.
                Brand.menuFallback(canvas, width, height)
                val cupName = cups.getOrElse(state.cup.coerceAtLeast(0)) { "" }
                val icon = cupTexture(cupName)
                if (icon != null) {
                    val s = previewH * 0.6f
                    MenuArt.drawContain(canvas, icon, RectF(card.centerX() - s / 2, card.centerY() - s / 2,
                        card.centerX() + s / 2, card.centerY() + s / 2), crisp)
                } else if (cupName.isNotEmpty()) {
                    // No cup art either: name the cup rather than leave an empty frame.
                    kit.label(canvas, cupName.uppercase(), card.centerX(), card.centerY() + dp(10f), dp(28f),
                        Color.WHITE, kit.display, Paint.Align.CENTER)
                }
            }
            canvas.restore()
            shade.style = Paint.Style.STROKE
            shade.strokeWidth = dp(2f)
            shade.color = 0xccffffff.toInt()
            canvas.drawRect(card, shade)
            shade.style = Paint.Style.FILL
            y += previewH + gap
        }

        // The cup's courses as one grouped list.
        val list = RectF(area.left, y, area.right, y + courseCount * rowH)
        kit.panel(canvas, list)
        for (i in 0 until courseCount) {
            val row = RectF(list.left, y, list.right, y + rowH)
            val selected = !gp && selectedCourse == i
            if (selected) {
                shade.color = 0x55fff090
                canvas.drawRect(row.left + dp(10f), row.top + dp(3f), row.right - dp(10f), row.bottom - dp(3f), shade)
            }
            kit.label(canvas, "${i + 1}", row.left + dp(30f), row.centerY() + dp(7f), dp(20f), Brand.GOLD, kit.display)
            kit.label(canvas, tracks[i], row.left + dp(58f), row.centerY() + dp(6f), dp(17f),
                if (selected) Brand.GOLD else Color.WHITE, kit.textBold)
            if (!gp) target(row) { host.goal(S.GOAL_COURSE, i, confirm = false) }
            y += rowH
        }
        y += gap
        val cup = state.cup.coerceAtLeast(0)
        val startW = minOf(area.width(), dp(420f))
        button(RectF(area.centerX() - startW / 2, y, area.centerX() + startW / 2, y + startH),
            if (gp) "START CUP" else "START", UiKit.Style.PRIMARY, focus, Paint.Align.CENTER, canvas) {
            host.goal(S.GOAL_COURSE_START, cup * 16 + selectedCourse)
        }
    }

    private val smooth = Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG)

    private fun cupTexture(name: String): Bitmap? {
        val key = name.lowercase()
        return when {
            "mushroom" in key -> art.tkmk("gTextureMenuMushroomCup")
            "flower" in key -> art.tkmk("gTextureMenuFlowerCup")
            "star" in key -> art.tkmk("gTextureMenuStarCup")
            "special" in key -> art.tkmk("gTextureMenuSpecialCup")
            else -> null
        }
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
        kit.heading(canvas, "Paused", left, top + dp(44f), dp(30f), centerX = left + panelW / 2)
        var y = top + dp(64f)
        options.forEachIndexed { index, label ->
            val style = when {
                index == 0 -> UiKit.Style.PRIMARY
                index == options.lastIndex -> UiKit.Style.GLASS
                else -> UiKit.Style.LIGHT
            }
            button(RectF(left + dp(18f), y, left + panelW - dp(18f), y + rowH), label, style,
                align = Paint.Align.CENTER, canvas = canvas) {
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
