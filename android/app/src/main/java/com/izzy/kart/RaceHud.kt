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

/**
 * The race HUD's top row, in SpaghettiKartTour's own type and frames: LAP next
 * to the pause control and TIME at the right, all on one baseline inside the
 * safe area. It reads the race state the game already keeps (lap, time, the
 * lap time the game flashes after each lap); place, minimap with its racer
 * dots, item window and speedometer stay the game's own.
 */
internal class RaceHudView(context: Context) : View(context) {
    private val kit = UiKit.get(context)
    var lap = 0
    var time = 0
    var lapTime = -1
    /** Row geometry, set by TourUi: top, height, where LAP starts and where TIME ends. */
    var rowTop = 0f
    var rowHeight = 0f
    var lapLeft = 0f
    var timeRight = 0f

    fun set(lap: Int, time: Int, lapTime: Int) {
        if (lap != this.lap || time != this.time || lapTime != this.lapTime) {
            this.lap = lap
            this.time = time
            this.lapTime = lapTime
            invalidate()
        }
    }

    override fun onDraw(canvas: Canvas) {
        if (lap !in 1..3 || rowHeight <= 0f) return
        val h = rowHeight
        // LAP n/3
        val lapW = h * 2.3f
        val lapRect = RectF(lapLeft, rowTop, lapLeft + lapW, rowTop + h)
        kit.panel(canvas, lapRect)
        kit.label(canvas, "LAP", lapRect.left + h * 0.36f, rowTop + h * 0.64f, h * 0.3f, Color.WHITE, kit.textBold)
        val final = lap == 3
        kit.label(canvas, "$lap/3", lapRect.right - h * 0.34f, rowTop + h * 0.74f, h * 0.62f,
            if (final) Brand.GOLD else Color.WHITE, kit.display, Paint.Align.RIGHT)
        // TIME (or the lap just finished, while the game flashes it)
        val showingLap = lapTime >= 0
        val value = raceTime(if (showingLap) lapTime else time)
        val valueW = kit.measure("0'00\"00", h * 0.62f)
        val timeW = valueW + h * 1.6f
        val timeRect = RectF(timeRight - timeW, rowTop, timeRight, rowTop + h)
        kit.panel(canvas, timeRect)
        kit.label(canvas, if (showingLap) "LAP" else "TIME", timeRect.left + h * 0.36f, rowTop + h * 0.64f, h * 0.3f,
            if (showingLap) Brand.GOLD else Color.WHITE, kit.textBold)
        kit.label(canvas, value, timeRect.right - h * 0.34f, rowTop + h * 0.74f, h * 0.62f,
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
    var onHold: ((Boolean) -> Unit)? = null
    private var down = false

    init {
        isClickable = true
        isFocusable = true
        contentDescription = label
    }

    override fun onDraw(canvas: Canvas) {
        val drop = kit.dp(4f)
        kit.angledButton(canvas, RectF(kit.dp(2f), kit.dp(2f), width - kit.dp(2f), height - drop - kit.dp(2f)), label,
            style, down, sub, if (centered) Paint.Align.CENTER else Paint.Align.LEFT)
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
