package com.izzy.kart

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.view.MotionEvent
import android.view.View

/** Race time in hundredths as MK64 shows it: 1'23"45. */
internal fun raceTime(hundredths: Int): String {
    val t = hundredths.coerceIn(0, 599999)
    return "%d'%02d\"%02d".format(t / 6000, t / 100 % 60, t % 100)
}

/** 1st, 2nd, 3rd, 4th ... 8th. */
internal fun ordinal(n: Int): String = n.toString() + when {
    n % 100 in 11..13 -> "th"
    n % 10 == 1 -> "st"
    n % 10 == 2 -> "nd"
    n % 10 == 3 -> "rd"
    else -> "th"
}

/**
 * The race HUD's top row, in SpaghettiKartTour's own type and frames: LAP next
 * to the pause control on the left, the place ("2nd", Grand Prix only) in the
 * centre, TIME on the right, all on one baseline inside the safe area. It
 * reads the race state the game already keeps (lap, time, the lap time the
 * game flashes after each lap, the place the stock HUD would show); minimap,
 * item window and speedometer stay the game's own. On a narrow screen the
 * whole row scales down together rather than letting the place collide with
 * LAP or TIME.
 */
internal class RaceHudView(context: Context) : View(context) {
    private val kit = UiKit.get(context)
    var lap = 0
    var time = 0
    var lapTime = -1
    /** Player one's place, 1..8; 0 hides it (Time Trials, practice). */
    var place = 0
    /** Row geometry, set by TourUi: top, height, where LAP starts and where TIME ends. */
    var rowTop = 0f
    var rowHeight = 0f
    var lapLeft = 0f
    var timeRight = 0f

    fun set(lap: Int, time: Int, lapTime: Int, place: Int = 0) {
        if (lap != this.lap || time != this.time || lapTime != this.lapTime || place != this.place) {
            this.lap = lap
            this.time = time
            this.lapTime = lapTime
            this.place = place
            invalidate()
        }
    }

    /** Laid-out panels (for tests): LAP, place (empty when hidden) and TIME. */
    internal val lapRect = RectF()
    internal val placeRect = RectF()
    internal val timeRect = RectF()

    internal fun layoutRow() {
        var h = rowHeight
        val gap = h * 0.25f
        fun widths(h: Float): Triple<Float, Float, Float> = Triple(
            h * 2.3f,
            if (place in 1..8) kit.measure("8th", h * 0.72f, kit.display) + h * 0.8f else 0f,
            kit.measure("0'00\"00", h * 0.62f) + h * 1.6f)
        var (lapW, placeW, timeW) = widths(h)
        val needed = lapW + timeW + (if (placeW > 0f) placeW + gap * 2 else gap)
        val room = timeRight - lapLeft
        if (needed > room && room > 0f) {
            // A little under the exact ratio: text widths don't scale exactly with size.
            h *= room / needed * 0.98f
            val w = widths(h)
            lapW = w.first; placeW = w.second; timeW = w.third
        }
        val top = rowTop + (rowHeight - h) / 2
        lapRect.set(lapLeft, top, lapLeft + lapW, top + h)
        timeRect.set(timeRight - timeW, top, timeRight, top + h)
        if (placeW > 0f) {
            // The screen's centre, unless that would touch LAP or TIME.
            val g = h * 0.25f
            val lo = lapRect.right + g + placeW / 2
            val hi = timeRect.left - g - placeW / 2
            // Never an empty range (a crash): with no room to spare, the middle of the gap.
            val cx = if (lo <= hi) (width / 2f).coerceIn(lo, hi) else (lapRect.right + timeRect.left) / 2
            placeRect.set(cx - placeW / 2, top, cx + placeW / 2, top + h)
        } else {
            placeRect.setEmpty()
        }
    }

