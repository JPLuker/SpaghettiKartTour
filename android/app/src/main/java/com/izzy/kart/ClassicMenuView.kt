package com.izzy.kart

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.RectF
import android.os.SystemClock
import android.view.MotionEvent
import android.view.View
import com.izzy.kart.TourState.Companion as S

/**
 * The title, Game Select, Player Select, Map Select and pause screens, drawn
 * with the game's own art (from the player's mk64.o2r) and laid out for the
 * screen's shape: the original arrangement in landscape, reflowed in portrait.
 *
 * Coordinates are in game pixels on a virtual canvas that keeps the screen's
 * proportions: 240 tall in landscape, 200 wide in portrait. Every element is
 * drawn at one uniform scale, so the art is never stretched.
 *
 * Taps choose things directly (TourMenu.c sets the stock menu's state); only a
 * confirmation goes to the game as its own A press.
 */
internal class ClassicMenuView(context: Context, private val host: TourUi.Host) : View(context) {
    private val art = MenuArt.get(context)
    private val paint = MenuArt.crisp()
    private val shade = Paint()
    private var state = TourState(IntArray(0))
    private var insets = Rect()
    private var scale = 1f
    private var originX = 0f
    private var originY = 0f
    private var virtualWidth = 320f
    private var virtualHeight = 240f
    private val targets = mutableListOf<Pair<RectF, () -> Unit>>()
    private var pressed: RectF? = null
    private var cups: Array<String> = emptyArray()
    private var tracks: Array<String> = emptyArray()

    private val portrait get() = height > width

    /** The tappable areas from the last draw, in draw order (for tests). */
    internal fun hitTargets(): List<RectF> = targets.map { RectF(it.first) }

    fun show(next: TourState, cupNames: Array<String>, trackNames: Array<String>, safe: Rect) {
        state = next
        cups = cupNames
        tracks = trackNames
        insets = safe
        invalidate()
    }

    // ---- Layout helpers ----------------------------------------------------

    private fun layoutCanvas() {
        val usableW = (width - insets.left - insets.right).coerceAtLeast(1).toFloat()
        val usableH = (height - insets.top - insets.bottom).coerceAtLeast(1).toFloat()
        if (portrait) {
            virtualWidth = 200f
            scale = usableW / virtualWidth
            virtualHeight = usableH / scale
        } else {
            virtualHeight = 240f
            scale = usableH / virtualHeight
            virtualWidth = usableW / scale
        }
        originX = insets.left.toFloat()
        originY = insets.top.toFloat()
    }

    private fun px(x: Float, y: Float, w: Float, h: Float) =
        RectF(originX + x * scale, originY + y * scale, originX + (x + w) * scale, originY + (y + h) * scale)

    /** Draws a sprite at game coordinates; returns its screen rectangle. */
    private fun sprite(canvas: Canvas, bitmap: Bitmap?, x: Float, y: Float, w: Float = -1f, h: Float = -1f): RectF {
        val width = if (w > 0) w else (bitmap?.width ?: 64).toFloat()
        val height = if (h > 0) h else (bitmap?.height ?: 18).toFloat()
        val dst = px(x, y, width, height)
        if (bitmap != null) canvas.drawBitmap(bitmap, null, dst, paint)
        return dst
    }

    /** A labelled sprite: the art if it exists, otherwise the name in the game font. */
    private fun label(canvas: Canvas, bitmap: Bitmap?, text: String, x: Float, y: Float, w: Float, h: Float,
                      color: Int = Color.WHITE): RectF {
        if (bitmap != null) return sprite(canvas, bitmap, x, y, w, h)
        val textScale = minOf(1f, w / art.textWidth(text).coerceAtLeast(1f))
        art.drawText(canvas, text, originX + x * scale, originY + (y + (h - 16f * textScale) / 2) * scale,
            scale * textScale, color, paint)
        return px(x, y, w, h)
    }

    private fun text(canvas: Canvas, value: String, centerX: Float, y: Float, size: Float, color: Int): RectF {
        val w = art.textWidth(value) * size
        art.drawText(canvas, value, originX + (centerX - w / 2) * scale, originY + y * scale, scale * size, color, paint)
        return px(centerX - w / 2, y, w, 16f * size)
    }

    private fun target(rect: RectF, pad: Float = 4f, action: () -> Unit) {
        targets += RectF(rect.left - pad * scale, rect.top - pad * scale, rect.right + pad * scale,
            rect.bottom + pad * scale) to action
    }

