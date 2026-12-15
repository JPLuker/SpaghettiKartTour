# Android Settings: where every old option went

On Android the ImGui port menu is replaced by one native Settings screen
(`SettingsScreen.kt`, entries in `GameSettings.kt`). It opens from the gear on
the title, mode, driver and course screens, from **Settings** in the pause sheet,
and from the launcher (where only touch and display options can change, because
the game's settings store doesn't exist until the game starts). The old menu is
closed every frame if anything tries to open it, so there is no second route.

SpaghettiKartTour on Android is touch-only, in solo play and future
multiplayer: gamepad, keyboard and mouse input is discarded before the game
reads it (`TourPad::poll`, `android_tour_frame`), and there are no
controller options to turn it back on.

Game options keep their console-variable names and defaults, so values set
before this change carry over. `SettingsCatalogTest` fails if a migrated entry
goes missing or its default drifts from the game code.

For 1106, the Gameplay rows below describe the earlier catalogue. See [Android race modifiers](ANDROID_RACE_MODIFIERS.md) for the disposition of each rule and how upgraded players can inspect and restore saved modifiers under Advanced. Settings also contains a persistent Credits section.

## Migrated

| Old menu | Old entry | New place |
|---|---|---|
| (Android) | Steering sensitivity, Drift style (Classic default, or Tour), Hold Drift button, Swipe down to drift (Classic only) | Controls (Practice Drive is on Game Select) |
| (Android) | Screen orientation, Road guide | Display |
| Settings › Audio | Master, Main Music, Sound Effects, Environment volume | Audio (music/effects/environment volumes apply immediately) |
| Game's Options screen | Sound mode (save file) | Audio › Sound mode |
| Settings › Graphics | Internal Resolution (`gInternalResolution`) | Display (0.5x–2x; the old menu allowed up to 4x, which is impractical on a phone) |
| | Anti-aliasing MSAA (`gMSAAValue`) | Display (Off / 2x / 4x / 8x) |
| | Current FPS (`gInterpolationFPS`) | Display › Frame rate (30/60/90/120; any other saved value is kept and shown) |
| | Match Refresh Rate (`gMatchRefreshRate`) | Display |
| | Enable Vsync (`gVsyncEnabled`) | Advanced › Rendering |
| | Texture Filter (`gTextureFilter`) | Advanced › Rendering (restart to apply) |
| Enhancements › General | Widescreen portrait spacing, No LOD, Disable Culling, Far Frustrum, Fix Visuals | Advanced › Rendering |
| | Disable Rubberbanding, Enable Custom CC, Custom CC, Harder CPU | Gameplay |
| | Digital Speedometer | Display |
| Enhancements › Rulesets | No Itemboxes, All Thwomps are Marty, All Bomb Karts in Chase Mode, Get the trophies!, Shells Shoot Straight, Trains, Carriages, Train has a tender, Trucks, Buses, Tanker Trucks, Cars | Gameplay (Shells Shoot Straight) / Gameplay › Track rules |
| Enhancements › Cheats | Moon Jump, Disable Wall Collision, Min Height | Gameplay › Cheats |
| Developer › General | Debug Mode, Modify Interpolation Target FPS, Interpolation Target FPS, Render Collision | Advanced › Developer |
| Developer › Scene Visibility | All twelve Draw toggles | Advanced › Developer |
| (Android) | Mods, Saves | Data |

## Not migrated, and why

| Old entry | Reason |
|---|---|
| Toggle Fullscreen, Windowed Fullscreen | Android is always full screen. |
| Controller pak screen (`gControllerPakScreen`), Show Spaghetti version (`gShowSpaghettiVersion`) | Removed. Android opens on its own title, and the stock screens these affect aren't shown. |
| Unique Character Selections (`gUniqueCharacterSelections`), No multiplayer feature cuts (`gMultiplayerNoFeatureCuts`) | Removed. They only affect multiplayer; Android is single-player touch. |
| Startup Behaviour (`gSkipIntro`) | Removed. Android always opens on the SpaghettiKartTour title with a Play button: no logo animation, opening movie or idle demo races. The intro before each race stays. |
| Menu Theme, Menu Extent, Menu Scale, Menu Controller Navigation, Cursor Always Visible, Search In Sidebar, Search Input Autofocus, Popout Menu, Allow multiple ImGui windows | Settings for the ImGui menu itself, which no longer opens on Android. |
| Alt Assets Tab hotkey | A keyboard shortcut. |
| Open App Files Folder | Replaced by Data › Mods and Saves. |
| Audio API, Renderer API | Android has one audio and one graphics backend. |
| Match Refresh Rate button, Jitter fix | DirectX-only on desktop. |
| Controls › Bindings window | Removed. SpaghettiKartTour on Android is touch-only, so there is nothing to bind. |
| Look Behind Camera (`gLookBehind`) | Removed. It is a controller C-Left action, and Android is touch-only. |
| Enhancements › Freecam (all entries) | Removed. Free camera is driven by keyboard or controller, and Android is touch-only. |
| Track X/Y/Z Stretch | **Not migrated yet.** Session-only experiment that only applies when a track loads. |
| Switch CPU Profile | Nintendo Switch only. |
| Gfx Debugger, Stats, Console windows | Desktop developer windows. |
| Game's Options screen: Copy Controller Pak, Erase All Data | Kept on the game's own Options screen (Mode screen › Game options), so erasing data stays behind the original confirmation. |

## Layout on Android

Controls holds the touch inputs and Practice Drive; Display holds orientation,
the road guide and the main picture settings; Audio holds sound; Gameplay holds
racing rules (CPU, engine class, track rules, cheats); Data holds mods and
saves; Advanced holds rendering and developer switches. An option that needs
the running game says so on its own row instead of a banner across the screen.
