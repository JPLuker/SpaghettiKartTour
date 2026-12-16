package com.izzy.kart

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.view.MotionEvent
import android.view.View
import android.widget.TextView
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.izzy.kart.TourState.Companion as S
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class VersionNoticeUiTest {
    private fun View.node(tag: String) = requireNotNull(findViewWithTag<View>(tag))
    private fun View.copy(tag: String) = (node(tag) as TextView).text.toString()
    private var presses = 0
    private fun menu(context: Context): TourUi {
        val host = object : TourUi.Host {
            override fun goal(kind: Int, value: Int, confirm: Boolean) { presses++ }
            override fun choosePause(option: Int) {}
            override fun names(kind: Int) = emptyArray<String>()
            override fun openSettings() { presses++ }
            override fun manualDrift(held: Boolean) {}
            override fun swipeDrift() {}
            override fun safeArea(top: Int, bottom: Int, left: Int, right: Int, width: Int, height: Int, rowY: Float) {}
            override val driftButton = true
            override val driftSwipe = true
        }
        return TourUi(context, host).apply {
            attach(GestureSurface(context, TourGesture(), { false }, {}, {}))
            update(TourState(IntArray(TourState.SLOT_COUNT).apply { this[TourState.SCREEN] = S.MODE_MENU }), false)
        }
    }

    private fun View.layoutAndDraw(w: Int, h: Int): Bitmap {
        measure(View.MeasureSpec.makeMeasureSpec(w, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(h, View.MeasureSpec.EXACTLY))
        layout(0, 0, w, h)
        return Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888).also { draw(Canvas(it)) }
    }

    @Test fun notesAreAnInWindowOverlayAndTheButtonsDoNotMoveOrReceiveTapsBehindIt() {
        var dismissals = 0
        ActivityScenario.launch(LauncherActivity::class.java).use { scenario ->
            scenario.onActivity { activity ->
                val installed = requireNotNull(VersionNotice.installed(activity))
                assertEquals(BuildConfig.VERSION_CODE.toLong(), installed.code)
                val saved = TourSettings(activity).driftStyle
                val ui = menu(activity)
                val menu = (0 until ui.root.childCount).map(ui.root::getChildAt).filterIsInstance<ClassicMenuView>().single()
                activity.setContentView(ui.root)
                val density = activity.resources.displayMetrics.density
                for ((w, h) in listOf(390 to 820, 900 to 380, 740 to 300)) {
                    val width = (w * density).toInt()
                    val height = (h * density).toInt()
                    val raw = ui.root.layoutAndDraw(width, height)
                    val corner = raw.getPixel(1, 1)
                    raw.recycle()
                    val before = menu.hitTargets()
                    val decor = activity.window.decorView
                    val token = menu.windowToken
                    ui.showVersionNotes(VersionNotice(1206L, BuildConfig.VERSION_NAME, true)) { dismissals++ }
                    val overlay = ui.root.node("update-overlay")
                    val card = overlay.node("update-card")
                    val pixels = ui.root.layoutAndDraw(width, height)
                    assertSame(decor, activity.window.decorView)
                    assertEquals(token, overlay.windowToken)
                    assertSame(ui.root, overlay.parent)
                    assertEquals("the actual menu targets stay put", before, menu.hitTargets())
                    assertTrue(card.width < width && card.height < height)
                    assertTrue("the dimmer is not an opaque page", pixels.getPixel(1, 1) != corner &&
                        pixels.getPixel(1, 1) != Color.BLACK)
                    pixels.recycle()
                    val action = overlay.node("update-try")
                    val footer = action.parent as View
                    val footerY = card.top + footer.top
                    assertTrue(action.height > 0 && action.bottom + footer.top <= card.height)
                    assertTrue(overlay.copy("update-build").contains("Build 1206"))
                    assertTrue(overlay.copy("update-notes").contains("Signature") && overlay.copy("update-notes").contains("Tilt"))
                    assertFalse(overlay.copy("update-notes").contains("@controls"))
                    presses = 0
                    // The gear is behind the dimmer, outside the card.
                    val gear = before[1]
                    for (eventType in listOf(MotionEvent.ACTION_DOWN, MotionEvent.ACTION_UP)) {
                        val event = MotionEvent.obtain(10L, 10L, eventType, gear.centerX(), gear.centerY(), 0)
                        ui.root.dispatchTouchEvent(event)
                        event.recycle()
                    }
                    assertEquals(0, presses)
                    action.performClick()
                    overlay.node("update-style-2").performClick()
                    overlay.node("update-focus-1").performClick()
                    assertEquals(1, (overlay.node("control-demo") as ControlPreviewView).style)
                    overlay.node("update-style-3").performClick()
                    ui.root.layoutAndDraw(width, height).recycle()
                    assertEquals("the action row stays anchored", footerY, card.top + (overlay.node("update-done").parent as View).top)
                    assertEquals(3, (overlay.node("control-demo") as ControlPreviewView).style)
                    assertEquals(saved, TourSettings(activity).driftStyle)
                    assertTrue(ui.versionNotesBack())
                    overlay.node("update-skip").performClick()
                    assertFalse(ui.versionNotesBack())
                    ui.root.layoutAndDraw(width, height).recycle()
                    assertEquals(before, menu.hitTargets())
                }
            }
            InstrumentationRegistry.getInstrumentation().waitForIdleSync()
            assertEquals(3, dismissals)
        }
    }

    @Test fun unlistedBuildDoesNotShowAnotherVersionsNotes() {
        ActivityScenario.launch(LauncherActivity::class.java).use { scenario ->
            scenario.onActivity { activity ->
                var closed = false
                val overlay = VersionNotice(999999L, "", true).overlay(activity) { closed = true }
                assertTrue(overlay.copy("update-build").contains("Build 999999"))
                assertFalse(overlay.copy("update-notes").contains("Signature"))
                assertNull(overlay.findViewWithTag<View>("update-try"))
                overlay.node("update-done").performClick()
                assertTrue(closed)
            }
        }
    }

    @Test fun launcherContainsTheAnimatedColdLaunchView() {
        ActivityScenario.launch(LauncherActivity::class.java).use { scenario ->
            scenario.onActivity { activity ->
                assertTrue(activity.findViewById<View>(android.R.id.content)
                    .findViewWithTag<View>("cold-launch-flag") is ColdLaunchView)
                var time = 0L
                val flag = ColdLaunchView(activity, now = { time }, motion = { true })
                val a = flag.layoutAndDraw(540, 1200)
                time = 3000L
                val b = flag.layoutAndDraw(540, 1200)
                assertFalse(a.sameAs(b))
                a.recycle()
                b.recycle()
            }
        }
    }
}