    /** The menus' flashing selection frame. */
    private fun frame(canvas: Canvas, rect: RectF, solid: Boolean) {
        val cycle = (SystemClock.uptimeMillis() / 120 % 2).toInt()
        shade.style = Paint.Style.STROKE
        shade.strokeWidth = 2f * scale
        shade.color = if (solid || cycle == 0) Color.rgb(255, 230, 40) else Color.WHITE
        val grow = 2f * scale
        canvas.drawRect(rect.left - grow, rect.top - grow, rect.right + grow, rect.bottom + grow, shade)
        shade.style = Paint.Style.FILL
    }

    /** The original menu backdrop for this screen, tinted the way the game tints it. */
    private fun background(canvas: Canvas, tint: Int) {
        val name = if (state.extraUnlocked) "background_sunset" else "background_blue_sky"
        val bitmap = art.tintedBackground(name, tint)
        if (bitmap != null) MenuArt.drawCover(canvas, bitmap, Rect(0, 0, width, height), paint)
        else canvas.drawColor(tint)
    }

    private fun backButton(canvas: Canvas) {
        val rect = text(canvas, "BACK", 22f, 4f, .7f, Color.WHITE)
        target(rect, 8f) { host.press(S.B) }
    }

    private fun settingsButton(canvas: Canvas) {
        val w = art.textWidth("SETTINGS") * .6f
        val rect = text(canvas, "SETTINGS", virtualWidth - w / 2 - 4f, 4f, .6f, Color.WHITE)
        target(rect, 8f) { host.openSettings() }
    }

    // ---- Drawing -----------------------------------------------------------

    override fun onDraw(canvas: Canvas) {
        targets.clear()
        layoutCanvas()
        when (state.screen) {
            S.INTRO -> intro(canvas)
            S.TITLE -> title(canvas)
            S.MODE_MENU -> gameSelect(canvas)
            S.DRIVER -> playerSelect(canvas)
            S.COURSE_MENU -> mapSelect(canvas)
            S.PAUSED -> pause(canvas)
        }
        pressed?.let {
            shade.color = 0x33ffffff
            canvas.drawRect(it, shade)
        }
        // Keep the flashing frames and animated portraits moving.
        postInvalidateDelayed(60)
    }

    /** Our opening mark in place of the startup logos, with credits kept apart from it. */
    private fun intro(canvas: Canvas) {
        Brand.backdrop(canvas, width, height)
        val markW = minOf(width * 0.82f, height * 1.1f)
        val markH = Brand.wordmark(canvas, width / 2f, height * 0.36f - markW * 0.2f, markW)
        Brand.checkerBand(canvas, height * 0.36f - markW * 0.2f + markH + markW * 0.06f, markW * 0.07f, width)
        val credit = minOf(width, height) / 38f
        Brand.credits(canvas, width / 2f, height - insets.bottom - credit * 4.6f, credit)
        targets += RectF(0f, 0f, width.toFloat(), height.toFloat()) to { host.press(S.A) }
    }

    /**
     * Title: one composition. A full-bleed race picture from the player's own
     * game with a kart in frame, the wordmark at the top, a high-contrast gear
     * in the top-right safe corner, and one big Play button in thumb reach
     * with the blue checker stripe as its accent.
     */
    private fun title(canvas: Canvas) {
        val preview = art.selection("gTextureCoursePreviewLuigiRaceway") ?: art.selection("gTextureCoursePreviewMarioRaceway")
        val full = Rect(0, 0, width, height)
        if (preview != null) {
            MenuArt.drawCover(canvas, preview, full, smooth)
        } else {
            Brand.skyFade(canvas, RectF(full))
        }
        // Darken toward the bottom so Play reads over any picture, and wash the
        // top a little for the wordmark.
        shade.shader = android.graphics.LinearGradient(0f, 0f, 0f, height.toFloat(),
            intArrayOf(0x66fff090, 0x00000000, 0x00000000, 0xb3000000.toInt()), floatArrayOf(0f, 0.3f, 0.55f, 1f),
            android.graphics.Shader.TileMode.CLAMP)
        canvas.drawRect(full, shade)
        shade.shader = null

        val short = minOf(width, height).toFloat()
        val kart = art.kart("mario_kart")
        val markW = if (portrait) width * 0.78f else minOf(width * 0.42f, height * 0.85f)
        val playW = if (portrait) width * 0.62f else minOf(width * 0.3f, height * 0.6f)
        val playH = maxOf(playW * 0.24f, 56f * resources.displayMetrics.density)
        if (portrait) {
            Brand.wordmark(canvas, width / 2f, insets.top + height * 0.06f, markW)
            // The kart on the road, about a third of the way up.
            kart?.let {
                val k = width * 0.42f
                canvas.drawBitmap(it, null, RectF(width / 2f - k / 2, height * 0.5f, width / 2f + k / 2, height * 0.5f + k), crispPaint)
            }
            val playTop = height - insets.bottom - playH - height * 0.09f
            play(canvas, width / 2f, playTop, playW, playH)
        } else {
            val markLeft = insets.left + width * 0.05f
            Brand.wordmark(canvas, markLeft + markW / 2f, insets.top + height * 0.1f, markW)
            kart?.let {
                val k = height * 0.42f
                val cx = width * 0.68f
                canvas.drawBitmap(it, null, RectF(cx - k / 2, height * 0.42f, cx + k / 2, height * 0.42f + k), crispPaint)
            }
            val playTop = height - insets.bottom - playH - height * 0.12f
            play(canvas, markLeft + markW / 2f, playTop, playW, playH)
        }
        gear(canvas, short)
    }

