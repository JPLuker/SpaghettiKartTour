# Android race modifiers

1106 removes the following rules from the regular Settings catalogue. The engine continues to read its original console variables. Opening Settings writes nothing. On an upgraded installation, Advanced lists each stored non-default rule and its current value while the game is running. The player can restore each one individually. A stored dependent value such as Custom CC may be dormant when its parent switch is off. Achievement evaluation, race saves and default rules are unchanged.

| Deferred control | Current engine behaviour and baseline | Possible future home |
|---|---|---|
| Harder CPU racers (“Harder CPUs”) | Off. In `src/code_80005FD0.c`, overrides CPU target speed to 1.5× that racer's top speed, adds an item request branch after 512 ticks at qualifying path points, and enables additional shell and mushroom strategies. In `RaceManager::SetItemTables`, Grand Prix selects the hard table for both humans and CPUs. This changes a target, not a guaranteed road speed. | A CPU opponent option in a standalone modifier mode. Additional CPU options are ideas only. |
| Disable rubber-banding | Off. Bypasses the camera-region check in `check_player_camera_collision_rubberbanding` in `player_controller.c`. | CPU behaviour rules. |
| Custom engine class / Custom CC | Disabled, stored value 150. `spawn_players.c` interpolates kart parameters and `code_80005FD0.c` interpolates CPU speed targets from the custom value. | Separate engine-class selection, independent of opponent difficulty. |
| Shells shoot straight | Off. `actors_extended.c` can wait until an orbiting triple shell points within the forward firing cone. | Item handling rules. |
| No item boxes | Off. RaceManager sets the item-box placement flag to false at setup. | Item rules. |
| All Thwomps are Marty | Off. RaceManager sets Thwomps to their jailed state. | Track hazards. |
| Bomb karts chase you | Off. RaceManager sets bomb karts to chase behaviour. | Track hazards. |
| Get the trophies! | Off. RaceManager spawns a gold GO_FISH trophy. A future mode needs verified scoring and victory conditions. | Standalone objective mode. |
| Trains / Carriages / Train has a tender | Kalimari Desert loads 2 trains, 5 carriages and tender setting 1 by default. | Track traffic. |
| Trucks / Buses / Tanker trucks / Cars | Toad's Turnpike loads each vehicle count separately, with default 7 for each. | Track traffic. |
| Moon jump | Off. `moon_jump.c` adds vertical velocity when L is held, subject to the velocity threshold. | Practice or sandbox. |
| Disable wall collision / Minimum height | Off, height 0. Collision logic bypasses wall handling and the player controller clamps vertical position to the configured floor. | Practice or sandbox. |

**Kept for review.** Developer debug mode, collision mesh and scene visibility remain in Advanced. They have distinct diagnostic purposes. Draw item boxes controls rendering, while No item boxes changes the track. Mods remain managed separately. Touch steering and both drift methods, the visual road guide, orientation, display, audio, diagnostics, and save management keep their existing stores and defaults.

“Custom Race” is a working name for a possible standalone modifier mode. Practice and other modes are also possibilities. CPU difficulty, engine class and achievement eligibility require separate design decisions. No new modes, unlocks or eligibility rules are part of 1106.
