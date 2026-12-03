package com.izzy.kart

/**
 * Everything the Settings screen shows, in one place. Each entry names the
 * real setting it drives: an app preference, a game console variable (the same
 * keys and defaults the old port menu used, so existing values carry over), or
 * the save file's sound mode. docs/ANDROID_SETTINGS.md maps every entry of the
 * old menu to its place here, or says why it is not here.
 */
internal object GameSettings {
    enum class Store { PREF_BOOL, PREF_INT, CVAR_INT, CVAR_FLOAT, SOUND_MODE }
    enum class Kind { TOGGLE, SLIDER, CHOICE }

    const val NEXT_RACE = "Takes effect from the next race."
    const val TRACK_LOAD = "Takes effect when a track loads."
    const val RESTART = "Restart the app to apply."

    class Option(
        val key: String,
        val label: String,
        val store: Store,
        val kind: Kind,
        val default: Float,
        val help: String? = null,
        val note: String? = null,
        val min: Float = 0f,
        val max: Float = 1f,
        val step: Float = 1f,
        val percent: Boolean = false,
        val choices: List<Pair<Int, String>> = emptyList(),
        val shownIf: ((Values) -> Boolean)? = null,
    ) {
        val native get() = store == Store.CVAR_INT || store == Store.CVAR_FLOAT || store == Store.SOUND_MODE
    }

    class Link(val label: String, val help: String?, val open: (android.app.Activity) -> Unit)

    class Section(val title: String, val entries: List<Any>)

    interface Values {
        fun get(option: Option): Float
        fun get(key: String): Float
    }

    private fun toggle(key: String, label: String, default: Boolean, help: String? = null, note: String? = null,
                       store: Store = Store.CVAR_INT, shownIf: ((Values) -> Boolean)? = null) =
        Option(key, label, store, Kind.TOGGLE, if (default) 1f else 0f, help, note, shownIf = shownIf)

    private fun count(key: String, label: String, default: Int, max: Int, note: String? = TRACK_LOAD,
                      shownIf: ((Values) -> Boolean)? = null) =
        Option(key, label, Store.CVAR_INT, Kind.SLIDER, default.toFloat(), note = note, min = 0f, max = max.toFloat(),
            shownIf = shownIf)

    private fun volume(key: String, label: String) =
        Option(key, label, Store.CVAR_FLOAT, Kind.SLIDER, 1f, min = 0f, max = 1f, step = .01f, percent = true)

