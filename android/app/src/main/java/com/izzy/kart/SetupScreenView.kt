package com.izzy.kart

import android.annotation.SuppressLint
import android.content.Context
import android.content.res.Configuration
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.RectF
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView

/**
 * The one setup screen, in the look of the game's own menus: the wordmark over
 * the brand band, and a panel with the steps (Checking ROM · Preparing ·
 * Course art · Ready), what is happening, one progress bar and only the
 * buttons the current state needs. LauncherActivity shows it while the game
 * is extracted from the ROM; MainActivity shows the same screen over the game
 * while the course art for the title is prepared (SceneryPass), so setup
 * reads as one screen and one bar from the ROM to the title.
 *
 * Over the game it is opaque and takes every touch, so nothing underneath is
 * ever seen or pressed.
 */
@SuppressLint("ViewConstructor")
internal class SetupScreenView(context: Context) : LinearLayout(context) {
    private val kit = UiKit.get(context)
    private fun dp(value: Int) = (resources.displayMetrics.density * value).toInt()

    val steps = StepsView()
    val heading: TextView
    val status: TextView
    val percent: TextView
    val progress = SetupProgressBar(context)
    /** The main action (Choose ROM, Retry); hidden unless a state asks for it. */
    val primary = AngledButtonView(context, "", UiKit.Style.PRIMARY)
    /** The second action (Choose again, Continue); hidden unless a state asks for it. */
    val secondary = AngledButtonView(context, "", UiKit.Style.GLASS)

    private val header = BrandHeader()
    private val card: LinearLayout
    private val panel: ScrollView

    init {
        setBackgroundColor(Brand.NAVY)
        fun label(value: String, size: Float, color: Int) = TextView(context).apply {
            text = value
            textSize = size
            setTextColor(color)
            typeface = kit.text
        }
        card = Panel().apply {
            orientation = VERTICAL
            setPadding(dp(24), dp(20), dp(24), dp(22))
        }
        card.addView(steps, LinearLayout.LayoutParams(-1, -2))
        heading = label("", 32f, Color.WHITE).apply {
            typeface = kit.display
            setPadding(0, dp(8), 0, dp(6))
        }
        card.addView(heading)
        status = label("", 16f, Color.WHITE)
        card.addView(status)
        // Real progress, readable at a glance: a thick gold bar on a clear
        // track, and the percentage large above it.
        percent = label("", 30f, Brand.GOLD).apply {
            typeface = kit.display
            setPadding(0, dp(14), 0, dp(2))
        }
        card.addView(percent)
        card.addView(progress, LinearLayout.LayoutParams(-1, dp(18)).apply { topMargin = dp(6) })
        card.addView(primary, LinearLayout.LayoutParams(-1, dp(64)).apply { topMargin = dp(18) })
        card.addView(secondary, LinearLayout.LayoutParams(-1, dp(64)).apply { topMargin = dp(12) })
        primary.visibility = View.GONE
        secondary.visibility = View.GONE
        card.addView(label("Unofficial fan project built on SpaghettiKart. Not affiliated with Nintendo.", 12f,
            Color.WHITE).apply { setPadding(0, dp(16), 0, 0); alpha = 0.7f })

        val holder = MenuBackground().apply { setPadding(dp(16), dp(16), dp(16), dp(16)) }
        holder.addView(card, FrameLayout.LayoutParams(-1, -2, Gravity.CENTER_VERTICAL))
        panel = ScrollView(context).apply {
            isFillViewport = true
            setBackgroundColor(Brand.NAVY)
            addView(holder)
        }
        addView(header)
        addView(panel)
        arrange()
        setOnApplyWindowInsetsListener { view, insets ->
            @Suppress("DEPRECATION")
            view.setPadding(insets.systemWindowInsetLeft, 0, insets.systemWindowInsetRight, insets.systemWindowInsetBottom)
            insets
        }
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        arrange()
    }

    private var arrangedLandscape: Boolean? = null

