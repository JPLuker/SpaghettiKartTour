# SpaghettiKartTour Android: handoff

Read this before changing anything on the Android side. It records where PR #1 (`tour-controls`) stands,
how the code is organised, what has been tested and what still needs Joseph's Pixel.

## Revision after released 1105 (2026-12-08)

Joseph's 1105 Pixel report (`playtests/1105-pixel-2026-12-08.md` at 9ad6ecf in the private feed
repository, read there, not copied here). Three fixes, nothing else changed.

- **Practice Drive: no mushroom before the item lesson.** 1105 showed the mushroom control on the
  very first panel ("Your kart goes on its own at GO").
  - Cause: 1105's lock was on the wrong path. `func_8005995C` gives mushrooms to the players
    flagged by `D_80165890`, not to player one in Time Trials. Player one's three mushrooms come
    through the item window: HUD init (`init_hud_one_player`) sets `D_80165888`,
    `func_8007B254` seeds the window with `ITEM_TRIPLE_MUSHROOM`, and `func_8007B34C` copies the
    window into the held item every frame. 1105's host test proved the wrong path.
  - Fix, in three layers:
    - the game: `tour_practice_hold_tt_items` (TourMenu.c), called at the top of
      `func_8007B34C`, clears `D_80165888` for player one while Practice Drive holds items, so
      the window is never seeded and nothing is held;
    - the HUD and what the app is told: `draw_item_window` draws nothing, and
      `tour_usable_item` / `tour_item_rolling` report nothing, while items are held back;
    - the app: TourUi shows the item box in Practice Drive only once the coach's item lesson has
      begun (`PracticeCoach.itemsOpen`: FORWARD, BACK, DONE), whatever the game reports.
  - The item lesson still hands over its green shell (`practice_item_goal`), which releases the
    lock. Both entry points (Game Select and the tutorial offer) are the same game action.
    Normal Time Trials and Grand Prix are unchanged: the gate is a no-op outside Practice Drive.
  - Tests: `tour_practice_window_test.c` copies `func_8007B254` and the gate verbatim and runs
    the window's per-frame copy (normal Time Trials holds the triple mushroom; a locked practice
    holds nothing for 600 frames, with no re-seed after unlocking; never gated outside practice),
    in both builds, and fails with a no-op gate. CI also checks the call sits before the window
    is read in `func_8007B34C`. ClassicMenuTest drives the real coach through READY, STEER,
    DRIFT and FORWARD with a mushroom reported: no item box until FORWARD, then the shell's.
  - Screenshots: `18_practice_opening_*` (the opening panel, no item control) and
    `18b_practice_item_lesson_*` (the item lesson with the shell's item box).
- **Settings, readable at handset size.** Its own dark, high-contrast palette (Android's automatic
  dark mode is off for it), 19 sp labels, 16 sp help text, gold 17 sp headings, ON/OFF toggles
  that say their state in words and colour (TalkBack reads them as switches), picked choices and
  tabs in solid gold with a tick, choices that wrap instead of scrolling off the edge, 48 dp
  touch targets, more spacing, and one column at most 760 dp wide in landscape.
  - SettingsScreenTest opens the real screen over the launcher, in portrait and landscape, and
    for every section checks all text (at least 14 sp, nothing cut short or off the edge,
    contrast at least 4.5:1 against what it sits on), all controls (48 dp, on screen, none
    overlapping) and that automatic dark mode is off. The palette itself reaches 7:1.
  - Screenshots: `19_settings_<n>_<section>_*`, top and end of each section, both orientations,
    from the real dialog on the emulator.
- **Title cover: blocked on cleared art.** The default is still the project's branded cover; the
  stripes are not the fix Joseph asked for. No project-owned or redistribution-cleared, non-AI
  full-bleed race scene exists:
  - nothing in this repository is one (the wordmark, the launcher icon and the upstream macOS
    icon layer are logos, not scenes);
  - this build environment cannot reach outside art libraries (OpenGameArt, Wikimedia Commons
    and kenney.nl are blocked), so none could be found or vetted here;
  - the obvious open-source kart art (SuperTuxKart) is licensed per file, mixes licences that
    don't combine, and carries its own characters' marks, so it isn't one cleared picture;
  - AI-made art, MK64 captures and ROM data are excluded.
  What landed instead: a bundled-cover slot. A picture at `assets/title/cover.webp` with
  `assets/title/PROVENANCE.md` (author, source, licence, "AI-generated: no") becomes the default
  cover with no code change; the player's own picture still comes first. CI step "Check the title
  cover's provenance" refuses a bundled cover without that record. To unblock: Joseph supplies or
  commissions a cleared picture (the MK64 group-race still as a composition reference only).
- **In-place upgrade from 1105:** see the candidate's report in PR #1 for the exact run.

## Revision after released 1104 (2026-12-07, night)

Joseph's 1104 Pixel reports (`playtests/1104-pixel-2026-12-07.md`, and the later title note at
d03347d in the private feed repository; summaries relayed, not read from here).

- **Setup is one flow:** Checking ROM, then Preparing, then Ready, then the title. The course-art
  capture step is gone from first run, from updates and from startup:
  - removed: the setup job's ART phase, its notifications ("Preparing course art", "Course art
    incomplete"), the launcher's hand-off to the game mid-extraction, the setup cover over the
    game, the off-screen game, the capture pass (SceneryPass, CourseArt, SceneStore,
    OffscreenSurface) and the art's prefs and keys;
  - CI step "Check setup has no course-art step" fails if any of it comes back;
  - left dormant, with no caller: the vendored SDL glue's detached mode (`org/libsdl`) and the
    engine's capture hooks (TourCapture.cpp, `start_scenery`, the showcase camera);
  - an install updated from 1104 keeps its old still caches (`scenes`..`scenes4`) and art prefs
    untouched; nothing reads them.
- **Course and cup previews:** each course is a card the app draws itself (`CourseCards`): the
  cup's colour over the brand navy, stripes, checker band, course and cup in Barlow. They ship in
  every build and work offline from the first launch. Rotation is unchanged (2.5 s, 0.3 s fade),
  and so is the Game Select and cup picker layout. The cup symbols still come from the player's
  own game data.
- **Not in the build:** no course stills, captures or game imagery (docs/ASSETS.md). No cleared
  course stills exist, so cards stand in.
