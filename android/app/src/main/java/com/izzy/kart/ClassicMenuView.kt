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

    /** The course whose scene the cup picker last showed, or null for the placeholder (for tests). */
    internal var shownPreview: String? = null
    /** The course whose game-data picture stands in for an unraced cup, if one is drawn. */
    internal var shownRomPreview: String? = null
        private set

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
     * Title: the approved wordmark and one big Play as one group, composed with
     * a scene from the player's latest race (SceneStore). Portrait: the scene is
     * a hero band across the top, cropped above the player's own kart and
     * fading into the brand colour, with the mark and Play on that seam.
     * Landscape: the scene fills the screen, cropped the same way, with a navy
     * scrim behind the left column. With nothing captured yet, the gold wash.
     */
    private fun title(canvas: Canvas) {
        // A slow slideshow behind a still wordmark and Play: every course the
        // player has raced, full-bleed; before any, the game's own course
        // pictures in a frame.
        val raced = CourseNames.cupCourses.filter { scenes.usable(it, portrait) }
        val pictures = if (raced.isEmpty()) CourseNames.cupCourses.filter { romPicture(it) != null } else emptyList()
        val slide = slideClock(if (raced.isNotEmpty()) raced.size else pictures.size)
        shownTitleSlides = if (raced.isNotEmpty()) raced else pictures
        val scene = raced.getOrNull(slide.index)?.let { scenes.scene(it, portrait) }
        val nextScene = if (slide.fade > 0f) raced.getOrNull(slide.next)?.let { scenes.scene(it, portrait) } else null
        fun drawScenes(dst: android.graphics.Rect, cropBottom: Float) {
            MenuArt.drawCrop(canvas, scene ?: return, dst, cropBottom, smooth)
            if (nextScene != null) {
                smooth.alpha = (255 * slide.fade).toInt().coerceIn(0, 255)
                MenuArt.drawCrop(canvas, nextScene, dst, cropBottom, smooth)
                smooth.alpha = 255
            }
        }
        val area = controlArea()
        val cx = area.centerX()
        val markRatio = Brand.wordmarkHeight(100f) / 100f
        val markW = if (portrait) area.width() * 0.92f
            else minOf(area.width(), height * 0.8f, (area.height() - dp(40f) - dp(72f)) / markRatio)
        val markH = Brand.wordmarkHeight(markW)
        val playW = if (portrait) area.width() * 0.72f else area.width() * 0.8f
        val playH = dp(72f)
        val top: Float
        val gap: Float
        if (scene == null && pictures.isNotEmpty()) {
            Brand.backdrop(canvas, width, height)
            gap = dp(36f)
            if (portrait) {
                val cardW = area.width() * 0.84f
                val cardH = cardW * ROM_PREVIEW_ASPECT
                val cardGap = dp(32f)
                val groupH = cardH + cardGap + markH + gap + playH
                val cardTop = groupTop(area, groupH)
                titlePicture(canvas, RectF(cx - cardW / 2, cardTop, cx + cardW / 2, cardTop + cardH), pictures, slide)
                top = cardTop + cardH + cardGap
            } else {
                val side = sideArea(area)
                val cardW = minOf(side.width(), dp(440f), (side.height() - dp(24f)) / ROM_PREVIEW_ASPECT)
                val cardH = cardW * ROM_PREVIEW_ASPECT
                val cardX = side.centerX() - cardW / 2
                val cardTop = side.centerY() - cardH / 2
                titlePicture(canvas, RectF(cardX, cardTop, cardX + cardW, cardTop + cardH), pictures, slide)
                top = groupTop(area, markH + gap + playH)
            }
        } else if (scene == null) {
            Brand.backdrop(canvas, width, height)
            gap = if (portrait) height * 0.12f else dp(40f)
            top = groupTop(area, markH + gap + playH)
        } else if (portrait) {
            val heroH = (height * 0.62f).toInt()
            Brand.menuFallback(canvas, width, height)
            drawScenes(android.graphics.Rect(0, 0, width, heroH), TITLE_CROP_BOTTOM)
            // Fade the scene's lower edge into the brand colour, and keep the top icons readable.
            val fade = height * 0.16f
            shade.style = Paint.Style.FILL
            shade.color = Color.BLACK // a shader keeps the paint's alpha
            shade.shader = android.graphics.LinearGradient(0f, heroH - fade, 0f, heroH.toFloat(),
                0x00000000, Brand.NAVY_DEEP, android.graphics.Shader.TileMode.CLAMP)
            canvas.drawRect(0f, heroH - fade, width.toFloat(), heroH.toFloat(), shade)
            shade.shader = android.graphics.LinearGradient(0f, 0f, 0f, insets.top + dp(96f),
                0x66000000, 0x00000000, android.graphics.Shader.TileMode.CLAMP)
            canvas.drawRect(0f, 0f, width.toFloat(), insets.top + dp(96f), shade)
            shade.shader = null
            gap = dp(36f)
            // The mark straddles the seam; Play sits under it, in thumb reach.
            top = heroH - markH * 0.55f
        } else {
            drawScenes(android.graphics.Rect(0, 0, width, height), TITLE_CROP_BOTTOM_LANDSCAPE)
            val edge = area.right + dp(140f)
            shade.style = Paint.Style.FILL
            shade.color = Color.BLACK // a shader keeps the paint's alpha
            shade.shader = android.graphics.LinearGradient(0f, 0f, edge, 0f,
                intArrayOf(0xe60b1a40.toInt(), 0x990b1a40.toInt(), 0x000b1a40),
                floatArrayOf(0f, 0.6f, 1f), android.graphics.Shader.TileMode.CLAMP)
            canvas.drawRect(0f, 0f, edge, height.toFloat(), shade)
            shade.shader = null
            gap = dp(40f)
            top = groupTop(area, markH + gap + playH)
        }
        Brand.wordmark(resources, canvas, cx, top, markW)
        val playTop = top + markH + gap
        val stripeW = playW * 1.3f
        Brand.checkerBand(canvas, playTop + playH * 0.3f, playH * 0.4f, 0, cx - stripeW / 2, cx + stripeW / 2)
        button(RectF(cx - playW / 2, playTop, cx + playW / 2, playTop + playH), "PLAY", UiKit.Style.PRIMARY,
            align = Paint.Align.CENTER, canvas = canvas) { host.press(S.A) }
        chrome(canvas, back = null)
        achievementsButton(canvas)
        scheduleBackdrop(slide.delay)
    }

    /** The courses the title's slideshow cycles through (for tests). */
    internal var shownTitleSlides: List<String> = emptyList()
        private set

    private val slideStart = android.os.SystemClock.uptimeMillis()

    private class Slide(val index: Int, val next: Int, val fade: Float, val delay: Long)

    /** Which of [count] slides is up, how far the next has faded in, and when to draw again (-1: never). */
    private fun slideClock(count: Int): Slide {
        if (count <= 1) return Slide(0, 0, 0f, -1)
        val hold = CourseBackdrop.HOLD_MS
        val fadeMs = CourseBackdrop.FADE_MS
        val elapsed = android.os.SystemClock.uptimeMillis() - slideStart
        val index = ((elapsed / hold) % count).toInt()
        val into = elapsed % hold
        return if (into > hold - fadeMs) {
            Slide(index, (index + 1) % count, (into - (hold - fadeMs)).toFloat() / fadeMs, 33)
        } else {
            Slide(index, index, 0f, (hold - fadeMs - into).coerceAtLeast(16))
        }
    }

    private fun romPicture(course: String): Bitmap? = CourseNames.previewTexture(course)?.let { art.selection(it) }

    /** The title's framed course picture, crossfading to the next one. */
    private fun titlePicture(canvas: Canvas, frame: RectF, courses: List<String>, slide: Slide) {
        val current = courses.getOrNull(slide.index) ?: return
        val picture = romPicture(current) ?: return
        val incoming = if (slide.fade > 0f) courses.getOrNull(slide.next)?.let { c -> romPicture(c)?.let { c to it } } else null
        // The name switches halfway through the fade, with the picture.
        val named = if (incoming != null && slide.fade >= 0.5f) incoming.first else current
        romPreviewCard(canvas, picture, frame, named, overlay = incoming?.second, overlayAlpha = slide.fade)
    }

    /** Game Select: Grand Prix, Time Trials and Practice Drive, then the class (or Begin / Records). */
    private fun gameSelect(canvas: Canvas) {
        backdrop.fixed = null
        scheduleBackdrop(backdrop.draw(canvas, width, height))
        val area = controlArea()
        chrome(canvas, settings = pickedMode >= 0) {
            if (pickedMode >= 0) { pickedMode = -1; invalidate() } else host.press(S.B)
        }
        val modes = (0 until state.modeCount).map { state.modeId(it) }
            .filter { it == S.GRAND_PRIX || it == S.TIME_TRIALS }
            .ifEmpty { listOf(S.GRAND_PRIX, S.TIME_TRIALS) }
        if (pickedMode < 0) {
            val k = fit(area, headH + modes.size * (dp(88f) + dp(14f)) + dp(72f) + dp(14f) + dp(56f))
            val bigH = dp(88f) * k
            val gap = dp(14f) * k
            val practiceH = dp(72f) * k
            val extrasH = dp(56f) * k
            val total = headH + modes.size * (bigH + gap) + practiceH + gap + extrasH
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
            // Achievements and Settings, labelled, side by side under Practice Drive.
            y += practiceH + gap
            val half = (area.width() - gap) / 2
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

    /** Driver select: the eight drivers from the player's game, then Go. */
    private fun driverSelect(canvas: Canvas) {
        backdrop.fixed = null
        scheduleBackdrop(backdrop.draw(canvas, width, height, 0x55000000))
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
        // The art always belongs to the selected cup: in Time Trials the chosen
        // course, in a Grand Prix the first of the cup's courses that has been
        // raced (so Flower Cup shows Toad's Turnpike, never Luigi Raceway).
        // With none captured, a compact branded card names the cup instead.
        val previewCourse = cupPreview(gp, focus, courseCount)
        shownPreview = previewCourse
        val preview = previewCourse?.let { scenes.scene(it, portrait) }
        // Not raced yet: the game's own picture of the cup's first course (the
        // chosen one in Time Trials), from the player's game data, in a frame.
        val romCourse = if (preview == null) (if (gp) tracks.firstOrNull() else focus) else null
        val romPreview = romCourse?.let { course -> CourseNames.previewTexture(course)?.let { art.selection(it) } }
        shownRomPreview = if (romPreview != null) romCourse else null
        // Landscape: that course is the full-bleed backdrop. Portrait: the brand
        // background, with the course in its own card. Never another cup's scene.
        if (!portrait && preview != null) {
            backdrop.fixed = previewCourse
            backdrop.draw(canvas, width, height, 0x55000000)
        } else {
            Brand.menuFallback(canvas, width, height)
        }
        chrome(canvas) { host.press(S.B) }
        val area = controlArea()
        val startH = dp(72f)
        // Portrait: one centred column (cups, art, courses, Start). Landscape:
        // two zones, so nothing is squeezed off the bottom of a short screen:
        // cups and courses in the left column, the art (or the cup card) on the
        // right with Start in the safe bottom-right corner.
        val wantCell = minOf((area.width() - dp(14f) * 3) / 4, dp(96f))
        val wantRow = if (portrait) dp(44f) else dp(40f)
        val wantPreview = when {
            !portrait -> 0f
            preview != null -> minOf(area.width() * 9f / 16f, height * 0.24f)
            romPreview != null -> minOf(area.width() * 0.62f * ROM_PREVIEW_ASPECT, height * 0.2f)
            else -> dp(76f) // compact placeholder, not a big panel
        }
        val cupLabelH = dp(24f)
        val inColumnStart = if (portrait) dp(14f) + startH else 0f
        val wanted = headH + wantCell + cupLabelH + dp(14f) + (if (portrait) wantPreview + dp(14f) else 0f) +
            courseCount * wantRow + inColumnStart
        val k = fit(area, wanted)
        val gap = dp(14f) * k
        val cupCell = wantCell * k
        val rowH = wantRow * k
        val previewH = wantPreview * k
        val total = headH + cupCell + cupLabelH + gap + (if (portrait) previewH + gap else 0f) +
            courseCount * rowH + (if (portrait) gap + startH else 0f)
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

        // Portrait: one preview of the selected cup, or a compact card naming it.
        if (portrait) {
            val card = RectF(area.left, y, area.right, y + previewH)
            if (preview != null && previewCourse != null) {
                canvas.save()
                canvas.clipRect(card)
                MenuArt.drawCover(canvas, preview, android.graphics.Rect(card.left.toInt(), card.top.toInt(),
                    card.right.toInt(), card.bottom.toInt()), smooth)
                canvas.restore()
                shade.style = Paint.Style.STROKE
                shade.strokeWidth = dp(2f)
                shade.color = 0xccffffff.toInt()
                canvas.drawRect(card, shade)
                shade.style = Paint.Style.FILL
                courseCaption(canvas, previewCourse, card.right - dp(10f), card.bottom - dp(10f))
            } else if (romPreview != null && romCourse != null) {
                val w = previewH / ROM_PREVIEW_ASPECT
                romPreviewCard(canvas, romPreview, RectF(card.centerX() - w / 2, card.top, card.centerX() + w / 2, card.bottom),
                    romCourse)
            } else {
                cupPlaceholder(canvas, card, cups.getOrElse(state.cup.coerceAtLeast(0)) { "" })
            }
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
            kit.label(canvas, CourseNames.display(tracks[i]), row.left + dp(58f), row.centerY() + dp(6f), dp(17f),
                if (selected) Brand.GOLD else Color.WHITE, kit.textBold)
            if (!gp) target(row) { host.goal(S.GOAL_COURSE, i, confirm = false) }
            y += rowH
        }
        val cup = state.cup.coerceAtLeast(0)
        val startRect = if (portrait) {
            y += gap
            val startW = minOf(area.width(), dp(420f))
            RectF(area.centerX() - startW / 2, y, area.centerX() + startW / 2, y + startH)
        } else actionRect(area, startH)
        if (!portrait) {
            // Right zone, above Start: the course's name over its full-bleed art, or the cup card.
            val side = sideArea(area)
            val above = startRect.top - gap
            if (preview != null && previewCourse != null) {
                courseCaption(canvas, previewCourse, side.right, above)
            } else if (romPreview != null && romCourse != null) {
                // A framed picture at a moderate size, right-aligned above Start.
                val room = above - side.top
                val w = minOf(side.width(), dp(360f), room / ROM_PREVIEW_ASPECT)
                val h = w * ROM_PREVIEW_ASPECT
                romPreviewCard(canvas, romPreview, RectF(side.right - w, above - h, side.right, above), romCourse)
            } else {
                val cardW = minOf(side.width(), dp(420f))
                cupPlaceholder(canvas, RectF(side.right - cardW, above - dp(76f), side.right, above),
                    cups.getOrElse(cup) { "" })
            }
        }
        button(startRect, if (gp) "START CUP" else "START", UiKit.Style.PRIMARY, focus?.let(CourseNames::display),
            Paint.Align.CENTER, canvas) {
            host.goal(S.GOAL_COURSE_START, cup * 16 + selectedCourse)
        }
    }

    private val smooth = Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG)

    /** The course whose captured scene stands for the selected cup, or null if none has been raced. */
    private fun cupPreview(gp: Boolean, focus: String?, courseCount: Int): String? {
        val candidates = if (gp) tracks.take(courseCount) else listOfNotNull(focus)
        return candidates.firstOrNull { scenes.has(it, portrait) && scenes.usable(it, portrait) }
            ?: candidates.firstOrNull { scenes.usable(it, !portrait) }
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

    /**
     * No course of this cup raced yet: a compact branded card with the cup's
     * badge at a small size and its name, rather than a large panel holding an
     * enlarged copy of the badge already shown in the row above.
     */
    private fun cupPlaceholder(canvas: Canvas, card: RectF, cupName: String) {
        kit.panel(canvas, card)
        val badge = dp(44f)
        val left = card.left + dp(16f)
        val icon = cupTexture(cupName)
        val badgeRect = RectF(left, card.centerY() - badge / 2, left + badge, card.centerY() + badge / 2)
        if (icon != null) {
            MenuArt.drawContain(canvas, icon, badgeRect, crisp)
        } else {
            shade.style = Paint.Style.FILL
            shade.color = Brand.GOLD
            canvas.drawRoundRect(badgeRect, dp(10f), dp(10f), shade)
            kit.label(canvas, cupName.take(1), badgeRect.centerX(), badgeRect.centerY() + badge * 0.18f, badge * 0.5f,
                Brand.NAVY, kit.display, Paint.Align.CENTER, shadow = false)
        }
        val textLeft = left + badge + dp(14f)
        kit.label(canvas, cupName.uppercase(), textLeft, card.centerY() + dp(7f), dp(20f), Color.WHITE, kit.display)
    }

    /**
     * The game's own 128x78 course picture, whole, at the largest whole-number
     * scale that fits [bounds] (sharp pixels, never smeared), centred in a
     * white frame, with its name.
     */
    private fun romPreviewCard(canvas: Canvas, picture: Bitmap, bounds: RectF, course: String,
                               overlay: Bitmap? = null, overlayAlpha: Float = 0f) {
        val border = dp(4f)
        val room = minOf((bounds.width() - border * 2) / picture.width, (bounds.height() - border * 2) / picture.height)
        val scale = if (room >= 1f) kotlin.math.floor(room) else room
        val pw = picture.width * scale
        val ph = picture.height * scale
        val dst = android.graphics.Rect((bounds.centerX() - pw / 2).toInt(), (bounds.centerY() - ph / 2).toInt(), 0, 0)
        dst.right = dst.left + pw.toInt()
        dst.bottom = dst.top + ph.toInt()
        val frame = RectF(dst.left - border, dst.top - border, dst.right + border, dst.bottom + border)
        shade.style = Paint.Style.FILL
        shade.color = 0xff0d1530.toInt()
        canvas.drawRoundRect(frame, dp(6f), dp(6f), shade)
        canvas.drawBitmap(picture, null, dst, crisp)
        if (overlay != null) {
            val alpha = crisp.alpha
            crisp.alpha = (255 * overlayAlpha).toInt().coerceIn(0, 255)
            canvas.drawBitmap(overlay, null, dst, crisp)
            crisp.alpha = alpha
        }
        shade.style = Paint.Style.STROKE
        shade.strokeWidth = dp(2.5f)
        shade.color = Color.WHITE
        canvas.drawRoundRect(frame, dp(6f), dp(6f), shade)
        shade.style = Paint.Style.FILL
        courseCaption(canvas, course, frame.right - dp(8f), frame.bottom - dp(8f))
    }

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
        const val TITLE_CROP_BOTTOM = 0.74f
        const val TITLE_CROP_BOTTOM_LANDSCAPE = 0.82f
        /** Height over width of the game's own course pictures (128x78). */
        const val ROM_PREVIEW_ASPECT = 78f / 128f
        private val FACE_NAMES = listOf("mario", "luigi", "peach", "toad", "yoshi", "donkeykong", "wario", "bowser")
    }
}
