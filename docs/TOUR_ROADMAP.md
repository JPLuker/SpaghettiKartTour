# SpaghettiKartTour roadmap

These are planned features, not features in a released APK. Finish and verify the touch-first Android build before starting expansions: normal installation, ROM import, steering in a real race, touch menus, and both orientations. SpaghettiKartTour on Android is touch-only by design. Preserve the original cups, racing physics, saves, and manually installed mods.

## Downloadable expansions

The goal is for a community track pack to feel like an expansion, not a collection of files the player has to move around.

- **Discover and install in-game.** An Expansions screen lists approved packs with their creator, included tracks and cups, download size, and compatibility. Show download progress, retry on failure, and let players update or remove a pack. Installed packs remain playable offline. Ship only packs the creators permit us to distribute; no ROMs or unlicensed game assets.
- **Grand Prix.** Installing a pack adds its named cups alongside the stock cups. A cup specifies an ordered course list and plays end to end with the normal Grand Prix standings. Don't replace stock courses. Test CPU pathing, lap counts, results, and progression across every course in a cup.
- **Quick Race.** Let a player pick any installed course, stock or expansion, and start one race without entering a cup. Show which pack a course is from; unavailable content should not appear playable.
- **Start with one proven pack.** Verify one authorized SpaghettiKart-native custom course on Android, then build one small downloadable cup around known-good courses. Reuse [SpaghettiKart's mod formats and metadata](https://github.com/HarbourMasters/SpaghettiKart/blob/main/docs/modding.md); add the catalog and cup metadata separately. Don't assume ROM hacks are compatible. Give packs, cups, and courses stable IDs. Verify package integrity, stage installs so partial downloads never register, and keep the previous working version if an update fails. Removing a pack must not wipe stock saves or earned achievements.

## Touch-only launch requirement

Physical controllers must not provide a racing input path in the Android fork. Block USB and Bluetooth gamepad driving at the Android input boundary, including both axes and buttons, and remove gamepad control options from the app. Do not change upstream desktop or Switch behavior or interfere with Android's system navigation. Before launch, verify on-device that connected gamepads cannot steer, accelerate, brake, drift, or use items, and that touch controls still work normally with a gamepad connected. This applies to solo play as well as future multiplayer.

## ROM compatibility

The Android importer currently verifies the supported US `.z64` dump by its exact SHA-1 before extracting assets. Keep that baseline working. Players must supply a compatible dump from their own legally acquired copy of Mario Kart 64. Never distribute ROMs or game files.

- **First: byte order, not region.** Recognize the raw N64 header rather than trusting the filename. Accept standard `.z64`, `.v64`, and `.n64` byte orders for the same supported US data only after normalizing a temporary copy to canonical big-endian and verifying the existing checksum. Do not modify the original or bypass validation. Test known-good variants plus misnamed, truncated, corrupt, and wrong-game inputs; verify extraction and a real race in each accepted format.
- **Then: additional regions and revisions.** [The upstream decomp](https://github.com/n64decomp/mk64/blob/master/README.md) identifies European 1.0 and 1.1 ROMs, but upstream [SpaghettiKart's setup](https://github.com/HarbourMasters/SpaghettiKart/blob/main/README.md) is based on the supported USA dump. European and Japanese support needs separate verified extraction mappings, checksum allowlists, and compatibility tests. Verify import, menus/text, race behavior, and save/mod behavior for each revision before advertising it. Start with one European revision as the first region pilot; investigate Japanese and other known revisions separately. Keep regional expansion from delaying the playable base launch.

## Post-alpha quality of life

Start with stock-track **Quick Race** and **Race Again**: pick one course, reuse the last driver and engine class, and offer Race Again and Change Track in the results screen. Keep Quick Race independent of downloadable packs and Grand Prix progress. Next consider autosaved Time Trial ghosts and live splits, left/right touch layouts and sensitivity, short DS-style practice missions, and optional Quick Race item presets. Keep Smart Steering and rewind out of this first batch.

## Guest drivers and alternate outfits

- **Keep the original eight intact.** Add guest drivers as independent roster entries with stable IDs, not texture replacements for a stock driver. First prove a ninth selectable driver with original placeholder art on Android. Verify selection, an actual race, HUD and standings, results, and restarting with the chosen driver. Start with an existing weight class instead of rewriting the physics. Then support multiple guests in the same roster.
- **Treat outfits as cosmetics.** Reuse the [Alt Assets approach](https://github.com/HarbourMasters/SpaghettiKart#configuration), adapting it to a per-driver outfit picker rather than a global switch. Outfits can swap portraits, in-race sprites and kart paint without changing the slot, stats or handling. Save selections locally and fall back to the base look if a cosmetic pack is removed. Keep manually installed mods working.
- **Make unlocks visible and permanent.** The garage should show what earns each outfit or guest, such as completing a cup challenge or earning gold. Reuse Local Achievements for the unlock flags. No account, loot boxes, or timed availability. Installing a pack makes its cup and unlock goals available offline.
- **Research before porting.** [Upstream SpaghettiKart](https://github.com/HarbourMasters/SpaghettiKart/blob/main/docs/modding.md) documents current custom drivers as replacements. [Mario Kart 64 PC Ultimate](https://github.com/Ricky69Gameplays69Caballo/Mario-Kart-64-PC-Ultimate) is a source-level lead; confirm that extra drivers can coexist with the stock eight rather than just switching sets. [Hooting Time](https://github.com/HootHootN64/HootingTime/blob/main/ChangeLog) documents 16 playable characters in an N64 ROM hack. Use it as a reference, not a drop-in mod. Verify code and asset permissions before adopting anything.

## Themed expansions: Sonic Prix (working title)

An optional expansion can pair a themed Grand Prix with a guest-driver roster, individual Quick Race tracks, and local challenges and rewards. **Sonic Prix** is the first candidate: Sonic first, then Tails, Knuckles, Amy, Shadow and Eggman, with room for more Sonic characters as compatible, cleared assets become available. These should all be distinct drivers, not skins over the stock roster. Start with one playable guest and one verified themed track; grow that into a four-course cup. Green Hill, Chemical Plant, Casino Night and Sky Sanctuary are design candidates, not confirmed ports. Consider a cup badge and a bonus outfit as rewards.

No Android-compatible, drop-in Sonic Prix pack has been verified. Check existing mods for source, compatibility and redistribution permission for code, sprites, music, and tracks. Don't bundle ripped assets, ROMs, or content we don't have permission to distribute. Keep the pack optional; removing it must leave stock cups, drivers and saves intact.

## Local achievements (before Android alpha)

**Scheduled before the Android alpha**, independent of packs, multiplayer and any official RetroAchievements work. The first set is in (`Achievements.kt`, `TourAchievements.c`): gold trophies for the four stock cups at 50, 100 and 150cc, a sweep per class, a podium finish, a perfect 36-point Grand Prix, and Time Trials milestones (first record, a whole cup, all 16 courses, beating your own record). They are read from committed results only: the game's saved trophies and records, plus each finished cup as the game saves its trophy. Practice, quits, retries and unfinished cups award nothing, and each achievement unlocks once. There is an offline progress screen (trophy button on the title and Game Select) and one-time unlock banners outside races.

Still to add once their game paths are verified on a device: Mirror trophies and an all-16-gold milestone; class- and driver-specific perfect cups; first rocket start and first earned mini-turbo (from real gameplay events, never from a button, swipe or animation); staff-ghost unlocks; per-course mushroom-free targets calibrated for this build. Deferred past alpha: zero-wall cups, reverse finishes, exploit shortcuts, camera tricks and rank-history challenges. The [Mario Kart 64 RetroAchievements set](https://retroachievements.org/game/10078) is a reference for ideas only; names, badges and rules are our own.

Add an in-game Achievements screen and unlock notifications. An account or internet connection must not be required, and unlocks should persist across app restarts and normal updates. Start with a small set of game-native goals (for example, finishing a cup or earning gold) and leave room for achievements tied to particular expansion cups. Test that canceled races don't unlock finish goals and that replaying a milestone doesn't award it twice.

The local system is the baseline even if it never reports to retroachievements.org. Keep it clearly labeled **Local Achievements**; don't claim official RetroAchievements support, website progress, leaderboards, or Hardcore mode. Official integration is a separate investigation, not a dependency for this work.

## Nearby multiplayer (DS-style)

Keep Mario Kart 64 as the game. Mario Kart DS is the model for how friends find a room and start a race, not a new port or a compatibility target.

- **Host Race → Join Nearby → Ready → Race.** Start on the same Wi-Fi network or a phone hotspot. One phone hosts, friends see the lobby and tap to join, and the host picks a track. No accounts, friend codes, Internet connection, or router setup for nearby play. Each player sees their own kart and uses their own Tour controls.
- **Two phones first, then more.** Prove a full two-player VS race on Android, including a rematch and returning to the lobby. Test three and four next. Treat a larger room as a later feasibility check, not a promised eight-player MK64 mode. Use stock tracks first; before custom courses are selectable, verify that every player has the same pack version and show what's missing rather than silently substituting a track.
- **Test the awkward cases.** Test two phones on a router and on a hotspot, stale lobbies, mismatched builds, a dropped phone, and inconsistent race state. Same-room ease matters; remote play is a separate milestone below, not a launch blocker for nearby play.
- **Technical lead:** [mk64-online](https://github.com/gregoryjayuk/mk64-online) documents two-computer netplay and one full-screen view per player in a SpaghettiKart fork. Audit licensing, source compatibility, and Android behavior before adopting anything. It is evidence to investigate, not proof that our Android fork already supports it.

## Private online rooms (self-hosted relay)

Support friends in different households as part of SpaghettiKartTour. The target is **Host Online → share room code → Join Online**, with each player using a compatible Android build and their own copy of the game. The relay forwards race traffic; it does not host a copy of the game, stream video, or eliminate latency. Use the existing two-player [mk64-online](https://github.com/gregoryjayuk/mk64-online#online-play-this-fork) relay as a technical reference and verify Android client compatibility before deploying anything.

- **Private pilot:** Run the relay on LukerPlus or a dedicated guest on that machine. Use Tailscale with only the relay's UDP port allowed to invited test devices. Verify two players on genuinely different networks, including a mobile connection. Don't open a home router port for this test.
- **Easier joining later:** Use a public UDP-capable relay endpoint so friends do not need a VPN app. A home host needs working inbound UDP and a reachable public address; if the ISP uses carrier-grade NAT or players are far apart, use a VPS in a region with good latency for the group. Expose only the relay, not home services.
- **Acceptance:** Complete a stock-track race and rematch from separate networks, confirm matching race state and understandable disconnect behavior, and test steering under real-world latency. Verify larger rooms independently. Keep remote invites private by default; public matchmaking is not required.

## Suggested order

1. Finish the touch-first playable alpha, including Local Achievements, and verify it on an Android device through a whole cup.
2. Ship stock Quick Race and Race Again; prove one custom course on Android.
3. Add a small downloadable pack and play its Grand Prix end to end; pack cups can then add their own local achievements.
4. Prove a true ninth driver and per-driver alternate outfits. After both the roster and cup paths work, pilot Sonic Prix with one guest and one track before expanding the set.
5. Prototype nearby two-phone VS on stock tracks; expand the player count only after device tests pass.
6. Test a private two-player relay across separate networks, then validate larger rooms and simplify joining.

## Race modifiers

The [Android modifier inventory](ANDROID_RACE_MODIFIERS.md) records the current CPU, engine-class, track and item behaviours, handling of saved settings, and possible future modes.

### Post-alpha 200cc investigation

The existing custom-CC calculation interpolates player kart parameters in `src/spawn_players.c` and CPU targets in `src/code_80005FD0.c`. A 200cc prototype would need touch braking and steering tests, CPU pacing and a sweep of the stock tracks. Design separate record and achievement eligibility before offering it. Stock classes and Mirror retain their current rules and unlocks.
