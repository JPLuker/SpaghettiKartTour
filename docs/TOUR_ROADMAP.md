# Spaghetti Kart Tour roadmap

## Available now: Android Alpha 1

[Download Alpha 1](https://github.com/JPLuker/SpaghettiKartTour/releases/tag/v0.1.0-alpha.1). Play Grand Prix with cup trophies, Quick Race, Time Trials, and Practice Drive. Touch controls support portrait and landscape play. Android is the target; a compatible US Mario Kart 64 ROM is required and not included.

## Next public alpha: Controls and replay

- Add an **optional Tour-style Manual Drift** setting. Swipe left or right on the driving surface to start and hold a drift, then lift to end it. Use a separate **Steer** control to turn without drifting. There is no dedicated drift zone in this mode.
- Keep existing touch controls as the default and preserve players’ current settings. Teach the new mode in Practice Drive.
- **Quick Race rematches:** add Race Again and Change Track to the results screen. Keep the selected driver, engine class, and ruleset so players can start another race without repeating setup.
- **Time Trial splits:** show how far ahead of or behind your personal best you are each lap, for the same course and ruleset. Show no comparison until a valid personal best exists.
- **Stretch goal:** a saved personal-best ghost. Don’t hold the release for it.
- **Private tester gate:** verify both orientations, drift start and release, normal steering, items, brake/reverse, rematches, and that existing saves and best times survive the update. Keep the stable public APK unchanged until the candidate is tested.

## Release order

1. **Alpha 1** is live. **Next public alpha** targets Tour-style Manual Drift, faster Quick Race rematches, and Time Trial splits.
2. **Later updates:** further touch and tutorial improvements, plus Time Trial ghosts if they miss the next alpha. **Random Prix** is planned as an additional mode.
3. **Multiplayer:** prove nearby racing on two Android phones first, then work toward private online rooms through a relay. Both players must use the same Classic/Modern ruleset. No release date yet.
4. **By 1.0:** aim to support compatible community track packs, with creator permission and Android testing before distribution.
5. **After 1.0:** add individual courses already ported to the engine, working through the Mario Kart games in release order. Additional content depends on permissions and compatibility.
   - Include **Mario Kart Arcade GP**, **Arcade GP 2**, **Arcade GP DX**, and **Arcade GP VR** in the course audit. Record shared layouts once and track distinct variants separately. List ports as candidates only after confirming they target MK64/SpaghettiKart; verify Android compatibility and redistribution permissions before inclusion. VR is a course research entry, not planned VR support.

The notes below describe longer-term scope, not features promised for the next alpha. Keep the original cups, saves, and manually installed mods intact.

## Additional modes

- **Random Prix:** race a four-course cup drawn from the available courses, with no repeats within a cup. Use normal Grand Prix scoring and standings, and keep the original cups unchanged.

## Downloadable expansions

The goal is for a community track pack to feel like an expansion, not a collection of files the player has to move around.

- **Discover and install in-game.** An Expansions screen lists approved packs with their creator, included tracks and cups, download size, and compatibility. Show download progress, retry on failure, and let players update or remove a pack. Installed packs remain playable offline. Ship only packs the creators permit us to distribute; no ROMs or unlicensed game assets.
- **Grand Prix.** Installing a pack adds its named cups alongside the stock cups. A cup specifies an ordered course list and plays end to end with the normal Grand Prix standings. Don't replace stock courses. Test CPU pathing, lap counts, results, and progression across every course in a cup.
- **Quick Race.** Let a player pick any installed course, stock or expansion, and start one race without entering a cup. Show which pack a course is from; unavailable content should not appear playable.
- **Start with one proven pack.** Verify one authorized SpaghettiKart-native custom course on Android, then build one small downloadable cup around known-good courses. Reuse [SpaghettiKart's mod formats and metadata](https://github.com/HarbourMasters/SpaghettiKart/blob/main/docs/modding.md); add the catalog and cup metadata separately. Don't assume ROM hacks are compatible. Give packs, cups, and courses stable IDs. Verify package integrity, stage installs so partial downloads never register, and keep the previous working version if an update fails. Removing a pack must not wipe stock saves or earned achievements.

## Touch-only requirement

Physical controllers must not provide a racing input path in the Android fork. Block USB and Bluetooth gamepad driving at the Android input boundary, including both axes and buttons, and remove gamepad control options from the app. Do not change upstream desktop or Switch behavior or interfere with Android's system navigation. On each candidate, verify on-device that connected gamepads cannot steer, accelerate, brake, drift, or use items, and that touch controls still work normally with a gamepad connected. This applies to solo play as well as future multiplayer.

## ROM compatibility

The Android importer currently verifies the supported US `.z64` dump by its exact SHA-1 before extracting assets. Keep that baseline working. Players must supply a compatible dump from their own legally acquired copy of Mario Kart 64. Never distribute ROMs or game files.

- **First: byte order, not region.** Recognize the raw N64 header rather than trusting the filename. Accept standard `.z64`, `.v64`, and `.n64` byte orders for the same supported US data only after normalizing a temporary copy to canonical big-endian and verifying the existing checksum. Do not modify the original or bypass validation. Test known-good variants plus misnamed, truncated, corrupt, and wrong-game inputs; verify extraction and a real race in each accepted format.
- **Then: additional regions and revisions.** [The upstream decomp](https://github.com/n64decomp/mk64/blob/master/README.md) identifies European 1.0 and 1.1 ROMs, but upstream [SpaghettiKart's setup](https://github.com/HarbourMasters/SpaghettiKart/blob/main/README.md) is based on the supported USA dump. European and Japanese support needs separate verified extraction mappings, checksum allowlists, and compatibility tests. Verify import, menus/text, race behavior, and save/mod behavior for each revision before advertising it. Start with one European revision as the first region pilot; investigate Japanese and other known revisions separately. Keep regional expansion out of the next alpha’s critical path.

## Post-alpha quality of life

Stock-track **Quick Race** shipped in Alpha 1. The next alpha targets Race Again, Change Track, and Time Trial splits. Keep stock Quick Race independent of downloadable packs and Grand Prix progress. Later candidates include left/right touch layouts and sensitivity, short DS-style practice missions, and optional Quick Race item presets. Keep Smart Steering and rewind out of this first batch.

## Guest drivers and alternate outfits

- **Keep the original eight intact.** Add guest drivers as independent roster entries with stable IDs, not texture replacements for a stock driver. First prove a ninth selectable driver with original placeholder art on Android. Verify selection, an actual race, HUD and standings, results, and restarting with the chosen driver. Start with an existing weight class instead of rewriting the physics. Then support multiple guests in the same roster.
- **Treat outfits as cosmetics.** Reuse the [Alt Assets approach](https://github.com/HarbourMasters/SpaghettiKart#configuration), adapting it to a per-driver outfit picker rather than a global switch. Outfits can swap portraits, in-race sprites and kart paint without changing the slot, stats or handling. Save selections locally and fall back to the base look if a cosmetic pack is removed. Keep manually installed mods working.
- **Make unlocks visible and permanent.** The garage should show what earns each outfit or guest, such as completing a cup challenge or earning gold. Reuse Local Achievements for the unlock flags. No account, loot boxes, or timed availability. Installing a pack makes its cup and unlock goals available offline.
- **Research before porting.** [Upstream SpaghettiKart](https://github.com/HarbourMasters/SpaghettiKart/blob/main/docs/modding.md) documents current custom drivers as replacements. [Mario Kart 64 PC Ultimate](https://github.com/Ricky69Gameplays69Caballo/Mario-Kart-64-PC-Ultimate) is a source-level lead; confirm that extra drivers can coexist with the stock eight rather than just switching sets. [Hooting Time](https://github.com/HootHootN64/HootingTime/blob/main/ChangeLog) documents 16 playable characters in an N64 ROM hack. Use it as a reference, not a drop-in mod. Verify code and asset permissions before adopting anything.

## Local achievements

Keep the in-game local achievements and cup trophies separate from online accounts. Preserve unlocks across restarts and normal updates, and leave room for achievements tied to expansion cups. Test that canceled races don't unlock finish goals and that replaying a milestone doesn't award it twice.

The local system is the baseline even if it never reports to retroachievements.org. Keep it clearly labeled **Local Achievements**; don't claim official RetroAchievements support, website progress, leaderboards, or Hardcore mode. Official integration is a separate investigation, not a dependency for this work.

## Nearby multiplayer (DS-style)

Keep Mario Kart 64 as the game. Mario Kart DS is the model for how friends find a room and start a race, not a new port or a compatibility target.

- **Host Race → Join Nearby → Ready → Race.** Start on the same Wi-Fi network or a phone hotspot. One phone hosts, friends see the lobby and tap to join, and the host picks a track. No accounts, friend codes, Internet connection, or router setup for nearby play. Each player sees their own kart and uses their own Tour controls.
- **Two phones first, then more.** Prove a full two-player VS race on Android, including a rematch and returning to the lobby. Test three and four next. Treat a larger room as a later feasibility check, not a promised eight-player MK64 mode. Use stock tracks first; before custom courses are selectable, verify that every player has the same pack version and show what's missing rather than silently substituting a track.
- **Test the awkward cases.** Test two phones on a router and on a hotspot, stale lobbies, mismatched builds, a dropped phone, and inconsistent race state. Same-room ease matters; remote play is a separate milestone below, not a launch blocker for nearby play.
- **Technical lead:** [mk64-online](https://github.com/gregoryjayuk/mk64-online) documents two-computer netplay and one full-screen view per player in a SpaghettiKart fork. Audit licensing, source compatibility, and Android behavior before adopting anything. It is evidence to investigate, not proof that our Android fork already supports it.

## Private online rooms (relay)

Support friends in different households as part of SpaghettiKartTour. The target is **Host Online → share room code → Join Online**, with each player using a compatible Android build and their own copy of the game. The relay forwards race traffic; it does not host a copy of the game, stream video, or eliminate latency. Use the existing two-player [mk64-online](https://github.com/gregoryjayuk/mk64-online#online-play-this-fork) relay as a technical reference and verify Android client compatibility before deploying anything.

- **Private pilot:** Start with a dedicated relay and invited testers on separate networks, including mobile data. The goal is a publicly reachable relay with private room codes, not player-hosted port forwarding or public matchmaking.
- **Acceptance:** Complete a stock-track race and rematch from separate networks, confirm matching race state and understandable disconnect behavior, and test steering under real-world latency. Verify larger rooms independently. Keep remote invites private by default; public matchmaking is not required.