- **Title (Joseph's confirmed layout):** one cover, edge to edge.
  - The logo and an understated TAP TO START are grouped low: on the left in landscape, centred
    in portrait. A subtle scrim sits under them.
  - A tap anywhere starts and goes to Game Select. Settings and Achievements stay at the top
    right.
  - TalkBack: one "tap to start" button, with Settings and Achievements as its actions.
  - The default cover is the project's own (brand navy, stripes, checker band, wordmark).
  - **Settings › Display › Title picture** lets Joseph pick his 640x480 still on the phone. It is
    copied into the app's private files, never shipped or uploaded; **Default title picture**
    removes the copy.
  - Landscape crops top and bottom only (more sky than road). Portrait keeps the whole width (no
    racer cut), with the picture's sky colour carried up and road colour carried down.
- **Tutorial (Practice Drive), two fixes; everything else unchanged:**
  - From Game Select or the tutorial offer (the same game action), only the loading cover shows
    until the race is running. The game's course screen is never seen (`TOUR_SLOT_PRACTICE_LOADING`).
  - Time Trials' three mushrooms are held back in Practice Drive until the item lesson gives its
    green shell (`tour_practice_holds_items` in the game's own grant `func_8005995C`). No item box
    or item window shows before the lesson. Other Time Trials races and Grand Prix are unchanged
    (`tour_practice_items_test.c`, both builds).
    **Wrong path, corrected after 1105:** `func_8005995C` is not where player one's Time Trials
    mushrooms come from, so 1105 still showed them; see the revision after released 1105.
- **Tests:**
  - StartupFlowTest at LauncherActivity: an 1104-updated install opens the game directly (no job,
    no art, nothing new in the shade); setup goes Preparing, Ready, game; no notification
    mentions course art; the tutorial offer's Start is Practice Drive's action.
  - MenuFallbackTest: built-in art with no cache, and old caches untouched and never shown.
  - ClassicMenuTest: the title cover (tap anywhere, icons, low group, crops, accessibility), the
    loading cover, and the full Practice Drive transition through TourUi.
  - TitleArtTest; UpgradeDataTest (menus started before checking data).
- **Needs the Pixel:**
  - Joseph's own still on the title (only a synthetic stand-in in CI);
  - the real Practice Drive transition and item lesson with game data;
  - the real cup symbols.

## Tester candidate after private build 1103 (2026-12-07, evening)

Baseline: private build 1103 from `ffea5b1`, on top of which this adds one commit. The Pixel report
is `playtests/1103-pixel-2026-12-07.md` in the private feed repository (not read from here; the
brief was relayed).

- **Course pictures (title, cup and course previews):**
  - Framed stills from the player's own game again, taken once by setup's course-art pass. Each
    cup course is opened as a muted Time Trials run to its grid, framed by the showcase camera
    (`TourShowcaseCamera`, GameCamera.cpp), with the HUD and intro hidden, then quit; nothing is
    saved.
  - d9e0ab6 had switched that pass off and enlarged the ROM's 128x78 previews instead; the 1103
    report rejected those as blurry.
  - The art surface is now always landscape, so every still is shot wide for the cards. Stills are
    kept at most 1440 px wide and drawn filtered at the card's size.
  - A course with no still gets the cup card. The ROM previews are no longer drawn in menus.
  - A new scene folder (`scenes4`) and new attempt keys mean an upgraded install takes the stills
    once after the update, under setup's cover. The older folders (`scenes`, `scenes2`, `scenes3`)
    are kept as they are; they are never read, so their pictures never show.
  - **An update never holds the player from the menus** (`ArtPolicy`, review of f27344d):
    - waiting for the game's menus is limited to 45 s, each course to 20 s, the pass to 150 s, and
      the way home to 15 s;
    - the cover has **Skip for now**, which quits any run in progress and goes back to the title;
    - missing pictures go straight to the menus (cup cards), with nothing to tap;
    - an update's art leaves no notification, even when it ends with the app in the background;
    - at most two automatic tries (`CourseArt.MAX_ATTEMPTS`).
  - First setup keeps its Retry / Continue screen and its "open the game" notice.
- **Upgrade data check:** `UpgradeDataTest` seeds `scenes2` and a real still in `scenes3`.
  `verify` starts the updated SceneStore and draws the title and a cup picker before checking
  anything: both files must be intact, and the old still must not show.
- **Not verified from here:** the showcase camera's framing per course needs game data. CI has
  none, so its fixtures are synthetic. The first real look is on a phone with the game.
- **Previews:** 2.5 s per still, 0.3 s fade, courses without a still skipped (`PictureMath`).
- **Cup symbols:** each is centred by its visible pixels inside the crop box, at one shared scale
  (the tiles' transparent padding is uneven). Checked with fixture tiles; the real tiles need game
  data.
- **Game Select:** Quick Race and Multiplayer are greyed, gold-tagged COMING SOON placeholders with
  no tap target. There is one Multiplayer entry; Local and Online are for its future submenu.
  Practice Drive's subtitle now says it's the tutorial.
- **Startup update check** (tester builds with a saved token only): one quiet background check at
  start, at most every 15 minutes. It only ever brings up a verified newer build, once per version,
  on a calm title or Game Select. Install stays confirmed by the tester, and Settings › Check for
  updates is unchanged (`StartupPrompts`, `TesterUpdateDialog.offer`).
- **Tutorial offer:** once per install, on the first calm Game Select after setup: "New to Kart
  Tour?", **Start tutorial** (Practice Drive, the same path as its button) or **Not now**.
  Upgraded installs see it once too. It isn't offered from the title, because starting a run from
  the title has fallen into character select on the Pixel (see `start_scenery`).

## Device safety gate on `0d07cf4` (2026-12-06, after midnight)

- **What was wrong:** `upgrade_check.sh` uninstalled `com.izzy.kart.tour.debug` on whatever
  `adb` reached, and `build_tester_apk.sh` ran it (and the connected tests) whenever any device
  answered `adb get-state`. A plugged-in Pixel would have lost its real saves.
- **The gate:** `android/tests/require_disposable_emulator.sh` passes only when:
  - `TOUR_DISPOSABLE_EMULATOR=yes-erase-app-data` is set (an explicit opt-in);
  - exactly one target is attached, in the `device` state (none, two, offline or
    unauthorized are refused; an `ANDROID_SERIAL` must match it);
  - that target is an emulator: serial `emulator-<port>`, `ro.kernel.qemu` or `ro.boot.qemu` = 1,
    and `ro.hardware` ranchu or goldfish.
  It prints the serial; it runs only `adb devices` and `getprop`.
- **Who uses it:**
  - `upgrade_check.sh` and `verify_installed_apk.sh` call it first and pin every adb call to the
    serial;
  - `on_disposable_emulator.sh <cmd>` runs a command (Gradle connected/install tasks, adb) with
    `ANDROID_SERIAL` pinned, or refuses;
  - `build_tester_apk.sh` builds only, by default; with the opt-in, it checks the target before
    building and again right before the first device step.
  - All three emulator steps (public `build-android` with its screenshot line, `tester-feed-check`,
    the private workflow) set the opt-in for the emulator they start, run the gate first, and
    wrap every device line. `device_steps.py` enforces this in both workflow checkers.
- **Regressions:** `test_device_guard.py` runs each device-changing script against a fake adb:
  13 unsafe targets, zero adb changes and no Gradle start in every case; a real emulator passes
  and is pinned. `test_workflow_checks.py` gained 12 workflow mutations.
- **Results threshold:** `check_instrumentation_results.py` now needs 40 tests *passed*; skipped
  ones don't count. A mostly skipped suite (10 of 46 passed) used to pass and now fails.

## Private tester build, update check and signer audit (2026-12-06, late night)

- **Private workflow:** `tools/tester-feed/private-tester-build.yml` is the complete private-only
  workflow for `JPLuker/SpaghettiKartTour-TesterFeed`. It isn't installed there; that's the
  owner's step. In brief:
  - a guard job that fails outside that private repository;
  - `contents: read`, no secrets, the exact source commit and no persisted checkout credentials;
  - builds spaghetti.o2r and the APK, and checks the APK is signed, feed-enabled and the right
    version;
  - runs the full instrumentation suite and the update check on the exact file, and checks the
    results;
  - only then uploads a private artifact with a build record.
- **How the workflow is checked:** `check_private_tester_workflow.py` and its mutation self-test
  `test_workflow_checks.py` run in public CI.
- **Two-version update check** (`android/tests/upgrade_check.sh` with `UpgradeDataTest`):
  - install A and seed synthetic data, then update to B in place: the data survives;
  - downgrade and other-signer installs are refused;
  - a v3 key rotation to a fixture key updates in place.
  - It runs on the feed-enabled build in `tester-feed-check` and in the private workflow.
- **Signer audit:** every review APK since 2026-12-03 is signed by the public debug cert
  `6780caa6…2504ec` (from each run's own log). What's installed on the Pixel isn't verified from
  here. Options for a stronger signer are in `docs/TESTER_UPDATES.md`.

## Review gate on `2919493`: one config per tested APK, no public tester APKs (2026-12-06, night)

- **The problem:** the APK CI packaged and the APK it installed for testing were built with
  different settings. The emulator step rebuilt without the version code, commit or feed
  setting.
- **The fix:**
  - Each job now writes its settings to `$GITHUB_ENV` once.
  - The APK is copied, not moved, so Gradle's output stays in place.
  - The tests are tied to the exact file (`verify_build_output.sh`, `BuildUnderTestTest`,
    `verify_installed_apk.sh`).
- **Feed-enabled builds are kept private:**
  - The feed-enabled build is tested in its own job (`tester-feed-check`) and never uploaded.
  - The public job refuses to upload any APK that carries the feed.
  - The private build path is in `tools/tester-feed/PRIVATE_BUILD.md`.
- **Removed:** the `tester_feed` input of the public workflow.

## Private tester feed and review fixes (2026-12-06, late)

These notes win over the sections below where they differ. The Step 2 status table and Pixel
checklist below still stand.

- **Tester updates now use the private feed.** Details are in `docs/TESTER_UPDATES.md`.
  - `JPLuker/SpaghettiKartTour-TesterFeed` is read through GitHub's API with each tester's own
    fine-grained token (Settings › Data › Tester access, Keystore-encrypted).
  - The token goes only to the exact feed and release-asset addresses of that repository, and
    never through a redirect.
  - Only hand-started tester builds (`tester_feed: true`) carry the feed address and public key.
    This review build doesn't, so Check for updates says "not set up" and sends nothing.
- **Update dialog (review finding):** each dialog is now its own attempt. Before, dismissed and
  reopened dialogs shared one cache folder and a global install listener.
  - Each attempt has its own folder, cancel flag and session listener.
  - Closing the dialog, or its screen going away, cancels the download, drops the install and
    deletes the files.
  - A session whose dialog is gone is abandoned rather than shown. Rotation keeps the attempt.
  - Covered by `TesterUpdateDialogTest`.
- **Course art when the player leaves in the first moments of extraction.** It doesn't carry on
  by itself in this case, and isn't claimed to.
  - Before `LauncherActivity` hands setup to the game screen (at 2% of extraction, a few
    seconds), there is no game screen. Android won't let the app open one from the background.
  - If the player leaves in that window, extraction still finishes in the background. The art
    step then ends after 10 s with no game screen, with "Course art waits for you: open the game
    and it makes the course pictures before the title".
  - That uses up no try. The next time the game opens, it makes only the missing pictures
    before the title.
  - The launcher now says so on the extraction screen until the handoff.
  - `SetupDeferralTest` checks the deferral, the unused try and that the art is still due. The
    game's own resume can't run without game data.
  - Leaving **after** the handoff is the uninterrupted case.

## Step 2 consolidated review (2026-12-06, evening): status of every item

Reconciled from `b6b983e` against the code and tests. There are no open GitHub issues; the open
items are the ones in this handoff. These notes win over older sections below.

- **Implemented** means in the code at this head.
- **Automated** means a test in CI checks it: host tests run the game's own code, emulator tests
  run the Android layer. **No automated test uses real game data**, since CI has no ROM.
- **Pixel** means it can only be confirmed on the device with a ROM.

| Item | Implemented | Automated | Pixel |
|---|---|---|---|
| Course art in the background and with the phone locked; one notification; same job on return (once the game screen has taken over, a few seconds into extraction; leaving before that defers the art to the next open, see above) | yes: off-screen game (SDLActivity detached), `TourCapture.cpp`, `SetupJob.ART` | `OffscreenArtTest` (frames flow with the screen off, read before the swap, stored upright), `SceneryPassTest`, setup screenshots | first run with Home and lock; the slideshow is sharp before any race and after Back/relaunch (a fallback is a fail) |
| Upgrade prepares only missing art, then the title waits for Play | yes: `CourseArt.missing`, `SceneryPass` | `SceneryPassTest` | over-install on the Pixel |
| GP results: Next Race only when ready, one advance per tap | yes: `next_race_*`, `ResultsView` | `tour_next_race_engine_test` (5200 runs of the real `func_800AC458`), `ResultsTest.nextRaceOnlyWhenOneTapMovesOn` | a full four-race cup |
| Lost race: native Retry / Quit Cup, no stale race visuals behind menus | yes: `GOAL_RESULT_OPTION`, menu cover | `ResultsTest.lostGrandPrixRaceOffersRetryAndQuitCup`, `MenuFallbackTest` | lose a race and use both |
| Finish-place report (apparent 1st paid as 2nd) | diagnostics only, no behaviour change: see below | `tour_gp_place_test`, `tour_place_check_test` | one cup with Race diagnostics on, then share the log |
| HUD, portrait and landscape: place at top, minimap left | yes | `HudRowTest.rowFitsAndMinimapIsLeft`, `tour_minimap_test`, `LandscapeFitTest` | spacing with the real HUD |
| Separate Item, Drift and Reverse; item box kept through the last shell; directional taps and swipes independent of steering | yes: `ItemBoxView`, `ItemGesture`, `tour_usable_item` | `ItemBoxTest` (two fingers, both orientations), `ItemGestureTest`, `TourGestureTest`, screenshots `07c_*` | triple shells and a banana bunch until empty |
| Drift ends when its finger lifts, even while steering | yes: `HudControlView` | `RaceHudTest.driftEndsWithItsOwnFingerWhileSteeringContinues`, `tour_pad_test` | reported fine on the Pixel (2026-12-04) |
| Pre-race course intro | yes: stock intro restored | `tour_course_intro_test`, `IntroBannerTest` | how it looks over the 3D view |
| REV from the first light, no timing hint; normal rocket start and spin-out | yes: `gTourCountdownLights` | `tour_countdown_test` (real Lakitu timers), `RevButtonTest`, `tour_pad_test` | rocket-start feel |
| Auto-accelerate only after GO; pause before GO | yes | `tour_pad_test`; the pause check runs in `RACE_SETUP`/`STAGING` | yes |
| Driver and cup menus: no weight labels, one cup name, clear preview, four tracks in title case, Start Cup with no subtitle | yes | `ClassicMenuTest.driverAndCupButtonsCarryNoWeightOrSubtitle` (new), `CourseNamesTest`, `LandscapeFitTest`, screenshots `03_*`, `04_*`, `14_*`–`16_*` | the preview with real game data |
| Preserved: over-install, saves, opt-in diagnostics, Time Trials ghost after a pause, 50/100/150cc | unchanged | `tour_tt_pause_test` (3000 runs of the real replay code), `AchievementPersistenceTest`, `SettingsCatalogTest` | over-install keeps saves; a ghost saved after a pause |
| Tester updates (Settings › Check for updates, Tester access) | yes: private GitHub feed with the tester's own token; fail closed in this build. See `docs/TESTER_UPDATES.md` | `TesterUpdatesTest`, `GitHubAccessTest` (JVM, local fixtures); `TesterInstallTest`, `TesterTokenTest`, `TesterUpdateDialogTest`, `SetupDeferralTest` (emulator) | a real update needs a published feed and a tester build |

**Finish-place report.** It hasn't been reproduced with game data, so no fix is claimed. What
the code shows:

- **One code-level way the screen and the result can differ.** The place the HUD shows during
  the race is the HUD's own copy of the rank. Stock MK64 refreshes that copy only on every 16th
  frame (`func_8005C980` with `D_80165590 = timer & 0xF`). Once the last lap is done, it shows
  the real rank (`tour_hud_place`). So in a close finish the HUD can show a better place for up
  to about a quarter of a second, then change at the line.
- **How often, in simulation.** `tour_gp_place_test` now runs that refresh too. Over 20,000
  simulated Grands Prix, the HUD place on the last frame before the line differed from the
  result in 785 races, 453 of them showing a better place.
- **Points never disagreed with the result.** It is the leading explanation, unconfirmed.
- **New opt-in diagnostic.** With Race diagnostics on, the race log gets one line per Grand Prix
  finish:
  `place check: HUD a before the line, b at the line, c after; finish d; results e; points x -> y (+n = place p): agree|MISMATCH`.
  It ends with "(HUD place changed at the line)" when the HUD moved. The `TourResult` logcat
  trace is now opt-in under the same setting.
- **Tests.** `tour_place_check_test` covers the line's rules: stale HUD, points paid for another
  place, place moving after the line, a lost race, and no report before the results.
  `tour_gp_place_test` feeds it from the real ranking code and checks that it agrees with what
  the code did in every race.
- **What isn't changed.** The HUD keeps the stock refresh. Showing the live rank on the last lap
  is a one-line change to `tour_hud_place`, but it would show MK64's own rank flicker in close
  packs. Make it only if the device log shows the HUD-moved pattern.

**CI builds the PR head itself.** It used to build GitHub's merge of the PR with main.
`origin/main` has nothing that `tour-controls` lacks, so earlier APKs had the same content.
Tester builds are numbered `1000 + run number`, so they install over the older versionCode-7
builds as an ordinary upgrade.

## Step 2 round: course art in the background (2026-12-06)

Started from `a809d97`. These notes win over older sections below.

**The review blocker, fixed in code (not yet on a device).** Course art used to come from
`PixelCopy` of the visible game surface, so it stopped whenever the app left the screen. Now:

- **Off-screen game.** While setup's course-art step runs, the game draws to an app-owned
  surface instead of the SurfaceView (`OffscreenSurface.kt`; SDLActivity "detached" mode in
  `SDLActivity.java` / `SDLSurface.java`). The activity's pause, resume, focus and surface events
  don't reach the game in this mode, so it keeps running in the background and with the phone
  locked. `OffscreenSurface` consumes each frame (SurfaceTexture on its own thread and GL context),
  whatever pixel format SDL picked, so the game never waits for a buffer.
- **Pictures read inside the game.** `TourCapture.cpp` reads the finished frame on the game
  thread just before the swap (`SDL_GL_SwapWindow` is wrapped at link time:
  `-Wl,--wrap=SDL_GL_SwapWindow` in `CMakeLists.txt`, Android only). `SceneStore.save` flips it
  upright and stores it in its own orientation. The same path serves the normal in-race grid
  capture, so `PixelCopy` is gone. The app's own views can never be in a picture.
- **One job, one notification.** `SetupJob` has a new `ART` phase. After extraction,
  `SetupService` stays in the foreground with its wake lock and posts the real art percentage
  (`SetupJob.artProgress`) until the game reports done (`SetupJob.artDone`). An upgrade with the
  game already extracted starts the same service in art-only mode (`SetupService.startArt`).
  Limits: 6 minutes; the step ends if the game screen is gone for 10 s.
- **Handoff.** Android won't let a background app open a screen. So, with art to follow,
  `LauncherActivity` hands setup to `MainActivity` as soon as extraction is plainly under way
  (2%). `MainActivity` shows extraction on the same setup screen and starts the game off screen
  the moment the files are ready, even if the app is away by then. If the player leaves within
  the first seconds of extraction, the art waits for them (the service ends the ART phase with a
  message after 10 s with no game screen).
- **Back on screen.** When the art is done and the app is in front, the game is paused, the app
  waits until no frame has been drawn for 300 ms, and `SDLActivity.attach()` moves it onto the
  SurfaceView with SDL's own lost-surface steps. It then sits on the title and waits for Play. Away
  from the app after the art, the game stays paused off screen until the player returns.
- **Muted.** `gTourArtMute` keeps the game silent for the whole step, including the title and
  menus between runs.
- **Fallback.** If the off-screen surface can't be made, the art runs on screen as before and
  waits while the app is away; a mid-extraction handoff goes back to setup's own screen.

**Tests without game data (emulator, CI):** `OffscreenArtTest`:
- 180 frames drawn into the off-screen surface with the screen off (`KEYCODE_SLEEP`), with a
  read before each swap matching what was drawn;
- a read frame stored upright as the portrait file.

The ScreenshotTest setup shot now pins `CourseArt.follows` off, so it stays on the launcher's
screen.

**Not tested with game data:** the game starting off screen, the course runs, the pictures, the
move back onto the screen, and the slideshow. None of this can run in CI. It is the first part
of the Pixel checklist.

**Built and tested:** code `4e2a7fb411368e8a19055981939d29a0d832e08a`.
[Android Build run 47690017920](https://github.com/JPLuker/SpaghettiKartTour/actions/runs/47690017920) is green:
- 38/38 emulator tests on the Pixel 7 profile, API 34;
- host tests: `tour_pad_test`, Next Race, GP place, TT pause, course intro, countdown, minimap;
- JVM unit tests.

Signed ARM64 debug APK: artifact `spaghetti-kart-debug-apk`
([16005630412](https://github.com/JPLuker/SpaghettiKartTour/actions/runs/47690017920/artifacts/16005630412)),
SHA-256 `388c02c0950bace401ad22588edb9b439ccb5623c62e4f9a5e05434e55d1b0f8`. It uses the same
debug cert (`6780caa6…2504ec`), so it installs over the last build.

Desktop: MacOS Validation and Linux Debug/Release passed. Linux Docker x86 failed to clone
`dr_libs` (a DNS error on the runner, the same as on earlier rounds), not a code failure. The
screenshots in `docs/android-screenshots/` are from this run.

**Pixel checklist for this build** (turn on Settings › Data › Bug reports first, so the race log
records the course-art notes):
1. **First run** (clear the app's data, or a fresh install). Pick the ROM, then press Home within
   a minute, then lock the phone. The notification keeps counting through "Preparing your game"
   and "Preparing course art" to 100%. Unlock and open the app: it's on the title, waiting for
   Play, with no Ready or setup screen stuck over it.
2. **Slideshow before any race:** the title's scenes are sharp, full-bleed course pictures with no
   HUD. The brand background or a framed small picture counts as a fail. Back out, then relaunch:
   still the same pictures.
3. **Upgrade:** install over the last build with the ROM kept. Only the missing art is made, and it
   lands on the title. If nothing is missing, it goes straight to the title.
4. **A full GP:** Next Race appears only when the points are in and advances once per tap. Then
   lose a race: Retry and Quit Cup are the game's own, with no stale race picture behind the menus.
5. **HUD in both orientations:** place at the top and the minimap on the left. Item, Drift and
   Reverse each work on their own. Triple shells keep the item box until the last one. A
   directional item tap or swipe works while steering. Drift ends when its finger lifts, even
   while steering.
6. **Race start:** course intro, then REV from the first light with no hint. The rocket start and
   spin-out work. No speed before GO, and Pause works before GO.
7. **Driver and cup menus:** no weight label; the cup name shown once; a clear preview; four
   course names in title case; START CUP with no subtitle.
8. **Unchanged:** over-install keeps saves, the TT ghost is still saved after a pause, and
   50/100/150cc are all there.

**Rest of Step 2: no new code this round.** Next Race, results Retry/Quit, the HUD layouts and
items, intro/REV and the driver/cup menus are as described for `993ca88`, `b1e0fc1`, `775f71a`
and `a809d97` below. All still need the device. The finish-place report stays **unverified**:
it can't be reproduced without game data, and `tour_gp_place_test` still finds no way for the
code to show one place and pay another.

## Pixel playtest handoff on `993ca88` (2026-12-04, late night)

Tested build: `993ca88b5dfa98215393e8c0ea3ab0e71ed2307b`. These notes win over older sections below.

**GP results.** No early Next Race tap is queued any more. NEXT RACE (CONTINUE after the fourth race)
appears only once the stock board is at its waiting state (11, `RESULTS_READY`), and one tap moves it
on at once (`next_race_tap` in `TourMenu.c`: state 12, as the stock A press does). The button then
hides; it is offered again only if the game is still waiting 1.5 s later. Host tests: 
`tour_next_race_test.c` and `tour_next_race_engine_test.c` (5200 runs against the real
`func_800AC458`, taps before, during and after the board is ready). With Race diagnostics on, every
change of the results machine is written to the race log as `results: ...`, so a stall on the Pixel
can be read from the shared log. **Why the Pixel stalled before is not known.** Going back to
Game Select or a menu after Quit now holds the app's menu cover until the game is really there, so
no race footage, intro bars or course text show.

**HUD and items.** Place at top centre between LAP and TIME (scaled down on narrow screens, the
game's big place number is off on Android), minimap on the left under the row, right edge: Item,
Drift, Reverse, with a landscape layout of its own. The item box is driven by what can still be
used (`tour_usable_item`): held item, orbiting triple shells and a trailing banana bunch keep it,
with a ×N count; no empty frame.

**Setup and course art.** "Setting the scene" and its Skip are gone. Course art is setup's
third step, "Preparing course art", on the same setup screen (`SetupScreenView`, used by
`LauncherActivity` and, over the game, by `TourUi`) and the same notification (channel `setup`,
id 64). With art to follow, extraction fills 0-85% of the one bar and the art 85-100%; an upgrade
that already has the game but no art does only the art, 0-100%. The screen covers the game from
the moment it starts, the pass (`SceneryPass`) goes title → A → Game Select → each missing course
→ back to the title, and the screen comes off there: the title waits for Play. Queued presses are
cleared at the end. Courses are only ever started from Game Select (`start_scenery` now refuses
the title, where the Pixel fell into character select). Failures are recorded (`CourseArt`,
prefs, race log) and shown with RETRY and CONTINUE; CONTINUE keeps the brand background for the
missing courses. Two unasked tries at most. **Limitation:** the pictures come from the game
rendering, so this step can't run in the background or with the phone locked; the pass's clock
stops and the notification says "Paused: open the game to finish".

**Character select and cup picker.** No weight classes anywhere (the GO button names only the
driver). Cup picker: app-drawn cup icons (the game's cup tiles carry the name inside them), the
name once under each, one panel holding the preview and the four courses in order, title case,
and START CUP with no subtitle. The game's 128x78 course picture is shown whole and sharp inside
the panel's preview band over a dimmed copy of itself.

**Needs the Pixel (no check here used game data):** the GP results path through a full cup and
a failed race, course art on a real ROM (all six pictures, back at the title, slideshow after
relaunch), the valid-ROM upgrade, triple shells and banana bunch until empty, HUD spacing with the
real HUD, and two-finger item use while steering.

## Pixel playtest follow-up on `2039c82` (2026-12-04, night)

Everything from the consolidated playtest notes, in one change. Host and emulator tests cover what can be
run without game data; the rest is listed under "Needs the Pixel" and is **not verified**.

**GP results, Next Race, failure, return to menu**
- The game now reports what its own results are doing (`tour_results_phase`, `TourNextRace.h`):
  finishing → counting → ready (state 11) → advancing, or lost (the stock lose menu, `0AC`).
- NEXT RACE can be tapped from the finish on. The tap is queued once, and the game advances once, at
  state 11 (`next_race_step`, unchanged rule). Until then the button reads "Race finishing", "Counting points"
  or "Starts when the points are in". **LOADING… only appears once the game is actually moving on**
  (advancing). Resends stop there, and taps on LOADING do nothing.
- The stock split results are covered by `ResultsView` once the scoreboard is up: heading with your place,
  cup · course · race n of 4, "This race" (+points from `gGPPointRewards`) and "Cup standings" (live
  `gGPPointsByCharacterId`, so it counts with the game). Stacked in portrait, side by side in landscape.
  Every number comes from the engine (`fill_standings`, `TourMenu.c`). The finish camera itself is not covered.
- 5th or worse: RETRY and QUIT CUP as two labelled buttons, which are the engine's own two options (mask from
  `result_options`). QUIT CUP and system Back ask first. The choice goes through the stock state 11/12 + A
  (`GOAL_RESULT_OPTION`), so the retry/quit rules are the game's.
- "Choose a race" (Game Select) and the driver page now always draw the menus' own background. The "race
  footage + Mushroom Cup banner" were scene captures taken during the restored intro. Captures now happen
  with every menu item hidden (`tour_menu_item_hidden`), and old captures are discarded once
  (`SceneStore.DIR = scenes2`).
- Race logs: unchanged and still opt-in. Placement (2nd/3rd) stays **open** until a device log shows finish
  order, place and points agreeing.

**Intro and REV**
- Stock GP intro kept. Portrait: the bars reach past the HUD row and the cup/course names sit in the safe top
  band (`tour_intro_bar`, `TOUR_HUD_BEGIN` around 096/097). Landscape: stock bars. LAP/TIME wait until the
  first light; Pause stays (pause before GO kept). Startup/attract movies stay skipped.
- Lakitu reports its lights (`gTourCountdownLights`: 1, 2 red, 3 green, set on the frames the stock sounds
  play). REV shows from light 1 until the race starts. It holds through the green light's last frames up to
  `start_race`, so the stock rocket-start check (`player_controller.c`) always sees a held rev. "Hold at the 2nd
  light" is gone, with no replacement cue. Manual timing, boost/spin-out, auto-accel after GO: unchanged.
- `tour_countdown_test` runs the real Lakitu starter and object timers frame by frame. It checks lights on the
  sound frames, no light during the intro, REV up through the whole 8-frame boost window, and stock rules intact.

**Item box**
- `ItemBoxView`: 136×108 dp at the right safe edge, 18 dp above Drift. The game draws its own item window
  (frame, roulette, icon) fitted inside it (`gTourItemBox`, `tour_draw_item_window_placed`). That is about
  1.75× the stock window in landscape and much larger than before in portrait.
- Gestures that start in the box (`ItemGesture`): tap = use, swipe up = forward, swipe down = behind,
  judged once on lift. A swipe never also taps. Directions only where the game has them: banana/bunch
  forward only with up (else dropped behind), green shell behind only with down (else forward), everything
  else plain use.
- Steering never fires items any more (`TourGesture` has no item path). The box is its own child of the root,
  so a second finger uses it while the first steers, and a drag that slides over it stays steering.
  With nothing held, it takes no touches.
- Placement: portrait keeps the bottom HUD group above the box. Landscape moves the minimap left of the box
  (`tour_minimap_x`, host-tested).
- Tests: `ItemGestureTest`, `TourGestureTest` (JVM), `ItemBoxTest` (emulator, two fingers, both orientations,
  with Drift held), `DriftZoneTest` updated. Practice Drive's throw steps point at the box.

**Title and setup**
- Title: full-bleed scenes slide behind one fixed wordmark and PLAY in both orientations. No frame, no badge,
  and the stretched 128×78 pictures are no longer used on the title.
- First-run art (`SceneryPass`): MarioWiki pictures are Nintendo's artwork, so they can't be bundled (the APK
  carries no game content), and the game's 128×78 previews are too small. So on first reaching the title,
  the app visits six cup courses as muted Time Trials runs to the grid, under its own cover (progress, Skip).
  It captures the game's own frame at screen resolution and quits on the grid, so nothing is recorded. It runs
  once (`sceneryPass1`). Logic covered by `SceneryPassTest`. The engine side reuses the Practice Drive path.
- ROM setup: the card sits right under the logo in portrait. The bar is a thick gold bar with a large
  percentage. Copy reads "Preparing your game" (screen, steps, notification). Real progress, background
  processing, the notification and Retry are unchanged.

**Needs the Pixel (CI has no game data)**
1. Next Race tapped early (during the finish) and repeatedly. It must advance once and show LOADING only as it
   moves on. Repeat for all four races.
2. Lose a race (5th+): Retry restarts it, and Quit Cup asks, then lands on Game Select with its plain background.
3. Quit Cup from the results and from pause: Game Select background is clean, in both orientations.
4. Intro in portrait and landscape: bars and names not fighting the HUD. REV appears with the first light,
   is gone at GO, and the rocket start still works at the stock timing.
5. Item box: size and reach. Tap, swipe up and swipe down with a banana and a green shell. Use it with a second
   finger while steering. Drift released while the item is used.
6. First run (fresh install or cleared data): the scenery pass and its Skip; the title's sliding scenes.
7. Setup screen layout and copy (fresh install).
8. Unchanged areas to recheck: saves and over-install, two-finger drift release, TT ghost after pause, race log
   export, the finish-placement log.

## Consolidated APK round with the setup, HUD and Time Trials amendments (2026-12-04, evening)

One APK carries everything below. Nothing has been seen on a Pixel yet;
"checked" means a host test against the game's own code, or an emulator UI
test in CI, without game data.

| Item | Change | Checked by | Still needs the Pixel |
| --- | --- | --- | --- |
| Next Race | Shows LOADING… at once; resends every 500 ms while results stay up; bypasses the menu gate | `tour_next_race_engine_test` (stock results item, 4,800 runs), `ResultsTest` | that the tap advances on the device; diagnostics log records tap → accept → advance |
| Race diagnostics | Opt-in (Settings → Data → Bug reports). Log: build, track, class, cup race, driver, throttle % and average speed per lap, finish order with points, results, every Next Race step. Share Race Log on results; Share last race log in Settings. Text only, kept in app storage until shared | `SettingsCatalogTest` (off by default) | a real log from one Grand Prix |
| Course names | `CourseNames.display` for list, caption, Start subtitle, race banner. Stored scenery keys unchanged | `CourseNamesTest` (all 16 + battle) | — |
| Course pictures | MarioWiki is unreachable from here and its art is Nintendo's, so it isn't bundled. Before a course is raced, the game's own 128×78 picture from the player's game data, at a whole-number scale in a white frame. "Race its courses…" removed | `MenuFallbackTest` (no game data in CI: placeholder path) | the framed pictures with real game data |
| Title | Crossfading slideshow: raced courses full-bleed, otherwise framed game pictures; wordmark and Play fixed | screenshot tests (synthetic scenes) | real pictures |
| Game Select | Labelled ACHIEVEMENTS / SETTINGS row under Practice Drive; Back stays top-left | `ClassicMenuTest` | — |
| cc flash | Class page stays up until the game moves on | `ClassicMenuTest` | — |
| Startup | Branded intro with "Loading…" until the first menu; no black screen with a lone Back | `ResultsTest.startupHolds…` | — |
| Quit Cup | GP results: Back reads Quit Cup and confirms; Next Race stays primary | `ResultsTest` | — |
| Held item | 1P item window drawn at 1.5× through the same texture-rectangle path, same top edge and centre (grows down/out) | compiles; no ROM to render | readability and clearance, both orientations |
| Time Trials pause | Pause no longer disqualifies: recording and ghosts freeze while paused and resume in step; red can't-save warning no longer appears for a pause (still appears for Lakitu or over-long runs, as stock) | `tour_tt_pause_test`: the game's `replays_loop`, `save_player_replay`, `process_player_ghost_replay` with random pauses, 3,000 runs; ghost matches the live run frame by frame. Stock build still disqualifies | a saved ghost replayed on the device |
| Rocket start | REV hold button during the countdown only = A; game's own boost/spin-out rules; gone at GO | `tour_pad_test`, `RevButtonTest` | the timing feel |
| Speed | Code check: after GO the pad holds A every frame (same as a held button). No Android code touches kart physics or CPU drivers; no retuning done | review of `TourPad.h` and `__ANDROID__` sites | lap pace vs stock: use the diagnostics log (throttle %, average speed per lap) |
| ROM setup | Foreground service: Checking ROM → Extracting (real %) → Ready; continues in background/locked; notification progress, tap opens setup; works with notifications off; reopening follows the running job; Retry on failure | `FirstRunTest` (picker offered; one job; failure shows Retry; survives recreate) | a real extraction with the phone locked |
| Achievements | Persist across a restart; not announced twice | `AchievementPersistenceTest` | — |

Not done / open:
- **Pre-race course intro: cause found and reverted, device check pending.**
  The note here before was wrong: an earlier Android change in
  `func_80091FA4` (`src/menu_items.c`) replaced the stock course-intro items
  with `if (false)` and drew a compact app banner instead. Those items are the
  letterbox bars, the cup name and the course name, shown over the grid on
  race 1 and the drive-in on races 2-4. Android now uses the stock
  condition again, and the app banner stays out of Grand Prix; Time Trials and
  Practice keep the banner. Checks: `tour_course_intro_test` runs the real
  function and intro items as built for Android (a reintroduced `if (false)`
  fails it); `IntroBannerTest`. Per the stock code, race 1's names slide off
  within about a second, while races 2-4 hold them for the drive-in. Not
  verified on a device: how it looks over the 3D view in portrait and
  landscape, and that it matches what you remember.
- 2nd/3rd placement reports stay open until a device log shows finish order,
  place and points agreeing.
- Time Trials records surviving a restart live in the game's own save
  (`default.sav`), which this round doesn't touch; not testable without game data.

## Consolidated review round (2026-12-04, later): status

**Not ready for the consolidated review build.** The layout, title and cup-art work below is done and tested
in CI. The three GP blockers can't be proven here: there is **no playable, ROM-backed test** in this
environment or in CI. MK64 game data isn't available, and it must not be downloaded or bundled. So Next Race
end to end, the finish-placement report and two-finger drift in a real race have no engine-level evidence.
Per the handoff, no APK from this round is offered as the consolidated build.

**Tested code:** `0bd5a4b`. [Android Build run 47333289632](https://github.com/JPLuker/SpaghettiKartTour/actions/runs/47333289632) is green:
27/27 emulator tests on the Pixel 7 profile, `LandscapeFitTest` passed, and the host tests (including
`tour_minimap_test`) passed. The screenshots in `docs/android-screenshots/` are from this run:
- 01–08: no captures;
- 11–16: synthetic TEST SCENE captures (drawn by the test, nothing from the game).

All were reviewed in both orientations. This is a CI build, **not** the consolidated review build (see above).

### Landscape (the same review gate), fixed and checked at Pixel density
The emulator used to run at about 1.0 density, where everything fit. CI now uses a **Pixel 7 profile**
(1080x2400, 420 dpi; landscape is about 914x411 dp). On it, the reported failures follow from the old sizes:
- cup select needed about 394 dp in a 287 dp column;
- Game Select needed about 324 dp;
- the class list with Mirror needed about 372 dp;
- pause needed about 414 dp.

Changes:
- **Classic menus, landscape:**
  - Headings move into the top bar beside Back.
  - Groups shrink to fit the column (`fit()`).
  - Driver Go and Start Cup sit in a safe **bottom-right action corner**.
  - The cup picker has two zones: cups and courses on the left; the selected cup's art, or its compact card,
    on the right, with Start Cup under it.
  - Pause uses two columns.
  - Portrait is unchanged apart from sharing the fitting.
- **In-race minimap (native, `TourMinimap.h`):**
  - In landscape it is anchored to the right edge at y≈170, which put it behind Drift with Reverse below.
  - It is now lifted as a whole (map, finish line and dots) until its bottom clears the Drift/Reverse cluster.
    The cluster top comes from the safe-area fraction Android already sends.
  - Portrait is untouched: the portrait 2D layout already places it above that band.
- **Results:**
  - The minimap is hidden in both orientations (`gRaceState >= RACE_CALCULATE_RANKS`, the same test that
    shows the results screen).
  - Back moves **top-left**, where it is on every menu, off the big place text at the bottom-left.
  - The bottom row is Next Race's alone.
- **Tests:**
  - `LandscapeFitTest` checks every menu control is inside the safe area, with no overlaps, at the device's
    density. It covers portrait and both landscape rotations (cutout left, then right), including the class
    list with Mirror.
  - `tour_minimap_test` (host) checks:
    - the map clears the cluster for heights 48–72;
    - it stays on screen;
    - portrait is unchanged;
    - it is hidden on results.

**What the screenshots can't show:** the minimap and the big place are drawn by the game, which has no ROM in
CI. Landscape race and results shots show only the Android layer. Their native placement is covered by the
host test, not by a picture.

### Title and cup visuals
- **Title:** its own composition.
  - Portrait: a hero band cropped above the player's kart, the wordmark on the seam, Play below.
  - Landscape: full-bleed scene, left scrim, wordmark and Play grouped.
  - No capture: the gold brand wash.
- **Cup picker:**
  - The art is always the selected cup's own: the first raced course of that cup, or the chosen course in TT
    (Flower Cup shows Toad's Turnpike, never Luigi Raceway).
  - Otherwise a compact card names the cup.
  - The opaque fallback is kept.
  - An unreadable or too-small capture is ignored and only that file is removed. Other saves and captures
    are never touched.
- Nothing ROM-derived or from a website is bundled. No video, no blown-up 128×78 previews.

### GP blockers: exact status (strongest checks possible without game data)
There is no game data in this environment and no shared folder from Joseph's computer, so no full Grand Prix
was run. Instead, the game's own code is copied out of the sources at build time
(`android/tests/extract_c_function.py`, verbatim, with `#line` back to the real file) and run on the host
with only its globals stubbed. If that code changes, the tests run the changed code.

1. **Next Race:** `tour_next_race_engine_test`.
   - Runs the stock results item `func_800AC458` together with the Android `next_race_possible` and
     `next_race_step`.
   - 4,800 random runs: 1–12 taps at any moment from the finish, stray one-frame A presses at 0–20% per
     frame, and both orders of the Android step versus the menu update.
   - Result: always exactly one advance, one `D_8015F894 = 4` (which leads to `set_next_course`), one
     sound and one payout. No tap carries into the next race.
   - With no input, the results wait. Taps in Practice, Time Trials or mid-race are dropped.
   - Mutation checks fail it: advancing past state 11 gives 460 failures; dropping early taps (the
     original bug) gives 69.
2. **Place shown vs points paid:** `tour_gp_place_test`.
   - Runs the real `set_places`, `update_player_rankings`, `func_80009258` and `update_player_completion`,
     the finish freeze `func_8028EF28`, the end-of-race re-rank `func_8028E298`, and the results payout,
     in `process_game_tick`'s order.
   - Covers 20,000 simulated Grands Prix: random grids, 300–900 point laps, close and spread fields, and
     both `set_places` call patterns.
   - Result: the place used for points always equals the final place and the 9/6/3/1 tier. The final place
     always equals the karts' exact crossing order, including all 807 photo finishes.
   - **One stock quirk found:** in a photo finish (another kart over the line in the same frame), the place
     on screen can change by one place, once, on the very next frame, when the end-of-race re-rank sorts by
     sub-frame finish time. That's 1/60 s; it happened in 78 of 20,000 races. Outside photo finishes the
     place at the line never changes.
   - So the code can't show "1st" and then pay or display 3rd. **The Pixel report is still unexplained,
     not fixed.** The narrow portrait view (rivals level with you out of frame) remains the leading
     explanation, unconfirmed. No ranking code was changed.
   - Mutation checks fail it: removing the finish freeze, paying points one rank off, and breaking the
     end-of-race estimate. (Removing the sub-frame interpolation only changes photo-finish outcomes, which
     the test reports rather than fails.)
3. **Drift release:**
   - **View layer:** `RaceHudTest` uses real multi-pointer dispatch, in both press and lift orders and both
     orientations. Drift ends on its own finger, and steering keeps working afterwards.
   - **Pad:** a new `tour_pad_test` case replays the same sequence. R drops on the first poll after the
     lift, never returns while steering continues, and the stick follows the steering finger every frame.
   - **Join:** the two halves meet at `Host.manualDrift` / `gesture.steer`. `MainActivity.send()` passes
     them straight to `updateTour`.

**Pixel results from Joseph (2026-12-04, build not yet confirmed):**
- Drift: good. Lifting it while steering works.
- Landscape in races: looked fine.
- Over-install: worked.
- Next Race: not checked (forgotten).
- Place: not checked with the `TourResult` log (no computer nearby).

**Still unverified (needs a real race with game data):**
- the engine actually loading the next course and keeping cup, driver, class and points;
- the place drawn on screen during a real finish;
- (drift, landscape and over-install: reported fine on the Pixel, see above).

### Test coverage and its limits
- **Emulator, Pixel 7 profile, no ROM:**
  - menus, Results buttons, the race HUD layer and touch dispatch (27 tests);
  - screenshots of every Android screen in both orientations, with and without synthetic scene captures
    stamped TEST SCENE.
- **Host:**
  - TourPad input (now including the two-finger drift release), road guide, portrait HUD math, Next Race
    decision, minimap placement;
  - the game's own results and ranking code, run against simulated races (above).
- **Not covered:**
  - anything that needs the game running (race flow, ranking, Next Race transition, minimap and place
    drawing, mini-turbo);
  - real captures;
  - an over-install on a device;
  - desktop and Switch builds (no changes there).

## Follow-up: Pixel playtest fixes (Next Race, drift with two fingers, placement)

**Drift stuck while a steering finger stayed down: found and fixed.**
- Cause: Reverse, Drift and the swipe area lived in a full-screen `FrameLayout`. Android's split-touch rule
  gives a new finger that lands anywhere inside a group already holding a touch to that group's existing
  target. With Drift pressed first, the steering finger went to the Drift button instead of the steering
  surface, so there was no steering. Lifting the Drift finger then arrived as `ACTION_POINTER_UP`, which the
  button treated as still held. The drift ended only when the last finger lifted.
- Fix: the three controls are direct children of `TourUi.root`, each with only its own bounds.
  `HudControlView` belongs to the finger that pressed it and lets go on that finger's `POINTER_UP`, `UP`
  or `CANCEL`. Steering alone never touches `manualDrift`; mini-turbo handling in `TourPad` is unchanged.
- Regression: `RaceHudTest.driftEndsWithItsOwnFingerWhileSteeringContinues` covers both press orders, both
  lift orders and both orientations through the real dispatch. It checks that drift ends on its own finger
  and steering continues.

**Next Race didn't advance: found and fixed.**
- The GP results item (`MENU_ITEM_TYPE_0AB`, `func_800AC458`) only moves on at state 11, when `D_8018D9D8`
  says A is held after a fresh press. That flag is computed in the render pass (`func_80092148`), and state 10
  throws away earlier presses (`func_800921B4`). NEXT RACE is visible from the finish camera on, so taps
  during the camera or the points count were discarded. A one-frame A could also fall between renders.
- Fix: `TOUR_GOAL_NEXT_RACE` (16). A tap is remembered once (`sNextRacePending`). When the results reach
  state 11, `next_race_step()` does exactly what the stock A does there (state 12, row, sound). The game then
  runs `set_next_course()`, keeping cup, driver, class and points. More taps queue nothing; the button shows
  "Loading…". It also covers CONTINUE after race 4, which takes the same path to the cup ending.
  Time Trials is unchanged (still a plain A, or its own end-menu options).
- Regression: `ResultsTest.grandPrixResultsOfferNextRaceThenContinue` checks one goal for four taps, and one
  again on the next race's results. The engine side needs the device.

**Built and tested:** code `3350bb7`. [Android Build run 47256646649](https://github.com/JPLuker/SpaghettiKartTour/actions/runs/47256646649) green:
24/24 emulator tests, host and JVM tests. The run before it (47255513011) failed to compile: a missing forward
declaration, fixed in `3350bb7`. Signed ARM64 debug APK: artifact `spaghetti-kart-debug-apk`
([15804922227](https://github.com/JPLuker/SpaghettiKartTour/actions/runs/47256646649/artifacts/15804922227)),
SHA-256 `92886fead167e161a810fe008408a93f441df923cfb3552f36c3d078e29e9c4d`, same debug cert. **Not on a Pixel yet.**

**Latest build:** code `7dfcd9f`, which adds a cleaner Drift icon and names the cup when its art is
missing. [Android Build run 47259076488](https://github.com/JPLuker/SpaghettiKartTour/actions/runs/47259076488)
green: 24/24 emulator tests, host and JVM tests. Signed ARM64 debug APK: artifact `spaghetti-kart-debug-apk`
([15806715071](https://github.com/JPLuker/SpaghettiKartTour/actions/runs/47259076488/artifacts/15806715071)),
SHA-256 `784d69ab097c5c1a7f5dedcb6864ec6e1fb1d0e8ba18a4ae52be943cf1c0ce63`, same debug cert. The emulator
screenshots in `docs/android-screenshots/` are from this run. They were decoded from the job log's
`SHOT-BEGIN` blocks, which is a way to get them without downloading the artifact. They were reviewed:
- the menus now sit on solid navy (the old landscape driver shot was near-black, which was this bug);
- landscape uses a left column on every screen;
- portrait groups are centred;
- pause labels are centred;
- Reverse is dimmed on the grid;
- the cup card names the cup when there's no art.

The emulator renders at a low density, so the controls look small there. Check their size on the Pixel.

**Placement (2nd, then 3rd, after an apparent first): still unexplained, more logging.**
- No Android change touches ranking or scoring. Place display, points and the trophy save all read the
  rank arrays frozen at the finish. `TourResult` now also logs `currentRank`, and the top four with lap,
  progress and finished flag, at the moment player one finishes. The next Pixel run should be a cup with
  `adb logcat -s TourResult` running. If the log says place 1 while the screen shows 3rd, it's a display bug.
  If the log agrees with the screen, it's the engine's finish order (path progress, not the visual line).
  If the points don't match the place (+9/+6/+3), it's scoring.

## Round of 2026-12-04 (branch `claude/hopeful-ramanujan-vo0m8l`, on top of `tour-controls`)

Works through the Dec 3 Claude handoff (Pixel menu regression, course art, alpha checklist). **Not yet on a Pixel.**

**P0, wrong layer behind the menus: root cause found and fixed.**
- `Brand.menuFallback` sets a gradient shader on a shared `Paint`. A shader keeps the paint's *alpha*, and the
  same function's stripe loop leaves that alpha at `0x0f` (6%). The first draw was opaque; every later draw of
  the fallback was ~94% transparent, so the live engine surface (still rendering its stock GAME SELECT /
  PLAYER SELECT / MAP SELECT) showed through. That's why each screen showed *its own* stock menu, and why
  screens with a captured scene (opaque bitmap) looked right. It was not a cached capture or a load failure.
  The emulator's landscape driver screenshot (near-black instead of navy) shows the same thing.
- Fix: the fallback (and `skyFade`) start from an opaque paint. `ClassicMenuView` also paints an opaque navy
  base before every non-pause screen, so nothing underneath can show even if a backdrop draws nothing.
- `SceneStore`: an unreadable or tiny scene file is deleted (that file only) and the brand fallback is used;
  the next race recaptures it. Saves, ROM data, settings and mods are not touched.
- Late captures: a PixelCopy that completes after the starting grid is left is discarded (`sceneSerial`).
- Regression: `MenuFallbackTest` (fallback opaque on repeated draws; title, Game Select, driver and cup
  screens opaque on two passes in both orientations; a broken scene falls back and is removed).

**P0, "2nd" after an apparent first: instrumented, not changed.**
- The place readout (`render_objects.c`, `common_texture_hud_place[gGPCurrentRaceRankByPlayerId[...]]`)
  and the points count-up (`menu_items.c`, `gGPCurrentRacePlayerIdByRank`) read the same arrays, which freeze
  for a racer once `PLAYER_CINEMATIC_MODE` is set at the finish. No Android edit touches ranking or scoring.
  So a display-vs-points mismatch isn't visible in the code; the likeliest explanation is MK64's own
  finish order (path progress, not the visual line). Unconfirmed without a device run.
- New logcat tag **`TourResult`** (always on, Grand Prix only, read-only): at player one's finish, the
  committed rank, progress and top four; after the results count-up, points before → after.
  Pixel step: `adb logcat -s TourResult` during a clear 1st, a clear 2nd and a close finish.
  Expect +9 for 1st and +6 for 2nd, matching the shown place.

**Race controls:** Drift and Reverse are `HudControlView`s: a translucent dark plate with a white rim and icon
(Drift is a disc with a curved arrow and sparks; Reverse is a low pill with a backing-up arrow and label).
They fill gold when pressed, and Reverse is dimmed until GO. Hit areas and positions are unchanged
(Reverse 132×56 dp at the bottom-right corner, Drift 76 dp above it); the drawn plate is about 80% of the
hit area. Pause keeps its existing HUD icon. There is no separate item button: items stay as flicks.

**Layout:** portrait groups sit just above centre (was 60% down), headings centred in portrait, pause labels
centred, lighter scrim (0x55) over captured scenes on driver/cup. Landscape stays one rule: left column,
scenery right.

**Built and tested:** code `ab2bcd7`. [Android Build run 47251866970](https://github.com/JPLuker/SpaghettiKartTour/actions/runs/47251866970) green:
23/23 emulator tests (API 34, including the 3 new `MenuFallbackTest` cases), host tests (`tour_pad_test` and
others), JVM unit tests. Signed ARM64 debug APK: artifact `spaghetti-kart-debug-apk`
([15803262429](https://github.com/JPLuker/SpaghettiKartTour/actions/runs/47251866970/artifacts/15803262429)),
SHA-256 `34a483742cea3ccf28c8c854f5f86a7deffc56967715252680eb1da3ea775c49`, same public debug cert
(`6780caa6…2504ec`), so it installs over earlier test builds. Screenshots: artifact `ui-screenshots`
([15802078002](https://github.com/JPLuker/SpaghettiKartTour/actions/runs/47251866970/artifacts/15802078002)).
They weren't copied into `docs/android-screenshots/` this round, and the new HUD controls haven't been visually
reviewed yet.

**Not done this round:** no Pixel testing. The landscape/portrait balance, control contrast on bright and dark
courses, the full four-race cup and the Time Trial records still need the device (list below).

## Where things stand (2026-12-03, late)

This round works through `docs/ANDROID_HANDOFF_ADDENDUM_2026-12-03.md`.

| | |
|---|---|
| Branch / PR | `tour-controls`, [PR #1](https://github.com/JPLuker/SpaghettiKartTour/pull/1). **Do not merge or publish a release.** |
| Last built code | `04214cd`. Any later commit on the branch that only touches `docs/` has identical code. |
| CI | [Android Build run 47245023750](https://github.com/JPLuker/SpaghettiKartTour/actions/runs/47245023750): green. 20/20 emulator tests (API 34), plus the host tests (`tour_pad_test` and others) and the JVM unit tests. |
| APK | artifact `spaghetti-kart-debug-apk` ([15793857431](https://github.com/JPLuker/SpaghettiKartTour/actions/runs/47245023750/artifacts/15793857431)), arm64. SHA-256 `0d584302676e176eeefe390f09fc1e044eddd82b62de99b8ea5fa331043d629d`. Signed with the public debug key (cert SHA-256 `6780caa6…2504ec`), so it installs over earlier test builds. |
| Screenshots | artifact `ui-screenshots` ([15794742643](https://github.com/JPLuker/SpaghettiKartTour/actions/runs/47245023750/artifacts/15794742643)); copies in `docs/android-screenshots/`. Emulator renders with no ROM: layout and type are real, scenery and faces show their fallbacks. |
| On a Pixel | **Nothing from this round has been on a device.** Every result above is from the emulator or host tests. |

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
  - **Drift button release:** holding or releasing the button clears any swipe latch, and `latchDrift()` is ignored while the button is held, so lifting the button always ends the drift. A `Trace` struct records what the last poll sent.
- **`src/port/android/TourAchievements.c`:** `android_tour_cup_finished(rank)` is called from `func_800B536C` (the trophy save), so only a cup the game has committed counts. Practice and non-GP are skipped. `android_tour_achievement_facts()` returns trophies, best times and the last finished cup.
- **`AndroidBridge.cpp`:** the JNI layer. Its main entry is `updateTour(enabled, steer, drift, item, reverse)`, alongside `latchDrift`, `backgroundPause`, `tourState`, `tourGoal`, `tourNames(kind)` (0 cups, 1 tracks, 2 this race's course and cup), `setHudSafeArea` and the Settings bridge. New: `setInputTrace` (logcat tag `TourInput`, one line per change in what the game receives), `hideHudFor(frames)` and `achievementFacts()`.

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
- **`MainActivity`:** SDL host. Refreshes every 50 ms; touch-only key handling; Back; pause on `onPause`. `captureScene()` grabs the starting grid once per course and orientation with the HUD hidden. `checkAchievements()` polls the facts on menu screens.
- **`TourUi`:** everything drawn over the game:
  - the race HUD row (`RaceHudView`: pause, LAP, TIME);
  - `IntroBannerView`;
  - bottom-right cluster: Reverse at the corner, Drift above it, the hidden `DriftZone` 24 dp to the left of Drift;
  - Reverse (`AngledButtonView` hold), shown for the whole race;
  - `UnlockToastView` (achievement banners, never during a race or pause);
  - results controls, `PracticeCoach`, and `ClassicMenuView`.
- **`ClassicMenuView`:** the app's own screens: title, Game Select (Grand Prix, Time Trials, Practice Drive, then class or Begin/Records), driver picker, cup picker (four cup icons, one preview, one track list, START CUP), pause. Back is always top-left, Settings top-right, Achievements beside Settings. Portrait groups are a centred column, at most 520 dp wide.
- **`SceneStore`:** captured course scenes in `files/scenes/<course>_<p|l>.webp` (the player's own render, never shipped). Menus use these or the brand fallback, and never scale up the 128×78 previews.
- **`Achievements.kt` / `AchievementsScreen.kt`:** 21 local achievements, rules from committed save data, stored in prefs `com.izzy.kart.achievements`. The first run baselines silently, so existing saves don't fire a burst of banners.
- **`UiKit` / `CourseBackdrop`:**
  - Barlow fonts (`res/font`, OFL notice in `assets/licenses`).
  - Angled buttons, icons, panels.
  - `CourseBackdrop`: captured scenes only, brand fallback otherwise.
- **Other files:**
  - `Brand.kt`: wordmark, checker band.
  - `MenuArt.kt`: o2r texture decoder, including CI8 karts (no longer used on the title).
  - `TourGesture.java`: drag steering with a slight expo curve, and flick/tap recognition on the last 180 ms of motion.
  - `GestureSurface.kt`.
  - `SettingsScreen.kt` / `GameSettings.kt`: sections Controls, Display, Audio, Gameplay, Data, Advanced.
  - `LauncherActivity.kt` / `GameAssets.kt`: ROM import and extraction, re-extracting only when the recipes change.
  - `RomImport.kt`: .z64, .v64 and .n64 normalised to the USA SHA-1.

## What landed this round (not yet seen on a Pixel)

1. **Drift release:** the stuck drift came from Android, not MK64: MK64 ends a drift the moment R goes up. The likely cause was the swipe zone sitting right beside the button, so a thumb roll latched a swipe drift that outlived the button. Now:
   - pressing or releasing the button clears the swipe latch, and a swipe can't latch while the button is held;
   - the zone sits 24 dp from the button and needs a clearer swipe (at least 28 dp down, mostly vertical);
   - everything held is cleared on cancel, focus loss, pause, restart and background;
   - Settings › Advanced › Developer › "Log race input" writes what the game receives to logcat (`TourInput`), so a Pixel report can show whether R stayed down.
2. **Reverse:** fixed, labelled, bottom-right, for the whole race; no more speed-based show/hide. Hold: brake/back-up with steering live, no auto-accelerate. Never before GO.
3. **Menus:**
   - centred portrait column; GO, START CUP and the mode labels centred;
   - Practice Drive is on Game Select under Time Trials (removed from Settings);
   - the cup picker is four cup icons, one focused preview, its four tracks as one list and one START CUP;
   - the PR #2 wordmark replaces the drawn one; Barlow stays; launcher icon unchanged.
4. **Course art:** captured from the player's own game on the starting grid with the HUD and road guide hidden, cropped per orientation. Until a course has been raced, menus show the brand fallback.
5. **Local Achievements (pre-alpha):** cup golds per class, class sweeps, first trophy, a perfect 36-point GP, Time Trials first record / full cup / all tracks / personal best. Offline progress screen from the trophy button; one-time banners on menu screens. Nothing counts from practice, quits, retries or interrupted cups. Mirror, rocket start and mini-turbo achievements wait until there's a reliable signal for them.
6. **CI fix this round:** the unlock banner was a full-screen view that stayed visible while idle, which broke the "pause is one layer" test; it now hides itself when it has nothing to show.

### Problems visible in the emulator screenshots (fix next)

- **Landscape layout is inconsistent:** Game Select sits on the left, but the driver and cup pickers sit slightly right of centre. Pick one rule (left column, scenery right) and apply it everywhere.
- **Pause labels are left-aligned** while every other action label is now centred.
- **Portrait:** with no scenery, the groups float in a big empty field. Real captured scenes should fill it; if they don't, move the group up.
- **Drift and Reverse look small** in these renders. That may be the emulator's density; check their size on the Pixel before changing anything.

## Needs the Pixel (both orientations)

Turn on Settings › Advanced › Developer › "Log race input" first, so drift problems can be checked in logcat.

1. **Upgrade:** install this APK over the last one. ROM, saves, settings and mods are still there; no boot movies.
2. **Drift release (the main fix):**
   - Button: hold Drift through a corner, lift, and the drift ends at once.
   - Swipe: swipe down in the zone, straighten, and the drift ends.
   - Both on: press the button, roll the thumb left, lift: no lingering drift.
   - Pause, app switch and restart mid-drift: no drift on resume.
3. **Reverse at 150cc:** drive nose-first into a wall, hold Reverse, steer clear, release, drive off. It's visible at the start but does nothing before GO.
4. **Items:** forward and backward flicks, while steering with the other thumb.
5. **Menus:** PLAY → Grand Prix → class → driver → cup → START CUP goes straight into the race, with no stock menu flashing. Practice Drive starts from Game Select. Check thumb reach and that nothing sits under the cutout or gesture bar.
6. **Course art:** after one race on a course, that course's menu art is sharp, HUD-free and fills the screen; turn the phone and race again to get the other crop.
7. **A full cup:** all four races with Next Race, then Continue. **This has never been done on a device.**
8. **Time Trials:** Begin, finish, end-menu buttons, Records.
9. **Achievements:** a gold cup shows one banner on the results/menu screen, appears in the progress screen, survives a restart, and doesn't repeat. Quitting a cup or Practice Drive awards nothing.
10. **Background and pause:** app switch and lock/unlock mid-race pause; a screenshot doesn't.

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
3. **Remaining achievements:** Mirror and all-16 golds, rocket start, mini-turbo, once each has a verified signal.
4. **Deferred QoL batch:** remember the last driver and class, skip the flyover on retries, one-tap Next Race from pause, Quick Race / Race Again.
5. **Tilt steering** (follow-up from the addendum).
6. **Regional ROM revisions** (Europe first). Only after the extraction mapping and real boot/race tests pass.
7. **Guest drivers:** post-launch, local mods only. No official guest roster and no new character art.

## Running the checks locally

- **Host tests:** use the commands under "Test Tour input, road guide and portrait HUD" in `.github/workflows/android-compile.yml`. The HUD test needs the libultraship patch applied. Revert it afterwards so the submodule stays clean.
- **Kotlin and native builds:** only in CI. This environment has no Gradle download access or NDK.
- **CI monitoring:** cancel stale runs on the branch. If Maven returns 429 or apt hangs, rerun.
- **PR merge conflicts:** if the PR shows `mergeable_state: dirty`, merge `origin/main` (README conflicts so far). Otherwise the `pull_request` workflows don't start.