    /** Laid out by the space it really has (rotation, split screen), not only the configuration. */
    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val w = MeasureSpec.getSize(widthMeasureSpec)
        val h = MeasureSpec.getSize(heightMeasureSpec)
        if (w > 0 && h > 0 && (w > h) != arrangedLandscape) arrange(w > h)
        super.onMeasure(widthMeasureSpec, heightMeasureSpec)
    }

    /** Wordmark above the panel in portrait, beside it in landscape. */
    fun arrange(landscape: Boolean = resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE) {
        arrangedLandscape = landscape
        orientation = if (landscape) HORIZONTAL else VERTICAL
        header.layoutParams = if (landscape) LinearLayout.LayoutParams(0, -1, 1f) else LinearLayout.LayoutParams(-1, 0, 0.3f)
        card.layoutParams = FrameLayout.LayoutParams(-1, -2, if (landscape) Gravity.CENTER_VERTICAL else Gravity.TOP)
        panel.layoutParams = if (landscape) LinearLayout.LayoutParams(0, -1, 1.1f) else LinearLayout.LayoutParams(-1, 0, 1f)
        header.invalidate()
    }

    /**
     * Progress as a whole-number percentage, or -1 for "working, amount not
     * known yet" (a moving bar and [waiting] instead of a number), or null to
     * hide the bar and number.
     */
    fun setProgress(value: Int?, waiting: String = "Starting…") {
        percent.visibility = if (value == null) View.GONE else View.VISIBLE
        progress.visibility = if (value == null) View.GONE else View.VISIBLE
        when {
            value == null -> {}
            value < 0 -> { progress.isIndeterminate = true; percent.text = waiting }
            else -> {
                progress.isIndeterminate = false
                progress.progress = value
                percent.text = "$value%"
            }
        }
    }

    /** Shows [button] as [label] doing [action], or hides it with a null label. */
    fun button(button: AngledButtonView, label: String?, style: UiKit.Style = UiKit.Style.PRIMARY,
               action: (() -> Unit)? = null) {
        button.visibility = if (label == null) View.GONE else View.VISIBLE
        if (label == null) return
        button.label = label
        button.style = style
        button.invalidate()
        button.setOnClickListener { action?.invoke() }
    }

    /** Over the game nothing underneath may be touched; the panel's own buttons still work. */
    var absorbTouches = false

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(event: MotionEvent): Boolean = absorbTouches || super.onTouchEvent(event)

    /** The wordmark over the website's gold wash and blue checkered band. */
    private inner class BrandHeader : View(context) {
        override fun onDraw(canvas: Canvas) {
            Brand.backdrop(canvas, width, height)
            val markW = minOf(width * 0.72f, dp(320).toFloat())
            val band = dp(16).toFloat()
            val markTop = ((height - band * 2.5f - Brand.wordmarkHeight(markW)) / 2f).coerceAtLeast(dp(12).toFloat())
            val used = Brand.wordmark(resources, canvas, width / 2f, markTop, markW)
            Brand.checkerBand(canvas, (markTop + used + band * 0.6f).coerceAtMost(height - band * 1.2f), band, width)
        }
    }

    /** The menus' deep blue, behind the panel. */
    private inner class MenuBackground : FrameLayout(context) {
        init { setWillNotDraw(false) }
        override fun onDraw(canvas: Canvas) = Brand.menuFallback(canvas, width, height)
    }

    /** A panel drawn like the menus' own (UiKit.panel). */
    private inner class Panel : LinearLayout(context) {
        init { setWillNotDraw(false) }
        override fun onDraw(canvas: Canvas) = kit.panel(canvas, RectF(0f, 0f, width.toFloat(), height.toFloat()))
    }

    /** Checking ROM · Preparing · Course art · Ready, the current one lit, the done ones ticked. */
    inner class StepsView : View(context) {
        var current = -1
            set(value) { if (field != value) { field = value; invalidate() } }
        override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) =
            setMeasuredDimension(MeasureSpec.getSize(widthMeasureSpec), dp(30))
        override fun onDraw(canvas: Canvas) {
            val cell = width / STEPS.size.toFloat()
            // Four names have to fit a narrow phone: shrink the type until they do.
            var size = dp(14).toFloat()
            val widest = STEPS.maxOf { kit.measure("✓ ${it.uppercase()}", size, kit.textBold) }
            if (widest > cell * 0.94f) size *= cell * 0.94f / widest
            STEPS.forEachIndexed { i, name ->
                val color = when {
                    i == current -> Brand.GOLD
                    i < current -> Color.WHITE
                    else -> 0x80ffffff.toInt()
                }
                val label = if (i < current) "✓ $name" else name
                kit.label(canvas, label.uppercase(), cell * i + cell / 2, dp(20).toFloat(), size, color,
                    kit.textBold, android.graphics.Paint.Align.CENTER, shadow = false)
            }
        }
    }

    companion object {
        val STEPS = listOf("Checking ROM", "Preparing", "Course art", "Ready")
        const val STEP_CHECKING = 0
        const val STEP_PREPARING = 1
        const val STEP_ART = 2
        const val STEP_READY = 3
    }
}
