# Spaghetti Kart Tour

![Spaghetti Kart Tour](docs/assets/brand/wordmark.webp)

**Mario Kart 64 with touch controls built for Android.** SpaghettiKartTour is an unofficial, Android-focused fork of SpaghettiKart. The goal is to keep Mario Kart 64's tracks, gameplay, and racing physics while making it feel natural to play on a phone.

This is a native port, not an emulator or a recreation of Mario Kart Tour. Tour is the inspiration for the controls: drag to steer, let the kart accelerate on its own, and tap or flick to use items.

## Project status

**In development.** The touch-first update is on the `tour-controls` branch in [PR #1](https://github.com/JPLuker/SpaghettiKartTour/pull/1), not merged into `main`. An earlier ARM64 test APK installed and reached the ROM chooser on Android 14, but it does not include the latest touch-first changes. The newer build and real-device racing still need verification. Follow the [Android build workflow](https://github.com/JPLuker/SpaghettiKartTour/actions/workflows/android-compile.yml) for build results and artifacts from successful runs.

## What the touch-first update is built around

- **Steering:** Drag horizontally to steer, with an adjustable steering sensitivity. The on-track guide shows your heading, and auto-acceleration starts at GO.
- **Drifting and items:** Hold the Drift button, or swipe down on the arrow beside it for a drift that ends when you straighten out. Steering never hops. Prefer swipe-to-drift? Settings › Controls › Drift style › **Tour**: swipe left or right on the road and hold to drift, lift to stop, and turn with a small Steer control. Tap to use an item or flick vertically to aim a compatible item; a second finger can use items while you steer.
- **Touch menus:** The game opens straight on the SpaghettiKartTour title (no boot movies or demo races); tap **Play**. Menus use direct-tap selection with contextual pause, resume and back. The Android release is touch-only by design, with no physical gamepad racing.
- **Orientation:** Defaults to Follow device and keeps explicit portrait and landscape overrides.
- **First-run setup:** Pick your own ROM and watch extraction progress. The app reaches 100% after it saves the game archive on-device.
- **Compatibility:** The project keeps SpaghettiKart's saves and mod support. Save reload, mod loading, and upgrades are part of release testing.

## Planned expansions and achievements

Download community track packs in-game, race them as new Grand Prix cups or pick any installed course for a single Quick Race. A Quick Race ends with **Race Again** (same course) or **Change Track** (straight back to the course picker, keeping your driver, class, CPU difficulty and race style). In Time Trials, each lap shows how far **ahead** or **behind** you are against your best complete run on that course under the same race rules (from the second complete run on; best times saved before this version stay as they are). Local achievements are planned to work offline without an account. See the [Tour roadmap](docs/TOUR_ROADMAP.md) for scope and testing priorities.

## Try an Android build

1. Use a signed ARM64 APK from a successful build of the branch you intend to test. Check the commit in the run so you know which features it contains.
2. Install and open the APK. Select your own dump of **Mario Kart 64 (USA)** in **`.z64`** format. The expected SHA-1 is `579C48E211AE952530FFC8738709F078D5DD215E`.
3. Let the app verify the ROM and extract the game data. No PC extraction step is needed. SpaghettiKartTour does not include a game ROM or copyrighted game assets.

If Android won't install a newer test APK over an older one, don't uninstall to force it. Export or back up your saves and mods first; different build IDs or signing keys can prevent in-place updates.

## Development and testing

- [Touch-first PR](https://github.com/JPLuker/SpaghettiKartTour/pull/1) · [Android CI](https://github.com/JPLuker/SpaghettiKartTour/actions/workflows/android-compile.yml) · [Report an issue](https://github.com/JPLuker/SpaghettiKartTour/issues)
- Before calling an APK ready, test ROM import through an actual race, verify that the steering marker **and** kart respond, and check menus, both orientations, saves, and mods. If you report an input bug, include your device, Android version, APK commit, and what the kart and marker each did.
- For the original desktop and Switch builds, controls, and documentation, see [upstream SpaghettiKart](https://github.com/HarbourMasters/SpaghettiKart) and the [upstream build guide](https://github.com/HarbourMasters/SpaghettiKart/blob/main/docs/BUILDING.md).

## Credits

Built on the [SpaghettiKart Android port](https://github.com/izzy2lost/SpaghettiKart), [HarbourMasters' SpaghettiKart](https://github.com/HarbourMasters/SpaghettiKart), and [libultraship](https://github.com/Kenix3/libultraship). Thanks to the upstream maintainers and contributors, including MegaMech, Coco, and Kirito. This is an unofficial fan project and is not affiliated with Nintendo.

## Tour build details

**Controls.** The Android build is touch-only; gamepads and keyboards are ignored. Drag horizontally anywhere during a race to steer. Dragging only steers, however sharply you turn. To drift, hold the **Drift** button, or swipe down in the area to its left: that drift holds itself and ends when the kart straightens out. Letting go of the Drift button ends a drift at once. Either or both drift controls can be switched on under Settings › Controls; the swipe area draws nothing during races (Practice Drive shows where it is). **Tour drift style** (Settings › Controls › Drift style, off by default) swaps these for a swipe on the road: a deliberate swipe left or right anywhere on the track starts a drift that way and holds while your finger stays down; slide further along to tighten it or back to widen it, and lift to end it. Ordinary turns then come from the small **Steer** control at the bottom left. Vertical moves on the road never drift, and items, Brake/Reverse and Pause work as before. Practice Drive teaches whichever style is on. While drifting, small thumb moves trim the line smoothly, and a brief pass through the middle doesn't end a swiped drift. Stuck against a wall? Hold **Reverse** (always in the bottom-right corner, under Drift) to back out while steering; let go to drive on. Swipes that start in the drift area only drift. Tap to use an item, or flick up or down to throw it forward or back, even with the finger that's steering. **Practice Drive** on Game Select walks through it on a real track. The kart starts accelerating on its own at GO. The menus are touch screens: tap a mode, driver, cup or course, then continue. The pause control sits in the top row with LAP and TIME and works from the start of the race intro, countdown included. It pauses a race, and the pause menu has Resume, Restart where the mode allows it, and Quit. Switching apps or locking the phone mid-race pauses it too; tap Resume when you're back. The gear opens **Settings** for touch, display, audio, gameplay, mods and saves. [docs/ANDROID_SETTINGS.md](docs/ANDROID_SETTINGS.md) lists where each option from the old port menu went.

**Getting the APK.** Open the latest successful [Android Build](https://github.com/JPLuker/SpaghettiKartTour/actions/workflows/android-compile.yml) run for `tour-controls` and download the `spaghetti-kart-debug-apk` artifact. The run summary lists the commit and SHA-256 of the APK. Unzip it and open `spaghettikart-debug.apk` on the phone; no `adb` flags are needed.

**Installing beside the old port.** The Tour build's package is `com.izzy.kart.tour.debug`, so it installs next to the original port (`com.izzy.kart`) and older debug builds (`com.izzy.kart.debug`) instead of replacing them. Nothing is deleted from those apps, and nothing is shared with them. To bring progress across, open **Saves** in the old app and choose **Back up all**, then use **Settings → Saves → Import** in the Tour build with that file. Export mods from **Mods** in the old app and bring them in with **Import mod** or **Import folder**. The ROM is chosen once per app.

**Updating.** CI debug APKs from this point on are all signed with the same public, debug-only key (`android/app/tour-debug.keystore`), so a newer build installs over an older one and keeps the imported ROM, saves and mods. That key must never sign a release.
