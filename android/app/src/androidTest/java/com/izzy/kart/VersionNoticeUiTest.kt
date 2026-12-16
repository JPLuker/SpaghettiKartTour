package com.izzy.kart

import android.app.Dialog
import android.view.View
import android.view.ViewGroup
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
                assertEquals(ViewGroup.LayoutParams.MATCH_PARENT, notice.window!!.attributes.width)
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
