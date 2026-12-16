package com.izzy.kart

import android.app.Activity
import android.app.Dialog
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat

/** First Game Select after ROM setup. A full-screen game flow, not a settings dialog. */
internal object TutorialOffer {
    const val RULES_KEY = "gTourCpuRules"
    const val LEVEL_KEY = "gTourCpuLevel"
    const val CLASSIC = 1
    const val CONTROL_KEY = "driftStyle"
    const val DEFAULT_CONTROLS = 2

    data class Choice(val rules: Int, val modernLevel: Int, val controls: Int = DEFAULT_CONTROLS) {
        // Classic always uses the original CPU behaviour: don't overwrite
        // the Modern preference that the player can return to later.
        fun settings(): Map<String, Int> = if (rules == CLASSIC) mapOf(RULES_KEY to CLASSIC)
            else mapOf(RULES_KEY to 0, LEVEL_KEY to modernLevel.coerceIn(0, 2))
    }

    fun dialog(
        activity: Activity,
        initial: Choice,
        selected: (Choice, startTutorial: Boolean) -> Unit,
        declined: () -> Unit = {},
        closed: () -> Unit = {},
    ): Dialog {
        lateinit var page: GridWelcome
        val dialog = object : Dialog(activity, android.R.style.Theme_Material_NoActionBar_Fullscreen) {
            @Deprecated("Android calls this when Back is routed to the dialog")
            override fun onBackPressed() {
                if (!page.back()) {
                    declined()
                    dismiss()
                }
            }

            override fun onStart() {
                super.onStart()
                window?.let {
                    WindowCompat.setDecorFitsSystemWindows(it, false)
                    it.setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
                }
                ViewCompat.requestApplyInsets(page)
            }
        }
        page = GridWelcome(activity, initial) { choice, launch ->
            selected(choice, launch)
            dialog.dismiss()
        }
        return dialog.apply {
            setTitle("First Drive")
            setContentView(page)
            setCanceledOnTouchOutside(false)
            setOnDismissListener { closed() }
        }
    }

    private enum class Stage { WELCOME, RULES, CONTROLS, PRACTICE }

    private class GridWelcome(
        context: Context,
        initial: Choice,
        private val submit: (Choice, Boolean) -> Unit,
    ) : FrameLayout(context) {
        private val kit = UiKit.get(context)
        private fun dp(value: Int) = kit.dp(value.toFloat()).toInt()
        private var stage = Stage.WELCOME
        private var rules = initial.rules.coerceIn(0, CLASSIC)
        private var level = initial.modernLevel.coerceIn(0, 2)
        private var controls = initial.controls.coerceIn(0, TourSettings.DRIFT_TILT)
        private var submitted = false
        private var wide = false
        private val body = BoundedColumn(context)
        private val welcome = BoundedColumn(context)
        private val footer = BoundedColumn(context).apply { orientation = LinearLayout.HORIZONTAL }
        private val scroll = ScrollView(context).apply {
            tag = "onboarding-scroll"
            isFillViewport = true
            clipToPadding = false
        }
        private val modernTiles = mutableListOf<AngledButtonView>()
        private val difficultyTiles = mutableListOf<AngledButtonView>()
        private var difficultyPanel: LinearLayout? = null

        /** Limit line length on wide displays without relying on orientation-specific snapshots. */
        private inner class BoundedColumn(context: Context) : LinearLayout(context) {
            init { orientation = VERTICAL }
            override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
                val width = minOf(MeasureSpec.getSize(widthMeasureSpec), dp(646))
                super.onMeasure(MeasureSpec.makeMeasureSpec(width, MeasureSpec.EXACTLY), heightMeasureSpec)
            }
        }