    override fun onDraw(canvas: Canvas) {
        if (rowHeight <= 0f) return
        if (lap == 4 && place in 1..8) {
            val cx = (lapLeft + timeRight) / 2f
            val rect = RectF(cx - kit.dp(64f), rowTop, cx + kit.dp(64f), rowTop + rowHeight)
            kit.panel(canvas, rect)
            kit.label(canvas, ordinal(place), cx, rect.top + rowHeight * 0.75f, rowHeight * 0.68f,
                if (place <= 3) Brand.GOLD else Color.WHITE, kit.display, Paint.Align.CENTER)
            return
        }
        if (lap !in 1..3) return
        layoutRow()
        val h = lapRect.height()
        val top = lapRect.top
        // LAP n/3
        kit.panel(canvas, lapRect)
        kit.label(canvas, "LAP", lapRect.left + h * 0.36f, top + h * 0.64f, h * 0.3f, Color.WHITE, kit.textBold)
        val final = lap == 3
        kit.label(canvas, "$lap/3", lapRect.right - h * 0.34f, top + h * 0.74f, h * 0.62f,
            if (final) Brand.GOLD else Color.WHITE, kit.display, Paint.Align.RIGHT)
        // Place: compact, gold for the podium.
        if (!placeRect.isEmpty) {
            kit.panel(canvas, placeRect)
            kit.label(canvas, ordinal(place), placeRect.centerX(), top + h * 0.76f, h * 0.72f,
                if (place <= 3) Brand.GOLD else Color.WHITE, kit.display, Paint.Align.CENTER)
        }
        // TIME (or the lap just finished, while the game flashes it)
        val showingLap = lapTime >= 0
        val value = raceTime(if (showingLap) lapTime else time)
        kit.panel(canvas, timeRect)
        kit.label(canvas, if (showingLap) "LAP" else "TIME", timeRect.left + h * 0.36f, top + h * 0.64f, h * 0.3f,
            if (showingLap) Brand.GOLD else Color.WHITE, kit.textBold)
        kit.label(canvas, value, timeRect.right - h * 0.34f, top + h * 0.74f, h * 0.62f,
            if (showingLap) Brand.GOLD else Color.WHITE, kit.display, Paint.Align.RIGHT)
    }
}

/**
 * One compact banner for the race intro (course, and cup and race number),
 * in place of the game's two full-width cup/course bars. TourUi shows it
 * while the race loads and takes it away before the countdown.
 */
internal class IntroBannerView(context: Context) : View(context) {
    private val kit = UiKit.get(context)
    var title = ""
    var subtitle = ""
    var bannerTop = 0f

    override fun onDraw(canvas: Canvas) {
        if (title.isEmpty()) return
        val titleSize = kit.dp(30f)
        val subSize = kit.dp(15f)
        val w = maxOf(kit.measure(title, titleSize), kit.measure(subtitle, subSize, kit.text)) + kit.dp(64f)
        val h = kit.dp(76f)
        val left = (width - w) / 2
        val top = bannerTop
        val rect = RectF(left, top, left + w, top + h)
        kit.panel(canvas, rect)
        Brand.checkerBand(canvas, rect.bottom - kit.dp(6f), kit.dp(6f), 0, rect.left + kit.dp(14f), rect.right - kit.dp(14f))
        kit.label(canvas, subtitle.uppercase(), rect.centerX(), top + kit.dp(26f), subSize, Brand.GOLD, kit.textBold, Paint.Align.CENTER)
        kit.label(canvas, title.uppercase(), rect.centerX(), top + kit.dp(58f), titleSize, Color.WHITE, kit.display, Paint.Align.CENTER)
    }
}

/**
 * A button drawn with UiKit.angledButton: label, optional second line, a real
 * pressed state. [onHold] makes it a hold control (Reverse) instead of a tap.
 */
internal class AngledButtonView(context: Context, label: String, var style: UiKit.Style = UiKit.Style.PRIMARY) : View(context) {
    private val kit = UiKit.get(context)
    var label: String = label
        set(value) { if (field != value) { field = value; invalidate() } }
    var sub: String? = null
        set(value) { if (field != value) { field = value; invalidate() } }
    var centered = true
    var tachometer = false
    private val tachPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    var onHold: ((Boolean) -> Unit)? = null
    private var down = false

    init {
        isClickable = true
        isFocusable = true
        contentDescription = label
    }

