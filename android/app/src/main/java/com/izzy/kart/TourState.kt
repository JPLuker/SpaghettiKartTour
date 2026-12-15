package com.izzy.kart

/** Mirrors src/port/android/TourBridge.h. Keep the two in step. */
internal class TourState(private val slots: IntArray) {
    val screen get() = at(SCREEN)
    val step get() = at(STEP)
    val mode get() = at(MODE)
    val players get() = at(PLAYERS)
    val modeColumn get() = at(MODE_COLUMN)
    val modeCount get() = at(MODE_COUNT).coerceIn(0, 3)
    fun modeId(column: Int) = at(MODE_ID0 + column)
    val subColumn get() = at(SUB_COLUMN)
    val subCount get() = at(SUB_COUNT)
    val gridCursor get() = at(GRID_CURSOR)
    val gridSelected get() = at(GRID_SELECTED) != 0
    val cup get() = at(CUP)
    val cupCount get() = at(CUP_COUNT)
    val course get() = at(COURSE)
    val courseCount get() = at(COURSE_COUNT)
    val started get() = at(STARTED) != 0
    val busy get() = at(BUSY) != 0
    val extraUnlocked get() = at(EXTRA) != 0
    val cupRace get() = at(CUP_RACE)
    /** Time Trials end menu: bit n set = option n offered; 0 when the menu isn't up. */
    val resultOptions get() = at(RESULT_OPTIONS)
    val resultCursor get() = at(RESULT_CURSOR)
    val practice get() = at(PRACTICE) != 0
    /** Practice Drive asked for, its race not running yet: the loading cover, never the course picker. */
    val practiceLoading get() = at(PRACTICE_LOADING) != 0
    val heldItem get() = at(HELD_ITEM)
    /** The item player one can still use, including orbiting triple shells and a trailing bunch (0: none). */
    val usableItem get() = at(USABLE_ITEM)
    /** How many of [usableItem] are left (0: one, or not known). */
    val itemCount get() = at(ITEM_COUNT)
    /** The item roulette is spinning. */
    val itemRolling get() = at(ITEM_ROLLING) != 0
    val drifting get() = at(DRIFTING) != 0
    val raceState get() = at(RACE_STATE)
    /** 1..3 while racing, 4 once finished, 0 outside a race. */
    val lap get() = at(LAP)
    /** Race time in hundredths of a second. */
    val time get() = at(TIME)
    /** The lap just completed (hundredths) while the game flashes it, else -1. */
    val lapTime get() = at(LAP_TIME)
    /** Speed on the speedometer's scale. */
    val speed get() = at(SPEED)
    val quickRace get() = at(QUICK_RACE) != 0
    val backingUp get() = at(BACKING_UP) != 0
    /** Grand Prix results: what the game's own results are doing (RESULTS_*). */
    val resultsPhase get() = at(RESULTS_PHASE)
    /** Starting lights shown so far: 0 none, 1-2 red, 3 green. */
    val lights get() = at(LIGHTS)
    /** A course-art capture run is under way: the app shows its own screen over it. */
    val scenery get() = at(SCENERY) != 0
    /** The player's finishing place this race, 1-8, on the results. */
    val place get() = at(PLACE)
    /**
     * Lap splits: the game clock (hundredths) when each lap completed, for
     * the laps completed so far. Empty outside a race or before lap 1 ends.
     */
    val splits: IntArray get() = (0 until 3).map { at(SPLIT1 + it) }.takeWhile { it > 0 }.toIntArray()
    /** The race rules in effect (TourSplits.h): runs compare only under the same rules. */
    val rules get() = at(RULES)

    /** The engine's results by this race's finishing order (index 0 = 1st). */
    class Standing(val character: Int, val human: Boolean, val scored: Boolean, val racePoints: Int, val cupPoints: Int) {
        val driver get() = CHARACTER_NAMES.getOrElse(character) { "?" }
    }

    fun standings(): List<Standing> = (0 until 8).map { rank ->
        val base = STANDINGS + rank * STANDING_FIELDS
        val flags = at(base + 1)
        Standing(at(base), flags and 1 != 0, flags and 2 != 0, at(base + 2), at(base + 3))
    }

    private fun at(slot: Int) = slots.getOrElse(slot) { 0 }

