package com.izzy.kart

/**
 * First run: course art for the title before the first race. A few courses are
 * opened in turn as muted Time Trials runs to the starting grid (TourMenu.c,
 * start_scenery), where MainActivity's normal capture takes a clean,
 * full-resolution picture of the game (SceneStore); each run is quit on the
 * grid, so nothing is recorded or saved. The app covers all of it with its own
 * progress screen, and Skip ends it at once.
 *
 * Why this source: the MarioWiki pictures the playtest suggested are
 * Nintendo's artwork and can't be bundled (the APK carries no game content),
 * and the game's own 128x78 course previews are too small to fill a phone
 * screen without visible stretching. These captures come from the player's
 * own game data at the phone's resolution.
 *
 * Only the decisions live here, so they can be tested without the game
 * (SceneryPassTest): what to ask for next, when a course is done, and when to
 * give up on one.
 */
internal class SceneryPass(
    /** Courses to capture, as cup * 4 + course (TourState.GOAL_SCENERY's value). */
    private val courses: List<Int>,
    /** True once a course has a usable scene (SceneStore). */
    private val captured: (Int) -> Boolean,
) {
    enum class Phase { IDLE, LAUNCH, GRID, LEAVE, DONE }

    sealed class Action {
        object None : Action()
        data class Start(val value: Int) : Action()
        object Quit : Action()
        /** The pass is over: back to the title if the game is at Game Select. */
        object Finished : Action()
    }

    var phase = Phase.IDLE
        private set
    private var queue: List<Int> = emptyList()
    private var index = 0
    private var since = 0L
    private var askedAt = 0L
    private var startedAt = 0L
    private var skipped = false

    val active get() = phase != Phase.IDLE && phase != Phase.DONE
    /** 0..1 over the courses being captured. */
    val progress get() = if (queue.isEmpty()) 1f else (index.toFloat() / queue.size).coerceIn(0f, 1f)
    val total get() = queue.size
    val current get() = queue.getOrNull(index)
    val done get() = index

    /** Starts the pass; false if every course already has a scene. */
    fun start(now: Long): Boolean {
        queue = courses.filterNot(captured)
        index = 0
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

    /** The player tapped Skip: leave the current run (if any) and stop. */
    fun skip() {
        if (!active) return
        skipped = true
    }

    /** Called every refresh with the game's state; returns what to ask of the game. */
    fun step(state: TourState, now: Long): Action {
        if (!active) return Action.None
        val racing = state.screen == TourState.RACE || state.screen == TourState.PAUSED
        val atMenu = state.screen == TourState.TITLE || state.screen == TourState.MODE_MENU
        if (now - startedAt > TOTAL_MS) skipped = true
        if (skipped) {
            // Only ever the pass's own run is quit, never a race of the player's.
            return if (racing && state.scenery) {
                if (now - askedAt > RETRY_MS) { askedAt = now; Action.Quit } else Action.None
            } else finish()
        }
        return when (phase) {
            Phase.LAUNCH -> when {
                racing && state.scenery -> { phase = Phase.GRID; since = now; Action.None }
                racing -> Action.None // something else is racing: wait (it can't be ours)
                now - since > COURSE_MS -> next(now) // never got to the grid: move on
                atMenu && now - askedAt > RETRY_MS -> { askedAt = now; Action.Start(queue[index]) }
                else -> Action.None
            }
            Phase.GRID -> when {
                captured(queue[index]) || now - since > COURSE_MS || !racing -> {
                    phase = Phase.LEAVE
                    since = now
                    askedAt = now
                    if (racing && state.scenery) Action.Quit else Action.None
                }
                else -> Action.None
            }
            Phase.LEAVE -> when {
                !racing -> next(now)
                now - askedAt > RETRY_MS && state.scenery -> { askedAt = now; Action.Quit }
                else -> Action.None
            }
            else -> Action.None
        }
    }

    private fun next(now: Long): Action {
        index++
        if (index >= queue.size) return finish()
        phase = Phase.LAUNCH
        since = now
        askedAt = now - RETRY_MS - 1
        return Action.None
    }

    private fun finish(): Action {
        phase = Phase.DONE
        return Action.Finished
    }

    companion object {
        /** Six courses across the four cups, cup * 4 + course. */
        val DEFAULT_COURSES = listOf(0 * 4 + 0, 0 * 4 + 2, 1 * 4 + 1, 2 * 4 + 2, 3 * 4 + 0, 3 * 4 + 3)
        const val RETRY_MS = 1500L
        /** Longest one course may take, from asking to leaving its grid. */
        const val COURSE_MS = 15_000L
        /** Longest the whole pass may take. */
        const val TOTAL_MS = 120_000L
    }
}