    override fun onDraw(canvas: Canvas) {
        val drop = kit.dp(4f)
        val rect = RectF(kit.dp(2f), kit.dp(2f), width - kit.dp(2f), height - drop - kit.dp(2f))
        if (!tachometer) {
            kit.angledButton(canvas, rect, label, style, down, sub,
                if (centered) Paint.Align.CENTER else Paint.Align.LEFT)
            return
        }
        // A compact pedal, visually distinct from the menu action buttons.
        // Pressed styling follows the finger only, never the boost timing.
        val offset = if (down) kit.dp(3f) else 0f
        rect.offset(0f, offset)
        val radius = kit.dp(14f)
        tachPaint.style = Paint.Style.FILL
        tachPaint.color = 0xdb0e1730.toInt()
        canvas.drawRoundRect(rect, radius, radius, tachPaint)
        tachPaint.style = Paint.Style.STROKE
        tachPaint.strokeWidth = kit.dp(2f)
        tachPaint.color = if (down) Brand.GOLD else 0xd9ffffff.toInt()
        canvas.drawRoundRect(rect, radius, radius, tachPaint)
        val cx = rect.centerX()
        val py = rect.top + rect.height() * 0.43f
        val r = kit.dp(12f)
        tachPaint.strokeCap = Paint.Cap.ROUND
        canvas.drawArc(cx - r, py - r, cx + r, py + r, 185f, 170f, false, tachPaint)
        canvas.drawLine(cx, py, cx + r * 0.58f, py - r * 0.60f, tachPaint)
        kit.label(canvas, label, cx, rect.bottom - kit.dp(8f), kit.dp(18f),
            if (down) Brand.GOLD else Color.WHITE, kit.display, Paint.Align.CENTER, shadow = false)
    }

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(event: MotionEvent): Boolean {
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> { down = true; onHold?.invoke(true); invalidate() }
            MotionEvent.ACTION_UP -> {
                val inside = event.x in 0f..width.toFloat() && event.y in 0f..height.toFloat()
                down = false
                invalidate()
                if (onHold != null) onHold?.invoke(false) else if (inside) performClick()
            }
            MotionEvent.ACTION_CANCEL -> { down = false; onHold?.invoke(false); invalidate() }
        }
        return true
    }

    /** Lets go of a held control (pause, restart, background). */
    fun release() {
        if (down) {
            down = false
            onHold?.invoke(false)
            invalidate()
        }
    }

    override fun performClick(): Boolean { super.performClick(); return true }
}

/** "Achievement unlocked" banners, one at a time, never over a race. */
internal class UnlockToastView(context: Context) : View(context) {
    private val kit = UiKit.get(context)
    private val pending = ArrayDeque<Achievement>()
    private var current: Achievement? = null
    private var shownAt = 0L
    private val trophy = Paint(Paint.ANTI_ALIAS_FLAG)
    var topInset = 0
    var allowed = true
        set(value) { field = value; invalidate() }

    fun queue(unlocks: List<Achievement>) {
        if (unlocks.isEmpty()) return
        pending.addAll(unlocks)
        visibility = VISIBLE
        invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        val now = android.os.SystemClock.uptimeMillis()
        if (current != null && now - shownAt > SHOW_MS) current = null
        if (current == null && allowed && pending.isNotEmpty()) {
            current = pending.removeFirst()
            shownAt = now
        }
        // Idle: step out of the way so it never counts as something on screen.
        val a = current ?: run { if (pending.isEmpty()) visibility = GONE else postInvalidateDelayed(250); return }
        if (!allowed) { postInvalidateDelayed(250); return }
        val h = kit.dp(72f)
        val w = minOf(width - kit.dp(32f), kit.dp(460f))
        val left = (width - w) / 2
        val top = topInset.toFloat() + kit.dp(64f)
        val rect = RectF(left, top, left + w, top + h)
        kit.panel(canvas, rect)
        UiKit.drawTrophy(canvas, rect.left + kit.dp(40f), rect.centerY(), kit.dp(40f), true, trophy)
        kit.label(canvas, "ACHIEVEMENT UNLOCKED", rect.left + kit.dp(72f), top + kit.dp(28f), kit.dp(13f), Brand.GOLD, kit.textBold)
        kit.label(canvas, a.title, rect.left + kit.dp(72f), top + kit.dp(56f), kit.dp(22f), Color.WHITE, kit.display)
        postInvalidateDelayed(100)
    }

    private companion object {
        const val SHOW_MS = 3500L
    }
}

/**
 * A driving control in the race HUD's style, not a menu button: a compact
 * translucent plate with a white rim and a clear icon, like the pause control
 * and the item window. Drift is a disc with a curved-arrow-and-sparks icon;
 * Reverse is a low pill with a backing-up arrow, so the two read apart at a
 * glance. The view is the hit area and stays generous; the plate is drawn
 * smaller inside it. Pressed fills gold; disabled dims.
 */
internal class HudControlView(context: Context, private val icon: Icon, caption: String) : View(context) {
    enum class Icon { DRIFT, REVERSE }

    private val kit = UiKit.get(context)
    private val density = resources.displayMetrics.density
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val path = android.graphics.Path()
    private val rect = RectF()
    private val arc = RectF()
    var caption: String = caption
        set(value) { if (field != value) { field = value; invalidate() } }
    /** Called with true on touch down and false on lift or cancel. */
    var onHold: ((Boolean) -> Unit)? = null
    /** Reverse only: begins on the second down, not after a timeout. */
    var onQuickRepeat: (() -> Unit)? = null
    /** Drawn dimmed (e.g. Reverse before GO); touches still report, the game ignores them. */
    var dimmed = false
        set(value) { if (field != value) { field = value; invalidate() } }
    var down = false
        private set

