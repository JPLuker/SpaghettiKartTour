package com.izzy.kart

import android.os.SystemClock
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/**
 * The one case where course art can't carry on by itself: the player left
 * during the first moments of extraction, before the game screen took setup
 * over, so there is no game screen and Android won't let the app open one
 * from the background. Setup's job then ends its art step saying so, uses
 * up no try, and leaves the art to be made the next time the game opens
 * (CourseArt.needed). Without game data the game itself can't run here, so
 * the resume is checked up to the point the game screen takes over.
 */
@RunWith(AndroidJUnit4::class)
class SetupDeferralTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext

    @Test fun artWithNoGameScreenIsDeferredToTheNextOpen() {
        assertTrue("no setup running", !SetupJob.busy)
        val attempts = CourseArt.attempts(context)
        val neededBefore = CourseArt.needed(context)
        // In front, as Android requires for starting setup's foreground job.
        ActivityScenario.launch(LauncherActivity::class.java).use {
            SetupJob.hostAlive = false
            SetupService.startArt(context)
            val until = SystemClock.uptimeMillis() + SetupService.HOST_GONE_MS + 15_000
            var sawArt = false
            while (SystemClock.uptimeMillis() < until) {
                if (SetupJob.state.phase == SetupJob.Phase.ART) sawArt = true
                if (sawArt && SetupJob.state.phase == SetupJob.Phase.READY) break
                SystemClock.sleep(100)
            }
            assertTrue("the art step ran", sawArt)
            assertEquals(SetupJob.Phase.READY, SetupJob.state.phase)
            assertEquals(SetupService.artDeferredMessage(everHosted = false), SetupJob.state.message)
            assertTrue(SetupJob.state.message!!.contains("open the game"))
        }
        assertEquals("deferring uses up no try", attempts, CourseArt.attempts(context))
        assertEquals("the art is still due next time the game opens", neededBefore, CourseArt.needed(context))
        // And the job is free again for the next open.
        assertTrue(!SetupJob.busy)
        SetupJob.update(SetupJob.State(SetupJob.Phase.IDLE))
    }

    @Test fun theLauncherSaysSoBeforeTheHandoff() {
        assertTrue(LauncherActivity.EXTRACTING_WITH_ART.contains("If you leave sooner"))
        assertTrue(LauncherActivity.EXTRACTING_WITH_ART.contains("made when you come back"))
    }
}