    companion object {
        const val SCREEN = 0; const val STEP = 1; const val MODE = 2; const val PLAYERS = 3
        const val MODE_COLUMN = 4; const val MODE_COUNT = 5; const val MODE_ID0 = 6
        const val SUB_COLUMN = 9; const val SUB_COUNT = 10; const val GRID_CURSOR = 11
        const val GRID_SELECTED = 12; const val CUP = 13; const val CUP_COUNT = 14
        const val COURSE = 15; const val COURSE_COUNT = 16; const val STARTED = 17; const val BUSY = 18
        const val EXTRA = 19; const val CUP_RACE = 20; const val RESULT_OPTIONS = 21; const val RESULT_CURSOR = 22
        const val PRACTICE = 23; const val HELD_ITEM = 24; const val DRIFTING = 25
        const val RACE_STATE = 26; const val LAP = 27; const val TIME = 28; const val LAP_TIME = 29; const val SPEED = 30
        const val RESULTS_PHASE = 31; const val LIGHTS = 32; const val SCENERY = 33; const val PLACE = 34
        const val STANDINGS = 35; const val STANDING_FIELDS = 4
        const val USABLE_ITEM = STANDINGS + 8 * STANDING_FIELDS; const val ITEM_COUNT = USABLE_ITEM + 1
        const val ITEM_ROLLING = USABLE_ITEM + 2
        const val PRACTICE_LOADING = USABLE_ITEM + 3
        const val BACKING_UP = USABLE_ITEM + 4
        const val QUICK_RACE = USABLE_ITEM + 5
        const val SPLIT1 = USABLE_ITEM + 6; const val SPLIT2 = USABLE_ITEM + 7; const val SPLIT3 = USABLE_ITEM + 8
        const val RULES = USABLE_ITEM + 9
        const val SLOT_COUNT = USABLE_ITEM + 10
        // Grand Prix results phases (TOUR_RESULTS_* in TourNextRace.h)
        const val RESULTS_NONE = 0; const val RESULTS_FINISHING = 1; const val RESULTS_COUNTING = 2
        const val RESULTS_READY = 3; const val RESULTS_ADVANCING = 4; const val RESULTS_LOST = 5
        const val RACE_SETUP = 1; const val RACE_STAGING = 2; const val RACE_IN_PROGRESS = 3
        const val ITEM_BANANA = 1; const val ITEM_BANANA_BUNCH = 2; const val ITEM_GREEN_SHELL = 3
        const val ITEM_TRIPLE_GREEN_SHELL = 4; const val ITEM_RED_SHELL = 5; const val ITEM_TRIPLE_RED_SHELL = 6
        const val ITEM_TRIPLE_MUSHROOM = 14

        const val OTHER = 0; const val RACE = 1; const val PAUSED = 2; const val TITLE = 3
        const val MODE_MENU = 4; const val DRIVER = 5; const val COURSE_MENU = 6; const val RESULTS = 7
        const val INTRO = 8; const val PODIUM = 9

        // Goals the game thread walks the stock menus toward.
        const val GOAL_PRESS = 1; const val GOAL_PLAYERS = 2; const val GOAL_MODE = 3; const val GOAL_SUB = 4
        const val GOAL_DRIVER = 5; const val GOAL_CUP = 6; const val GOAL_COURSE = 7
        const val GOAL_MAIN_BUTTON = 8 // Option (L) / Data (R) from Game Select
        const val GOAL_RESULT_OPTION = 9; const val GOAL_QUIT = 10
        const val GOAL_PRACTICE = 11; const val GOAL_PRACTICE_ITEM = 12
        // Direct game actions (TOUR_GOAL_START etc.): no stock cursor walking.
        const val GOAL_START = 13; const val GOAL_DRIVER_START = 14; const val GOAL_COURSE_START = 15
        const val GOAL_NEXT_RACE = 16 // Grand Prix results: next race / cup end, once

        const val GOAL_EXIT_PODIUM = 18; const val GOAL_PREVIEW_PODIUM = 19
        const val GOAL_QUICK_RACE = 20; const val GOAL_QUICK_RETRY = 21; const val GOAL_QUICK_COURSE = 22

        /** Time Trials end-menu options, in the game's order (TOUR_SLOT_RESULT_OPTIONS bits). */
        val RESULT_OPTION_NAMES = listOf("Retry", "Change course", "Change driver", "Quit", "Replay", "Save ghost")
        const val RESULT_RETRY = 0; const val RESULT_QUIT = 3

        // gMainMenuSelection
        const val MAIN_PLAYERS = 3; const val MAIN_MODE = 4; const val MAIN_SUB = 5
        const val MAIN_OK = 6; const val MAIN_OK_BACK = 7; const val MAIN_SUB_BACK = 8
        // gPlayerSelectMenuSelection
        const val DRIVER_GRID = 1
        // gSubMenuSelection on the course screen
        const val COURSE_CUP = 1; const val COURSE_LIST = 2; const val COURSE_OK = 3; const val COURSE_BATTLE = 4

        // Game modes (gModeSelection)
        const val GRAND_PRIX = 0; const val TIME_TRIALS = 1; const val VERSUS = 2; const val BATTLE = 3
        const val QUICK_RACE_MENU = 4 // Android mode picker only; engine runs the solo GP grid

        // N64 buttons
        const val A = 0x8000; const val B = 0x4000; const val START = 0x1000
        const val L = 0x0020; const val R = 0x0010

        val MODE_NAMES = mapOf(GRAND_PRIX to "Grand Prix", TIME_TRIALS to "Time Trials", VERSUS to "VS", BATTLE to "Battle")
        val MODE_BLURBS = mapOf(
            GRAND_PRIX to "Four races, one cup", TIME_TRIALS to "Race the clock and your ghost",
            VERSUS to "Head to head with friends", BATTLE to "Pop the other karts' balloons")

        /** The game's character ids (characterId) to names. */
        val CHARACTER_NAMES = listOf("Mario", "Luigi", "Yoshi", "Toad", "Donkey Kong", "Wario", "Peach", "Bowser")

        /** Grid slots 1-8, top row then bottom row, as the stock grid lays them out. */
        val DRIVERS = listOf("Mario", "Luigi", "Peach", "Toad", "Yoshi", "Donkey Kong", "Wario", "Bowser")
        val DRIVER_COLORS = intArrayOf(0xffe23b2e.toInt(), 0xff2fa84f.toInt(), 0xfff27bb2.toInt(), 0xfff4f1ea.toInt(),
            0xff7ccf3f.toInt(), 0xff9a5a2c.toInt(), 0xfff2c230.toInt(), 0xffe08a1e.toInt())

        /** Entries of the stock pause menu for each mode, in its own order. */
        fun pauseOptions(mode: Int) = when (mode) {
            GRAND_PRIX -> listOf("Resume", "Quit")
            TIME_TRIALS -> listOf("Resume", "Restart", "Change course", "Change driver", "Quit")
            else -> listOf("Resume", "Change course", "Change driver", "Quit")
        }

        fun classNames(mode: Int, count: Int) = when (mode) {
            TIME_TRIALS -> listOf("Begin", "Records")
            else -> listOf("50cc", "100cc", "150cc", "Mirror").take(count)
        }
    }
}
