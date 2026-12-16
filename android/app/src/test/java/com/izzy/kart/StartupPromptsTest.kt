package com.izzy.kart

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class StartupPromptsTest {
    private class MapStore : StartupPrompts.Store {
        val values = HashMap<String, Any>()
        override fun getBoolean(key: String) = values[key] as? Boolean ?: false
        override fun putBoolean(key: String, value: Boolean) { values[key] = value }
        override fun getLong(key: String) = values[key] as? Long ?: 0L
        override fun putLong(key: String, value: Long) { values[key] = value }
    }

    private val calmTitle = StartupPrompts.Moment(TourState.TITLE, calm = true)
    private val calmModes = StartupPrompts.Moment(TourState.MODE_MENU, calm = true)

    private fun manifest(version: Long) = TesterUpdates.Manifest("tester", "com.izzy.kart.tour.debug", version, "2.0.0",
        "a".repeat(40), "https://api.github.com/repos/JPLuker/SpaghettiKartTour-TesterFeed/releases/assets/1", 1000,
        "b".repeat(64), "c".repeat(64), emptyList(), "")

    @Test fun notesOnlyShowOnCalmMenusAfterAnUpdateAndOncePerBuild() {
        val store = MapStore()
        val prompts = StartupPrompts(store)
        assertFalse(prompts.versionNotesDue(calmTitle, 1201L, updatedInstall = true))
        prompts.tutorialOffered()
        assertFalse(prompts.versionNotesDue(calmTitle, 1201L, updatedInstall = false))
        assertFalse(prompts.versionNotesDue(calmTitle.copy(calm = false), 1201L, updatedInstall = true))
        assertFalse(prompts.versionNotesDue(StartupPrompts.Moment(TourState.RACE, true), 1201L, updatedInstall = true))
        assertFalse(prompts.versionNotesDue(calmTitle, 1201L, updatedInstall = true))
        assertFalse(prompts.versionNotesDue(calmModes, 1201L, updatedInstall = true))
        prompts.onMenuPress(TourState.TITLE, TourState.A)
        assertFalse(prompts.versionNotesDue(calmTitle, 1201L, updatedInstall = true))
        assertTrue(prompts.versionNotesDue(calmModes.copy(settled = false), 1201L, updatedInstall = true))
        assertFalse(prompts.updateDue(calmModes.copy(settled = false)))
        prompts.versionNotesShown(1201L)
        val nextLaunch = StartupPrompts(store)
        nextLaunch.onMenuPress(TourState.TITLE, TourState.A)
        assertFalse(nextLaunch.versionNotesDue(calmModes, 1201L, updatedInstall = true))
        assertFalse(nextLaunch.versionNotesDue(calmModes, 1200L, updatedInstall = true))
        assertTrue(nextLaunch.versionNotesDue(calmModes, 1202L, updatedInstall = true))
    }

    @Test fun releaseNoteBulletsIgnoreBlankLinesAndTrimWhitespace() {
        assertEquals(listOf("New controls", "Another change"),
            VersionNotice.readNotes("  New controls\n\nAnother change \n "))
        assertTrue(VersionNotice.readNotes(" \n").isEmpty())
    }

    @Test fun tutorialIsOfferedOnceOnACalmGameSelect() {
        val store = MapStore()
        val prompts = StartupPrompts(store)
        assertFalse("not on the title", prompts.tutorialDue(calmTitle))
        assertFalse("not mid-transition, in a race or under setup",
            prompts.tutorialDue(StartupPrompts.Moment(TourState.MODE_MENU, calm = false)))
        for (screen in listOf(TourState.RACE, TourState.PAUSED, TourState.RESULTS, TourState.DRIVER, TourState.COURSE_MENU)) {
            assertFalse(prompts.tutorialDue(StartupPrompts.Moment(screen, calm = true)))
        }
        assertFalse(prompts.tutorialDue(calmModes))
        prompts.onMenuPress(TourState.MODE_MENU, TourState.A)
        prompts.onMenuPress(TourState.TITLE, TourState.B)
        assertFalse(prompts.tutorialDue(calmModes))
        prompts.onMenuPress(TourState.TITLE, TourState.A)
        assertTrue(prompts.tutorialDue(calmModes))
        prompts.tutorialOffered()
        assertFalse("once per install, whatever the answer", prompts.tutorialDue(calmModes))
        assertFalse(StartupPrompts(store).tutorialDue(calmModes))
    }

    @Test fun titleNeverGetsCoveredAndGameSelectWaitsForQueuedOnboarding() {
        val prompts = StartupPrompts(MapStore())
        assertTrue(prompts.holdOnboardingCover(TourState.INTRO))
        assertFalse(prompts.holdOnboardingCover(TourState.TITLE))
        assertFalse(prompts.holdOnboardingCover(TourState.MODE_MENU))
        prompts.onMenuPress(TourState.TITLE, TourState.A)
        assertFalse(prompts.holdOnboardingCover(TourState.TITLE))
        assertTrue(prompts.holdOnboardingCover(TourState.MODE_MENU))
        prompts.tutorialOffered()
        assertFalse(prompts.holdOnboardingCover(TourState.MODE_MENU))
        assertTrue(prompts.versionNotesDue(calmModes, 1207L, updatedInstall = true))
        assertFalse("version notes must not replace the game menu", prompts.holdOnboardingCover(TourState.MODE_MENU))
        assertFalse(prompts.holdOnboardingCover(TourState.TITLE))
        prompts.versionNotesShown(1207L)
        assertFalse(prompts.holdOnboardingCover(TourState.MODE_MENU))
        assertTrue(prompts.holdOnboardingCover(TourState.MODE_MENU, alphaNoticePending = true))
    }

    @Test fun existingPlayersWhoSawTutorialOfferAreNotReOnboarded() {
        val store = MapStore()
        store.putBoolean("tutorialOffered", true)
        assertFalse(StartupPrompts(store).tutorialDue(calmModes))
    }

    @Test fun updateChecksOnlyInTesterBuildsWithATokenAndNotTooOften() {
        val prompts = StartupPrompts(MapStore())
        val t = 1_000_000_000L
        assertFalse("public/PR builds: never", prompts.checkDue(t, configured = false, hasToken = true))
        assertFalse("no token: nothing is sent", prompts.checkDue(t, configured = true, hasToken = false))
        assertTrue(prompts.checkDue(t, configured = true, hasToken = true))
        prompts.checked(t)
        assertFalse(prompts.checkDue(t + StartupPrompts.CHECK_INTERVAL_MS - 1, true, true))
        assertTrue(prompts.checkDue(t + StartupPrompts.CHECK_INTERVAL_MS, true, true))
        assertTrue("a clock set back doesn't block it", prompts.checkDue(t - 1, true, true))
    }

    @Test fun onlyAVerifiedNewerBuildIsBroughtUpAndEachVersionOnce() {
        val prompts = StartupPrompts(MapStore())
        val silent = listOf(
            TesterUpdates.Check.UpToDate(1103),
            TesterUpdates.Check.Offline("timeout"),
            TesterUpdates.Check.Refused("bad signature"),
            TesterUpdates.Check.NeedsToken,
            TesterUpdates.Check.AuthFailed("401"),
            TesterUpdates.Check.NoAccess("404"),
            TesterUpdates.Check.NothingPublished,
            TesterUpdates.Check.NotConfigured("no feed"),
        )
        silent.forEach { assertNull("silent: $it", prompts.offerFor(it, 1103)) }
        assertNull("not newer", prompts.offerFor(TesterUpdates.Check.Available(manifest(1103)), 1103))
        assertNull("installed unknown", prompts.offerFor(TesterUpdates.Check.Available(manifest(1104)), null))
        val offer = prompts.offerFor(TesterUpdates.Check.Available(manifest(1104)), 1103)
        assertNotNull(offer)
        prompts.offered(1104)
        assertNull("brought up once", prompts.offerFor(TesterUpdates.Check.Available(manifest(1104)), 1103))
        assertEquals(1105L, prompts.offerFor(TesterUpdates.Check.Available(manifest(1105)), 1103)?.manifest?.versionCode)
        assertTrue(prompts.updateDue(calmTitle))
        assertTrue(prompts.updateDue(calmModes))
        assertFalse(prompts.updateDue(StartupPrompts.Moment(TourState.TITLE, calm = false)))
        assertFalse("never mid-race", prompts.updateDue(StartupPrompts.Moment(TourState.RACE, calm = true)))
    }
}
