package com.izzy.kart

import android.app.Dialog
import android.view.View
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.widget.TextView
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class VersionNoticeUiTest {
    private fun Dialog.node(tag: String) = requireNotNull(window!!.decorView.findViewWithTag<View>(tag))
    private fun Dialog.copy(tag: String) = (node(tag) as TextView).text.toString()

    @Test fun notesMatchTheBuildAndControlsArePreviewOnly() {
        var dismissals = 0
        ActivityScenario.launch(LauncherActivity::class.java).use { scenario ->
            scenario.onActivity { activity ->
                val installed = requireNotNull(VersionNotice.installed(activity))
                assertEquals(BuildConfig.VERSION_CODE.toLong(), installed.code)
                val saved = TourSettings(activity).driftStyle
                val notice = VersionNotice(1206L, BuildConfig.VERSION_NAME, true).dialog(activity) { dismissals++ }
                notice.show()
                val overlay = notice.node("update-overlay")
                val card = notice.node("update-card")
                val actionsDone = notice.node("update-try")
                val density = activity.resources.displayMetrics.density
                for ((w, h) in listOf(390 to 820, 900 to 380, 740 to 300)) {
                    val width = (w * density).toInt()
                    val height = (h * density).toInt()
                    overlay.measure(View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY),
                        View.MeasureSpec.makeMeasureSpec(height, View.MeasureSpec.EXACTLY))
                    overlay.layout(0, 0, width, height)
                    assertTrue("notes fit in a card, not a full page", card.width < width && card.height < height)
                    assertTrue("the bottom action is inside the card", actionsDone.height > 0 &&
                        actionsDone.bottom + (actionsDone.parent as View).top <= card.height)
                    val pixels = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
                    overlay.draw(Canvas(pixels))
                    val corner = pixels.getPixel(1, 1)
                    assertTrue("the menu shows through the dimmer", Color.alpha(corner) in 1..254)
                    pixels.recycle()
                }
                assertTrue(notice.copy("update-build").contains("Build 1206"))
                assertTrue(notice.copy("update-notes").contains("Signature") &&
                    notice.copy("update-notes").contains("Tilt"))
                assertFalse(notice.copy("update-notes").contains("@controls"))
                notice.node("update-try").performClick()
                notice.node("update-style-2").performClick()
                notice.node("update-focus-1").performClick()
                assertEquals(1, (notice.node("control-demo") as ControlPreviewView).style)
                notice.node("update-style-3").performClick()
                assertEquals(3, (notice.node("control-demo") as ControlPreviewView).style)
                assertEquals(saved, TourSettings(activity).driftStyle)
                notice.node("update-back").performClick()
                assertTrue(notice.copy("update-build").contains("Build 1206"))
                notice.node("update-skip").performClick()
            }
            InstrumentationRegistry.getInstrumentation().waitForIdleSync()
            assertEquals(1, dismissals)
        }
    }

    @Test fun unlistedBuildDoesNotShowAnotherVersionsNotes() {
        ActivityScenario.launch(LauncherActivity::class.java).use { scenario ->
            scenario.onActivity { activity ->
                val notice = VersionNotice(999999L, "", true).dialog(activity) {}
                notice.show()
                assertTrue(notice.copy("update-build").contains("Build 999999"))
                assertFalse(notice.copy("update-notes").contains("Signature"))
                assertNull(notice.window!!.decorView.findViewWithTag<View>("update-try"))
                notice.node("update-done").performClick()
            }
        }
    }
}
