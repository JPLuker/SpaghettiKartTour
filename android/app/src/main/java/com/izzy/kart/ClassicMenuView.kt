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
 * reach in portrait. Course pictures are framed stills from the player's own
 * game (SceneStore, taken once by setup's course-art pass), shown in cards at
 * their exact pixel size (MenuPictures); a course with none gets the cup card,
 * never an enlarged copy of the game's tiny course preview.
 *
 * Every tap is a game action (TourMenu.c's direct goals): picking a mode and
 * class goes straight to driver select, Go goes straight to the course
 * screen, Start straight into the race. Nothing walks an invisible stock menu.
 */
internal class ClassicMenuView(context: Context, private val host: TourUi.Host,
                               private val stillOverride: ((String) -> Bitmap?)? = null,
                               /** Stands in for the game's cup tiles (tests and screenshots without game data). */
                               private val tileOverride: ((String) -> Bitmap?)? = null,
                               private val now: () -> Long = SystemClock::uptimeMillis) : View(context) {
    private val art = MenuArt.get(context)
    private val scenes = SceneStore.get(context)
    private val kit = UiKit.get(context)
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
    private var cupSlideStart = 0L

    private val portrait get() = height > width
    private fun dp(v: Float) = kit.dp(v)

    internal var shownCourse: String? = null
        private set

    /** The course whose still the cup picker last showed, or null for the cup card (for tests). */
    internal var shownPreview: String? = null
        private set
    /** The stills the cup picker rotates through for the selected cup (for tests). */
    internal var shownCupSlides: List<String> = emptyList()
        private set

    /** The tappable areas from the last draw, in draw order (for tests). */
    internal fun hitTargets(): List<RectF> = targets.map { RectF(it.first) }

    /** Every button drawn last frame: label and second line (for tests). */
    internal val drawnButtons = mutableListOf<Pair<String, String?>>()

    fun show(next: TourState, cupNames: Array<String>, trackNames: Array<String>, safe: android.graphics.Rect) {
        if (next.screen != lastScreen) {
            pickedMode = -1
            pressedIndex = -1
            lastScreen = next.screen
        }
        if (next.cup != state.cup || state.screen != next.screen) {
            cupSlideStart = now()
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
        RectF(insets.left + margin, insets.top + dp(72f), insets.left + margin + w, height - insets.bottom - margin)
    }

    /**
     * Landscape's right-hand zone, beside the control column: course art or
     * the cup card, and the screen's main action in its bottom-right corner.
     */
    private fun sideArea(area: RectF): RectF =
        RectF(area.right + dp(24f), area.top, width - insets.right - margin, height - insets.bottom - margin)

    /** The main action's place in landscape: bottom-right, inside the safe area. */
    private fun actionRect(area: RectF, h: Float): RectF {
        val side = sideArea(area)
        val w = minOf(side.width(), dp(360f))
        return RectF(side.right - w, side.bottom - h, side.right, side.bottom)
    }

    /** Space a screen's heading takes in its column: in landscape it sits in the top bar instead. */
    private val headH get() = if (portrait) dp(48f) else 0f

    /** Factor (at most 1) that fits a group [total] tall into [area]. */
    private fun fit(area: RectF, total: Float) =
        if (total <= area.height() || total <= 0f) 1f else (area.height() / total).coerceAtLeast(0.4f)

    /**
     * Top of a control group [total] tall. The group is placed as a whole:
     * centred in landscape; in portrait just above centre, so it isn't left
     * floating low with a big empty field over it, and stays in thumb reach.
     */
    private fun groupTop(area: RectF, total: Float): Float {
        val spare = (area.height() - total).coerceAtLeast(0f)
        return area.top + spare * (if (portrait) 0.45f else 0.5f)
    }

    /**
     * Headings are centred over the column in portrait. In landscape, where
     * height is short (about 411 dp on a Pixel), they sit in the top bar beside
     * Back, so the column below keeps its height for controls.
     */
    private fun heading(canvas: Canvas, label: String, area: RectF, baseline: Float, size: Float) = if (portrait) {
        kit.heading(canvas, label, area.left, baseline, size, centerX = area.centerX())
    } else {
        val barSize = minOf(size, dp(26f))
        kit.heading(canvas, label, insets.left + margin + dp(64f), insets.top + margin + dp(24f) + barSize * 0.36f, barSize)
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
        drawnButtons += label to sub
        val area = kit.angledButton(canvas, rect, label, style, pressed, sub, align)
        if (action != null) target(area, action)
    }

    /**
     * Back top-left and Settings top-right, the same on every screen. Game
     * Select's first page has Settings in its own labelled row instead.
     */
    private fun chrome(canvas: Canvas, settings: Boolean = true, back: (() -> Unit)?) {
        val y = insets.top + margin + dp(24f)
        if (back != null) {
            val pressed = isPressedNext()
            target(kit.iconButton(canvas, insets.left + margin + dp(24f), y, UiKit.Icon.BACK, pressed), back)
        }
        if (!settings) return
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
        drawnButtons.clear()
        comingSoonTags.clear()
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

    /** True while the game is still starting: the intro screen says so and takes no taps. */
    var loading = false
        set(value) { if (field != value) { field = value; invalidate() } }

    /** Our opening mark in place of the startup logos, with credits kept apart from it. */
    private fun intro(canvas: Canvas) {
        Brand.backdrop(canvas, width, height)
        val markW = minOf(width * 0.82f, height * 1.1f)
        val markTop = height * 0.36f - Brand.wordmarkHeight(markW) / 2f
        val markH = Brand.wordmark(resources, canvas, width / 2f, markTop, markW)
        Brand.checkerBand(canvas, markTop + markH + markW * 0.06f, markW * 0.07f, width)
        val credit = minOf(width, height) / 38f
        Brand.credits(canvas, width / 2f, height - insets.bottom - credit * 4.6f, credit)
        if (loading) {
            kit.label(canvas, "Loading…", width / 2f, markTop + markH + markW * 0.2f, dp(16f), 0xccffffff.toInt(),
                kit.textBold, Paint.Align.CENTER)
            return
        }
        targets += RectF(0f, 0f, width.toFloat(), height.toFloat()) to { host.press(S.A) }
    }

    /**
     * Title: the wordmark, Play, and one picture card rotating through the
     * framed course stills every [MenuPictures.HOLD_MS]. With no stills at
     * all (the course-art pass skipped or failed) there is no card: the
     * wordmark and Play stand on the brand background alone.
     */
    private fun title(canvas: Canvas) {
        Brand.menuFallback(canvas, width, height)
        val slides = CourseNames.cupCourses.filter { courseStill(it) != null }
        shownTitleSlides = slides
        val elapsed = (now() - slideStart).coerceAtLeast(0L)
        val clock = MenuPictures.slide(slides.size, elapsed)
        val current = slides.getOrNull(clock.index)
        val next = if (clock.fade > 0f) slides.getOrNull(clock.next) else null
        shownTitleCourse = current
        val area = controlArea()
        val cx = area.centerX()
        val markW = minOf(area.width() * 0.92f, if (portrait) dp(430f) else dp(340f))
        val markH = Brand.wordmarkHeight(markW)
        val playW = area.width() * 0.72f
        val playH = dp(64f)
        val gap = dp(18f)
        val artArea = if (portrait) area else sideArea(area)
        val artW = minOf(artArea.width(), if (portrait) dp(400f) else dp(460f))
        val artH = minOf(artW * 9f / 16f, artArea.height() * 0.48f)
        val hasStill = current != null
        val groupH = markH + gap + playH + if (portrait && hasStill) artH + gap else 0f
        var y = groupTop(area, groupH)
        Brand.wordmark(resources, canvas, cx, y, markW)
        y += markH + gap
        if (hasStill) {
            val top = if (portrait) y else artArea.centerY() - artH / 2
            val card = RectF(artArea.centerX() - artW / 2, top, artArea.centerX() + artW / 2, top + artH)
            previewBand(canvas, card, current, next, clock.fade, "")
            if (portrait) y += artH + gap
        }
        button(RectF(cx - playW / 2, y, cx + playW / 2, y + playH), "PLAY", UiKit.Style.PRIMARY,
            align = Paint.Align.CENTER, canvas = canvas) { host.press(S.A) }
        chrome(canvas, back = null)
        achievementsButton(canvas)
        scheduleBackdrop(clock.delay)
    }

    /** The courses the title's slideshow cycles through, and the one up now (for tests). */
    internal var shownTitleSlides: List<String> = emptyList()
        private set
    internal var shownTitleCourse: String? = null
        private set

    private val slideStart = now()

    /** The course's framed still (the wide one first: the cards are wide), or null. */
    private fun courseStill(course: String): Bitmap? =
        if (stillOverride != null) stillOverride.invoke(course) else scenes.scene(course, portrait = false)

    /**
     * Game Select: Grand Prix, Time Trials and Practice Drive; Quick Race and
     * Multiplayer as labelled Coming Soon placeholders (not tappable; Local
     * and Online will be Multiplayer's own submenu, never top-level entries);
     * Achievements and Settings. Then the class (or Begin / Records).
     */
    private fun gameSelect(canvas: Canvas) {
        // The menus' own background, never course scenery: after a race (won,
        // lost or quit) this is the first screen, and a scene here read as
        // the race left on screen.
        Brand.menuFallback(canvas, width, height)
        val area = controlArea()
        chrome(canvas, settings = pickedMode >= 0) {
            if (pickedMode >= 0) { pickedMode = -1; invalidate() } else host.press(S.B)
        }
        val modes = (0 until state.modeCount).map { state.modeId(it) }
            .filter { it == S.GRAND_PRIX || it == S.TIME_TRIALS }
            .ifEmpty { listOf(S.GRAND_PRIX, S.TIME_TRIALS) }
        if (pickedMode < 0) {
            val k = fit(area, headH + modes.size * (dp(88f) + dp(14f)) + dp(72f) + dp(14f) + dp(64f) + dp(14f) + dp(56f))
            val bigH = dp(88f) * k
            val gap = dp(14f) * k
            val practiceH = dp(72f) * k
            val soonH = dp(64f) * k
            val extrasH = dp(56f) * k
            val total = headH + modes.size * (bigH + gap) + practiceH + gap + soonH + gap + extrasH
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
                "Tutorial: steering, drifting, items", Paint.Align.CENTER, canvas) { host.goal(S.GOAL_PRACTICE, 0) }
            y += practiceH + gap
            val half = (area.width() - gap) / 2
            // Not playable yet: shown so the menu reads as the finished one will, but greyed,
            // tagged and with nothing to tap.
            comingSoon(canvas, RectF(area.left, y, area.left + half, y + soonH), "QUICK RACE", "Any course, any class")
            comingSoon(canvas, RectF(area.right - half, y, area.right, y + soonH), "MULTIPLAYER", "Local and online")
            // Achievements and Settings, labelled, side by side under them.
            y += soonH + gap
            button(RectF(area.left, y, area.left + half, y + extrasH), "ACHIEVEMENTS", UiKit.Style.GLASS,
                align = Paint.Align.CENTER, canvas = canvas) { host.openAchievements() }
            button(RectF(area.right - half, y, area.right, y + extrasH), "SETTINGS", UiKit.Style.GLASS,
                align = Paint.Align.CENTER, canvas = canvas) { host.openSettings() }
        } else {
            val options = if (pickedMode == S.GRAND_PRIX) {
                listOf("50CC" to "Relaxed", "100CC" to "Quicker", "150CC" to "Full speed") +
                    (if (state.extraUnlocked) listOf("MIRROR" to "150cc, flipped") else emptyList())
            } else {
                listOf("BEGIN" to "Pick a driver and course", "RECORDS" to "Best times and ghosts")
            }
            val k = fit(area, headH + options.size * dp(72f) + (options.size - 1) * dp(12f))
            val rowH = dp(72f) * k
            val rowGap = dp(12f) * k
            val total = headH + options.size * rowH + (options.size - 1) * rowGap
            var y = groupTop(area, total)
            heading(canvas, if (pickedMode == S.GRAND_PRIX) "Grand Prix" else "Time Trials", area, y + dp(30f), dp(30f))
            y += headH
            options.forEachIndexed { index, (name, sub) ->
                val style = if (name == "150CC" || name == "BEGIN") UiKit.Style.PRIMARY else UiKit.Style.LIGHT
                val mode = pickedMode
                button(RectF(area.left, y, area.right, y + rowH), name, style, sub, Paint.Align.CENTER, canvas) {
                    // The class page stays up until the game has moved on (show() resets
                    // pickedMode on the next screen); dropping it here flashed the mode
                    // list for a frame or two before driver select.
                    host.goal(S.GOAL_START, mode * 16 + index)
                }
                y += rowH + rowGap
            }
        }
    }

    /** A greyed mode button with a gold COMING SOON tag on its top edge, and no tap target. */
    private fun comingSoon(canvas: Canvas, rect: RectF, label: String, sub: String) {
        button(rect, label, UiKit.Style.DISABLED, sub, Paint.Align.CENTER, canvas, action = null)
        comingSoonTags += label
        val size = minOf(dp(11f), rect.height() * 0.18f)
        val text = "COMING SOON"
        val w = kit.measure(text, size, kit.textBold) + dp(14f)
        val h = size * 1.9f
        val tag = RectF(rect.centerX() - w / 2, rect.top - h * 0.55f, rect.centerX() + w / 2, rect.top + h * 0.45f)
        shade.style = Paint.Style.FILL
        shade.color = Brand.GOLD
        canvas.drawRoundRect(tag, h / 2, h / 2, shade)
        kit.label(canvas, text, tag.centerX(), tag.centerY() + size * 0.36f, size, Brand.NAVY, kit.textBold,
            Paint.Align.CENTER, shadow = false)
    }

    /** Labels of the Coming Soon placeholders drawn last frame (for tests). */
    internal val comingSoonTags = mutableListOf<String>()

    /** Driver select: the eight drivers from the player's game, then Go. */
    private fun driverSelect(canvas: Canvas) {
        Brand.menuFallback(canvas, width, height)
        chrome(canvas) { host.press(S.B) }
        val area = controlArea()
        val chosen = state.gridCursor
        val columns = 4
        val goH = dp(76f)
        val nameH = dp(30f)
        val gap = dp(12f)
        // Landscape: Go moves to the bottom-right action corner, so the grid has the column's full height.
        val goInColumn = if (portrait) goH + gap * 2 else 0f
        val cell = minOf((area.width() - gap * (columns - 1)) / columns, dp(112f),
            (area.height() - headH - goInColumn - gap - nameH * 2) / 2)
        val gridW = cell * columns + gap * (columns - 1)
        val gridH = (cell + nameH) * 2 + gap
        val top = groupTop(area, headH + gridH + goInColumn)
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
        val goRect = if (portrait) {
            val goTop = gridTop + gridH + gap * 2
            val goW = minOf(area.width(), dp(420f))
            RectF(area.centerX() - goW / 2, goTop, area.centerX() + goW / 2, goTop + goH)
        } else actionRect(area, goH)
        if (chosen in 1..8) {
            button(goRect, "GO", UiKit.Style.PRIMARY, null,
                Paint.Align.CENTER, canvas) { host.goal(S.GOAL_DRIVER_START, chosen) }
        } else {
            button(goRect, "PICK A DRIVER", UiKit.Style.DISABLED, align = Paint.Align.CENTER, canvas = canvas, action = null)
        }
    }

    /**
     * Cup picker: the four cups as clear icons with one name each, then one
     * panel for the selected cup: its preview on top and its four courses in
     * order under it, so the picture and the list read as one thing. Start Cup
     * (Start in Time Trials) says only that; the courses are in the list.
     */
    private fun courseSelect(canvas: Canvas) {
        val gp = state.mode == S.GRAND_PRIX
        val count = minOf(state.cupCount, cups.size, 4).coerceAtLeast(0)
        val courseCount = if (state.courseCount > 0) minOf(state.courseCount, tracks.size) else tracks.size
        val selectedCourse = if (gp) 0 else state.course.coerceIn(0, (courseCount - 1).coerceAtLeast(0))
        val focus = tracks.getOrNull(selectedCourse)
        // Grand Prix: the cup's courses with a still, in race order, rotating.
        // Time Trials: the selected course alone. None: the cup card.
        val slides = (if (gp) tracks.take(courseCount) else listOfNotNull(focus)).filter { courseStill(it) != null }
        shownCupSlides = slides
        val elapsed = (now() - cupSlideStart).coerceAtLeast(0L)
        val clock = MenuPictures.slide(slides.size, elapsed)
        val displayed = slides.getOrNull(clock.index)
        val upNext = if (clock.fade > 0f) slides.getOrNull(clock.next) else null
        shownCourse = displayed
        shownPreview = displayed
        val cup = state.cup.coerceAtLeast(0)
        val cupName = cups.getOrElse(cup) { "" }
        Brand.menuFallback(canvas, width, height)
        chrome(canvas) { host.press(S.B) }
        val area = controlArea()
        val startH = dp(72f)
        val wantCell = minOf((area.width() - dp(14f) * 3) / 4, dp(92f))
        val wantRow = if (portrait) dp(46f) else dp(42f)
        // Portrait: the preview is the top of the course panel, 16:9 at most.
        val wantBand = if (portrait) minOf(area.width() * 9f / 16f, height * 0.22f) else 0f
        val cupLabelH = dp(26f)
        val pad = dp(8f)
        val wanted = headH + wantCell + cupLabelH + dp(14f) + wantBand + courseCount * wantRow + pad * 2 +
            (if (portrait) dp(14f) + startH else 0f)
        val k = fit(area, wanted)
        val gap = dp(14f) * k
        val cupCell = wantCell * k
        val rowH = wantRow * k
        val bandH = wantBand * k
        val panelH = bandH + courseCount * rowH + pad * 2
        val total = headH + cupCell + cupLabelH + gap + panelH + (if (portrait) gap + startH else 0f)
        var y = groupTop(area, total)
        heading(canvas, if (gp) "Choose a cup" else "Choose a course", area, y + dp(30f), dp(28f))
        y += headH

        // The cups: a clear icon each, the name once, under it.
        val cupsW = cupCell * count + gap * (count - 1).coerceAtLeast(0)
        var x = area.centerX() - cupsW / 2
        for (i in 0 until count) {
            val rect = RectF(x, y, x + cupCell, y + cupCell)
            val selected = state.cup == i
            val pressed = isPressedNext()
            shade.style = Paint.Style.FILL
            shade.color = if (selected) 0xff24366e.toInt() else 0xcc0d1530.toInt()
            canvas.drawRoundRect(rect, dp(12f), dp(12f), shade)
            val inset = cupCell * 0.12f + if (pressed) dp(2f) else 0f
            drawCupIcon(canvas, RectF(rect.left + inset, rect.top + inset, rect.right - inset,
                rect.bottom - inset), cupKind(cups[i], i))
            shade.style = Paint.Style.STROKE
            shade.strokeWidth = dp(if (selected) 3f else 1.5f)
            shade.color = if (selected) Brand.GOLD else 0x66ffffff
            canvas.drawRoundRect(rect, dp(12f), dp(12f), shade)
            shade.style = Paint.Style.FILL
            val name = cups[i].removeSuffix(" Cup").removeSuffix(" CUP")
            val size = minOf(dp(14f), (cupCell + gap * 0.8f) / maxOf(1f, kit.measure(name, dp(14f), kit.textBold) / dp(14f)))
            kit.label(canvas, name, rect.centerX(), rect.bottom + dp(19f), size,
                if (selected) Brand.GOLD else Color.WHITE, kit.textBold, Paint.Align.CENTER)
            target(RectF(rect.left, rect.top, rect.right, rect.bottom + cupLabelH)) { host.goal(S.GOAL_CUP, i, confirm = false) }
            x += cupCell + gap
        }
        y += cupCell + cupLabelH + gap

        // One panel: the preview band (portrait), then the four courses in order.
        val panel = RectF(area.left, y, area.right, y + panelH)
        kit.panel(canvas, panel)
        var rowTop = panel.top + pad
        if (portrait) {
            // Inside the panel's slanted sides (UiKit.panel slants 14 dp over its height).
            val slant = dp(14f)
            val band = RectF(panel.left + slant + pad / 2, rowTop, panel.right - slant - pad / 2, rowTop + bandH)
            previewBand(canvas, band, displayed, upNext, clock.fade, cupName)
            rowTop += bandH
        }
        for (i in 0 until courseCount) {
            val row = RectF(panel.left + pad, rowTop, panel.right - pad, rowTop + rowH)
            val selected = !gp && selectedCourse == i
            if (selected) {
                shade.color = 0x55fff090
                canvas.drawRect(row.left + dp(4f), row.top + dp(3f), row.right - dp(4f), row.bottom - dp(3f), shade)
            } else if (i > 0) {
                shade.color = 0x26ffffff
                canvas.drawRect(row.left + dp(14f), row.top, row.right - dp(14f), row.top + dp(1f), shade)
            }
            kit.label(canvas, "${i + 1}", row.left + dp(22f), row.centerY() + dp(7f), dp(20f), Brand.GOLD, kit.display)
            kit.label(canvas, CourseNames.display(tracks[i]), row.left + dp(50f), row.centerY() + dp(6f), dp(17f),
                if (selected) Brand.GOLD else Color.WHITE, kit.textBold)
            if (!gp) target(row) { host.goal(S.GOAL_COURSE, i, confirm = false) }
            rowTop += rowH
        }
        y = panel.bottom
        val startRect = if (portrait) {
            y += gap
            val startW = minOf(area.width(), dp(420f))
            RectF(area.centerX() - startW / 2, y, area.centerX() + startW / 2, y + startH)
        } else actionRect(area, startH)
        if (!portrait) {
            val side = sideArea(area)
            val above = startRect.top - gap
            val w = minOf(side.width(), dp(440f), (above - side.top) * 16f / 9f)
            previewBand(canvas, RectF(side.right - w, above - w * 9f / 16f, side.right, above),
                displayed, upNext, clock.fade, cupName)
        }
        button(startRect, if (gp) "START CUP" else "START", UiKit.Style.PRIMARY, null,
            Paint.Align.CENTER, canvas) {
            host.goal(S.GOAL_COURSE_START, cup * 16 + selectedCourse)
        }
        scheduleBackdrop(clock.delay)
    }

    /**
     * A course picture card: [course]'s framed still filling [band] at its
     * exact pixel size, [next]'s fading in over it by [fade], and the course
     * named on a tag. No still: the cup card ([cupName]'s symbol and name on
     * the brand blue), or nothing on the title (empty [cupName]).
     */
    private fun previewBand(canvas: Canvas, band: RectF, course: String?, next: String?, fade: Float, cupName: String) {
        if (band.width() < 2f || band.height() < 2f) return
        val still = course?.let(::courseStill)
        if (still == null && cupName.isEmpty()) return
        val r = dp(8f)
        val clip = android.graphics.Path().apply { addRoundRect(band, r, r, android.graphics.Path.Direction.CW) }
        canvas.save()
        canvas.clipPath(clip)
        var caption: String? = null
        if (still != null) {
            MenuPictures.drawStill(canvas, still, band)
            caption = course
            val nextStill = next?.let(::courseStill)
            if (nextStill != null && fade > 0f) {
                MenuPictures.drawStill(canvas, nextStill, band, (fade * 255).toInt())
                if (fade >= 0.5f) caption = next
            }
        } else {
            canvas.translate(band.left, band.top)
            Brand.menuFallback(canvas, band.width().toInt(), band.height().toInt())
            canvas.translate(-band.left, -band.top)
            val icon = band.height() * 0.62f
            val cx = band.centerX()
            drawCupIcon(canvas, RectF(cx - icon / 2, band.top + band.height() * 0.1f, cx + icon / 2,
                band.top + band.height() * 0.1f + icon), cupKind(cupName, state.cup))
            kit.label(canvas, cupName, cx, band.bottom - band.height() * 0.1f, minOf(dp(20f), band.height() * 0.15f),
                Color.WHITE, kit.display, Paint.Align.CENTER)
        }
        canvas.restore()
        shade.style = Paint.Style.STROKE
        shade.strokeWidth = dp(1.5f)
        shade.color = 0x66ffffff
        canvas.drawRoundRect(band, r, r, shade)
        shade.style = Paint.Style.FILL
        if (caption != null) courseCaption(canvas, caption, band.right - dp(8f), band.bottom - dp(8f))
    }

    /** The previewed course's name on a small dark tag, right-aligned at [right], baseline area above [bottom]. */
    private fun courseCaption(canvas: Canvas, raw: String, right: Float, bottom: Float) {
        val course = CourseNames.display(raw)
        val size = dp(15f)
        val w = kit.measure(course, size, kit.textBold) + dp(24f)
        val tag = RectF(right - w, bottom - dp(32f), right, bottom)
        shade.style = Paint.Style.FILL
        shade.color = 0xcc0d1530.toInt()
        canvas.drawRoundRect(tag, dp(6f), dp(6f), shade)
        kit.label(canvas, course, tag.centerX(), tag.centerY() + size * 0.36f, size, Color.WHITE, kit.textBold,
            Paint.Align.CENTER, shadow = false)
    }

    /** 0 Mushroom, 1 Flower, 2 Star, 3 Special: by name, else by place. */
    private fun cupKind(name: String, index: Int): Int {
        val key = name.lowercase()
        return when {
            "mushroom" in key -> 0
            "flower" in key -> 1
            "star" in key -> 2
            "special" in key -> 3
            else -> index.coerceIn(0, 3)
        }
    }

    /** Where each cup's visible art was last drawn, and the box it was centred in, by kind (for tests). */
    internal val shownCupArt = HashMap<Int, RectF>()
    internal val shownCupBox = HashMap<Int, RectF>()

    /** Original MK64 cup tile, extracted locally from the supplied ROM. */
    private fun drawCupIcon(canvas: Canvas, box: RectF, kind: Int): Boolean {
        val texture = when (kind) {
            0 -> "gTextureMenuMushroomCup"
            1 -> "gTextureMenuFlowerCup"
            2 -> "gTextureMenuStarCup"
            else -> "gTextureMenuSpecialCup"
        }
        val tile = (if (tileOverride != null) tileOverride.invoke(texture) else art.tkmk(texture)) ?: return false
        // The ROM tile includes the stock text and rectangular bezel. Take
        // just the centre illustration, with the label set in our own font.
        val crop = android.graphics.Rect(tile.width * 36 / 100, tile.height * 10 / 100,
            tile.width * 64 / 100, tile.height * 50 / 100)
        if (crop.width() == 0 || crop.height() == 0) return false
        // One scale for all four cups (from the crop box), but each placed by
        // its visible pixels: the tiles' transparent padding is uneven, so
        // centring the box left some cups visibly off centre.
        val visible = MenuPictures.visible(tile, crop)
        val scale = minOf(box.width() / crop.width(), box.height() / crop.height()) * 0.82f
        val w = visible.width() * scale / 2f
        val h = visible.height() * scale / 2f
        shownCupArt[kind] = RectF(box.centerX() - w, box.centerY() - h, box.centerX() + w, box.centerY() + h)
        shownCupBox[kind] = RectF(box)
        canvas.drawBitmap(tile, visible, shownCupArt.getValue(kind), crisp)
        return true
    }

    /** Pause: the race stays frozen behind; one panel of direct actions. */
    private fun pause(canvas: Canvas) {
        shade.color = 0x99000000.toInt()
        canvas.drawRect(0f, 0f, width.toFloat(), height.toFloat(), shade)
        val options = S.pauseOptions(state.mode).map { it.uppercase() } + "SETTINGS"
        // Portrait: one column. Landscape (about 411 dp tall on a Pixel): two
        // columns, so all of them fit above the gesture bar.
        val columns = if (portrait) 1 else 2
        val rows = (options.size + columns - 1) / columns
        val gap = dp(10f)
        val headTop = dp(64f)
        val room = height - insets.top - insets.bottom - margin * 2 - headTop - dp(10f)
        val rowH = minOf(dp(58f), room / rows - gap)
        val panelW = minOf(width - insets.left - insets.right - margin * 2, if (portrait) dp(380f) else dp(620f))
        val panelH = headTop + rows * (rowH + gap) + dp(10f)
        val left = insets.left + (width - insets.left - insets.right - panelW) / 2
        val top = (insets.top + (height - insets.top - insets.bottom - panelH) / 2).coerceAtLeast(insets.top + margin)
        kit.panel(canvas, RectF(left, top, left + panelW, top + panelH))
        kit.heading(canvas, "Paused", left, top + dp(44f), dp(30f), centerX = left + panelW / 2)
        val cellW = (panelW - dp(36f) - (columns - 1) * gap) / columns
        options.forEachIndexed { index, label ->
            val style = when {
                index == 0 -> UiKit.Style.PRIMARY
                index == options.lastIndex -> UiKit.Style.GLASS
                else -> UiKit.Style.LIGHT
            }
            // A last button alone on its row is centred under the pair above it.
            val alone = columns > 1 && index == options.lastIndex && options.size % columns == 1
            val x = if (alone) left + (panelW - cellW) / 2 else left + dp(18f) + (index % columns) * (cellW + gap)
            val y = top + headTop + (index / columns) * (rowH + gap)
            button(RectF(x, y, x + cellW, y + rowH), label, style,
                align = Paint.Align.CENTER, canvas = canvas) {
                if (index == options.lastIndex) host.openSettings() else host.choosePause(index)
            }
        }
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
        /** Title crops end this far down a grid capture, above the player's own kart. */
        /** Height over width of the game's own course pictures (128x78). */
        const val ROM_PREVIEW_ASPECT = 78f / 128f
        private val FACE_NAMES = listOf("mario", "luigi", "peach", "toad", "yoshi", "donkeykong", "wario", "bowser")
    }
}
