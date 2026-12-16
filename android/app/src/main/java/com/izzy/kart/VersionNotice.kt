package com.izzy.kart

import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.View
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.core.view.ViewCompat
import android.content.Context
import androidx.core.content.pm.PackageInfoCompat

/** Local, exact-build release notes. No network request or dependence on the tester feed. */
internal class VersionNotice(
    val code: Long,
    private val name: String,
    val updatedInstall: Boolean,
) {
    internal class Overlay(context: Context) : FrameLayout(context) {
        internal var backAction: () -> Unit = {}
        fun back() = backAction()
    }

    fun overlay(activity: Context, style: Int = TourSettings.DRIFT_CLASSIC, closed: () -> Unit): Overlay {
        val raw = runCatching {
            activity.assets.open("release-notes/$code.txt").bufferedReader(Charsets.UTF_8).use { it.readText() }
        }.getOrDefault("")
        val notes = readNotes(raw)
        val controlsFeatured = raw.lineSequence().any { it.trim() == "@controls" }
        val build = if (name.isBlank()) "Build $code" else "Version $name · Build $code"
        val kit = UiKit.get(activity)
        fun dp(value: Int) = kit.dp(value.toFloat()).toInt()
        val root = Overlay(activity).apply {
            tag = "update-overlay"
            isClickable = true
            isFocusableInTouchMode = true
            setBackgroundColor(0x73071123)
        }
        val body = LinearLayout(activity).apply { orientation = LinearLayout.VERTICAL }
        val actions = LinearLayout(activity)
        val page = object : LinearLayout(activity) {
            override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
                val width = minOf(MeasureSpec.getSize(widthMeasureSpec), dp(540))
                val height = minOf(dp(380), (MeasureSpec.getSize(heightMeasureSpec) * .88f).toInt())
                super.onMeasure(MeasureSpec.makeMeasureSpec(width, MeasureSpec.EXACTLY),
                    MeasureSpec.makeMeasureSpec(height, MeasureSpec.EXACTLY))
            }
        }.apply {
            tag = "update-card"
            orientation = LinearLayout.VERTICAL
            setPadding(dp(18), dp(12), dp(18), dp(14))
            background = GradientDrawable(
                GradientDrawable.Orientation.TL_BR, intArrayOf(0xff18345c.toInt(), Brand.NAVY)
            ).apply {
                cornerRadius = dp(15).toFloat()
                setStroke(dp(1), 0xff6b86ad.toInt())
            }
        }
        val scroll = ScrollView(activity).apply {
            addView(body, FrameLayout.LayoutParams(-1, -2))
        }
        var showingControls = false
        lateinit var render: () -> Unit
        root.backAction = {
            if (showingControls) {
                showingControls = false
                render()
            } else closed()
        }

        fun label(copy: String, size: Float, heading: Boolean = false, gold: Boolean = false) =
            TextView(activity).apply {
                text = copy
                textSize = size
                typeface = if (heading) kit.display else kit.text
                setTextColor(if (gold) Brand.GOLD else Color.WHITE)
                setPadding(0, dp(3), 0, dp(3))
            }

        fun button(row: LinearLayout, name: String, id: String, style: UiKit.Style, tap: () -> Unit) =
            AngledButtonView(activity, name, style).also {
                it.tag = id
                it.setOnClickListener { tap() }
                row.addView(it, LinearLayout.LayoutParams(0, dp(52), 1f).apply {
                    if (row.childCount > 0) marginStart = dp(6)
                })
            }

        root.addView(page, FrameLayout.LayoutParams(-1, -2, Gravity.CENTER))
        page.addView(scroll, LinearLayout.LayoutParams(-1, 0, 1f))
        page.addView(actions, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(6) })
        root.setPadding(dp(20), dp(12), dp(20), dp(12))
        render = {
            body.removeAllViews()
            actions.removeAllViews()
            body.addView(label(build, 13f, gold = true).apply { tag = "update-build" })
            val title = if (showingControls) "TRY THE CONTROLS" else "WHAT’S NEW"
            body.addView(label(title, 30f, heading = true).apply {
                tag = "update-heading"
                ViewCompat.setAccessibilityHeading(this, true)
            })
            ViewCompat.setAccessibilityPaneTitle(root, title)
            if (showingControls) {
                body.addView(label("Pick a preview. Your settings won’t change.", 16f))
                val steering = TourSettings.DRIFT_TOUR_STEERING
                val drifting = TourSettings.DRIFT_TOUR
                var selected = style
                val demo = ControlPreviewView(activity, selected)
                val row = LinearLayout(activity)
                val subRow = LinearLayout(activity)
                val main = mutableListOf<Pair<Int, AngledButtonView>>()
                val sub = mutableListOf<Pair<Int, AngledButtonView>>()
                fun refreshPreview() {
                    val tour = selected == steering || selected == drifting
                    for ((id, tile) in main + sub) {
                        tile.isSelected = id == selected || main.any { it.second === tile } && id == steering && tour
                        tile.style = if (tile.isSelected) UiKit.Style.SELECTED else UiKit.Style.GLASS
                        tile.invalidate()
                    }
                    subRow.visibility = if (tour) View.VISIBLE else View.GONE
                    demo.style = selected
                }
                fun addChoices(target: LinearLayout, entries: List<Pair<Int, String>>,
                    tiles: MutableList<Pair<Int, AngledButtonView>>, kind: String) {
                    entries.forEach { (id, name) ->
                        tiles.add(id to button(target, name, "update-$kind-$id", UiKit.Style.GLASS) {
                            if (kind != "style" || id != steering || selected != drifting) selected = id
                            refreshPreview()
                        })
                    }
                    body.addView(target, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(6) })
                }
                addChoices(row, listOf(TourSettings.DRIFT_CLASSIC to "SIGNATURE", steering to "TOUR",
                    TourSettings.DRIFT_TILT to "TILT"), main, "style")
                addChoices(subRow, listOf(steering to "STEERING", drifting to "DRIFTING"), sub, "focus")
                body.addView(demo, LinearLayout.LayoutParams(-1, dp(126)).apply { topMargin = dp(8) })
                refreshPreview()
                button(actions, "BACK", "update-back", UiKit.Style.GLASS) { showingControls = false; render() }
                button(actions, "DONE", "update-done", UiKit.Style.PRIMARY) { closed() }
            } else {
                body.addView(label(if (notes.isEmpty()) "You’re running the new build."
                    else notes.joinToString("\n\n") { "• $it" }, 16f).apply { tag = "update-notes" })
                if (controlsFeatured) {
                    button(actions, "SKIP", "update-skip", UiKit.Style.GLASS) { closed() }
                    button(actions, "TRY CONTROLS", "update-try", UiKit.Style.PRIMARY) { showingControls = true; render() }
                } else button(actions, "DONE", "update-done", UiKit.Style.PRIMARY) { closed() }
            }
            scroll.scrollTo(0, 0)
        }
        render()
        return root
    }

    companion object {
        @Suppress("DEPRECATION")
        fun installed(context: Context): VersionNotice? = runCatching {
            val info = context.packageManager.getPackageInfo(context.packageName, 0)
            val version = PackageInfoCompat.getLongVersionCode(info)
            VersionNotice(version, info.versionName.orEmpty(), info.lastUpdateTime > info.firstInstallTime)
        }.getOrNull()

        /** One line per bullet, with blank lines ignored. */
        internal fun readNotes(raw: String): List<String> =
            raw.lineSequence().map { it.trim() }.filter { it.isNotEmpty() && it != "@controls" }.toList()
    }
}