    private val smooth = Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG)
    private val crispPaint = MenuArt.crisp()

    /** Play, with the checker stripe tucked behind it as an accent. */
    private fun play(canvas: Canvas, centerX: Float, top: Float, width: Float, height: Float) {
        val stripeW = width * 1.35f
        Brand.checkerBand(canvas, top + height * 0.28f, height * 0.44f, 0,
            centerX - stripeW / 2, centerX + stripeW / 2)
        val rect = RectF(centerX - width / 2, top, centerX + width / 2, top + height)
        Brand.button(canvas, rect, "Play")
        targets += RectF(rect.left, rect.top - height * 0.2f, rect.right, rect.bottom + height * 0.3f) to { host.press(S.A) }
    }

    /** High-contrast Settings gear in the top-right safe corner. */
    private fun gear(canvas: Canvas, short: Float) {
        val d = resources.displayMetrics.density
        val size = 48f * d
        val m = 12f * d
        val cx = width - insets.right - m - size / 2
        val cy = insets.top + m + size / 2
        shade.color = Color.WHITE
        canvas.drawCircle(cx, cy, size / 2, shade)
        shade.color = Brand.NAVY
        shade.style = Paint.Style.STROKE
        shade.strokeWidth = 2f * d
        canvas.drawCircle(cx, cy, size / 2 - d, shade)
        shade.style = Paint.Style.FILL
        // Eight teeth around a ring.
        val outer = size * 0.32f
        val inner = size * 0.22f
        for (i in 0 until 8) {
            canvas.save()
            canvas.rotate(i * 45f, cx, cy)
            canvas.drawRect(cx - size * 0.06f, cy - outer, cx + size * 0.06f, cy - inner, shade)
            canvas.restore()
        }
        canvas.drawCircle(cx, cy, inner + size * 0.02f, shade)
        shade.color = Color.WHITE
        canvas.drawCircle(cx, cy, size * 0.1f, shade)
        targets += RectF(cx - size * 0.7f, cy - size * 0.7f, cx + size * 0.7f, cy + size * 0.7f) to { host.openSettings() }
    }

    private fun gameSelect(canvas: Canvas) {
        background(canvas, PINK)
        backButton(canvas)
        settingsButton(canvas)
        val headerY = 18f
        val title = art.tkmk("texture_game_select")
        val titleW = minOf(200f, virtualWidth - 8f)
        sprite(canvas, title, (virtualWidth - titleW) / 2, headerY, titleW, titleW * 32f / 200f)

        val step = state.step
        val sub = step == S.MAIN_SUB || step == S.MAIN_SUB_BACK
        val ok = step == S.MAIN_OK || step == S.MAIN_OK_BACK
        val chosen = step != S.MAIN_PLAYERS
        val modeNames = mapOf(S.GRAND_PRIX to "texture_mode_mario_gp", S.TIME_TRIALS to "texture_mode_time_trials",
            S.VERSUS to "texture_mode_vs", S.BATTLE to "texture_mode_battle")
        val buttonW = 64f
        val buttonH = 18f
        val bigW = if (portrait) 128f else 96f
        val bigH = bigW * buttonH / buttonW
        val panel = art.tkmk("texture_menu_1p_game")

        val columns = state.modeCount.coerceAtLeast(1)
        val classes = classList()
        if (portrait) {
            var y = headerY + 44f
            sprite(canvas, panel, (virtualWidth - 64f) / 2, y)
            y += 62f
            for (column in 0 until columns) {
                val id = state.modeId(column)
                val rect = label(canvas, art.tkmk(modeNames[id] ?: ""), S.MODE_NAMES[id] ?: "", (virtualWidth - bigW) / 2, y,
                    bigW, bigH)
                if (chosen && state.modeColumn == column) frame(canvas, rect, sub || ok)
                target(rect) { host.goal(S.GOAL_MODE, column, confirm = true) }
                y += bigH + 10f
            }
            if ((sub || ok) && classes.isNotEmpty()) {
                y += 6f
                val classW = 84f
                val classH = classW * buttonH / buttonW
                classes.forEachIndexed { index, (bitmap, name) ->
                    val col = index % 2
                    val x = virtualWidth / 2 - classW - 4f + col * (classW + 8f)
                    val rect = label(canvas, bitmap, name, x, y, classW, classH)
                    if (state.subColumn == index) frame(canvas, rect, ok)
                    target(rect) { host.goal(S.GOAL_SUB, index, confirm = true) }
                    if (col == 1 || index == classes.lastIndex) y += classH + 8f
                }
            }
            if (ok) okButton(canvas, (virtualWidth - 62f) / 2, y + 8f)
        } else {
            val left = virtualWidth / 2 - bigW - 24f
            var y = headerY + 46f
            sprite(canvas, panel, left - 72f, y)
            for (column in 0 until columns) {
                val id = state.modeId(column)
                val rect = label(canvas, art.tkmk(modeNames[id] ?: ""), S.MODE_NAMES[id] ?: "", left, y, bigW, bigH)
                if (chosen && state.modeColumn == column) frame(canvas, rect, sub || ok)
                target(rect) { host.goal(S.GOAL_MODE, column, confirm = true) }
                y += bigH + 10f
            }
            if ((sub || ok) && classes.isNotEmpty()) {
                var cy = headerY + 46f
                val x = virtualWidth / 2 + 24f
                classes.forEachIndexed { index, (bitmap, name) ->
                    val rect = label(canvas, bitmap, name, x, cy, bigW, bigH)
                    if (state.subColumn == index) frame(canvas, rect, ok)
                    target(rect) { host.goal(S.GOAL_SUB, index, confirm = true) }
                    cy += bigH + 8f
                }
                if (ok) okButton(canvas, x + bigW + 12f, cy - bigH - 8f)
            } else if (ok) {
                okButton(canvas, left + bigW + 16f, headerY + 46f)
            }
        }
    }

    private fun classList(): List<Pair<Bitmap?, String>> {
        val mode = state.modeId(state.modeColumn)
        if (mode == S.BATTLE) return emptyList()
        // Records and ghosts live under Time Trials (the stock Data screen).
        if (mode == S.TIME_TRIALS) return listOf(art.tkmk("texture_begin") to "BEGIN", null to "RECORDS")
        val all = listOf(art.tkmk("texture_50cc") to "50CC", art.tkmk("texture_100cc") to "100CC",
            art.tkmk("texture_150cc") to "150CC", art.tkmk("texture_extra") to "EXTRA")
        return all.take(state.subCount.coerceIn(3, 4))
    }

    private fun okButton(canvas: Canvas, x: Float, y: Float) {
        val rect = label(canvas, art.tkmk("texture_ok"), "OK", x, y, 62f, 38f)
        frame(canvas, rect, false)
        target(rect, 6f) { host.press(S.A) }
    }

    private fun playerSelect(canvas: Canvas) {
        background(canvas, GREEN)
        backButton(canvas)
        settingsButton(canvas)
        val headerY = 18f
        val titleW = minOf(220f, virtualWidth - 8f)
        sprite(canvas, art.tkmk("texture_player_select"), (virtualWidth - titleW) / 2, headerY, titleW, titleW * 32f / 220f)
        val columns = if (portrait) 2 else 4
        val rows = 8 / columns
        val okSpace = 44f
        val top = headerY + 40f
        val cellW = 64f
        val cellH = 64f + 14f
        val gap = 8f
        val availableH = virtualHeight - top - okSpace
        val fit = minOf(1.3f, (virtualWidth - 16f) / (columns * cellW + (columns - 1) * gap),
            availableH / (rows * cellH + (rows - 1) * gap))
        val gridW = (columns * cellW + (columns - 1) * gap) * fit
        val left = (virtualWidth - gridW) / 2
        val picked = state.gridSelected || state.step != S.DRIVER_GRID
        for (slot in 1..8) {
            val index = slot - 1
            val col = index % columns
            val row = index / columns
            val x = left + col * (cellW + gap) * fit
            val y = top + row * (cellH + gap) * fit
            val cursor = state.gridCursor == slot
            val frameIndex = if (cursor && picked) (SystemClock.uptimeMillis() / 70 % 17).toInt() else 0
            val face = art.selection("%s_face_%02d".format(FACE_NAMES[index], frameIndex))
                ?: art.selection("%s_face_00".format(FACE_NAMES[index]))
            val faceRect = sprite(canvas, face, x, y, cellW * fit, cellW * fit)
            label(canvas, art.tkmk("texture_name_${NAME_TEXTURES[index]}"), S.DRIVERS[index].uppercase(), x,
                y + cellW * fit + 1f, cellW * fit, 12f * fit)
            if (cursor) sprite(canvas, art.selection("p1_border_blue"), x, y, cellW * fit, cellW * fit)
            target(RectF(faceRect.left, faceRect.top, faceRect.right, faceRect.bottom + 13f * fit * scale), 2f) {
                host.goal(S.GOAL_DRIVER, slot, confirm = state.gridCursor == slot)
            }
        }
        if (state.step != S.DRIVER_GRID) okButton(canvas, (virtualWidth - 62f) / 2, virtualHeight - okSpace + 2f)
        else if (!picked && state.gridCursor in 1..8) {
            // The original confirms with A on the highlighted driver; this is that A.
            okButton(canvas, (virtualWidth - 62f) / 2, virtualHeight - okSpace + 2f)
        }
    }

    private fun mapSelect(canvas: Canvas) {
        background(canvas, BLUE)
        backButton(canvas)
        settingsButton(canvas)
        val headerY = 18f
        val titleW = minOf(190f, virtualWidth - 8f)
        sprite(canvas, art.tkmk("gTextureMapSelect"),
            (virtualWidth - titleW) / 2, headerY, titleW, titleW * 32f / 190f)
        val gp = state.mode == S.GRAND_PRIX
        val step = state.step
        val ok = step == S.COURSE_OK
        val listing = step == S.COURSE_LIST || step == S.COURSE_BATTLE || (ok && !gp)
        val count = minOf(state.cupCount, cups.size).coerceAtLeast(0)
        val cupW = 65f
        val cupH = 40f
        val columns = if (portrait) 2 else count.coerceIn(1, 4)
        var y = headerY + 40f
        val gridW = columns * cupW + (columns - 1) * 10f
        val left = (virtualWidth - gridW) / 2
        for (index in 0 until count) {
            val col = index % columns
            val x = left + col * (cupW + 10f)
            val cy = y + (index / columns) * (cupH + 10f)
            val rect = label(canvas, cupTexture(cups[index]), cups[index].uppercase(), x, cy, cupW, cupH)
            if (state.cup == index) frame(canvas, rect, listing || ok)
            target(rect) { host.goal(S.GOAL_CUP, index, confirm = true) }
        }
        y += ((count + columns - 1) / columns) * (cupH + 10f) + 4f

        // Courses of the highlighted cup: picked one by one outside Grand Prix.
        val titleH = 18f
        val rowW = minOf(140f, virtualWidth - 20f)
        val courseCount = if (state.courseCount > 0) minOf(state.courseCount, tracks.size) else tracks.size
        if (portrait) {
            for (i in 0 until courseCount) {
                val rect = label(canvas, titleTexture(tracks[i]), tracks[i].uppercase(), (virtualWidth - rowW) / 2, y,
                    rowW, titleH * rowW / 140f)
                if (!gp && listing && state.course == i) frame(canvas, rect, ok)
                if (!gp) target(rect, 3f) { host.goal(S.GOAL_COURSE, i, confirm = true) }
                y += titleH * rowW / 140f + 6f
            }
            val preview = previewTexture(tracks.getOrNull(if (gp) 0 else state.course) ?: "")
            if (preview != null && y + 78f + 44f < virtualHeight) {
                sprite(canvas, preview, (virtualWidth - 128f) / 2, y + 2f)
                y += 82f
            }
            if (ok) okButton(canvas, (virtualWidth - 62f) / 2, minOf(y + 4f, virtualHeight - 42f))
        } else {
            val listX = virtualWidth / 2 - rowW - 8f
            var ly = y
            for (i in 0 until courseCount) {
                val rect = label(canvas, titleTexture(tracks[i]), tracks[i].uppercase(), listX, ly, rowW, titleH)
                if (!gp && listing && state.course == i) frame(canvas, rect, ok)
                if (!gp) target(rect, 3f) { host.goal(S.GOAL_COURSE, i, confirm = true) }
                ly += titleH + 6f
            }
            val preview = previewTexture(tracks.getOrNull(if (gp) 0 else state.course) ?: "")
            sprite(canvas, preview, virtualWidth / 2 + 8f, y)
            if (ok) okButton(canvas, virtualWidth / 2 + 8f + 128f + 10f, y + 20f)
        }
    }

    private fun pause(canvas: Canvas) {
        shade.color = 0x8c000000.toInt()
        canvas.drawRect(0f, 0f, width.toFloat(), height.toFloat(), shade)
        val options = S.pauseOptions(state.mode).map { it.uppercase() } + "SETTINGS"
        val size = if (portrait) 1.1f else 1f
        val rowH = 30f * size
        var y = virtualHeight / 2 - (options.size * rowH) / 2 + 6f
        val yellow = Color.rgb(255, 230, 40)
        options.forEachIndexed { index, label ->
            val rect = text(canvas, label, virtualWidth / 2, y, size, if (index == 0) yellow else Color.WHITE)
            val row = RectF(originX + (virtualWidth / 2 - 90f) * scale, rect.top - 6f * scale,
                originX + (virtualWidth / 2 + 90f) * scale, rect.top + (rowH - 6f) * scale)
            targets += row to {
                if (index == options.lastIndex) host.openSettings() else host.choosePause(index)
            }
            y += rowH
        }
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

    private fun courseKey(name: String) = name.lowercase().filter { it.isLetterOrDigit() }

    private fun titleTexture(name: String): Bitmap? =
        COURSE_TEXTURES[courseKey(name)]?.let { art.tkmk("gTextureTitle$it") }

    private fun previewTexture(name: String): Bitmap? =
        COURSE_TEXTURES[courseKey(name)]?.let { art.selection("gTextureCoursePreview${PREVIEW_SPELLING[it] ?: it}") }

    // ---- Touch ---------------------------------------------------------------

    override fun onTouchEvent(event: MotionEvent): Boolean {
        val hit = targets.lastOrNull { it.first.contains(event.x, event.y) }
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> { pressed = hit?.first; invalidate() }
            MotionEvent.ACTION_UP -> {
                val wasPressed = pressed
                pressed = null
                invalidate()
                if (hit != null && hit.first == wasPressed) {
                    performClick()
                    hit.second()
                }
            }
            MotionEvent.ACTION_CANCEL -> { pressed = null; invalidate() }
        }
        return true
    }

    override fun performClick(): Boolean { super.performClick(); return true }

    companion object {
        // gBackgroundColor: Game Select, Player Select, Map Select.
        private val PINK = Color.rgb(0xff, 0xaf, 0xaf)
        private val GREEN = Color.rgb(0xaf, 0xff, 0xaf)
        private val BLUE = Color.rgb(0xaf, 0xaf, 0xff)
        private val FACE_NAMES = listOf("mario", "luigi", "peach", "toad", "yoshi", "donkeykong", "wario", "bowser")
        private val NAME_TEXTURES = listOf("mario", "luigi", "peach", "toad", "yoshi", "dk", "wario", "bowser")

        /** Course names (letters and digits only) to the suffix of their title/preview art. */
        private val COURSE_TEXTURES = mapOf(
            "marioraceway" to "MarioRaceway", "chocomountain" to "ChocoMountain", "bowserscastle" to "BowsersCastle",
            "bansheeboardwalk" to "BansheeBoardwalk", "yoshivalley" to "YoshiValley", "frappesnowland" to "FrappeSnowland",
            "koopatroopabeach" to "KoopaTroopaBeach", "royalraceway" to "RoyalRaceway", "luigiraceway" to "LuigiRaceway",
            "moomoofarm" to "MooMooFarm", "toadsturnpike" to "ToadsTurnpike", "kalimaridesert" to "KalimariDesert",
            "sherbetland" to "SherbetLand", "rainbowroad" to "RainbowRoad", "wariostadium" to "WarioStadium",
            "blockfort" to "BlockFort", "skyscraper" to "Skyscraper", "doubledeck" to "DoubleDeck",
            "dksjungleparkway" to "DKsJungleParkway", "bigdonut" to "BigDonut")
        private val PREVIEW_SPELLING = mapOf("DKsJungleParkway" to "DksJungleParkway")
    }
}
