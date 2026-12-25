package com.izzy.kart

import android.content.pm.ActivityInfo
import android.graphics.Color
import android.graphics.Rect
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Settings is readable at handset size (1105 playtest: small, low-contrast text on
 * dark cards). Opens the real screen over the launcher in portrait and landscape
 * and, for every section, checks every piece of text and every control:
 * text at least 14 sp, nothing cut short ("…") or running past the screen's edge,
 * text-to-background contrast of at least 4.5:1 (WCAG AA), touch targets of at
 * least 48 dp, no two controls overlapping, and the screen's own colours kept
 * (no automatic dark mode).
 */
@RunWith(AndroidJUnit4::class)
class SettingsScreenTest {
    @Test fun paletteContrast() {
        // Body text on the cards and the page reaches AAA (7:1); everything else AA.
        for (bg in listOf(SettingsScreen.CARD, SettingsScreen.BACKGROUND)) {
            for (fg in listOf(SettingsScreen.LABEL, SettingsScreen.HELP, SettingsScreen.HEADING,
                    SettingsScreen.VALUE, SettingsScreen.NOTE)) {
                assertTrue("contrast %06x on %06x = %.2f".format(fg and 0xffffff, bg and 0xffffff, contrast(fg, bg)),
                    contrast(fg, bg) >= 7.0)
            }
        }
        assertTrue(contrast(SettingsScreen.SELECTED_INK, SettingsScreen.SELECTED) >= 7.0)
        // The outline of an unpicked choice stands out from the card (non-text contrast, 3:1).
        assertTrue(contrast(SettingsScreen.OUTLINE, SettingsScreen.CARD) >= 3.0)
        assertTrue(contrast(SettingsScreen.SELECTED, SettingsScreen.CARD) >= 3.0)
    }

    @Test fun everySectionFitsAndReadsInBothOrientations() {
        ActivityScenario.launch(LauncherActivity::class.java).use { scenario ->
            var screen: SettingsScreen? = null
            scenario.onActivity { activity ->
                screen = SettingsScreen(activity, TourSettings(activity)).also { it.show() }
            }
            for ((label, orientation) in listOf("portrait" to ActivityInfo.SCREEN_ORIENTATION_PORTRAIT,
                    "landscape" to ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE)) {
                scenario.onActivity { it.requestedOrientation = orientation }
                android.os.SystemClock.sleep(2500)
                for (index in GameSettings.sections.indices) {
                    scenario.onActivity { screen!!.showSection(index) }
                    android.os.SystemClock.sleep(400)
                    scenario.onActivity { activity ->
                        val root = screen!!.root!!
                        val where = "$label, ${GameSettings.sections[index].title}"
                        assertEquals("$where: landscape is wider", orientation == ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE,
                            root.width > root.height)
                        if (android.os.Build.VERSION.SDK_INT >= 29) assertTrue("$where: own colours", !root.isForceDarkAllowed)
                        check(activity.resources.displayMetrics, root, where)
                    }
                }
            }
        }
    }

    @Test fun creditsTabReadsThroughTheLastNoticeInBothOrientations() {
        ActivityScenario.launch(LauncherActivity::class.java).use { scenario ->
            for (orientation in listOf(ActivityInfo.SCREEN_ORIENTATION_PORTRAIT, ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE)) {
                scenario.onActivity { it.requestedOrientation = orientation }
                androidx.test.platform.app.InstrumentationRegistry.getInstrumentation().waitForIdleSync()
                lateinit var screen: SettingsScreen
                lateinit var scroll: android.widget.ScrollView
                scenario.onActivity { activity ->
                    screen = SettingsScreen(activity, TourSettings(activity))
                    screen.show()
                    var tab: View? = null
                    walk(screen.root!!) { if (it.contentDescription == "Credits settings") tab = it }
                    assertTrue(tab!!.performClick())
                    val visible = mutableListOf<String>()
                    walk(screen.root!!) { view ->
                        if (view is android.widget.ScrollView) scroll = view
                        if (view is TextView) visible += view.text.toString()
                    }
                    val headings = listOf("Mario Kart 64 · 1996", "Barlow · 2017", "libultraship · 2023",
                        "Torch · 2024", "SpaghettiKart · June 2025", "SpaghettiKart Android · August 2025",
                        "Spaghetti Kart Tour · Public release undated", "License notices")
                    val positions = headings.map { visible.indexOf(it) }
                    assertTrue("Missing or misplaced heading: $positions", positions.first() >= 0 &&
                        positions.zipWithNext().all { (a, b) -> a < b })
                    val all = visible.joinToString("\n")
                    val roll = activity.assets.open("credits/mario-kart-64.txt").bufferedReader().use { it.readText() }
                    for (group in roll.trim().split("\n\n")) assertTrue(group, all.contains(group))
                    for (file in activity.assets.list("licenses").orEmpty()) {
                        val notice = activity.assets.open("licenses/$file").bufferedReader().use { it.readText() }
                        assertTrue("Missing notice $file", all.contains(notice.lineSequence().joinToString("\n") { it.trim() }.trimEnd()))
                    }
                }
                androidx.test.platform.app.InstrumentationRegistry.getInstrumentation().waitForIdleSync()
                scenario.onActivity { scroll.scrollTo(0, scroll.getChildAt(0).height) }
                scenario.onActivity {
                    assertTrue("Reached bottom of credits", scroll.scrollY > 0 && !scroll.canScrollVertically(1))
                    val done = mutableListOf<View>()
                    walk(screen.root!!) { if (it.contentDescription == "Done, close Settings") done += it }
                    assertTrue(done.single().performClick())
                }
            }
        }
    }

