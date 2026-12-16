package com.izzy.kart

import android.app.Activity
import android.app.Dialog
import android.graphics.Canvas
import android.graphics.Color
import android.view.Gravity
import android.view.View
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import android.content.Context
import androidx.core.content.pm.PackageInfoCompat

/** Local, exact-build release notes. No network request or dependence on the tester feed. */
internal class VersionNotice(
    val code: Long,
    private val name: String,
    val updatedInstall: Boolean,
) {
    fun dialog(activity: Activity, closed: () -> Unit): Dialog {
        val raw = runCatching {
            activity.assets.open("release-notes/$code.txt").bufferedReader(Charsets.UTF_8).use { it.readText() }
        }.getOrDefault("")
        val notes = readNotes(raw)
        val controlsFeatured = raw.lineSequence().any { it.trim() == "@controls" }
        val build = if (name.isBlank()) "Build $code" else "Version $name · Build $code"
        val kit = UiKit.get(activity)
        fun dp(value: Int) = kit.dp(value.toFloat()).toInt()
        val root = FrameLayout(activity)
        val body = LinearLayout(activity).apply { orientation = LinearLayout.VERTICAL }
        val actions = LinearLayout(activity)
        val page = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(10), dp(16), dp(24))
        }
        val scroll = ScrollView(activity).apply {
            addView(body, FrameLayout.LayoutParams(-1, -2))
        }
        var showingControls = false
        lateinit var render: () -> Unit
        val dialog = object : Dialog(activity, android.R.style.Theme_Material_NoActionBar_Fullscreen) {
            @Deprecated("Android routes Back through the dialog")
            override fun onBackPressed() {
                if (showingControls) {
                    showingControls = false
                    render()
                } else dismiss()
            }

            override fun onStart() {
                super.onStart()
                window?.let {
                    WindowCompat.setDecorFitsSystemWindows(it, false)
                    it.setLayout(-1, -1)
                }
                ViewCompat.requestApplyInsets(page)
            }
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

        root.addView(object : View(activity) {
            override fun onDraw(canvas: Canvas) {
                Brand.menuFallback(canvas, width, height)
                if (height >= dp(28)) Brand.checkerBand(canvas, (height - dp(22)).toFloat(), dp(15).toFloat(), width)
            }
        }, FrameLayout.LayoutParams(-1, -1))
        root.addView(page, FrameLayout.LayoutParams(-1, -1, Gravity.CENTER))
        page.addView(scroll, LinearLayout.LayoutParams(-1, 0, 1f))
        page.addView(actions, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(6) })
        ViewCompat.setOnApplyWindowInsetsListener(page) { view, insets ->
            val safe = insets.getInsets(WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout())
            val side = maxOf(0, (root.width - dp(710)) / 2)
            view.setPadding(dp(16) + safe.left + side, dp(10) + safe.top,
                dp(16) + safe.right + side, dp(24) + safe.bottom)
            insets
        }
        root.addOnLayoutChangeListener { _, left, _, right, _, oldLeft, _, oldRight, _ ->
            if (right - left != oldRight - oldLeft) ViewCompat.requestApplyInsets(page)
        }
        render = {
            body.removeAllViews()
            actions.removeAllViews()
            body.addView(label(build, 16f, gold = true).apply { tag = "update-build" })
            val title = if (showingControls) "TRY THE CONTROLS" else "WHAT’S NEW"
            body.addView(label(title, 36f, heading = true).apply {
                tag = "update-heading"
                ViewCompat.setAccessibilityHeading(this, true)
            })
            ViewCompat.setAccessibilityPaneTitle(root, title)
            if (showingControls) {
                body.addView(label("Pick a preview. Your settings won’t change.", 16f))
                val steering = TourSettings.DRIFT_TOUR_STEERING
                val drifting = TourSettings.DRIFT_TOUR
                var selected = TourSettings(activity).driftStyle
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
                button(actions, "DONE", "update-done", UiKit.Style.PRIMARY) { dialog.dismiss() }
            } else {
                body.addView(label(if (notes.isEmpty()) "You’re running the new build."
                    else notes.joinToString("\n\n") { "• $it" }, 18f).apply { tag = "update-notes" })
                if (controlsFeatured) {
                    button(actions, "SKIP", "update-skip", UiKit.Style.GLASS) { dialog.dismiss() }
                    button(actions, "TRY CONTROLS", "update-try", UiKit.Style.PRIMARY) { showingControls = true; render() }
                } else button(actions, "DONE", "update-done", UiKit.Style.PRIMARY) { dialog.dismiss() }
            }
            scroll.scrollTo(0, 0)
        }
        render()
        return dialog.apply {
            setTitle("What's New")
            setContentView(root)
            setCanceledOnTouchOutside(false)
            setOnDismissListener { closed() }
        }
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
