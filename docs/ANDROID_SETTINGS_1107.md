# Mobile Settings audit for 1107

The 1106 catalogue is the baseline. Settings reads saved values through TourSettings and NativeSettings. A control change writes only its own key. Existing modifiers and inherited render overrides with effective non-default catalogue values remain discoverable under Data while the engine runs, with an explicit restore action for each. Opening Settings does not reset an option. The engine, save format, achievements and ROM archive are unchanged.

| 1106 entry | 1107 disposition | Android effect and apply point |
|---|---|---|
| Steering sensitivity, Hold Drift button, Swipe down to drift | Keep | TourSettings → MainActivity, TourUi, TourGesture. Changes drag scale and enabled input regions immediately. |
| Orientation, Road guide | Keep | TourSettings.orient requests device/portrait/landscape. MainActivity.onSettingsChanged sends driving guide to native rendering. |
| Title picture, Default title picture | Remove | 1106 copied or deleted a private cover. 1107 always uses the packaged title for its channel. Neither the source image nor the saved private copy is modified. |
| Digital speedometer | Remove | The 1106 Pixel report confirms no change to the race display. The inherited draw path in code_80057C60.c does not control the Tour touch HUD. Leave its stored key untouched. |
| Internal resolution, Anti-aliasing | Keep | AndroidBridge applies SetResolutionMultiplier and SetMsaaLevel on the game thread. GPU support determines effective rendering. |
| Frame rate, Match screen refresh rate | Keep | Engine.cpp GetInterpolationFPS selects display refresh or the target capped where required. These affect rendered interpolation, not simulation speed. |
| Master, Music, Sound effects, Environment | Keep | Engine.cpp scales the audio mix; TourMenu.c reapplies the three sequence-player volumes after a queued native write. |
| Sound mode | Fix | Stereo (0) remains default, headphones (1) and mono (3) remain selectable. Previously selected mode 2 is shown as Legacy Surround (stereo-encoded) until changed. synthesis.c mixes into L/R. No DSP or wire-format changes. |
| Race diagnostics, Share last race log | Keep | RaceLog records locally when enabled. Share launches the system sheet explicitly. |
| Check for updates, Tester access | Move | Only the private feed configuration shows these. TesterUpdateDialog verifies updates; TesterTokenDialog manages local encrypted access. |
| Mods: archive/folder import, export, enable/disable, move, delete, restart, Done, Saves | Fix layout | ModStore changes local files/order. Dirty exit and delete confirmation stay in place. The engine reads changes after restart. |
| Saves: import, backup all, individual export/delete, restart, Done | Fix layout | SaveStore uses system document pickers. Existing confirmation and restart handling remain. No data mutation on open. |
| V-Sync, texture filter | Remove ordinary controls | Backend timing and sampler choices; texture filter requires restart. Frame rate and resolution cover the phone's supported performance choices. |
| No LOD, Disable culling, Far draw distance, Fix visuals, Wide result portraits | Remove ordinary controls | Native rendering experiments in racing actors, draw distance, Banshee Boardwalk and stock result portraits. The mobile scoreboard draws its own results. |
| Log race input, Debug mode, Show collision mesh, Override interpolation target, Interpolation target | Remove ordinary controls | Developer tracing, debug branches, collision visualization and backend timing. Race diagnostics provides intentional player bug reporting. |
| Draw sky, sky actors, track, transparent track, players, item boxes, original actors, rewrite actors, static meshes, objects, particles, HUD | Remove ordinary controls | Inherited rendering masks (skybox_and_splitscreen.c and native draw paths) can hide portions of the race. Data exposes recovery for saved non-default overrides. |
| Old gameplay and cheat keys | Retain recovery only | See ANDROID_RACE_MODIFIERS.md for every key and native effect. Data replaces the old Advanced recovery location. |
| Credits, License notices | Fix | Dedicated typographic credits inside Settings. Original game roles transcribed from the English end-roll in src/ending/credits.c. Full original names and the offline distributed notices are reachable independently. |