    init {
        contentDescription = caption.lowercase().replaceFirstChar { it.uppercase() }
        isClickable = true
        isFocusable = true
    }

    /** The drawn plate inside the hit area (for tests and the coach). */
    fun plate(out: RectF = RectF()): RectF {
        val w = width.toFloat()
        val h = height.toFloat()
        return when (icon) {
            Icon.DRIFT -> {
                val d = minOf(w, h) * 0.8f
                out.apply { set((w - d) / 2, (h - d) / 2, (w + d) / 2, (h + d) / 2) }
            }
            Icon.REVERSE -> {
                val pw = w * 0.8f
                val ph = h * 0.78f
                out.apply { set((w - pw) / 2, (h - ph) / 2, (w + pw) / 2, (h + ph) / 2) }
            }
        }
    }

    override fun onDraw(canvas: Canvas) {
        val p = plate(rect)
        if (down) {
            // Pressed: a touch smaller, filled gold, icon in navy.
            val s = p.width() * 0.04f
            p.inset(s, s)
        }
        val corner = if (icon == Icon.DRIFT) p.width() / 2 else p.height() / 2
        val saved = if (dimmed && !down) canvas.saveLayerAlpha(null, 110) else canvas.save()
        paint.style = Paint.Style.FILL
        paint.shader = null
        paint.color = if (down) Brand.GOLD else 0x8c000000.toInt()
        canvas.drawRoundRect(p, corner, corner, paint)
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = 2.5f * density
        paint.color = if (down) Brand.NAVY else 0xe6ffffff.toInt()
        canvas.drawRoundRect(p, corner, corner, paint)
        val ink = if (down) Brand.NAVY else Color.WHITE
        when (icon) {
            Icon.DRIFT -> drawDrift(canvas, p, ink)
            Icon.REVERSE -> drawReverse(canvas, p, ink)
        }
        canvas.restoreToCount(saved)
    }

    /** Curved arrow sweeping round a corner, two spark dashes at its tail, caption below. */
    private fun drawDrift(canvas: Canvas, p: RectF, ink: Int) {
        val s = p.width()
        val cx = p.centerX() + s * 0.03f
        val cy = p.centerY() - s * 0.13f
        val r = s * 0.18f
        val start = 150f
        val sweep = 230f
        stroke(canvas, ink, s * 0.07f) {
            arc.set(cx - r, cy - r, cx + r, cy + r)
            arcTo(arc, start, sweep, true)
        }
        // Arrowhead on the arc's end, pointing along its direction of travel (clockwise).
        val end = Math.toRadians((start + sweep).toDouble())
        val ex = cx + r * Math.cos(end).toFloat()
        val ey = cy + r * Math.sin(end).toFloat()
        val tx = -Math.sin(end).toFloat()
        val ty = Math.cos(end).toFloat()
        val h = s * 0.11f
        fill(canvas, ink) {
            moveTo(ex + tx * h, ey + ty * h)
            lineTo(ex - tx * h * 0.25f + ty * h * 0.75f, ey - ty * h * 0.25f - tx * h * 0.75f)
            lineTo(ex - tx * h * 0.25f - ty * h * 0.75f, ey - ty * h * 0.25f + tx * h * 0.75f)
            close()
        }
        // Sparks trailing off the arc's tail, left and clear of the caption.
        val tail = Math.toRadians(start.toDouble())
        val sx = cx + r * Math.cos(tail).toFloat()
        val sy = cy + r * Math.sin(tail).toFloat()
        stroke(canvas, ink, s * 0.045f) {
            moveTo(sx - s * 0.06f, sy - s * 0.02f); lineTo(sx - s * 0.14f, sy - s * 0.04f)
            moveTo(sx - s * 0.04f, sy + s * 0.06f); lineTo(sx - s * 0.11f, sy + s * 0.11f)
        }
        caption(canvas, p, ink, p.bottom - s * 0.13f, s * 0.15f)
    }

