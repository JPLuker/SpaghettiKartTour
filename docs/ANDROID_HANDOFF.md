# SpaghettiKartTour Android: handoff

Read this before changing anything on the Android side. It records where PR #1 (`tour-controls`) stands,
how the code is organised, what has been tested and what still needs Joseph's Pixel.

## Where things stand (2026-12-03, evening)

| | |
|---|---|
| Branch / PR | `tour-controls`, [PR #1](https://github.com/JPLuker/SpaghettiKartTour/pull/1). **Do not merge or publish a release.** |
| Last built commit | `f0dea31` (code is identical to `d49472e`; the later commits only change CI and docs) |
| CI | [Android Build run 47230905230](https://github.com/JPLuker/SpaghettiKartTour/actions/runs/47230905230), attempt 2: green. 19/19 emulator tests passed, plus the host and JVM unit tests. Attempt 1 hung in the apt step and was cancelled. |
| APK | artifact `spaghetti-kart-debug-apk` ([15790170781](https://github.com/JPLuker/SpaghettiKartTour/actions/runs/47230905230/artifacts/15790170781)), arm64. SHA-256 `5040de752ff7f8c96335ac9c4659a4fc9d6d19f6ae55dc4b656ce6b22a14dd4d`. Signed with the public debug key `android/app/tour-debug.keystore` (cert SHA-256 `6780caa6…2504ec`), so it installs over earlier test builds. |
| Screenshots | artifact `ui-screenshots` ([15790430115](https://github.com/JPLuker/SpaghettiKartTour/actions/runs/47230905230/artifacts/15790430115)). Copies are in `docs/android-screenshots/`. They're emulator renders with no ROM, so the layout and type are real, but scenery and faces show their fallbacks (sky gradient, coloured initials). |
| On a Pixel | **None of the last two rounds' work has been on a device.** The previous Pixel test predates the new UI, drift tuning and Reverse. |

The last PR checkpoint comment covers the pass before this one. **This round has no checkpoint comment
yet.** Post one with the details above.

## Hard constraints

- **Desktop and Switch:** don't change them. Every engine change is under `#ifdef __ANDROID__`, and so is every line of the libultraship patch.
- **Touch only:** Android racing is touch only. Gamepad and keyboard input is dropped (`TourPad::poll`, `MainActivity.dispatchKeyEvent`). Don't add a toggle back.
- **Keep:** ROM import, saves, settings and mods must survive an APK update, and app data is never deleted. Keep the native Settings screen. Don't bring back the ImGui port menu or the virtual N64 overlay.
- **Engine:** MK64 is the racing engine. Don't change the camera, rendering, physics or speed values to fix UI problems. SpaghettiKartTour owns the interface.
- **Assets:** ship only original or openly licensed assets, listed in `docs/ASSETS.md`. MK64 art comes only from the player's own `mk64.o2r`, with a graceful fallback.
- **Joseph's attachments:** screenshots he sends are bug evidence, not website assets.

## How the Android layer fits together

**Native (game thread):**
- **`src/port/android/TourMenu.c`, `android_tour_frame()`:** called from `read_controllers()`. It does three things:
  - Classifies the screen: `tour_screen()` → INTRO, TITLE, MODE, DRIVER, COURSE, RACE, PAUSED, RESULTS or OTHER.
  - Publishes a snapshot (`TourBridge.h` `TourSlot`, mirrored in `TourState.kt`). **Keep the two in step.**
  - Applies goals from the UI (`apply_goal`).
- **Goals are direct game actions:** `TOUR_GOAL_START`, `DRIVER_START` and `COURSE_START` each mirror the stock confirm (`setup_game_mode_selected`, the grid's OK, the map OK), then call `func_8009E1C0()`. Also: `RESULT_OPTION` (the Time Trials end menu), `QUIT` (`func_80290338`), `PRACTICE`, `PRACTICE_ITEM`. The older cursor goals (MODE/SUB/DRIVER/CUP/COURSE) remain for selection only.
- **`src/port/android/TourPad.h`:** all race input, host-tested in `android/tests/tour_pad_test.cpp`.
  - Touch steer.
  - Auto-accelerate only after GO (`started`).
  - Drift: the button's R, plus the swipe latch with arming, centring and smoothing.
  - Item flick frames.
  - Hold-to-reverse: B with the stick at y −80, no A.
  - Pause choice, background pause (`backgroundPause()` presses START until paused).
- **`AndroidBridge.cpp`:** the JNI layer. Its main entry is `updateTour(enabled, steer, drift, item, reverse)`, alongside `latchDrift`, `backgroundPause`, `tourState`, `tourGoal`, `tourNames(kind)` (0 cups, 1 tracks, 2 this race's course and cup), `setHudSafeArea` and the Settings bridge.

**Engine edits, all Android-only:**
- **Pause during the intro and countdown:** `race_logic.c` runs the pause check in `RACE_SETUP`/`RACE_STAGING`.
- **`code_80057C60.c`:** tagged HUD groups (`TourHudScope.h`); the native lap and timer are hidden (the app draws them); the ranking portraits are removed.
- **`menu_items.c`:**
  - The stock pause and the Time Trials end-menu option text are hidden.
  - The cup/course intro bars (096/097/098) are not added.
  - GP results and points are one column in portrait.
  - Idle demo races are off.
- **`Game.cpp`:** boot goes straight to `START_MENU`.
- **`android/patches/libultraship-tour-portrait-2d.patch`:** portrait fitting for the tagged 2D groups, applied by CMake.

**Kotlin (`android/app/src/main/java/com/izzy/kart/`):**
- **`MainActivity`:** SDL host. Refreshes every 50 ms; touch-only key handling; Back; pause on `onPause`; `startPractice()`.
- **`TourUi`:** everything drawn over the game:
  - the race HUD row (`RaceHudView`: pause, LAP, TIME);
  - `IntroBannerView`;
  - Drift button and the hidden `DriftZone`;
  - Reverse (`AngledButtonView` hold);
  - results controls, `PracticeCoach`, and `ClassicMenuView`.
- **`ClassicMenuView`:** the app's own screens: title, Game Select (two modes, then class or Begin/Records), driver picker, course picker, pause. Back is always top-left and Settings top-right. Controls sit on the left in landscape and at the bottom in portrait.
- **`UiKit` / `CourseBackdrop`:**
  - Barlow fonts (`res/font`, OFL notice in `assets/licenses`).
  - Angled buttons, icons, panels.
  - The 16-course crossfading backdrop from the player's previews.
- **Other files:**
  - `Brand.kt`: wordmark, checker band.
  - `MenuArt.kt`: o2r texture decoder, including CI8 karts (no longer used on the title).
  - `TourGesture.java`: drag steering with a slight expo curve, and flick/tap recognition on the last 180 ms of motion.
  - `GestureSurface.kt`.
  - `SettingsScreen.kt` / `GameSettings.kt`: sections Controls, Display, Audio, Gameplay, Data, Advanced.
  - `LauncherActivity.kt` / `GameAssets.kt`: ROM import and extraction, re-extracting only when the recipes change.
  - `RomImport.kt`: .z64, .v64 and .n64 normalised to the USA SHA-1.

## What landed this round (not yet seen on a Pixel)

1. **Own UI:**
   - Title is one composed shot (Luigi Raceway preview, wordmark, PLAY, gear).
   - Game Select has two big angled actions, Grand Prix and Time Trials, then 50/100/150cc (+ Mirror if unlocked) or Begin/Records. No 1P tile, no stock sprites.
   - Rotating HUD-free course views behind the menus.
   - Driver and course pickers, pause and results in the same style.
2. **Race HUD:**
   - Pause, LAP n/3 and TIME in one safe-area row. TIME shows the completed lap time in gold while the game flashes it.
   - Place and minimap stay native.
   - One compact intro banner replaces the two black bars, and is hidden 0.9 s into staging.
3. **Drift area hidden:** the swipe-drift area draws nothing in races (Joseph chose an "invisible drift zone", NFS-mobile style). Practice Drive reveals it as "Swipe ↓ to drift" and turns it green with "DRIFTING" when the game reports the drift.
4. **Drift feel:**
   - **Arming:** a swipe made while straight arms the drift. It hops once steering passes 24, so MK64 actually drifts, or gives a plain 3-poll hop after 15 polls.
   - **Brief centring:** the drift now needs 12 polls under 12 to count as straightened (it was 4), so a pass through the middle doesn't drop it.
   - **Smoothing:** while R is held, and for 6 polls after, the stick moves at most 40 per poll. Ordinary steering is untouched.
   - **Drag curve:** `0.6t + 0.4t²`, with the same full lock.
5. **Reverse:** appears after 0.4 s at speed ≤ 6 (speedometer scale) and hides 0.7 s above 14. It stays while held. Held, it sends B with the stick pulled back, keeps steering live, and sends no A and no drift. It never works before GO, and is cleared on pause, restart or background.
6. **CI screenshots:** the emulator writes PNGs (`ScreenshotTest`); CI uploads them and also prints them base64 in the log, between `SHOT-BEGIN`/`SHOT-END`.

### Problems visible in the emulator screenshots (fix next)

- **Portrait menus:** controls are packed at the very bottom, under a large empty area. With real scenery it may read better, but the heading is small and the stack sits low. Consider moving it up about 10% and enlarging the heading.
- **Driver picker:** the GO button's second line (driver and weight) doesn't show, because it only appears on buttons taller than 64 dp. Names under the faces are small and touch the card edge.
- **HUD row in landscape:** the pills and pause look small next to the Drift/Reverse controls; check this on the Pixel. The harness left the lap-time slot at 0, so TIME rendered as a gold "LAP 0'00\"00". In the game the slot is −1 unless the game is flashing a lap; still, confirm it on a device.

## Needs the Pixel (both orientations)

1. **Fresh install:** Choose ROM, then extraction, then title with PLAY. Also a relaunch with the ROM already imported: no boot movies.
2. **Menus:**
   - PLAY → Grand Prix → 150cc goes straight to driver select.
   - GO goes straight to the course screen.
   - Cup, then START CUP goes straight into the race.
   - Time Trials: Begin, and Records opening the stock Data screen.
   - No stock menu showing through or flashing at any step.
3. **Backdrops:** the course views from real data crossfade and look acceptable at full bleed (they're 128×78 previews scaled up).
4. **Race start:**
   - The intro banner shows the course and cup, then clears before the countdown.
   - Pause and Back work during the intro and 3-2-1.
   - No auto-accelerate before GO.
5. **Drifting:** the same corner at the same entry speed with a regular turn, the button drift and the swipe drift. Check line control, brief centring, an earned mini-turbo, and that sharp steering never hops.
6. **Items:** forward and backward flicks (green shell, banana), including while steering with the other thumb.
7. **Reverse:** at 150cc, drive nose-first into a wall, hold Reverse, steer clear, release, and drive off without restarting.
8. **Background and pause:**
   - App switch and lock/unlock mid-race show the pause menu; Resume continues.
   - A screenshot doesn't pause and doesn't expose stock UI.
   - Pause → Settings → back returns to the frozen pause screen.
9. **Results:**
   - GP: Next Race through all four races, then Continue.
   - Back mid-cup asks before quitting.
   - Time Trials end-menu buttons.
   - **A full cup has never been completed on a device.**
10. **Practice Drive:** from Settings › Controls, opened from the title. Steer, then drift (the area lights up), then a shell forward and one behind. It ends after two laps at most, with no record saved.
11. **Saves and settings:** survive installing this APK over the previous one.

## Speed classes: research and recommendations (no speed values changed)

Keep 50/100/150cc (and Mirror when unlocked).

**How Mario Kart Tour handles classes:**
- It labels them by feel: 50cc "leisurely", 100cc "fast", 150cc "very fast", 200cc "too fast".
- It ships assists rather than per-class physics changes:
  - Smart Steering keeps karts off walls, with adjustable intensity.
  - Auto-item.
  - Manual Drift as an opt-in.
  - Gyro.
- Its races are two laps.

**Recommendations:**

1. **Name the classes by feel** in Game Select (our subtitles are already "Relaxed / Quicker / Full speed").
2. **Steering sensitivity per class** (default 100% at 50cc, about 90% at 150cc), so the same thumb travel doesn't over-rotate at speed. This is a touch-mapping change only.
3. **An optional wall-assist** (Tour's Smart Steering), on by default at 50cc only. A small corrective stick nudge near walls; it changes no physics values. It needs a reliable wall-distance signal from the game: investigate the collision data first.
4. Keep MK64's **three laps and race rules**. Don't copy Tour's two laps.
5. **Show spark colour or charge state** near the Drift control during drifts, so a mini-turbo is readable on a phone without changing how it's earned.

## Next work, in order

1. **Pixel pass** on the list above. Fix what it finds before adding anything new.
2. **Polish from the screenshots** (the section above).
3. **Post the PR checkpoint** for this round.
4. **Deferred QoL batch:** remember the last driver and class, skip the flyover on retries, one-tap Next Race from pause, Quick Race / Race Again.
5. **Regional ROM revisions** (Europe first). Only after the extraction mapping and real boot/race tests pass.
6. **Guest drivers:** post-launch, local mods only. No official guest roster and no new character art.

## Running the checks locally

- **Host tests:** use the commands under "Test Tour input, road guide and portrait HUD" in `.github/workflows/android-compile.yml`. The HUD test needs the libultraship patch applied. Revert it afterwards so the submodule stays clean.
- **Kotlin and native builds:** only in CI. This environment has no Gradle download access or NDK.
- **CI monitoring:** cancel stale runs on the branch. If Maven returns 429 or apt hangs, rerun.
- **PR merge conflicts:** if the PR shows `mergeable_state: dirty`, merge `origin/main` (README conflicts so far). Otherwise the `pull_request` workflows don't start.
