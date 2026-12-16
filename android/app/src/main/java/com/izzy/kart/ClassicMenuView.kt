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
 * reach in portrait. The title layers the wordmark and Tap to Start over a
 * one-way cloud loop; course pictures are the app's own branded cards (CourseCards),
 * shown offline from the first launch. Nothing waits for, fetches or
 * captures a picture.
 *
 * Every tap is a game action (TourMenu.c's direct goals): picking a mode and
 * class goes straight to driver select, Go goes straight to the course
 * screen, Start straight into the race. Nothing walks an invisible stock menu.
 */
internal class ClassicMenuView(context: Context, private val host: TourUi.Host,
                               /** Stands in for the title picture (tests and screenshots); null: the player's own choice, if any. */
                               private val titleOverride: (() -> Bitmap?)? = null,
                               /** Stands in for the game's cup tiles (tests and screenshots without game data). */
                               private val tileOverride: ((String) -> Bitmap?)? = null,
                               private val now: () -> Long = SystemClock::uptimeMillis,
                               private val coursePreviewOverride: ((String) -> Bitmap?)? = null,
                               private val titleMotionEnabled: () -> Boolean = {
                                   android.os.Build.VERSION.SDK_INT < 26 || android.animation.ValueAnimator.areAnimatorsEnabled()
                               }) : View(context) {
    private val art = MenuArt.get(context)
    private val kit = UiKit.get(context)
    private val crisp = MenuArt.crisp()
    private val shade = Paint(Paint.ANTI_ALIAS_FLAG)
    private val versionPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { typeface = kit.textBold }
    internal val alphaVersionLabel = if (BuildConfig.PUBLIC_ALPHA || BuildConfig.TESTER_FEED_URL.isNotBlank()) {
        "ALPHA · ${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})"
    } else null
    internal var shownAlphaBadge: RectF? = null
        private set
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
    private var titleStart = 0L

    private val portrait get() = height > width
    private fun dp(v: Float) = kit.dp(v)

    internal var shownCourse: String? = null
        private set

    /** The course whose card the cup picker last showed, or null for the cup card (for tests). */
    internal var shownPreview: String? = null
        private set
    /** The course cards the cup picker rotates through for the selected cup (for tests). */
    internal var shownCupSlides: List<String> = emptyList()
        private set

    /** The tappable areas from the last draw, in draw order (for tests). */
    internal fun hitTargets(): List<RectF> = targets.map { RectF(it.first) }

    /** Every button drawn last frame: label and second line (for tests). */
    internal data class DrawnButton(val label: String, val subtitle: String?, val style: UiKit.Style)
    internal val drawnButtons = mutableListOf<DrawnButton>()

    fun show(next: TourState, cupNames: Array<String>, trackNames: Array<String>, safe: android.graphics.Rect) {
        if (next.screen != lastScreen) {
            pickedMode = -1
            pressedIndex = -1
            lastScreen = next.screen
            if (next.screen == S.TITLE) titleStart = now()
        }
        if (next.cup != state.cup || state.screen != next.screen) {
            cupSlideStart = now()
        }
        state = next
        cups = cupNames
        tracks = trackNames
        insets = safe
        accessibleTitle(next.screen == S.TITLE)
        invalidate()
    }

    // ---- Accessibility -----------------------------------------------------

    private var titleAccessible: Boolean? = null
    private val titleActions = mutableListOf<Int>()

    /**
     * On the title the whole view is one button, "Spaghetti Kart Tour, tap to
     * start" (TalkBack's double tap starts, as a tap does), with Settings, Social and
     * Achievements as its actions. Elsewhere nothing changes.
     */
    private fun accessibleTitle(on: Boolean) {
        if (titleAccessible == on) return
        titleAccessible = on
        titleActions.forEach { androidx.core.view.ViewCompat.removeAccessibilityAction(this, it) }
        titleActions.clear()
        if (on) {
            contentDescription = listOfNotNull("Spaghetti Kart Tour. Tap to start.", alphaVersionLabel).joinToString(" ")
            isClickable = true
            titleActions += androidx.core.view.ViewCompat.addAccessibilityAction(this, "Settings") { _, _ ->
                host.openSettings(); true
            }
            titleActions += androidx.core.view.ViewCompat.addAccessibilityAction(this, "Social") { _, _ ->
                host.openSocial(); true
            }
            titleActions += androidx.core.view.ViewCompat.addAccessibilityAction(this, "Achievements") { _, _ ->
                host.openAchievements(); true
            }
        } else {
            contentDescription = null
            isClickable = false
        }
    }

    /** TalkBack's click on the title starts, like a tap anywhere on it. */
    override fun performAccessibilityAction(action: Int, arguments: android.os.Bundle?): Boolean {
        if (action == android.view.accessibility.AccessibilityNodeInfo.ACTION_CLICK && state.screen == S.TITLE) {
            host.press(S.A)
            return true
        }
        return super.performAccessibilityAction(action, arguments)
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
        drawnButtons += DrawnButton(label, sub, style)
        val area = kit.angledButton(canvas, rect, label, style, pressed, sub, align)
        if (action != null) target(area, action)
    }

    /** Back top-left and Settings top-right, the same on every screen. */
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
        val x = width - insets.right - margin - dp(24f) - dp(120f)
        val pressed = isPressedNext()
        target(kit.iconButton(canvas, x, y, UiKit.Icon.TROPHY, pressed)) { host.openAchievements() }
    }

    private fun socialButton(canvas: Canvas) {
        val x = width - insets.right - margin - dp(24f) - dp(60f)
        val y = insets.top + margin + dp(24f)
        target(kit.iconButton(canvas, x, y, UiKit.Icon.CHAT, isPressedNext())) { host.openSocial() }
    }

    private fun scheduleBackdrop(delay: Long) {
        if (delay >= 0) postInvalidateDelayed(delay)
    }

    // ---- Drawing -----------------------------------------------------------

    override fun onDraw(canvas: Canvas) {
        targets.clear()
        drawnButtons.clear()
        comingSoonTags.clear()
        shownLockedMultiplayer = null
        // Every menu screen owns the whole display: an opaque base first, so
        // whatever the engine is still rendering underneath (its stock menus)
        // can never show through, even if a backdrop draws partly or not at all.
        // Pause alone keeps the frozen race visible behind its panel.
        if (state.screen != S.PAUSED) canvas.drawColor(Brand.NAVY)
        // Practice Drive on its way in (from Game Select or the tutorial offer):
        // the game passes through its course screen; the player sees only this.
        if (state.practiceLoading && state.screen != S.RACE && state.screen != S.PAUSED) {
            shownLoadingCover = true
            loadingCover(canvas, "Practice Drive")
            return
        }
        shownLoadingCover = false
        when (state.screen) {
            S.INTRO -> intro(canvas)
            S.TITLE -> title(canvas)
            S.MODE_MENU -> gameSelect(canvas)
            S.DRIVER -> driverSelect(canvas)
            S.COURSE_MENU -> courseSelect(canvas)
            S.PAUSED -> pause(canvas)
        }
    }

    /** Whether the last draw was the loading cover (for tests). */
    internal var shownLoadingCover = false
        private set

    /** The opening's branded screen with what is loading under the mark; takes no taps. */
    private fun loadingCover(canvas: Canvas, what: String) {
        Brand.menuFallback(canvas, width, height)
        val markW = minOf(width * 0.82f, height * 1.1f)
        val markTop = height * 0.36f - Brand.wordmarkHeight(markW) / 2f
        val markH = Brand.wordmark(resources, canvas, width / 2f, markTop, markW)
        Brand.checkerBand(canvas, markTop + markH + markW * 0.06f, markW * 0.07f, width)
        kit.label(canvas, what, width / 2f, markTop + markH + markW * 0.2f, dp(22f), Color.WHITE, kit.display, Paint.Align.CENTER)
        kit.label(canvas, "Loading…", width / 2f, markTop + markH + markW * 0.2f + dp(30f), dp(16f), Brand.GOLD,
            kit.textBold, Paint.Align.CENTER)
    }

    /** True while the game is still starting: the intro screen says so and takes no taps. */
    var loading = false
        set(value) { if (field != value) { field = value; invalidate() } }

    /** Our opening mark in place of the startup logos, with credits kept apart from it. */
    private fun intro(canvas: Canvas) {
        Brand.menuFallback(canvas, width, height)
        val markW = minOf(width * 0.82f, height * 1.1f)
        val markTop = height * 0.36f - Brand.wordmarkHeight(markW) / 2f
        val markH = Brand.wordmark(resources, canvas, width / 2f, markTop, markW)
        Brand.checkerBand(canvas, markTop + markH + markW * 0.06f, markW * 0.07f, width)
        val credit = minOf(width, height) / 38f
        Brand.credits(canvas, width / 2f, height - insets.bottom - credit * 4.6f, credit, Color.WHITE)
        if (loading) {
            kit.label(canvas, "Loading…", width / 2f, markTop + markH + markW * 0.2f, dp(16f), 0xccffffff.toInt(),
                kit.textBold, Paint.Align.CENTER)
            return
        }
        targets += RectF(0f, 0f, width.toFloat(), height.toFloat()) to { host.press(S.A) }
    }

    /** The title is still one start target, with Settings and Achievements on top. */
    private fun title(canvas: Canvas) {
        target(RectF(insets.left.toFloat(), insets.top.toFloat(), (width - insets.right).toFloat(),
            (height - insets.bottom).toFloat())) { host.press(S.A) }
        if (titleOverride == null) {
            skyTitle(canvas)
        } else {
            fixtureTitle(canvas, titleOverride.invoke())
        }
        drawAlphaVersion(canvas)
        chrome(canvas, back = null)
        achievementsButton(canvas)
        socialButton(canvas)
    }

    private val skyGradientPaint = Paint(Paint.DITHER_FLAG)
    private val startPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        typeface = kit.display
        textAlign = Paint.Align.CENTER
        strokeJoin = Paint.Join.ROUND
    }
    private val cloudUpper by lazy { art.marioRacewayCloud(0) ?: fallbackCloud() }
    private val cloudLower by lazy { art.marioRacewayCloud(3) ?: fallbackCloud() }

    /** Original UI fallback for tests or installs without the imported texture. */
    private fun fallbackCloud(): Bitmap {
        val bitmap = Bitmap.createBitmap(96, 28, Bitmap.Config.ARGB_8888)
        val c = Canvas(bitmap)
        val p = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = android.graphics.RadialGradient(1f, 1f, 1f,
                intArrayOf(Color.WHITE, 0xcaffffff.toInt(), 0x00ffffff),
                floatArrayOf(0f, .57f, 1f), android.graphics.Shader.TileMode.CLAMP)
        }
        c.scale(48f, 14f)
        c.drawCircle(1f, 1f, 1f, p)
        return bitmap
    }

    private var skyGradientHeight = -1
    internal var shownSkyOffsets: Pair<Float, Float>? = null
        private set
    internal var shownStartPrompt: RectF? = null
        private set

    private fun skyTitle(canvas: Canvas) {
        shownTitlePicture = false
        shownCoverPlan = null
        if (height != skyGradientHeight) {
            skyGradientPaint.shader = android.graphics.LinearGradient(0f, 0f, 0f, height.toFloat(),
                0xff83baf8.toInt(), 0xffc4ddf8.toInt(), android.graphics.Shader.TileMode.CLAMP)
            skyGradientHeight = height
        }
        canvas.drawRect(0f, 0f, width.toFloat(), height.toFloat(), skyGradientPaint)
        val animate = titleMotionEnabled()
        val time = if (animate) ((now() - titleStart).coerceAtLeast(0L) % 12_000L) / 12_000f else 0f
        fun cloud(bitmap: Bitmap, widthFraction: Float, heightFraction: Float, centerY: Float, phase: Float): Float {
            val span = width * widthFraction
            val tall = height * heightFraction
            val period = width * 1.09f + span
            val x = period * ((time + phase) % 1f) - span
            val y = height * centerY - tall / 2
            canvas.drawBitmap(bitmap, null, RectF(x, y, x + span, y + tall), coverPaint)
            return x
        }
        shownSkyOffsets = cloud(cloudUpper, .82f, if (portrait) .125f else .1525f,
            if (portrait) .55f else .41f, .19f) to
            cloud(cloudLower, .67f, if (portrait) .084f else .1025f,
                if (portrait) .79f else .81f, .69f)

        val cx = (width + insets.left - insets.right) / 2f
        val usableW = width - insets.left - insets.right
        val markW = usableW * if (portrait) .80f else .51f
        val markH = Brand.wordmarkHeight(markW)
        val markTop = height * .365f - markH / 2
        Brand.wordmark(resources, canvas, cx, markTop, markW)
        val pulse = if (animate) .5f + .5f * kotlin.math.cos(time * 12f * kotlin.math.PI.toFloat()) else .5f
        startPaint.textSize = (minOf(width, height) * .069f).coerceIn(dp(16f), dp(34f)) * (.98f + .065f * pulse)
        val fm = startPaint.fontMetrics
        val centerY = minOf(height * .78f, height - insets.bottom - dp(48f)) - dp(1.5f) * pulse
        val base = centerY - (fm.ascent + fm.descent) / 2
        startPaint.strokeWidth = dp(2f)
        val opacity = (224 + 31 * pulse).toInt()
        startPaint.style = Paint.Style.STROKE
        startPaint.color = 0xff131b27.toInt()
        startPaint.alpha = opacity
        canvas.drawText(TAP_TO_START, cx, base, startPaint)
        startPaint.style = Paint.Style.FILL
        startPaint.color = Color.WHITE
        startPaint.alpha = opacity
        canvas.drawText(TAP_TO_START, cx, base, startPaint)
        val half = startPaint.measureText(TAP_TO_START) / 2 + startPaint.strokeWidth
        shownStartPrompt = RectF(cx - half, base + fm.ascent, cx + half, base + fm.descent)
        shownTitleGroup = RectF(cx - markW / 2, markTop, cx + markW / 2, base + fm.descent)
        if (animate && isAttachedToWindow && isShown && hasWindowFocus()) postInvalidateOnAnimation()
    }

    /** Retain the photo layout as an explicit test fixture, not a runtime option. */
    private fun fixtureTitle(canvas: Canvas, picture: Bitmap?) {
        shownSkyOffsets = null
        shownStartPrompt = null
        shownTitlePicture = picture != null
        if (picture == null) brandedCover(canvas)
        else coverPicture(canvas, picture, false)
        scrim(canvas)
        val margin = dp(28f)
        val markW = if (portrait) minOf(width * 0.84f, dp(440f)) else minOf(width * 0.34f, dp(380f))
        val markH = Brand.wordmarkHeight(markW)
        val tapSize = dp(if (portrait) 17f else 15f)
        val bottom = height - insets.bottom - if (portrait) dp(72f) else dp(36f)
        val tapBase = bottom
        val markTop = tapBase - tapSize * 1.9f - markH
        val markCx = if (portrait) width / 2f else insets.left + margin + markW / 2
        Brand.wordmark(resources, canvas, markCx, markTop, markW)
        val tapX = if (portrait) width / 2f else insets.left + margin + markW * 0.03f
        kit.label(canvas, TAP_TO_START, tapX, tapBase, tapSize, 0xe6ffffff.toInt(), kit.textBold,
            if (portrait) Paint.Align.CENTER else Paint.Align.LEFT)
        shownTitleGroup = RectF(markCx - markW / 2, markTop, markCx + markW / 2, tapBase + tapSize * 0.3f)
    }

    /** Visible on alpha and tester builds only, inside the Android gesture and cutout insets. */
    private fun drawAlphaVersion(canvas: Canvas) {
        val label = alphaVersionLabel ?: return
        val right = width - insets.right - dp(12f)
        val bottom = height - insets.bottom - dp(10f)
        val padX = dp(8f)
        val padY = dp(4f)
        versionPaint.textSize = dp(12f)
        val metrics = versionPaint.fontMetrics
        val left = right - 2 * padX - versionPaint.measureText(label)
        val bounds = RectF(left, bottom - (metrics.descent - metrics.ascent) - 2 * padY, right, bottom)
        shownAlphaBadge = bounds
        versionPaint.color = 0xd9111927.toInt()
        canvas.drawRoundRect(bounds, dp(6f), dp(6f), versionPaint)
        versionPaint.color = Color.WHITE
        canvas.drawText(label, left + padX, bottom - padY - metrics.descent, versionPaint)
    }

    /** The chosen still, edge to edge (PictureMath.titleCover), its edge colours carried on where a tall screen needs it. */
    private fun coverPicture(canvas: Canvas, picture: Bitmap, bundled: Boolean) {
        val plan = if (bundled) PictureMath.racingPhoto(picture.width, picture.height, width, height)
                   else PictureMath.titleCover(picture.width, picture.height, width, height)
        val src = android.graphics.Rect(plan.src[0], plan.src[1], plan.src[2], plan.src[3])
        val dst = RectF(plan.dst[0], plan.dst[1], plan.dst[2], plan.dst[3])
        if (dst.top > 0f || dst.bottom < height) {
            val sky = edgeColor(picture, top = true)
            val road = edgeColor(picture, top = false)
            shade.style = Paint.Style.FILL
            shade.color = sky
            canvas.drawRect(0f, 0f, width.toFloat(), dst.top + 1f, shade)
            shade.color = road
            canvas.drawRect(0f, dst.bottom - 1f, width.toFloat(), height.toFloat(), shade)
            canvas.drawBitmap(picture, src, dst, coverPaint)
            // Blend the seams: the extended colour fading into the picture.
            val seam = dst.height() * 0.1f
            shade.shader = android.graphics.LinearGradient(0f, dst.top, 0f, dst.top + seam, sky, sky and 0x00ffffff,
                android.graphics.Shader.TileMode.CLAMP)
            canvas.drawRect(0f, dst.top, width.toFloat(), dst.top + seam, shade)
            shade.shader = android.graphics.LinearGradient(0f, dst.bottom - seam, 0f, dst.bottom, road and 0x00ffffff, road,
                android.graphics.Shader.TileMode.CLAMP)
            canvas.drawRect(0f, dst.bottom - seam, width.toFloat(), dst.bottom, shade)
            shade.shader = null
        } else {
            canvas.drawBitmap(picture, src, dst, coverPaint)
        }
        shownCoverPlan = plan
    }

    /** The average colour of the picture's top or bottom few rows (opaque). */
    private fun edgeColor(picture: Bitmap, top: Boolean): Int {
        val rows = maxOf(1, picture.height / 40)
        val step = maxOf(1, picture.width / 64)
        var r = 0L; var g = 0L; var b = 0L; var n = 0L
        for (dy in 0 until rows) {
            val y = if (top) dy else picture.height - 1 - dy
            var x = 0
            while (x < picture.width) {
                val p = picture.getPixel(x, y)
                r += Color.red(p); g += Color.green(p); b += Color.blue(p); n++
                x += step
            }
        }
        return if (n == 0L) Brand.NAVY else Color.rgb((r / n).toInt(), (g / n).toInt(), (b / n).toInt())
    }

    /** The project's own cover until a picture is chosen: the brand navy, stripes and a checker band low across. */
    private fun brandedCover(canvas: Canvas) {
        Brand.menuFallback(canvas, width, height)
        shade.style = Paint.Style.FILL
        shade.shader = android.graphics.RadialGradient(width * if (portrait) 0.5f else 0.68f, height * 0.38f,
            maxOf(width, height) * 0.55f, intArrayOf(0x553b6fd6, 0x00000000), null, android.graphics.Shader.TileMode.CLAMP)
        canvas.drawRect(0f, 0f, width.toFloat(), height.toFloat(), shade)
        shade.shader = null
        val band = minOf(width, height) * 0.05f
        Brand.checkerBand(canvas, height * if (portrait) 0.6f else 0.4f, band, width)
        shownCoverPlan = null
    }

    /** Darkens just enough under the logo and TAP TO START: from the bottom (and from the left, landscape). */
    private fun scrim(canvas: Canvas) {
        shade.style = Paint.Style.FILL
        shade.color = Color.BLACK
        val from = height * if (portrait) 0.5f else 0.42f
        shade.shader = android.graphics.LinearGradient(0f, from, 0f, height.toFloat(), 0x00000000, 0x99000000.toInt(),
            android.graphics.Shader.TileMode.CLAMP)
        canvas.drawRect(0f, from, width.toFloat(), height.toFloat(), shade)
        if (!portrait) {
            shade.shader = android.graphics.LinearGradient(0f, 0f, width * 0.55f, 0f, 0x73000000, 0x00000000,
                android.graphics.Shader.TileMode.CLAMP)
            canvas.drawRect(0f, 0f, width * 0.55f, height.toFloat(), shade)
        }
        shade.shader = null
        // The icons top right stay readable over a bright sky.
        shade.shader = android.graphics.LinearGradient(0f, 0f, 0f, insets.top + dp(110f), 0x59000000, 0x00000000,
            android.graphics.Shader.TileMode.CLAMP)
        canvas.drawRect(0f, 0f, width.toFloat(), insets.top + dp(110f), shade)
        shade.shader = null
    }

    private val coverPaint = Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG or Paint.DITHER_FLAG)

    /** Whether the title drew the chosen picture (true) or the branded cover, its plan, and the logo group (for tests). */
    internal var shownTitlePicture = false
        private set
    internal var shownCoverPlan: PictureMath.Cover? = null
        private set
    internal var shownTitleGroup: RectF? = null
        private set

    /** Game Select groups races without adding a tap. Multiplayer is a roadmap preview only. */
    private fun gameSelect(canvas: Canvas) {
        // The menus' own background, never course scenery: after a race (won,
        // lost or quit) this is the first screen, and a scene here read as
        // the race left on screen.
        if (pickedMode == S.GRAND_PRIX || pickedMode == S.QUICK_RACE_MENU) racingFlag(canvas) else Brand.menuFallback(canvas, width, height)
        val area = controlArea()
        chrome(canvas) {
            if (pickedMode >= 0) { pickedMode = -1; invalidate() } else host.press(S.B)
        }
        if (pickedMode < 0) {
            gameSelectGroups(canvas, area)
        } else {
            val options = if (pickedMode == S.GRAND_PRIX || pickedMode == S.QUICK_RACE_MENU) {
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
            heading(canvas, when (pickedMode) {
                S.GRAND_PRIX -> "Grand Prix"
                S.QUICK_RACE_MENU -> "Quick Race"
                else -> "Time Trials"
            }, area, y + dp(30f), dp(30f))
            y += headH
            options.forEachIndexed { index, (name, sub) ->
                val style = if (name == "150CC" || name == "BEGIN") UiKit.Style.PRIMARY else UiKit.Style.LIGHT
                val mode = pickedMode
                button(RectF(area.left, y, area.right, y + rowH), name, style, sub, Paint.Align.CENTER, canvas) {
                    // The class page stays up until the game has moved on (show() resets
                    // pickedMode on the next screen); dropping it here flashed the mode
                    // list for a frame or two before driver select.
                    if (mode == S.QUICK_RACE_MENU) host.goal(S.GOAL_QUICK_RACE, index)
                    else host.goal(S.GOAL_START, mode * 16 + index)
                }
                if (mode == S.GRAND_PRIX || mode == S.QUICK_RACE_MENU) {
                    val r = minOf(rowH * .29f, area.width() * .075f)
                    val cx = area.left + rowH * .22f + r * 1.25f
                    val cy = y + rowH * .5f
                    shade.color = Brand.NAVY
                    canvas.drawCircle(cx, cy, r, shade)
                    kit.label(canvas, if (name == "MIRROR") "↔" else name.removeSuffix("CC"), cx,
                        cy + r * .32f, r * .90f, Brand.GOLD, kit.display, Paint.Align.CENTER, shadow = false)
                }
                y += rowH + rowGap
            }
        }
    }

    private fun gameSelectGroups(canvas: Canvas, area: RectF) {
        val stock = (0 until state.modeCount).map { state.modeId(it) }
            .filter { it == S.GRAND_PRIX || it == S.TIME_TRIALS }
        val races = listOf(S.TIME_TRIALS, S.GRAND_PRIX)
            .filter { stock.isEmpty() || it in stock } + S.QUICK_RACE_MENU
        val side = if (portrait) null else sideArea(area).takeIf { it.width() >= dp(200f) }
        val main = if (!portrait && side == null) RectF(area).apply { right = width - insets.right - margin } else area
        val sectionHeading = if (side == null) dp(40f) else 0f
        val gap = dp(12f)
        val raceHeight = dp(76f)
        val multiplayerHeight = dp(64f)
        val roadmapHeight = dp(42f)
        val extraHeight = dp(58f)
        val raceGroup = sectionHeading + races.size * raceHeight + (races.size - 1) * gap
        val otherGroup = multiplayerHeight + roadmapHeight + 3 * gap + 2 * extraHeight + (if (side == null) 0f else gap)
        val total = if (side == null) raceGroup + gap * 2 + otherGroup else maxOf(raceGroup, otherGroup)
        val k = fit(main, total)
        val top = groupTop(main, total * k)
        heading(canvas, "Single Player", main, top + sectionHeading * k * .68f, minOf(dp(30f), dp(29f) * k))
        var y = top + sectionHeading * k
        for ((index, mode) in races.withIndex()) {
            val (name, sub, style) = when (mode) {
                S.TIME_TRIALS -> Triple("TIME TRIALS", "Race the clock and your ghost", UiKit.Style.LIGHT)
                S.GRAND_PRIX -> Triple("GRAND PRIX", "Four races, one cup", UiKit.Style.PRIMARY)
                else -> Triple("QUICK RACE", "One course, seven rivals", UiKit.Style.GLASS)
            }
            button(RectF(main.left, y, main.right, y + raceHeight * k), name, style, sub,
                Paint.Align.CENTER, canvas) {
                pickedMode = mode
                pressedIndex = -1
                invalidate()
            }
            y += raceHeight * k
            if (index < races.lastIndex) y += gap * k
        }

        val extra = side ?: main
        y = if (side == null) y + 2 * gap * k else top + gap * k
        val lockedTop = y
        val multi = RectF(extra.left, y, extra.right, y + multiplayerHeight * k)
        comingSoon(canvas, multi, "MULTIPLAYER")
        y = multi.bottom + gap * k
        val lineSize = minOf(dp(15f), dp(15f) * k.coerceAtLeast(.8f))
        for ((index, note) in listOf("Create Lobby / Join Lobby", "Grand Prix / Quick Race").withIndex()) {
            val size = minOf(lineSize, (extra.width() - dp(12f)) / kit.measure(note, lineSize, kit.text).coerceAtLeast(1f) * lineSize)
            kit.label(canvas, note, extra.centerX(), y + roadmapHeight * k * (.28f + index * .50f),
                size, Color.WHITE, kit.text, Paint.Align.CENTER, shadow = false)
        }
        y += (roadmapHeight + gap) * k
        shownLockedMultiplayer = RectF(extra.left, lockedTop, extra.right, y - gap * .5f * k)
        button(RectF(extra.left, y, extra.right, y + extraHeight * k), "TUTORIAL", UiKit.Style.GLASS,
            "Practice Drive", Paint.Align.CENTER, canvas) { host.goal(S.GOAL_PRACTICE, 0) }
        y += (extraHeight + gap) * k
        button(RectF(extra.left, y, extra.right, y + extraHeight * k), "ACHIEVEMENTS", UiKit.Style.GLASS,
            align = Paint.Align.CENTER, canvas = canvas) { host.openAchievements() }
    }

    private fun racingFlag(canvas: Canvas) {
        canvas.drawColor(Brand.NAVY)
        val animated = android.provider.Settings.Global.getFloat(context.contentResolver,
            android.provider.Settings.Global.ANIMATOR_DURATION_SCALE, 1f) > 0f
        val phase = if (animated) (now() % 12000L) * (2.0 * Math.PI / 12000.0) else 0.0
        val cell = minOf(width, height) / 7f
        if (cell <= 0f) return
        val path = android.graphics.Path()
        val paint = shade
        paint.shader = null
        paint.style = Paint.Style.FILL
        paint.color = 0xff203458.toInt()
        fun offset(x: Float) = (kotlin.math.sin(x / (cell * 2.4) + phase) * cell * .25).toFloat()
        for (row in -1..(height / cell).toInt() + 1) for (col in 0..(width / cell).toInt()) {
            if (((row + col) and 1) != 0) continue
            val x = col * cell
            val y = row * cell
            val a = offset(x)
            val b = offset(x + cell)
            path.reset()
            path.moveTo(x, y + a)
            path.lineTo(x + cell, y + b)
            path.lineTo(x + cell, y + cell + b)
            path.lineTo(x, y + cell + a)
            path.close()
            canvas.drawPath(path, paint)
        }
        if (animated) postInvalidateDelayed(48L)
    }

    /** A greyed mode button with a gold COMING SOON tag on its top edge, and no tap target. */
    private fun comingSoon(canvas: Canvas, rect: RectF, label: String) {
        button(rect, label, UiKit.Style.DISABLED, align = Paint.Align.CENTER, canvas = canvas, action = null)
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
    internal var shownLockedMultiplayer: RectF? = null
        private set

    /** Driver select: the eight drivers from the player's game, then Go. */
    private fun driverSelect(canvas: Canvas) {
        racingFlag(canvas)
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
        val gp = state.mode == S.GRAND_PRIX && !state.quickRace
        val count = minOf(state.cupCount, cups.size, 4).coerceAtLeast(0)
        val courseCount = if (state.courseCount > 0) minOf(state.courseCount, tracks.size) else tracks.size
        val selectedCourse = if (gp) 0 else state.course.coerceIn(0, (courseCount - 1).coerceAtLeast(0))
        val focus = tracks.getOrNull(selectedCourse)
        // Grand Prix: the cup's courses, in race order, rotating. Time Trials:
        // the selected course alone. Each is the app's own card (CourseCards).
        val slides = if (gp) tracks.take(courseCount) else listOfNotNull(focus)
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

    private fun coursePreview(course: String): Bitmap? {
        val texture = CourseNames.previewTexture(course) ?: return null
        return if (coursePreviewOverride != null) coursePreviewOverride.invoke(texture) else art.selection(texture)
    }

    /**
     * A course picture from the player's ROM archive, with an offline branded
     * fallback. [next] fades in over [course]. No course: [cupName]'s symbol
     * and name on the brand blue).
     */
    private fun previewBand(canvas: Canvas, band: RectF, course: String?, next: String?, fade: Float, cupName: String) {
        if (band.width() < 2f || band.height() < 2f) return
        val r = dp(8f)
        val clip = android.graphics.Path().apply { addRoundRect(band, r, r, android.graphics.Path.Direction.CW) }
        canvas.save()
        canvas.clipPath(clip)
        if (course != null) {
            CourseCards.draw(canvas, kit, band, course, preview = coursePreview(course))
            if (next != null && fade > 0f) {
                CourseCards.draw(canvas, kit, band, next, (fade * 255).toInt(), coursePreview(next))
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
        /** The title's one prompt, understated under the logo. */
        const val TAP_TO_START = "TAP TO START"
        private val FACE_NAMES = listOf("mario", "luigi", "peach", "toad", "yoshi", "donkeykong", "wario", "bowser")
    }
}
