package com.izzy.kart

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Rect
import android.view.View
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import com.izzy.kart.TourState.Companion as S

/**
 * The Pixel regression: with no captured scene, the menus showed the engine's
 * stock GAME SELECT / PLAYER SELECT / MAP SELECT through the brand background.
 * Every menu screen must be fully opaque on every draw, not just the first.
 */
@RunWith(AndroidJUnit4::class)
class MenuFallbackTest {
    private val host = object : TourUi.Host {
        override fun goal(kind: Int, value: Int, confirm: Boolean) {}
        override fun choosePause(option: Int) {}
        override fun names(kind: Int) = emptyArray<String>()
        override fun openSettings() {}
        override fun manualDrift(held: Boolean) {}
        override fun swipeDrift() {}
        override fun safeArea(top: Int, bottom: Int, left: Int, right: Int, width: Int, height: Int, rowY: Float) {}
        override val driftButton = true
        override val driftSwipe = true
    }

    private fun state(vararg slots: Pair<Int, Int>) =
        TourState(IntArray(TourState.SLOT_COUNT).apply { slots.forEach { (k, v) -> this[k] = v } })

    /** Smallest alpha over a grid of samples (255 = nothing underneath can show). */
    private fun minAlpha(bitmap: Bitmap): Int {
        var min = 255
        val step = 37
        var y = 0
        while (y < bitmap.height) {
            var x = 0
            while (x < bitmap.width) { min = minOf(min, bitmap.getPixel(x, y) ushr 24); x += step }
            y += step
        }
        return min
    }

    @Test fun brandFallbackIsOpaqueOnEveryDraw() {
        val bitmap = Bitmap.createBitmap(540, 1200, Bitmap.Config.ARGB_8888)
        repeat(3) {
            bitmap.eraseColor(0)
            Brand.menuFallback(Canvas(bitmap), bitmap.width, bitmap.height)
            assertEquals("draw ${it + 1}", 255, minAlpha(bitmap))
        }
        bitmap.recycle()
    }

    @Test fun menuScreensNeverLetTheGameShowThrough() {
        InstrumentationRegistry.getInstrumentation().runOnMainSync {
            val context = InstrumentationRegistry.getInstrumentation().targetContext
            val screens = listOf(
                state(TourState.SCREEN to S.TITLE),
                state(TourState.SCREEN to S.MODE_MENU, TourState.MODE_COUNT to 2,
                    TourState.MODE_ID0 to S.GRAND_PRIX, (TourState.MODE_ID0 + 1) to S.TIME_TRIALS),
                state(TourState.SCREEN to S.DRIVER, TourState.STEP to S.DRIVER_GRID, TourState.GRID_CURSOR to 1),
                state(TourState.SCREEN to S.COURSE_MENU, TourState.MODE to S.GRAND_PRIX, TourState.CUP_COUNT to 4))
            for ((width, height) in listOf(540 to 1200, 1200 to 540)) {
                val view = ClassicMenuView(context, host)
                view.measure(View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY),
                    View.MeasureSpec.makeMeasureSpec(height, View.MeasureSpec.EXACTLY))
                view.layout(0, 0, width, height)
                val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
                // Go through the screens twice in a row: the bug only showed from the second draw.
                repeat(2) { pass ->
                    screens.forEach { s ->
                        view.show(s, arrayOf("Mushroom Cup", "Flower Cup", "Star Cup", "Special Cup"),
                            arrayOf("Luigi Raceway", "Moo Moo Farm", "Koopa Troopa Beach", "Kalimari Desert"), Rect())
                        bitmap.eraseColor(0)
                        view.draw(Canvas(bitmap))
                        assertEquals("screen ${s.screen}, ${width}x$height, pass ${pass + 1}", 255, minAlpha(bitmap))
                    }
                }
                bitmap.recycle()
            }
        }
    }

    /**
     * Offline from the first launch: no cache, no capture, no network. With
     * an older build's still caches on disk (scenes, scenes2..scenes4), the
     * title and cup previews draw the app's own art, never those files, and
     * the files are left exactly as they are.
     */
    @Test fun builtInArtShowsWithoutAnyCacheAndOldCachesAreLeftAlone() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val made = mutableListOf<File>()
        val createdDirs = mutableListOf<File>()
        fun stale(dir: String, name: String): File {
            val d = File(context.filesDir, dir)
            if (!d.exists()) { d.mkdirs(); createdDirs += d }
            val f = File(d, name)
            if (f.exists()) return f // not ours: never touched
            val b = Bitmap.createBitmap(1440, 648, Bitmap.Config.ARGB_8888).apply { eraseColor(android.graphics.Color.MAGENTA) }
            java.io.FileOutputStream(f).use { b.compress(Bitmap.CompressFormat.PNG, 100, it) }
            made += f
            return f
        }
        try {
            assertNull("no title picture chosen here", TitleArt.load(context))
            val before = listOf(stale("scenes3", "luigiraceway_l.webp"), stale("scenes4", "bowserscastle_l.webp"))
                .associateWith { it.readBytes().contentHashCode() }
            InstrumentationRegistry.getInstrumentation().runOnMainSync {
                for ((width, height) in listOf(540 to 1200, 1200 to 540)) {
                    val view = ClassicMenuView(context, host)
                    view.measure(View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY),
                        View.MeasureSpec.makeMeasureSpec(height, View.MeasureSpec.EXACTLY))
                    view.layout(0, 0, width, height)
                    val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
                    view.show(state(TourState.SCREEN to S.TITLE), emptyArray(), emptyArray(), Rect())
                    view.draw(Canvas(bitmap))
                    assertTrue("the packaged racing photograph", view.shownTitlePicture)
                    assertTrue("full-bleed photograph", view.shownCoverPlan!!.dst.contentEquals(
                        floatArrayOf(0f, 0f, width.toFloat(), height.toFloat())))
                    for ((cup, tracks) in listOf(0 to arrayOf("Luigi Raceway", "Moo Moo Farm", "Koopa Troopa Beach",
                            "Kalimari Desert"), 3 to arrayOf("D.K.'s Jungle Parkway", "Yoshi Valley", "Banshee Boardwalk",
                            "Rainbow Road"))) {
                        view.show(state(TourState.SCREEN to S.COURSE_MENU, TourState.MODE to S.GRAND_PRIX,
                            TourState.CUP_COUNT to 4, TourState.CUP to cup, TourState.COURSE_COUNT to 4),
                            arrayOf("Mushroom Cup", "Flower Cup", "Star Cup", "Special Cup"), tracks, Rect())
                        view.draw(Canvas(bitmap))
                        assertEquals("the selected cup's first course card", tracks.first(), view.shownPreview)
                        // No stale magenta still anywhere on screen.
                        var magenta = 0
                        for (y in 0 until height step 11) for (x in 0 until width step 11) {
                            if (bitmap.getPixel(x, y) == android.graphics.Color.MAGENTA) magenta++
                        }
                        assertEquals("cup $cup, ${width}x$height", 0, magenta)
                    }
                    bitmap.recycle()
                }
            }
            before.forEach { (f, hash) -> assertEquals("${f.path} untouched", hash, f.readBytes().contentHashCode()) }
        } finally {
            made.forEach { it.delete() }
            createdDirs.forEach { it.delete() }
        }
    }
}
