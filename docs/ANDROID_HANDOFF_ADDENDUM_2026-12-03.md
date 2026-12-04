# Spaghetti Kart Tour Android handoff
**Latest Pixel feedback and pre-alpha priorities · December 3, 2026 (Eastern)**

Continue on `tour-controls` in [PR #1](https://github.com/JPLuker/SpaghettiKartTour/pull/1). Read the existing [Android handoff](https://github.com/JPLuker/SpaghettiKartTour/blob/72ae83730b4c499106334acf8f52823fb1d2eca9/docs/ANDROID_HANDOFF.md) first for the code map and earlier tests. This addendum supersedes its older device-test notes and the old post-alpha scheduling of local achievements. Pull the latest branch head before editing. Don't merge PR #1 or publish a public release.

**Baseline:** The Pixel feedback below is for the [ARM64 debug APK](https://github.com/JPLuker/SpaghettiKartTour/actions/runs/47230905230/artifacts/15790170781) from `f0dea3134c392f4030b50d381406a21eb68371ac`. Claude's documentation-only checkpoint was `72ae83730b4c499106334acf8f52823fb1d2eca9` when checked. Android CI passed on the APK commit; the physical-device findings below are newer than the emulator notes. The approved logo is **not** in that APK; the implementation is in [PR #2](https://github.com/JPLuker/SpaghettiKartTour/pull/2), targeting `tour-controls`.

## 1. Driving: release drift reliably; give Reverse a fixed home

- **Confirmed Pixel symptom:** Holding the on-screen Drift button starts a drift, but lifting the finger repeatedly left the kart drifting long enough to send Joseph into a wall. Don't explain this away as technique. Reproduce button drift separately from swipe drift (with both enabled, then button only). Trace Android touch release/cancel, `TourUi`/JNI, and the native R input through `TourPad`. Identify whether it's stale button input, a swipe latch, or native drift exit. The button's release must clear its held input immediately and must not leave or create a latch. Clear it on touch cancellation, focus/pause/restart, and app backgrounding. Preserve any genuine, short steering transition and earned mini-turbo; don't change the handling model or disable swipe drift to mask the bug.
- **Reverse:** Remove the speed-based show/hide logic. Keep a clearly labelled, fixed **hold-to-Reverse** button at **bottom right** in active gameplay. Give it its own hit area, distinct from Drift and item/steering gestures in both orientations. Keep the normal brake/back-up input and steering while held; suppress auto-acceleration while held and restore it on release. It must never drive before GO and must release on cancel, pause, restart, or backgrounding. No speed-triggered popups.
- **Regression checks:** Hold, lift and regain normal steering through the same corner; retry with both drift methods enabled; verify no unintended hop in normal steering and no loss of an earned boost. At 150cc, drive nose-first into a wall, hold Reverse, steer out, release, and continue. Confirm item flicks still work forward and backward. Add host/input tests for the release path and UI tests for stable Reverse placement, then validate on the Pixel.
- **Mini-turbo context:** MK64 does not award a boost just for sustaining a drift. It charges with counter-steering and pays out on drift exit once charged. Keep normal MK64 behavior in this pass; a charged drift that fails to boost should be tracked separately from an uncharged drift. Do not add Tour-style automatic charge implicitly.

## 2. Menus, course art, and branding

Joseph likes this direction. Keep the new touch-first UI; fix the visual alignment and presentation rather than replacing it wholesale.

- **Center the portrait layouts:** Review the title, driver picker, and cup picker. Screenshots show a lot of unused space at the top and controls packed low; action labels such as **GO** and **START CUP** are left-heavy. Center the main action labels within the slanted buttons and align each screen's control group as a whole within the safe area. Keep deliberate asymmetry in landscape if it works. Check gesture/navigation insets and comfortable thumb reach, not just numeric centering.
- **Sharper art:** The current 128×78 course previews are too soft when stretched full-screen. Prefer sharp, HUD-free scenery rendered or captured from the player's own game data where feasible, with deliberate crops for each orientation. Don't blow up tiny previews or stack heavy blur on them. Use a clean fallback if a good-resolution scene is unavailable. Don't bundle ROM-derived images or use Joseph's screenshots as shipping assets.
- **Cup picker:** Replace the feeling of two separate lists stacked together. Proposed direction: four recognizable cup icons, one focused preview for the selected cup, its four tracks grouped as a single list, and one centered **Start Cup** button. Keep the route direct and the selected state obvious; preview, list, and button must all refer to the same cup without returning to stock menus.
- **Practice Drive:** Move the tutorial out of Settings onto the main Game Select screen, **directly below Time Trials**. It's its own menu entry, not a submenu inside Time Trials. Reuse the existing walkthrough and verify the return path; practice must not write race records or award Grand Prix achievements.
- **Logo and typography:** Integrate the approved transparent wordmark from PR #2 for startup, title and first-run setup. Check the exact branch diff before bringing it in so newer work is preserved. Keep the website's branding; no website edit is needed for this handoff. Retain Barlow where it works, and replace or adjust type only where it improves hierarchy, fit, or legibility. Avoid changing the launcher icon in this pass unless separately requested.

## 3. Local Achievements must ship before Android alpha

Update the internal roadmap to put **Local Achievements before alpha**, independent of packs, multiplayer, and official RetroAchievements integration. Use the [Mario Kart 64 RetroAchievements set](https://retroachievements.org/game/10078) as a reference for challenge ideas, not as a package to copy. Make our own names, descriptions, badges, and game-native unlock rules. No accounts, online sync, official points, leaderboards, or Hardcore mode.

**Start with rules grounded in single-player results:**

- Four stock cups × 50cc, 100cc and 150cc gold trophies (12). Add four Mirror/EXTRA trophies and an all-16-gold milestone once the Mirror class identity, unlock and result paths are verified. Treat Mirror as a layout variant, not a faster class.
- A perfect Grand Prix (36 points); extend to class-specific or driver-and-cup perfect runs once the finale reliably reports the driver, cup, class, and score. The reference set has eight driver/cup challenges spanning the stock roster. Use their structure as inspiration, not a copy of the set.
- First rocket start and first earned mini-turbo in a real race once Android can reliably see the actual gameplay events. Do not infer a boost from a button press, swipe, or UI animation.
- Time Trial milestones and personal bests fit the offline scope. Add staff ghost unlocks/defeats if the stock ghost path can be verified. Consider a mushroom-free target time for each of the 16 courses once controls and speed research are settled; calibrate for this build rather than importing N64 target times wholesale.

**Defer, not required for alpha:** full-cup zero-wall challenges, unusual reverse finishes, exploit shortcuts, A+B camera tricks, and ranks or powers tracked by complex per-race event histories. Clean traffic runs, drafting, comebacks and legitimate shortcuts are later candidates if they can be verified reliably and feel fair on touch.

**Definition of done for alpha:** an offline progress screen and one-time unlock notifications; persistent progress across restart and normal APK updates; no awards from canceled races, practice, or interrupted cups; no duplicates after replay or retry. Prefer committed race/cup results for race/cup achievements. Test at least one Cup completion through all four races on a real Android device.

## Scope and handback

- Keep 50/100/150cc, and Mirror when unlocked. Previously requested Tour speed comparison is **research only** for this pass: do not alter speed tables or racing physics to resolve menu or input bugs.
- Optional Wii Wheel-style phone tilt is a follow-up, not a replacement for swipe and not a reason to add external controller support. Swipe stays default.
- Android is touch-first. Preserve ROM import, saves, settings, mods, engine/camera behavior, and desktop/Switch behavior. Keep new gameplay code Android-scoped. Respect the existing asset rules.
- Check portrait and landscape. Include screenshot evidence for the menu layouts, a full-cup/Time Trials path, an upgrade over the last APK, and an explicit Pixel checklist. When ready for a test build, report the exact head, Android CI result, and installable ARM64 artifact; don't conflate emulator results with physical-device verification.
