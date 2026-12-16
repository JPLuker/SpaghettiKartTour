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
        /** Appended to a slider's value, e.g. "%". */
        val unit: String = "",
    ) {
        val native get() = store == Store.CVAR_INT || store == Store.CVAR_FLOAT || store == Store.SOUND_MODE
    }

    /** [open] returns true when Settings should close (it started something). */
    class Link(val label: String, val help: String?, val open: (android.app.Activity) -> Boolean)

    /** A small group heading inside a section. */
    class Header(val label: String)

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

    // Existing native values stay intact. Advanced offers an explicit reset for each
    // non-default entry so an upgraded player can see and undo earlier race rules.
    val deferred = listOf(
            toggle("gShellsShootStraight", "Shells shoot straight", false,
                help = "Waits for a triple shell to aim forwards before firing."),
            toggle("gDisableRubberbanding", "Disable rubber-banding", false, note = NEXT_RACE),
            toggle("gHarderCPU", "Harder CPU racers", false, note = NEXT_RACE),
            toggle("gEnableCustomCC", "Custom engine class", false, note = NEXT_RACE),
            Option("gCustomCC", "Custom CC", Store.CVAR_FLOAT, Kind.SLIDER, 150f, note = NEXT_RACE,
                min = 0f, max = 1000f, step = 10f, shownIf = { it.get("gEnableCustomCC") != 0f }),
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
            toggle("gEnableMoonJump", "Moon jump", false),
            toggle("gNoWallColision", "Disable wall collision", false),
            Option("gMinHeight", "Minimum height", Store.CVAR_FLOAT, Kind.SLIDER, 0f, min = -50f, max = 50f, step = 1f,
                shownIf = { it.get("gNoWallColision") != 0f }),
    )

    // These unsupported port switches are read only to surface an existing override for recovery.
    val retired = listOf(
            toggle("gVsyncEnabled", "V-Sync", true),
            Option("gTextureFilter", "Texture filter", Store.CVAR_INT, Kind.CHOICE, 0f, note = RESTART,
                choices = listOf(0 to "Three-point", 1 to "Linear", 2 to "None")),
            toggle("gDisableLod", "No level of detail (LOD)", false, help = "Always draw full-detail models."),
            toggle("gNoCulling", "Disable culling", false, help = "Draws everything, even off-screen. Costs performance."),
            Option("gFarFrustrum", "Far draw distance", Store.CVAR_FLOAT, Kind.SLIDER, 10000f,
                min = 0f, max = 10000f, step = 100f, shownIf = { it.get("gNoCulling") != 0f }),
            toggle("gFixVisuals", "Fix visuals", false, help = "Fixes the second-to-last lamp glow in Banshee Boardwalk."),
            toggle("gBetterResultPortraits", "Wide result portraits", false,
                help = "Spaces the results-screen portraits for wide screens."),
            toggle("inputTrace", "Log race input", false, store = Store.PREF_BOOL,
                help = "Writes what the game receives from touch (accelerate, brake, drift, stick) to logcat, " +
                    "tag TourInput, for bug reports."),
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
            toggle("gEnableDigitalSpeedometer", "Digital speedometer", false),
    )

    fun modifiedRules(read: (Option) -> Float) = (deferred + retired).filter { it.key != "gEnableDigitalSpeedometer" && read(it) != it.default }

    class Credit(val name: String, val detail: String, val asset: String? = null, val person: String? = null)

    private fun outbound(label: String, help: String, target: CommunityLink) = Link(label, help) {
        target.open(it)
        false // Keep the section open when the player comes back.
    }

    val sections: List<Section> = listOf(
        Section("Controls", listOf(
            Option("steeringSensitivity", "Steering sensitivity", Store.PREF_INT, Kind.SLIDER, 100f,
                help = "How far you drag for full steering. Higher turns harder for the same drag; " +
                    "the kart's handling doesn't change.",
                min = 50f, max = 200f, step = 5f, unit = "%"),
            Header("Drifting"),
            Option("driftStyle", "Control style", Store.PREF_INT, Kind.CHOICE, TourSettings.DRIFT_CLASSIC.toFloat(),
                help = "Classic keeps the original touch controls. Tour Steering: swipe the road to turn, " +
                    "or swipe from Drift to slide. Tour Manual: swipe the road to drift, or swipe from Steer to turn.",
                choices = listOf(TourSettings.DRIFT_CLASSIC to "Classic",
                    TourSettings.DRIFT_TOUR_STEERING to "Tour Steering", TourSettings.DRIFT_TOUR to "Tour Manual")),
            toggle("driftButton", "Hold Drift button", true, store = Store.PREF_BOOL,
                help = "Hold to hop and drift; let go to end it.",
                shownIf = { it.get("driftStyle") == TourSettings.DRIFT_CLASSIC.toFloat() }),
            toggle("driftSwipe", "Swipe down to drift", true, store = Store.PREF_BOOL,
                help = "Swipe down in the area to the left of the Drift button (Practice Drive on Game Select " +
                    "shows where): the drift holds itself and ends when your kart straightens out.",
                shownIf = { it.get("driftStyle") == TourSettings.DRIFT_CLASSIC.toFloat() }),
        )),
        Section("Display", listOf(
            Option("orientation", "Screen orientation", Store.PREF_INT, Kind.CHOICE, TourSettings.FOLLOW_DEVICE.toFloat(),
                choices = listOf(2 to "Follow device", 0 to "Landscape", 1 to "Portrait")),
            toggle("drivingGuide", "Road guide", true, store = Store.PREF_BOOL,
                help = "A faint arrow on the road ahead of your kart."),
            Option("gInternalResolution", "Internal resolution", Store.CVAR_FLOAT, Kind.SLIDER, 1f,
                help = "Higher is sharper and uses more power.",
                min = .5f, max = 2f, step = .25f, percent = true),
            Option("gMSAAValue", "Anti-aliasing", Store.CVAR_INT, Kind.CHOICE, 1f,
                choices = listOf(1 to "Off", 2 to "2x", 4 to "4x", 8 to "8x")),
            Option("gInterpolationFPS", "Frame rate", Store.CVAR_INT, Kind.CHOICE, 30f,
                help = "Extra frames are interpolated; the game itself runs as it always did.",
                choices = listOf(30 to "Original (30)", 60 to "60", 90 to "90", 120 to "120"),
                shownIf = { it.get("gMatchRefreshRate") == 0f }),
            toggle("gMatchRefreshRate", "Match screen refresh rate", false),
        )),
        Section("Audio", listOf(
            volume("gGameMasterVolume", "Master volume"),
            volume("gMainMusicVolume", "Music"),
            volume("gSFXMusicVolume", "Sound effects"),
            volume("gEnvironmentVolume", "Environment"),
            Option("soundMode", "Sound mode", Store.SOUND_MODE, Kind.CHOICE, 0f,
                help = "The game's own option, saved with your game data.",
                choices = listOf(0 to "Stereo", 1 to "Headphones", 3 to "Mono")),
        )),
        Section("Data", listOf(
            Header("Grand Prix"),
            Option("gTourCpuRules", "Race style", Store.CVAR_INT, Kind.CHOICE, 0f,
                help = "Modern adjusts CPU pace and item timing. Classic restores the original rival and item behaviour.",
                note = NEXT_RACE, choices = listOf(0 to "Modern", 1 to "Classic")),
            Option("gTourCpuLevel", "CPU difficulty", Store.CVAR_INT, Kind.CHOICE, 1f,
                help = "Changes the opposition without changing your engine class.", note = NEXT_RACE,
                choices = listOf(0 to "Easy", 1 to "Standard", 2 to "Hard"),
                shownIf = { it.get("gTourCpuRules") == 0f }),
            Header("Bug reports"),
            toggle("raceDiagnostics", "Race diagnostics", false, store = Store.PREF_BOOL,
                help = "Keeps a short text log of each race on this phone: track, class, finish order, points, " +
                    "throttle and Next Race. Nothing leaves the phone until you share it, and it never " +
                    "includes your game data or saves."),
            Link("Share last race log", "Sends the latest race log as text, from the share sheet.") {
                val main = it as? MainActivity
                if (main != null) main.shareRaceLog() else RaceLog.share(it, RaceLog.last(it))
                false
            },
            Header("Tester updates"),
            Link("Check for updates", "Looks for a newer tester build and, if one is offered and checks out, " +
                "installs it over this app after Android asks you. Tester builds also look quietly when the game " +
                "starts and only speak up if a newer verified build is ready.") {
                TesterUpdateDialog(it).show()
                false
            },
            Link("Tester access", "Your own GitHub token for the private tester feed: add, replace or remove it. " +
                "Kept encrypted on this phone only.") {
                TesterTokenDialog(it).show()
                false
            },
            Header("Files"),
            Link("Mods", "Import, order and turn mods on or off.") {
                it.startActivity(android.content.Intent(it, ModsActivity::class.java))
                false
            },
            Link("Saves", "Back up, import or remove save files.") {
                it.startActivity(android.content.Intent(it, SavesActivity::class.java))
                false
            },
        )),
        Section("Discord", listOf(
            outbound("Join Discord", "Opens the Spaghetti Kart Tour community.", CommunityLink.DISCORD),
            Header("Report an issue"),
            outbound("GitHub Issues", "Search existing reports or create a new issue.", CommunityLink.GITHUB_ISSUES),
            outbound("Discord Issues", "Open the Discord issues channel to report a bug.", CommunityLink.DISCORD_ISSUES),
        )),
        Section("Credits", listOf(
            Credit("Mario Kart 64 · 1996", "Nintendo · Original game · Japan, 14 December 1996", "credits/mario-kart-64.txt"),
            Credit("Barlow · 2017", "The Barlow Project Authors. Interface typeface, distributed under the SIL Open Font License 1.1."),
            Credit("libultraship · 2023", "Kenix3 and contributors · Engine library"),
            Credit("Torch · 2024", "HarbourMasters and contributors · Asset tools"),
            Credit("SpaghettiKart · June 2025", "HarbourMasters · MegaMech, Coco, Kirito and the upstream contributors."),
            Credit("SpaghettiKart Android · August 2025", "izzy2lost · Android port"),
            Credit("Spaghetti Kart Tour · Public release undated", "The SpaghettiKartTour contributors supplied the Tour wordmark and the Android interface’s buttons, icons and course cards.", person = "Joseph Luker"),
            Credit("Fan project", "Unofficial and unaffiliated with Nintendo. Mario Kart 64 is a trademark of Nintendo."),
        )),
    )

    fun options() = sections.flatMap { it.entries }.filterIsInstance<Option>()
}
