package com.izzy.kart

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.drawable.GradientDrawable
import android.os.SystemClock
import android.view.Gravity
import android.view.View
import android.widget.Button
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import com.izzy.kart.TourState.Companion as S

/**
 * Practice Drive's prompts: a few short exercises on a real race, driven by
 * the real input path. Each step waits for the thing it asks for (steering
 * both ways, a drift with whichever drift controls are on, a green shell
 * thrown forward, then behind, then braking and reversing) and shows where that gesture starts. It can be
 * skipped at any time and leaves nothing on screen once it's over.
 */
internal class PracticeCoach(context: Context, private val host: TourUi.Host) {
    enum class Step { READY, REV, STEER, DRIFT, FORWARD, BACK, BRAKE, REVERSE, DONE }

    private val density = context.resources.displayMetrics.density
    private fun dp(v: Int) = (v * density).toInt()

    val layer = FrameLayout(context)
    private val card = LinearLayout(context).apply {
        orientation = LinearLayout.VERTICAL
        setPadding(dp(16), dp(12), dp(16), dp(12))
        background = GradientDrawable().apply {
            cornerRadius = dp(14).toFloat()
            setColor(0xf2fffefa.toInt())
            setStroke(dp(2), Brand.NAVY)
        }
    }
    private val title = TextView(context).apply {
        textSize = 22f
        typeface = UiKit.get(context).display
        setTextColor(Brand.NAVY)
    }
    private val body = TextView(context).apply {
        textSize = 15f
        typeface = UiKit.get(context).text
        setTextColor(Brand.INK)
    }
    private val skip = Button(context).apply {
        text = "Skip"
        isAllCaps = false
        setTextColor(Brand.NAVY)
        background = GradientDrawable().apply {
            cornerRadius = dp(20).toFloat()
            setColor(Color.WHITE)
            setStroke(dp(2), Brand.NAVY)
        }
        stateListAnimator = null
    }
    private val hint = Hint(context)

    var step = Step.READY
        private set
    /** The item lesson has begun (or the drive is past it): the item control may show. */
    val itemsOpen get() = step == Step.FORWARD || step == Step.BACK || step == Step.DONE
    private var sawLeft = false
    private var sawRight = false
    private var driftTicks = 0
    private var lastHeld = 0
    private var givenAt = 0L
    private var lastItemDirection = TourGesture.NONE
    private var lastItemAt = 0L
    private var shown: Step? = null