        init {
            tag = "onboarding-root"
            setBackgroundColor(Brand.NAVY)
            addView(object : View(context) {
                override fun onDraw(canvas: Canvas) {
                    Brand.menuFallback(canvas, width, height)
                    if (height > dp(30)) Brand.checkerBand(canvas, height - dp(24).toFloat(), dp(18).toFloat(), width)
                }
            }, LayoutParams(-1, -1))
            val layout = LinearLayout(context).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(dp(14), dp(8), dp(14), dp(28))
                val content = FrameLayout(context).apply {
                    addView(body, FrameLayout.LayoutParams(-1, -2, Gravity.TOP or Gravity.CENTER_HORIZONTAL))
                    addView(welcome, FrameLayout.LayoutParams(-1, -2, Gravity.CENTER))
                }
                scroll.addView(content, FrameLayout.LayoutParams(-1, -2))
                addView(scroll, LinearLayout.LayoutParams(-1, 0, 1f))
                addView(FrameLayout(context).apply {
                    setPadding(0, dp(7), 0, 0)
                    addView(footer, FrameLayout.LayoutParams(-1, -2, Gravity.CENTER_HORIZONTAL))
                }, LinearLayout.LayoutParams(-1, -2))
            }
            addView(layout, LayoutParams(-1, -1))
            ViewCompat.setOnApplyWindowInsetsListener(layout) { view, insets ->
                val safe = insets.getInsets(WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout())
                view.setPadding(dp(14) + safe.left, dp(8) + safe.top, dp(14) + safe.right, dp(28) + safe.bottom)
                insets
            }
            render()
        }

        override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
            val measuredWide = MeasureSpec.getSize(widthMeasureSpec) > MeasureSpec.getSize(heightMeasureSpec)
            if (wide != measuredWide) {
                wide = measuredWide
                render()
            }
            super.onMeasure(widthMeasureSpec, heightMeasureSpec)
        }

        private fun text(words: String, size: Float, display: Boolean = false, gold: Boolean = false) =
            TextView(context).apply {
                text = words
                textSize = size
                typeface = if (display) kit.display else kit.text
                setTextColor(if (gold) Brand.GOLD else Color.WHITE)
                gravity = Gravity.START
            }

        private fun LinearLayout.line(view: View, top: Int = 0) {
            addView(view, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(top) })
        }

        private fun LinearLayout.button(
            title: String, tag: String, style: UiKit.Style,
            minimum: Int = 54, subtitle: String? = null, onTap: () -> Unit,
        ): AngledButtonView = AngledButtonView(context, title, style).also { button ->
            button.tag = tag
            button.sub = subtitle
            button.contentDescription = if (subtitle == null) title else "$title, $subtitle"
            button.setOnClickListener { onTap() }
            addView(button, LinearLayout.LayoutParams(0, dp(minimum), 1f).apply {
                if (childCount > 0) marginStart = dp(6)
            })
        }

        private fun header(heading: String, description: String) {
            val compact = wide && stage in setOf(Stage.RULES, Stage.CONTROLS)
            val label = text(heading, if (compact) 30f else 38f, display = true).apply {
                tag = "onboarding-heading"
                ViewCompat.setAccessibilityHeading(this, true)
            }
            val top = LinearLayout(context).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                if (stage != Stage.WELCOME) {
                    addView(AngledButtonView(context, "BACK", UiKit.Style.GLASS).apply {
                        tag = "onboarding-back"
                        setOnClickListener { back() }
                    }, LinearLayout.LayoutParams(dp(86), dp(48)))
                }
                if (compact) addView(label, LinearLayout.LayoutParams(0, -2, 1f).apply {
                    marginStart = dp(10)
                })
                addView(text("%02d / 04".format(stage.ordinal + 1), 15f, display = true, gold = true).apply {
                    gravity = Gravity.END or Gravity.CENTER_VERTICAL
                }, LinearLayout.LayoutParams(if (compact) dp(54) else 0, dp(48), if (compact) 0f else 1f))
            }
            body.line(top)
            if (!compact) body.line(label)
            body.line(text(description, 17f), top = 3)
            ViewCompat.setAccessibilityPaneTitle(this, heading)
        }

        private fun render() {
            body.removeAllViews()
            footer.removeAllViews()
            welcome.removeAllViews()
            welcome.visibility = if (stage == Stage.WELCOME) View.VISIBLE else View.GONE
            modernTiles.clear()
            difficultyTiles.clear()
            difficultyPanel = null
            when (stage) {
                Stage.WELCOME -> {
                    body.line(text("01 / 03", 15f, display = true, gold = true).apply {
                        gravity = Gravity.END or Gravity.CENTER_VERTICAL
                        minHeight = dp(48)
                    })
                    welcome.addView(object : View(context) {
                        init {
                            tag = "onboarding-wordmark"
                            contentDescription = "Spaghetti Kart Tour"
                        }
                        override fun onDraw(canvas: Canvas) {
                            val w = minOf(width * 0.82f, dp(420).toFloat(), height / Brand.wordmarkHeight(1f))
                            Brand.wordmark(resources, canvas, width / 2f, (height - Brand.wordmarkHeight(w)) / 2f, w)
                        }
                    }, LinearLayout.LayoutParams(-1, dp(104)))
                    welcome.line(text("WELCOME", 26f, display = true).apply {
                        tag = "onboarding-heading"
                        gravity = Gravity.CENTER
                        ViewCompat.setAccessibilityHeading(this, true)
                    }, top = 4)
                    ViewCompat.setAccessibilityPaneTitle(this, "Welcome")
                    footer.button("CONTINUE", "welcome-continue", UiKit.Style.PRIMARY) { go(Stage.RULES) }
                }
                Stage.RULES -> {
                    header("RACE STYLE", "Choose the rules for Grand Prix.")
                    val styles = LinearLayout(context).apply {
                        modernTiles.add(button("MODERN", "race-style-0", UiKit.Style.GLASS, if (wide) 60 else 79, "Choose rival difficulty") {
                            rules = 0; updateChoices()
                        })
                        modernTiles.add(button("CLASSIC", "race-style-1", UiKit.Style.GLASS, if (wide) 60 else 79, "Original N64 rules") {
                            rules = CLASSIC; updateChoices()
                        })
                    }
                    body.line(styles, top = if (wide) 6 else 12)
                    val options = LinearLayout(context).apply {
                        tag = "cpu-difficulty"
                        orientation = LinearLayout.VERTICAL
                        line(text("RIVAL DIFFICULTY", 17f, display = true, gold = true))
                        line(LinearLayout(context).apply {
                            listOf("EASY", "STANDARD", "HARD").forEachIndexed { index, title ->
                                difficultyTiles.add(button(title, "cpu-difficulty-$index", UiKit.Style.GLASS) {
                                    level = index; updateChoices()
                                })
                            }
                        }, top = 4)
                    }
                    body.line(options, top = if (wide) 5 else 9)
                    difficultyPanel = options
                    footer.button("CONTINUE", "rules-continue", UiKit.Style.PRIMARY) { go(Stage.CONTROLS) }
                    updateChoices()
                }
                Stage.CONTROLS -> {
                    header("CONTROLS", "Choose how you steer.")
                    val classic = TourSettings.DRIFT_CLASSIC
                    val steering = TourSettings.DRIFT_TOUR_STEERING
                    val drifting = TourSettings.DRIFT_TOUR
                    val tilt = TourSettings.DRIFT_TILT
                    val options = listOf(classic to "SIGNATURE", steering to "TOUR", tilt to "TILT")
                    val tiles = mutableListOf<Pair<Int, AngledButtonView>>()
                    val subTiles = mutableListOf<Pair<Int, AngledButtonView>>()
                    val subPanel = LinearLayout(context).apply {
                        orientation = LinearLayout.VERTICAL
                        tag = "control-tour-options"
                    }
                    val demo = ControlPreviewView(context, controls)
                    fun highlightControl() {
                        val tourInspired = controls == steering || controls == drifting
                        val mainChoice = if (tourInspired) steering else controls
                        fun highlight(entries: List<Pair<Int, AngledButtonView>>, selected: Int) {
                            entries.forEach { (id, tile) ->
                                tile.isSelected = id == selected
                                tile.style = if (tile.isSelected) UiKit.Style.SELECTED else UiKit.Style.GLASS
                                tile.invalidate()
                            }
                        }
                        highlight(tiles, mainChoice)
                        highlight(subTiles, controls)
                        subPanel.visibility = if (tourInspired) View.VISIBLE else View.GONE
                        demo.style = controls
                    }
                    body.line(LinearLayout(context).apply {
                        options.forEach { (id, title) ->
                            tiles.add(id to button(title, "control-style-$id", UiKit.Style.GLASS) {
                                if (id != steering || controls != drifting) controls = id
                                highlightControl()
                            })
                        }
                    }, top = 8)
                    subPanel.line(text("ROAD SWIPE", 17f, display = true, gold = true))
                    subPanel.line(LinearLayout(context).apply {
                        listOf(steering to "STEERING", drifting to "DRIFTING").forEach { (id, title) ->
                            subTiles.add(id to button(title, "control-focus-$id", UiKit.Style.GLASS) {
                                controls = id
                                highlightControl()
                            })
                        }
                    }, top = 4)
                    body.line(subPanel, top = 8)
                    body.addView(demo, LinearLayout.LayoutParams(-1, dp(if (wide) 90 else 116)).apply {
                        topMargin = dp(10)
                    })
                    highlightControl()
                    footer.button("CONTINUE", "controls-continue", UiKit.Style.PRIMARY) { go(Stage.PRACTICE) }
                }
                Stage.PRACTICE -> {
                    header("PRACTICE DRIVE", "Practice runs don’t count toward records.")
                    body.line(text("STEER   •   DRIFT   •   USE ITEMS", 20f, display = true, gold = true), top = 14)
                    body.line(text("Learn to boost at the start, brake and reverse. You can practice later from Game Select.", 16f), top = 6)
                    footer.button("SKIP TUTORIAL", "practice-skip", UiKit.Style.GLASS) { finish(false) }
                    footer.button("START PRACTICE", "practice-start", UiKit.Style.PRIMARY) { finish(true) }
                }
            }
            scroll.scrollTo(0, 0)
        }

        private fun updateChoices() {
            fun select(tiles: List<AngledButtonView>, chosen: Int) {
                tiles.forEachIndexed { index, tile ->
                    tile.isSelected = index == chosen
                    tile.style = if (tile.isSelected) UiKit.Style.SELECTED else UiKit.Style.GLASS
                    tile.invalidate()
                }
            }
            select(modernTiles, rules)
            select(difficultyTiles, level)
            difficultyPanel?.visibility = if (rules == CLASSIC) View.GONE else View.VISIBLE
        }

        private fun go(next: Stage) {
            stage = next
            render()
        }

        fun back(): Boolean = when (stage) {
            Stage.WELCOME -> false
            Stage.RULES -> { go(Stage.WELCOME); true }
            Stage.CONTROLS -> { go(Stage.RULES); true }
            Stage.PRACTICE -> { go(Stage.CONTROLS); true }
        }

        private fun finish(start: Boolean) {
            if (submitted) return
            submitted = true
            submit(Choice(rules, level, controls), start)
        }
    }
}
