package com.izzy.kart

/**
 * The game’s startup prompts: first-run onboarding, installed-version notes,
 * and a tester update the quiet startup check found.
 * Only decisions live here (StartupPromptsTest); MainActivity runs the check
 * on a worker thread and shows the dialogs.
 *
 * Both wait for a calm moment: setup and course art over, the app in front,
 * no race and no other dialog up. Onboarding starts only after Tap to Start.
 * Game Select is covered until any first-launch or update onboarding is ready.
 *
 * Onboarding: opens on the first stable Game Select after setup, until the
 * player completes it or backs out. Keep the old tutorialOffered key so
 * upgrades don't re-onboard existing players. Practice Drive stays in Game Select.
 *
 * Tester updates: in a tester build (feed configured) with a saved token
 * only; otherwise nothing is sent, as before. At most one check per
 * [CHECK_INTERVAL_MS], started once per app start. Only a verified newer
 * build is ever brought up (TesterUpdates.check: signed feed, this package and
 * channel, newer version); being up to date, offline, a refused feed or a
 * token problem stay silent (Settings > Check for updates says what happened).
 * Each version is brought up once; Settings can always check by hand.
 */
internal class StartupPrompts(private val store: Store) {
    /** Where the decisions are remembered (the app's own prefs; a map in tests). */
    interface Store {
        fun getBoolean(key: String): Boolean
        fun putBoolean(key: String, value: Boolean)
        fun getLong(key: String): Long
        fun putLong(key: String, value: Long)
    }

    /** What MainActivity knows each refresh. */
    data class Moment(val screen: Int, val calm: Boolean)

    // ---- Tutorial ----------------------------------------------------------

    fun tutorialPending() = !store.getBoolean(TUTORIAL_OFFERED)

    private var titleStarted = false

    /** Only the title’s intentional start action can queue onboarding this launch. */
    fun onMenuPress(screen: Int, button: Int) {
        if (screen == TourState.TITLE && button == TourState.A) titleStarted = true
    }

    fun afterTitleStart(screen: Int) = titleStarted && screen == TourState.MODE_MENU

    fun tutorialDue(moment: Moment) = moment.calm && afterTitleStart(moment.screen) && tutorialPending()

    fun holdOnboardingCover(screen: Int, installedVersion: Long, updatedInstall: Boolean,
                            alphaNoticePending: Boolean = false): Boolean =
        (tutorialPending() && (screen == TourState.INTRO || screen == TourState.OTHER)) ||
            (afterTitleStart(screen) && (tutorialPending() || alphaNoticePending ||
                versionNotesPending(installedVersion, updatedInstall)))

    /** Completed or declined: it isn't offered again. */
    fun tutorialOffered() = store.putBoolean(TUTORIAL_OFFERED, true)

    // ---- Installed version notes -------------------------------------------

    fun versionNotesDue(moment: Moment, installedVersion: Long, updatedInstall: Boolean): Boolean =
        moment.calm && afterTitleStart(moment.screen) && versionNotesPending(installedVersion, updatedInstall)

    private fun versionNotesPending(installedVersion: Long, updatedInstall: Boolean) =
        updatedInstall && !tutorialPending() && installedVersion > 0 &&
            installedVersion > store.getLong(VERSION_NOTES_SHOWN)

    fun versionNotesShown(version: Long) =
        store.putLong(VERSION_NOTES_SHOWN, maxOf(version, store.getLong(VERSION_NOTES_SHOWN)))

    // ---- Tester updates ----------------------------------------------------

    /** Whether to ask the feed now: a tester build, a token saved, and not asked lately. */
    fun checkDue(now: Long, configured: Boolean, hasToken: Boolean): Boolean {
        if (!configured || !hasToken) return false
        val last = store.getLong(LAST_CHECK)
        return last <= 0L || now < last || now - last >= CHECK_INTERVAL_MS
    }

    fun checked(now: Long) = store.putLong(LAST_CHECK, now)

    /** The check's result, if it is something to bring up: a verified, newer build not offered before. */
    fun offerFor(result: TesterUpdates.Check, installedVersion: Long?): TesterUpdates.Check.Available? {
        val available = result as? TesterUpdates.Check.Available ?: return null
        val version = available.manifest.versionCode
        if (installedVersion == null || version <= installedVersion) return null
        if (version <= store.getLong(OFFERED_VERSION)) return null
        return available
    }

    fun updateDue(moment: Moment) = moment.calm && (moment.screen == TourState.TITLE || moment.screen == TourState.MODE_MENU)

    /** Brought up: this version isn't brought up again by the startup check. */
    fun offered(version: Long) = store.putLong(OFFERED_VERSION, maxOf(version, store.getLong(OFFERED_VERSION)))

    companion object {
        const val TUTORIAL_OFFERED = "tutorialOffered"
        const val LAST_CHECK = "testerStartupCheckAt"
        private const val VERSION_NOTES_SHOWN = "installedVersionNotesShown"
        const val OFFERED_VERSION = "testerStartupOffered"
        /** No more than one startup check in this long, however often the app is opened. */
        const val CHECK_INTERVAL_MS = 15L * 60 * 1000
    }
}