    init {
        card.addView(title)
        card.addView(body)
        val row = LinearLayout(context).apply { gravity = Gravity.END }
        row.addView(skip)
        card.addView(row, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(6) })
        layer.addView(hint, FrameLayout.LayoutParams(-1, -1))
        layer.addView(card, FrameLayout.LayoutParams(-1, -2, Gravity.TOP or Gravity.CENTER_HORIZONTAL).apply {
            leftMargin = dp(16); rightMargin = dp(16)
        })
        skip.setOnClickListener { host.goal(S.GOAL_QUIT, 0) }
        layer.visibility = View.GONE
    }

    /** Where the card sits: below the top HUD row. */
    fun place(top: Int, maxWidth: Int) {
        (card.layoutParams as FrameLayout.LayoutParams).let {
            it.topMargin = top
            it.width = minOf(maxWidth, dp(420))
            card.layoutParams = it
        }
    }

    private var revX = -1f
    private var revY = -1f

    fun revCenter(x: Float, y: Float) {
        revX = x
        revY = y
    }

    private var driftX = -1f
    private var driftY = -1f

    /** Tour-style drift: steering is the Steer control's, drifting a swipe on the road. */
    var tourDrift = false
        set(value) { if (field != value) { field = value; shown = null } }
    var tiltActive = false
        set(value) { if (field != value) { field = value; shown = null } }
    private var steerX = -1f
    private var steerY = -1f
    private var steerW = 0f

    /** Where the Steer control sits (Tour-style drift), so the steer step can point at it. */
    fun steerCenter(x: Float, y: Float, width: Float) {
        steerX = x
        steerY = y
        steerW = width
    }

    /** Where the Drift button sits, so the drift step can point at it. */
    fun driftCenter(x: Float, y: Float) {
        driftX = x
        driftY = y
    }

    private var brakeX = -1f
    private var brakeY = -1f

    fun brakeCenter(x: Float, y: Float) {
        brakeX = x
        brakeY = y
    }

    private var reverseHeld = false

    fun pedalGesture(held: Boolean, wantsReverse: Boolean) {
        reverseHeld = held && wantsReverse
        if (step == Step.BRAKE && held && !wantsReverse && layer.visibility == View.VISIBLE) {
            step = Step.REVERSE
        }
    }

    private var itemX = -1f
    private var itemY = -1f
    private var itemReach = 0f

    /** Where the item box sits, so the throw steps can point at it. */
    fun itemCenter(x: Float, y: Float, reach: Float) {
        itemX = x
        itemY = y
        itemReach = reach
    }

    /** The race layer reports item gestures here as they go to the game. */
    fun itemGesture(direction: Int) {
        if (direction == TourGesture.NONE) return
        lastItemDirection = direction
        lastItemAt = SystemClock.uptimeMillis()
    }

    fun reset() {
        step = Step.READY
        sawLeft = false; sawRight = false
        driftTicks = 0; lastHeld = 0; givenAt = 0L
        lastItemDirection = TourGesture.NONE
        shown = null
        reverseHeld = false
    }

    /** Called every refresh (about 20 a second). */
    fun update(state: TourState, steer: Int, driftEnabled: Boolean, driftLabel: String) {
        val active = state.practice && (state.screen == S.RACE || state.screen == S.PAUSED)
        layer.visibility = if (active && state.screen == S.RACE) View.VISIBLE else View.GONE
        if (!state.practice) {
            if (step != Step.READY) reset()
            return
        }
        if (state.screen != S.RACE) return
        val now = SystemClock.uptimeMillis()
        when (step) {
            Step.READY -> {
                if (state.started) step = Step.STEER
                else if (state.raceState == S.RACE_STAGING && state.lights >= 1) step = Step.REV
            }
            Step.REV -> if (state.started) step = Step.STEER
            Step.STEER -> {
                if (steer <= -40) sawLeft = true
                if (steer >= 40) sawRight = true
                if (sawLeft && sawRight) step = if (driftEnabled) Step.DRIFT else Step.FORWARD
            }
            Step.DRIFT -> {
                driftTicks = if (state.drifting) driftTicks + 1 else 0
                if (driftTicks >= 6) step = Step.FORWARD
            }
            Step.FORWARD, Step.BACK -> {
                val want = if (step == Step.FORWARD) 1 else -1
                val held = state.heldItem
                if (held != S.ITEM_GREEN_SHELL && now - givenAt > 2500) {
                    // Hand over a shell (again, if the last one went the wrong way).
                    host.goal(S.GOAL_PRACTICE_ITEM, S.ITEM_GREEN_SHELL)
                    givenAt = now
                }
                if (lastHeld == S.ITEM_GREEN_SHELL && held != S.ITEM_GREEN_SHELL) {
                    // A green shell goes ahead unless thrown behind (the game's rule),
                    // so a tap counts as forward too.
                    val thrownAhead = lastItemDirection == 1 || lastItemDirection == 0
                    val thrownRight = (if (want == 1) thrownAhead else lastItemDirection == -1) && now - lastItemAt < 2000
                    if (thrownRight) step = if (step == Step.FORWARD) Step.BACK else Step.BRAKE
                    givenAt = now
                }
                lastHeld = held
            }
            Step.REVERSE -> if (reverseHeld && state.backingUp) step = Step.DONE
            Step.BRAKE, Step.DONE -> {}
        }
        if (shown != step) show(step, driftLabel)
        hint.invalidate()
    }

    private fun show(step: Step, driftLabel: String) {
        shown = step
        val (t, b) = when (step) {
            Step.READY -> "Practice Drive" to "When the lights come on, you can try a boost with REV. At GO the kart accelerates on its own. Nothing here counts toward records."
            Step.REV -> "Start boost" to "Try holding REV late in the second red light, just before green. Too early can spin you out. You can continue without a boost."
            Step.STEER -> "Steer" to when {
                tiltActive -> "Tilt your phone left or right like a wheel."
                tourDrift -> "Swipe left or right from STEER."
                else -> "Swipe left or right on the road."
            }
            Step.DRIFT -> "Drift" to driftLabel
            Step.FORWARD -> "Throw forward" to "Here's a green shell. Tap the item box, or swipe up on it, to throw it ahead."
            Step.BACK -> "Throw behind" to "Swipe down on the item box to throw it behind you. Use a second finger while you steer."
            Step.BRAKE -> "Brake" to "Press and hold the bottom-right button to brake."
            Step.REVERSE -> "Reverse" to "Double-tap the same button and hold the second tap. The kart backs up once it slows to a stop."
            Step.DONE -> "All done" to "That's the basics. Drive on, or finish now."
        }
        title.text = t
        body.text = b
        skip.text = if (step == Step.DONE) "Finish" else "Skip"
        hint.step = step
    }

    /** Shows where each gesture starts. */
    private inner class Hint(context: Context) : View(context) {
        var step = Step.READY
        private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = 5 * density
            strokeCap = Paint.Cap.ROUND
            strokeJoin = Paint.Join.ROUND
        }

        override fun onDraw(canvas: Canvas) {
            val pulse = (SystemClock.uptimeMillis() % 1000) / 1000f
            paint.color = Color.argb((230 - 150 * pulse).toInt(), 255, 255, 255)
            val w = width.toFloat()
            val h = height.toFloat()
            val s = minOf(w, h)
            when (step) {
                Step.REV -> if (revX > 0 && revY > 0) {
                    canvas.drawCircle(revX, revY, (35 + 10 * pulse) * density, paint)
                }
                Step.STEER -> if (tiltActive) {
                    Unit // No touch arrow for a motion control.
                } else if (tourDrift && steerX > 0 && steerY > 0) {
                    // Along the Steer control, both ways.
                    val reach = steerW * 0.45f
                    arrow(canvas, steerX - reach * 0.2f, steerY, steerX - reach, steerY)
                    arrow(canvas, steerX + reach * 0.2f, steerY, steerX + reach, steerY)
                } else {
                    val y = h * 0.66f
                    arrow(canvas, w / 2 - s * 0.05f, y, w / 2 - s * 0.3f, y)
                    arrow(canvas, w / 2 + s * 0.05f, y, w / 2 + s * 0.3f, y)
                }
                Step.DRIFT -> if (tourDrift) {
                    // A swipe across the road, either way.
                    val y = h * 0.55f
                    arrow(canvas, w / 2 - s * 0.04f, y, w / 2 - s * 0.24f, y)
                    arrow(canvas, w / 2 + s * 0.04f, y, w / 2 + s * 0.24f, y)
                } else {
                    // A ring around the Drift button; the swipe area lights itself (DriftZone).
                    val r = 46 * density + 12 * density * pulse
                    val cx = if (driftX > 0) driftX else w - 80 * density
                    val cy = if (driftY > 0) driftY else h - 120 * density
                    canvas.drawCircle(cx, cy, r, paint)
                }
                Step.BRAKE, Step.REVERSE -> {
                    if (brakeX > 0 && brakeY > 0) {
                        val r = 24 * density + 8 * density * pulse
                        canvas.drawCircle(brakeX, brakeY, r, paint)
                    }
                }
                // On the item box: the swipe starts inside it.
                Step.FORWARD, Step.BACK -> {
                    val cx = if (itemX > 0) itemX else w - 80 * density
                    val cy = if (itemY > 0) itemY else h * 0.55f
                    val reach = if (itemReach > 0) itemReach else 50 * density
                    if (step == Step.FORWARD) arrow(canvas, cx, cy + reach * 0.35f, cx, cy - reach * 0.55f)
                    else arrow(canvas, cx, cy - reach * 0.35f, cx, cy + reach * 0.55f)
                }
                else -> {}
            }
            if (step != Step.READY && step != Step.DONE) postInvalidateDelayed(50)
        }

        private fun arrow(canvas: Canvas, x0: Float, y0: Float, x1: Float, y1: Float) {
            canvas.drawLine(x0, y0, x1, y1, paint)
            val angle = Math.atan2((y1 - y0).toDouble(), (x1 - x0).toDouble())
            val head = 18 * density
            canvas.drawPath(Path().apply {
                moveTo((x1 - head * Math.cos(angle - 0.5)).toFloat(), (y1 - head * Math.sin(angle - 0.5)).toFloat())
                lineTo(x1, y1)
                lineTo((x1 - head * Math.cos(angle + 0.5)).toFloat(), (y1 - head * Math.sin(angle + 0.5)).toFloat())
            }, paint)
        }
    }
}
