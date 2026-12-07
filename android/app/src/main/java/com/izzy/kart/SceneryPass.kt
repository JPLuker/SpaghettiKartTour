package com.izzy.kart

/**
 * Setup's last step, "Preparing course art": purpose-framed pictures of the cup courses for the
 * menus (the title's slideshow and the cup previews), before the first race. Each course is opened as a muted
 * Time Trials run to the starting grid (TourMenu.c, start_scenery), where
 * MainActivity's normal capture takes a clean, full-resolution picture of the
 * game (SceneStore); the run is quit on the grid, so nothing is recorded or
 * saved. The setup screen covers all of it (SetupScreenView), and when the
 * pass is over the game is walked back to the title, where it waits for Play.
 *
 * Why this source: the MarioWiki pictures the playtest suggested are
 * Nintendo's artwork and can't be bundled (the APK carries no game content),
 * and the game's own 128x78 course previews are too small to fill a phone
 * screen without visible stretching. These captures come from the player's
 * own game data at the phone's resolution.
 *
 * The game only starts a course from Game Select (the title's own way in goes
 * to character select), so the pass gets there first: A on the title, B from
 * any other menu. Only the decisions live here, so they can be tested without
 * the game (SceneryPassTest): what to ask for next, when a course is done,
 * when to give up on one, which failed, and getting back to the title. Time is
 * the caller's active time: it doesn't run while the app is in the background
 * (the game is paused then), so a locked phone never times a course out.
 */