    /** A bent arrow pointing backwards and down: backing up. */
    private fun drawReverse(canvas: Canvas, p: RectF, ink: Int) {
        val h = p.height()
        val iconCx = p.left + h * 0.62f
        val cy = p.centerY()
        val u = h * 0.2f
        stroke(canvas, ink, h * 0.1f) {
            moveTo(iconCx + u * 1.1f, cy - u * 1.1f)
            lineTo(iconCx - u * 0.2f, cy - u * 1.1f)
            quadTo(iconCx - u * 1.1f, cy - u * 1.1f, iconCx - u * 1.1f, cy - u * 0.2f)
            lineTo(iconCx - u * 1.1f, cy + u * 0.4f)
        }
        fill(canvas, ink) {
            moveTo(iconCx - u * 1.9f, cy + u * 0.2f)
            lineTo(iconCx - u * 0.3f, cy + u * 0.2f)
            lineTo(iconCx - u * 1.1f, cy + u * 1.4f)
            close()
        }
        val size = h * 0.36f
        paint.style = Paint.Style.FILL
        paint.typeface = kit.display
        paint.textSize = size
        paint.textAlign = Paint.Align.LEFT
        paint.letterSpacing = 0.02f
        paint.color = ink
        canvas.drawText(caption, p.left + h * 1.12f, cy + size * 0.36f, paint)
    }

    private fun caption(canvas: Canvas, p: RectF, ink: Int, baseline: Float, size: Float) {
        paint.style = Paint.Style.FILL
        paint.typeface = kit.display
        paint.textSize = size
        paint.textAlign = Paint.Align.CENTER
        paint.letterSpacing = 0.04f
        paint.color = ink
        canvas.drawText(caption, p.centerX(), baseline, paint)
    }

    private inline fun stroke(canvas: Canvas, ink: Int, width: Float, build: android.graphics.Path.() -> Unit) {
        path.reset(); path.build()
        paint.style = Paint.Style.STROKE
        paint.strokeCap = Paint.Cap.ROUND
        paint.strokeJoin = Paint.Join.ROUND
        // A thin dark outline under the icon keeps it readable on bright tracks.
        if (!down) {
            paint.strokeWidth = width + 2.5f * density
            paint.color = 0x99000000.toInt()
            canvas.drawPath(path, paint)
        }
        paint.strokeWidth = width
        paint.color = ink
        canvas.drawPath(path, paint)
    }

    private inline fun fill(canvas: Canvas, ink: Int, build: android.graphics.Path.() -> Unit) {
        path.reset(); path.build()
        paint.style = Paint.Style.FILL
        paint.color = ink
        canvas.drawPath(path, paint)
    }

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(event: MotionEvent): Boolean {
        // The control belongs to the finger that pressed it. Any other finger
        // that reaches it (it shouldn't, see TourUi.raceControls) neither holds
        // it nor keeps it held: lifting the owner always lets go, whether that
        // arrives as UP or, with other fingers still down here, POINTER_UP.
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> press(event.getPointerId(0), event.eventTime)
            MotionEvent.ACTION_POINTER_DOWN -> if (!down) press(event.getPointerId(event.actionIndex), event.eventTime)
            MotionEvent.ACTION_POINTER_UP -> if (event.getPointerId(event.actionIndex) == owner) lift(event)
            MotionEvent.ACTION_UP -> if (owner == NO_OWNER || event.getPointerId(0) == owner) lift(event)
            MotionEvent.ACTION_CANCEL -> release()
        }
        return true
    }

    private var owner = NO_OWNER
    private var pressedAt = -1L
    private var lastTapUp = -1L
    private var repeated = false

    private fun press(pointer: Int, time: Long) {
        if (down) return
        owner = pointer
        down = true
        pressedAt = time
        val repeat = onQuickRepeat
        repeated = !dimmed && repeat != null && lastTapUp >= 0L &&
            time - lastTapUp in 0L..android.view.ViewConfiguration.getDoubleTapTimeout().toLong()
        lastTapUp = -1L
        if (repeated && repeat != null) repeat() else onHold?.invoke(true)
        invalidate()
    }

    private fun lift(event: MotionEvent) {
        if (down && !dimmed && !repeated && onQuickRepeat != null &&
            event.eventTime - pressedAt in 0L..180L) {
            val index = event.actionIndex
            val x = event.getX(index)
            val y = event.getY(index)
            if (x >= 0 && x < width && y >= 0 && y < height) lastTapUp = event.eventTime
        }
        dropHold()
    }

    /** Lets go and forgets pending taps on cancellation, pause or reset. */
    fun release() {
        lastTapUp = -1L
        dropHold()
    }

    private fun dropHold() {
        owner = NO_OWNER
        if (down) {
            down = false
            onHold?.invoke(false)
            invalidate()
        }
    }

    private companion object {
        const val NO_OWNER = -1
    }
}