    private fun check(metrics: android.util.DisplayMetrics, root: View, where: String) {
        val rootBox = box(root)
        val left = rootBox.left + root.paddingLeft
        val right = rootBox.right - root.paddingRight
        val controls = mutableListOf<View>()
        var texts = 0
        walk(root) { v ->
            if (v is TextView && v.text.isNotEmpty()) {
                texts++
                val name = "$where: \"${v.text}\""
                val sp = v.textSize / metrics.scaledDensity
                assertTrue("$name is ${"%.1f".format(sp)} sp", sp >= 14f - 0.01f)
                val layout = v.layout
                assertTrue("$name has no layout", layout != null)
                for (line in 0 until layout.lineCount) {
                    assertEquals("$name is cut short", 0, layout.getEllipsisCount(line))
                    assertTrue("$name runs past its box",
                        layout.getLineMax(line) <= v.width - v.compoundPaddingLeft - v.compoundPaddingRight + 1)
                }
                val b = box(v)
                assertTrue("$name runs off the screen ($b, column $left..$right)", b.left >= left - 1 && b.right <= right + 1)
                val (bg, alpha) = backgroundOf(v)
                val ink = blend(v.currentTextColor, bg, alpha * Color.alpha(v.currentTextColor) / 255f)
                assertTrue("$name contrast ${"%.2f".format(contrast(ink, bg))}", contrast(ink, bg) >= 4.5)
            }
            if (v !== root && v.isClickable && v.hasOnClickListeners()) controls += v
        }
        assertTrue("$where shows text", texts > 0)
        val min = 48 * metrics.density - 1
        for (c in controls) {
            val b = box(c)
            assertTrue("$where: control ${describe(c)} is ${b.width()}x${b.height()} px", b.width() >= min && b.height() >= min)
            assertTrue("$where: control ${describe(c)} off the screen", b.left >= left - 1 && b.right <= right + 1)
        }
        for (i in controls.indices) for (j in i + 1 until controls.size) {
            val a = controls[i]
            val b = controls[j]
            if (contains(a, b) || contains(b, a)) continue
            val ra = box(a).apply { inset(1, 1) }
            val rb = box(b).apply { inset(1, 1) }
            assertTrue("$where: ${describe(a)} overlaps ${describe(b)}", !Rect.intersects(ra, rb))
        }
    }

    private fun describe(v: View) = (v as? TextView)?.text?.toString() ?: v.contentDescription?.toString() ?: v.javaClass.simpleName

    /** Visits [v] and everything shown inside it (a hidden view's children are skipped too). */
    private fun walk(v: View, visit: (View) -> Unit) {
        if (v.visibility != View.VISIBLE) return
        visit(v)
        if (v is ViewGroup) for (i in 0 until v.childCount) walk(v.getChildAt(i), visit)
    }

    private fun contains(parent: View, child: View): Boolean {
        var p = child.parent
        while (p is View) { if (p === parent) return true; p = p.parent }
        return false
    }

    private fun box(v: View): Rect {
        val at = IntArray(2)
        v.getLocationOnScreen(at)
        return Rect(at[0], at[1], at[0] + v.width, at[1] + v.height)
    }

    /** The colour a view's text sits on (its own fill or the nearest ancestor's), and the opacity on the way. */
    private fun backgroundOf(view: View): Pair<Int, Float> {
        var alpha = 1f
        var v: View? = view
        while (v != null) {
            alpha *= v.alpha
            fill(v)?.let { return it to alpha }
            v = v.parent as? View
        }
        return SettingsScreen.BACKGROUND to alpha
    }

    private fun fill(v: View): Int? {
        var d = v.background ?: return null
        if (d is RippleDrawable && d.numberOfLayers > 0) d = d.getDrawable(0)
        val color = when (d) {
            is GradientDrawable -> d.color?.defaultColor
            is ColorDrawable -> d.color
            else -> null
        } ?: return null
        return if (Color.alpha(color) < 0x80) null else color
    }

    private fun blend(fg: Int, bg: Int, alpha: Float): Int {
        fun mix(f: Int, b: Int) = (f * alpha + b * (1 - alpha)).toInt()
        return Color.rgb(mix(Color.red(fg), Color.red(bg)), mix(Color.green(fg), Color.green(bg)), mix(Color.blue(fg), Color.blue(bg)))
    }

    private fun contrast(a: Int, b: Int): Double {
        fun lum(c: Int): Double {
            fun ch(v: Int): Double = (v / 255.0).let { if (it <= 0.03928) it / 12.92 else Math.pow((it + 0.055) / 1.055, 2.4) }
            return 0.2126 * ch(Color.red(c)) + 0.7152 * ch(Color.green(c)) + 0.0722 * ch(Color.blue(c))
        }
        val (hi, lo) = listOf(lum(a), lum(b)).sortedDescending()
        return (hi + 0.05) / (lo + 0.05)
    }
}