    val sections: List<Section> = listOf(
        Section("Controls", listOf(
            Link("How to play", "Steering, drifting, items and pausing.") {
                android.app.AlertDialog.Builder(it).setTitle("How to play").setMessage(
                    "Drag left or right anywhere on the screen to steer. Dragging only steers.\n\n" +
                        "Your kart accelerates on its own from GO.\n\n" +
                        "Two ways to drift, both on by default:\n" +
                        "• Hold the Drift button to hop and drift; let go to stop.\n" +
                        "• Or swipe down on the small arrow beside the Drift button. The drift holds itself " +
                        "and ends when you straighten out.\n\n" +
                        "Tap to use an item. Flick up to throw it forward, or down to drop or fire it behind you. " +
                        "A second finger can use items while the first steers. Swipes that start on the drift " +
                        "arrow only drift; everywhere else, flicking down uses your item.\n\n" +
                        "The faint arrow on the road points where your kart is heading.\n\n" +
                        "Tap II to pause. Back also pauses, and backs out of menus."
                ).setPositiveButton("OK", null).show()
            },
            Option("driftButton", "Drifting", Store.PREF_BOOL, Kind.CHOICE, 1f,
                choices = listOf(1 to "Drift button", 0 to "Off"),
                help = "Hold the Drift button to hop and drift. Dragging only ever steers."),
            toggle("driftSwipe", "Swipe to drift", true, store = Store.PREF_BOOL,
                help = "Swipe down on the arrow beside the Drift button to drift without holding it. " +
                    "The drift ends when your kart straightens out.",
                shownIf = { it.get("driftButton") != 0f }),
            toggle("drivingGuide", "Driving guide", true, store = Store.PREF_BOOL,
                help = "A faint arrow on the road ahead of your kart."),
        )),
        Section("Display", listOf(
            Option("orientation", "Screen orientation", Store.PREF_INT, Kind.CHOICE, TourSettings.FOLLOW_DEVICE.toFloat(),
                choices = listOf(2 to "Follow device", 0 to "Landscape", 1 to "Portrait")),
            Option("gInternalResolution", "Internal resolution", Store.CVAR_FLOAT, Kind.SLIDER, 1f,
                help = "Renders above or below the screen's resolution. Higher is sharper and uses more power.",
                min = .5f, max = 2f, step = .25f, percent = true),
            Option("gMSAAValue", "Anti-aliasing", Store.CVAR_INT, Kind.CHOICE, 1f,
                choices = listOf(1 to "Off", 2 to "2x", 4 to "4x", 8 to "8x")),
            Option("gInterpolationFPS", "Frame rate", Store.CVAR_INT, Kind.CHOICE, 30f,
                help = "Extra frames are interpolated for smoothness; the game itself runs as it always did.",
                choices = listOf(30 to "Original (30)", 60 to "60", 90 to "90", 120 to "120"),
                shownIf = { it.get("gMatchRefreshRate") == 0f }),
            toggle("gMatchRefreshRate", "Match screen refresh rate", false),
            toggle("gVsyncEnabled", "V-Sync", true),
            Option("gTextureFilter", "Texture filter", Store.CVAR_INT, Kind.CHOICE, 0f, note = RESTART,
                choices = listOf(0 to "Three-point", 1 to "Linear", 2 to "None")),
            toggle("gEnableDigitalSpeedometer", "Digital speedometer", false),
            toggle("gDisableLod", "No level of detail (LOD)", false, help = "Always draw full-detail models."),
            toggle("gNoCulling", "Disable culling", false, help = "Draws everything, even off-screen. Costs performance."),
            Option("gFarFrustrum", "Far draw distance", Store.CVAR_FLOAT, Kind.SLIDER, 10000f,
                min = 0f, max = 10000f, step = 100f, shownIf = { it.get("gNoCulling") != 0f }),
            toggle("gFixVisuals", "Fix visuals", false, help = "Fixes the second-to-last lamp glow in Banshee Boardwalk."),
            toggle("gBetterResultPortraits", "Wide result portraits", false,
                help = "Spaces the results-screen portraits for wide screens."),
            toggle("gShowSpaghettiVersion", "Show version on the menu", true),
        )),
        Section("Audio", listOf(
            volume("gGameMasterVolume", "Master volume"),
            volume("gMainMusicVolume", "Music"),
            volume("gSFXMusicVolume", "Sound effects"),
            volume("gEnvironmentVolume", "Environment"),
            Option("soundMode", "Sound mode", Store.SOUND_MODE, Kind.CHOICE, 0f,
                help = "The game's own option, saved with your game data.",
                choices = listOf(0 to "Stereo", 1 to "Headphones", 2 to "Surround", 3 to "Mono")),
        )),
        Section("Gameplay", listOf(
            Option("gSkipIntro", "On launch", Store.CVAR_INT, Kind.CHOICE, 0f, note = RESTART,
                choices = listOf(0 to "Both intros", 1 to "Authentic", 2 to "Start menu", 3 to "Main menu")),
            toggle("gControllerPakScreen", "Controller Pak screen", false,
                help = "Shows the original Controller Pak screen at startup."),
            toggle("gUniqueCharacterSelections", "Unique drivers", true,
                help = "Players can't pick the same driver."),
            toggle("gDisableRubberbanding", "Disable rubber-banding", false, note = NEXT_RACE),
            toggle("gHarderCPU", "Harder CPU racers", false, note = NEXT_RACE),
            toggle("gEnableCustomCC", "Custom engine class", false, note = NEXT_RACE),
            Option("gCustomCC", "Custom CC", Store.CVAR_FLOAT, Kind.SLIDER, 150f, note = NEXT_RACE,
                min = 0f, max = 1000f, step = 10f, shownIf = { it.get("gEnableCustomCC") != 0f }),
            toggle("gShellsShootStraight", "Shells shoot straight", false,
                help = "Fixes a logic bug in the original code."),
            toggle("gMultiplayerNoFeatureCuts", "No multiplayer feature cuts", false,
                help = "Full train and jumbotron in multiplayer."),
        )),
        Section("Rules", listOf(
            toggle("gDisableItemboxes", "No item boxes", false, note = TRACK_LOAD),
            toggle("gAllThwompsAreMarty", "All Thwomps are Marty", false, note = TRACK_LOAD),
            toggle("gAllBombKartsChase", "Bomb karts chase you", false, note = TRACK_LOAD),
            toggle("gGoFish", "Get the trophies!", false, note = TRACK_LOAD,
                help = "Collect trophies; the racer with the most wins."),
            count("gNumTrains", "Trains", 2, 19),
            count("gNumCarriages", "Carriages", 5, 74),
            toggle("gHasTender", "Train has a tender", true, note = TRACK_LOAD,
                shownIf = { it.get("gNumCarriages") == 0f }),
            count("gNumTrucks", "Trucks", 7, 50),
            count("gNumBuses", "Buses", 7, 50),
            count("gNumTankerTrucks", "Tanker trucks", 7, 50),
            count("gNumCars", "Cars", 7, 50),
        )),
        Section("Cheats", listOf(
            toggle("gEnableMoonJump", "Moon jump", false),
            toggle("gNoWallColision", "Disable wall collision", false),
            Option("gMinHeight", "Minimum height", Store.CVAR_FLOAT, Kind.SLIDER, 0f, min = -50f, max = 50f, step = 1f,
                shownIf = { it.get("gNoWallColision") != 0f }),
        )),
        Section("Data", listOf(
            Link("Mods", "Import, order and turn mods on or off.") {
                it.startActivity(android.content.Intent(it, ModsActivity::class.java))
            },
            Link("Saves", "Back up, import or remove save files.") {
                it.startActivity(android.content.Intent(it, SavesActivity::class.java))
            },
        )),
        Section("Developer", listOf(
            toggle("gEnableDebugMode", "Debug mode", false),
            toggle("gRenderCollisionMesh", "Show collision mesh", false),
            toggle("gModifyInterpolationTargetFPS", "Override interpolation target", false),
            Option("gInterpolationTargetFPS", "Interpolation target", Store.CVAR_INT, Kind.SLIDER, 60f,
                min = 15f, max = 120f, shownIf = { it.get("gModifyInterpolationTargetFPS") != 0f }),
            toggle("gDrawSky", "Draw sky", true),
            toggle("gDrawSkyActors", "Draw sky actors", true),
            toggle("gDrawTrackGeometry", "Draw track", true),
            toggle("gDrawTransparentTrack", "Draw transparent track", true),
            toggle("gDrawPlayers", "Draw players", true),
            toggle("gDrawItemBoxes", "Draw item boxes", true),
            toggle("gDrawCActors", "Draw original actors", true),
            toggle("gDrawCPPActors", "Draw rewrite actors", true),
            toggle("gDrawStaticMeshActors", "Draw static meshes", true),
            toggle("gDrawObjects", "Draw objects", true),
            toggle("gDrawParticles", "Draw particles", true),
            toggle("gDrawHUD", "Draw HUD", true),
        )),
    )

    fun options() = sections.flatMap { it.entries }.filterIsInstance<Option>()
}
