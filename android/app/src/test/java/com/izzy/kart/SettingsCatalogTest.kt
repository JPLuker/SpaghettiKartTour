package com.izzy.kart

import com.izzy.kart.GameSettings.Kind
import com.izzy.kart.GameSettings.Store
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Keeps the native Settings screen honest about the old port menu: every
 * player-facing console variable the old menu offered is either here, with the
 * default the game code uses, or listed as intentionally not migrated (see
 * docs/ANDROID_SETTINGS.md).
 */
class SettingsCatalogTest {
    private val options = GameSettings.options()

    // Old port-menu console variables and the defaults the game reads them with.
    private val legacy = mapOf(
        "gGameMasterVolume" to 1f, "gMainMusicVolume" to 1f, "gSFXMusicVolume" to 1f, "gEnvironmentVolume" to 1f,
        "gInternalResolution" to 1f, "gMSAAValue" to 1f, "gInterpolationFPS" to 30f, "gMatchRefreshRate" to 0f,
        "gVsyncEnabled" to 1f, "gTextureFilter" to 0f,
        "gBetterResultPortraits" to 0f, "gDisableLod" to 0f, "gNoCulling" to 0f,
        "gDisableRubberbanding" to 0f, "gFarFrustrum" to 10000f, "gEnableCustomCC" to 0f, "gCustomCC" to 150f,
        "gEnableDigitalSpeedometer" to 0f, "gHarderCPU" to 0f, "gFixVisuals" to 0f, "gEnableMoonJump" to 0f, "gNoWallColision" to 0f, "gMinHeight" to 0f,
        "gDisableItemboxes" to 0f, "gAllThwompsAreMarty" to 0f,
        "gAllBombKartsChase" to 0f, "gGoFish" to 0f, "gShellsShootStraight" to 0f, "gNumTrains" to 2f,
        "gNumCarriages" to 5f, "gHasTender" to 1f, "gNumTrucks" to 7f, "gNumBuses" to 7f, "gNumTankerTrucks" to 7f,
        "gNumCars" to 7f, "gEnableDebugMode" to 0f, "gModifyInterpolationTargetFPS" to 0f,
        "gInterpolationTargetFPS" to 60f, "gRenderCollisionMesh" to 0f, "gDrawSky" to 1f,
        "gDrawSkyActors" to 1f, "gDrawTrackGeometry" to 1f, "gDrawTransparentTrack" to 1f, "gDrawPlayers" to 1f,
        "gDrawItemBoxes" to 1f, "gDrawCActors" to 1f, "gDrawCPPActors" to 1f, "gDrawStaticMeshActors" to 1f,
        "gDrawObjects" to 1f, "gDrawParticles" to 1f, "gDrawHUD" to 1f,
    )

    // Desktop- or ImGui-only entries with no meaning on Android, or not migrated yet.
    private val notMigrated = setOf(
        "gSettings.Menu.Theme", "gSettings.Menu.Extent", "gSettings.Menu.Scale", "gControlNav",
        "gSettings.CursorVisibility", "gSettings.Menu.SidebarSearch", "gSettings.Menu.SearchAutofocus",
        "gEnhancements.Mods.AlternateAssetsHotkey", "gExtraLatencyThreshold", "gSdlWindowedFullscreen",
        "gEnableMultiViewports", "gControllerConfigurationEnabled", "gSwitchPerfMode", "gSettings.Menu.Popout",
        "gGfxDebuggerEnabled", "gStatsEnabled", "gConsoleEnabled",
        // Controller-only features; Android is touch-only.
        "gLookBehind", "gFreecam",
        // Android always opens on the SpaghettiKartTour title, with no boot movies.
        "gSkipIntro", "gControllerPakScreen", "gShowSpaghettiVersion",
        // Multiplayer-only; Android is single-player touch.
        "gUniqueCharacterSelections", "gMultiplayerNoFeatureCuts",
    )

    @Test fun everyLegacySettingIsMigratedWithItsGameDefault() {
        for ((key, default) in legacy) {
            val option = (options + GameSettings.deferred + GameSettings.retired).firstOrNull { it.key == key }
            assertTrue("$key is missing from Settings", option != null)
            assertEquals("$key default", default, option!!.default, 0.0001f)
            assertTrue("$key must drive the game's own value", option.native)
        }
        assertTrue(legacy.keys.none { it in notMigrated })
        assertTrue("controller-only options must not be offered", options.none { it.key in notMigrated })
    }

    @Test fun baselineHidesDeferredRulesAndOnlyNonDefaultSavedRulesAreRecoverable() {
        assertTrue(GameSettings.modifiedRules { it.default }.isEmpty())
        assertTrue(options.none { it.key in GameSettings.deferred.map { rule -> rule.key } })
        assertEquals(listOf("gHarderCPU"), GameSettings.modifiedRules { if (it.key == "gHarderCPU") 1f else it.default }.map { it.key })
        assertTrue(GameSettings.deferred.any { it.key == "gShellsShootStraight" })
    }

    @Test fun modernIsDefaultAndClassicHidesTheIndependentCpuLevel() {
        val style = options.single { it.key == "gTourCpuRules" }
        val level = options.single { it.key == "gTourCpuLevel" }
        assertEquals(0f, style.default)
        assertEquals(1f, level.default)
        assertEquals(GameSettings.NEXT_RACE, style.note)
        assertEquals(GameSettings.NEXT_RACE, level.note)
        fun values(rules: Float) = object : GameSettings.Values {
            override fun get(option: GameSettings.Option) = get(option.key)
            override fun get(key: String) = if (key == style.key) rules else level.default
        }
        assertEquals(true, level.shownIf?.invoke(values(0f)))
        assertEquals(false, level.shownIf?.invoke(values(1f)))
    }

    @Test fun entriesAreUniqueAndInRange() {
        assertEquals(options.size, options.map { it.key }.toSet().size)
        for (option in options) {
            when (option.kind) {
                Kind.SLIDER -> assertTrue("${option.key} default out of range",
                    option.default >= option.min && option.default <= option.max && option.step > 0f)
                Kind.CHOICE -> assertTrue("${option.key} default not offered",
                    option.choices.any { it.first.toFloat() == option.default })
                Kind.TOGGLE -> assertTrue(option.default == 0f || option.default == 1f)
            }
        }
    }

    @Test fun androidOptionsKeepTheirPreferencesAndFreshOrientationFollowsTheDevice() {
        val prefs = options.filter { it.store == Store.PREF_BOOL || it.store == Store.PREF_INT }.associateBy { it.key }
        // No controller/touch toggles: Android is touch-only.
        assertEquals(setOf("steeringSensitivity", "driftStyle", "driftButton", "driftSwipe", "drivingGuide", "orientation", "raceDiagnostics"), prefs.keys)
        assertEquals(100f, prefs.getValue("steeringSensitivity").default)
        assertEquals(TourSettings.FOLLOW_DEVICE.toFloat(), prefs.getValue("orientation").default)
        assertEquals(1f, prefs.getValue("driftButton").default)
        // Both ways to drift are on by default.
        assertEquals(1f, prefs.getValue("driftSwipe").default)
        // Tour-style drift is opt-in: an update keeps the Classic controls players know.
        assertEquals(TourSettings.DRIFT_CLASSIC.toFloat(), prefs.getValue("driftStyle").default)
        // Race diagnostics are opt-in.
        assertEquals(0f, prefs.getValue("raceDiagnostics").default)
    }
}