internal class SceneryPass(
    /** Courses to capture, as cup * 4 + course (TourState.GOAL_SCENERY's value). */
    private val courses: List<Int>,
    /** True once a course has a usable scene (SceneStore). */
    private val captured: (Int) -> Boolean,
) {
    enum class Phase { IDLE, LAUNCH, GRID, LEAVE, HOME, DONE }

    sealed class Action {
        object None : Action()
        /** Open this course's run (only ever asked at Game Select). */
        data class Start(val value: Int) : Action()
        /** Leave the pass's own run (never a race of the player's). */
        object Quit : Action()
        /** A menu button, for getting to Game Select or back to the title. */
        data class Press(val button: Int) : Action()
        /** Over, back on the title; [failed]: the courses that got no picture. */
        data class Finished(val failed: List<Int>) : Action()
    }

    var phase = Phase.IDLE
        private set
    private var queue: List<Int> = emptyList()
    private var index = 0
    private var since = 0L
    private var askedAt = 0L
    private var startedAt = 0L
    private val failedCourses = mutableListOf<Int>()

    val active get() = phase != Phase.IDLE && phase != Phase.DONE
    /** 0..1: courses done, with a share for the step the current one is at. */
    val progress: Float
        get() {
            if (queue.isEmpty() || phase == Phase.HOME || phase == Phase.DONE) return 1f
            val within = when (phase) { Phase.GRID -> 0.5f; Phase.LEAVE -> 0.8f; else -> 0f }
            return ((index + within) / queue.size).coerceIn(0f, 1f)
        }
    val total get() = queue.size
    val current get() = queue.getOrNull(index)
    val done get() = index
    val failed: List<Int> get() = failedCourses.toList()

    /** Starts the pass; false if every course already has a scene. */
    fun start(now: Long): Boolean {
        queue = courses.filterNot(captured)
        index = 0
        failedCourses.clear()
        if (queue.isEmpty()) {
            phase = Phase.DONE
            return false
        }
        phase = Phase.LAUNCH
        since = now
        askedAt = now - RETRY_MS - 1 // ask at once
        startedAt = now
        return true
    }

    /** Called every refresh with the game's state; returns what to ask of the game. */
    fun step(state: TourState, now: Long): Action {
        if (!active) return Action.None
        val racing = state.screen == TourState.RACE || state.screen == TourState.PAUSED ||
            state.screen == TourState.RESULTS
        val ours = racing && state.scenery
        val retry = now - askedAt > RETRY_MS
        if (phase != Phase.HOME && now - startedAt > TOTAL_MS) {
            // Out of time: the rest count as failed; leave and go home.
            failedCourses += queue.drop(index).filter { it !in failedCourses && !captured(it) }
            index = queue.size
            return home(now)
        }
        return when (phase) {
            Phase.LAUNCH -> when {
                ours -> { phase = Phase.GRID; since = now; Action.None }
                racing -> Action.None // something else is racing: wait (it can't be ours)
                now - since > COURSE_MS -> { failedCourses += queue[index]; next(now) } // never got to the grid
                !retry -> Action.None
                state.screen == TourState.MODE_MENU -> ask(now, Action.Start(queue[index]))
                state.screen == TourState.TITLE -> ask(now, Action.Press(TourState.A))
                state.screen == TourState.DRIVER || state.screen == TourState.COURSE_MENU -> ask(now, Action.Press(TourState.B))
                else -> Action.None // a fade, or the game still loading
            }
            Phase.GRID -> {
                val got = captured(queue[index])
                if (got || now - since > COURSE_MS || !racing) {
                    if (!got) failedCourses += queue[index]
                    phase = Phase.LEAVE
                    since = now
                    askedAt = now
                    if (ours) Action.Quit else Action.None
                } else Action.None
            }
            Phase.LEAVE -> when {
                !racing -> next(now)
                retry && ours -> ask(now, Action.Quit)
                else -> Action.None
            }
            Phase.HOME -> when {
                state.screen == TourState.TITLE -> finish()
                now - since > HOME_MS -> finish() // never stranded under the cover
                !retry -> Action.None
                ours -> ask(now, Action.Quit)
                state.screen == TourState.MODE_MENU || state.screen == TourState.DRIVER ||
                    state.screen == TourState.COURSE_MENU -> ask(now, Action.Press(TourState.B))
                else -> Action.None
            }
            else -> Action.None
        }
    }

    /**
     * The player skipped the rest ("Skip for now"): the courses still to do
     * count as failed (they are tried again on a later start, CourseArt
     * allowing), and the game is walked back to the title the usual way:
     * its own run quit, menus backed out of.
     */
    fun abandon(now: Long) {
        if (!active || phase == Phase.HOME) return
        failedCourses += queue.drop(index).filter { it !in failedCourses && !captured(it) }
        index = queue.size
        home(now)
    }

    private fun ask(now: Long, action: Action): Action {
        askedAt = now
        return action
    }

    private fun next(now: Long): Action {
        index++
        if (index >= queue.size) return home(now)
        phase = Phase.LAUNCH
        since = now
        askedAt = now - RETRY_MS - 1
        return Action.None
    }

    private fun home(now: Long): Action {
        phase = Phase.HOME
        since = now
        askedAt = now - RETRY_MS - 1
        return Action.None
    }

    private fun finish(): Action {
        phase = Phase.DONE
        return Action.Finished(failed)
    }

    companion object {
        /** Six featured courses first, then the rest for the cup previews. */
        val DEFAULT_COURSES = (listOf(0, 2, 5, 10, 12, 15) + (0 until 16)).distinct()
        const val RETRY_MS = 1500L
        /** Longest one course may take, from asking to leaving its grid. */
        const val COURSE_MS = 20_000L
        /** Longest the courses may take altogether. */
        const val TOTAL_MS = 150_000L
        /** Longest the way back to the title may take. */
        const val HOME_MS = 15_000L
    }
}

/**
 * How setup's course-art step may hold the game screen, and how it ends. An
 * update (the game already set up, only the stills to take) must never keep
 * the player from the menus: the step is bounded at every stage, can be
 * skipped, ends straight on the menus even when pictures are missing, and
 * leaves nothing in the notification shade. First setup keeps its Retry /
 * Continue choice: the player is there setting up and can retry at once.
 */
internal object ArtPolicy {
    /** Longest the step waits for the game's menus once the game is running. */
    const val WAIT_MS = 45_000L

    fun waitedTooLong(artClock: Long) = artClock > WAIT_MS

    /** "Skip for now" is offered on the cover while an update's stills are being taken. */
    fun skippable(withSetup: Boolean) = !withSetup

    /** After a pass that missed some pictures: ask (first setup) or go straight on to the menus (an update). */
    fun askAfterFailure(withSetup: Boolean) = withSetup

    /**
     * Whether setup's notification goes when its job ends: when it ended ready
     * with the game in front (as before), and always for course art on its
     * own (an update), which the player never started and needn't be told about.
     */
    fun removeNotification(ready: Boolean, hostVisible: Boolean, artOnly: Boolean) = ready && (hostVisible || artOnly)
}
