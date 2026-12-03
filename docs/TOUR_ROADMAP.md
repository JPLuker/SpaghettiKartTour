# SpaghettiKartTour roadmap

These are planned features, not features in a released APK. Finish and verify the touch-first Android build before starting expansions: normal installation, ROM import, steering in a real race, touch menus, and both orientations. Keep the original MK64 controls available through physical controllers and preserve the original cups, racing physics, saves, and manually installed mods.

## Downloadable expansions

The goal is for a community track pack to feel like an expansion, not a collection of files the player has to move around.

- **Discover and install in-game.** An Expansions screen lists approved packs with their creator, included tracks and cups, download size, and compatibility. Show download progress, retry on failure, and let players update or remove a pack. Installed packs remain playable offline. Ship only packs the creators permit us to distribute; no ROMs or unlicensed game assets.
- **Grand Prix.** Installing a pack adds its named cups alongside the stock cups. A cup specifies an ordered course list and plays end to end with the normal Grand Prix standings. Don't replace stock courses. Test CPU pathing, lap counts, results, and progression across every course in a cup.
- **Quick Race.** Let a player pick any installed course, stock or expansion, and start one race without entering a cup. Show which pack a course is from; unavailable content should not appear playable.
- **Start with one proven pack.** Verify one authorized SpaghettiKart-native custom course on Android, then build one small downloadable cup around known-good courses. Reuse [SpaghettiKart's mod formats and metadata](https://github.com/HarbourMasters/SpaghettiKart/blob/main/docs/modding.md); add the catalog and cup metadata separately. Don't assume ROM hacks are compatible. Give packs, cups, and courses stable IDs. Verify package integrity, stage installs so partial downloads never register, and keep the previous working version if an update fails. Removing a pack must not wipe stock saves or earned achievements.

## Local achievements

Add an in-game Achievements screen and unlock notifications. An account or internet connection must not be required, and unlocks should persist across app restarts and normal updates. Start with a small set of game-native goals (for example, finishing a cup or earning gold) and leave room for achievements tied to particular expansion cups. Test that canceled races don't unlock finish goals and that replaying a milestone doesn't award it twice.

The local system is the baseline even if it never reports to retroachievements.org. Keep it clearly labeled **Local Achievements**; don't claim official RetroAchievements support, website progress, leaderboards, or Hardcore mode. Official integration is a separate investigation, not a dependency for this work.

## Suggested order

1. Verify the touch-first Android APK in an actual race.
2. Prove one custom course on Android and expose it in Quick Race.
3. Add a downloadable pack and play its Grand Prix cup end to end.
4. Add and verify local achievements. The achievement UI and save format need not depend on expansion downloads.
