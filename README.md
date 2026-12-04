# Spaghetti Kart Tour

![Spaghetti Kart Tour](docs/assets/brand/wordmark.webp)

**Mario Kart 64 with touch controls built for Android.** SpaghettiKartTour is an unofficial, Android-focused fork of SpaghettiKart. The goal is to keep Mario Kart 64's tracks, gameplay, and racing physics while making it feel natural to play on a phone.

This is a native port, not an emulator or a recreation of Mario Kart Tour. Tour is the inspiration for the controls: drag to steer, let the kart accelerate on its own, and tap or flick to use items.

## Project status

**In development.** The touch-first update is on the `tour-controls` branch in [PR #1](https://github.com/JPLuker/SpaghettiKartTour/pull/1), not merged into `main`. An earlier ARM64 test APK installed and reached the ROM chooser on Android 14, but it does not include the latest touch-first changes. The newer build and real-device racing still need verification. Follow the [Android build workflow](https://github.com/JPLuker/SpaghettiKartTour/actions/workflows/android-compile.yml) for build results and artifacts from successful runs.

## What the touch-first update is built around

- **Steering:** Drag horizontally to steer. The on-track guide shows your heading, and auto-acceleration starts at GO.
- **Drifting and items:** Drift is a deliberate touch action, separate from steering. Tap to use an item or flick vertically to aim a compatible item.
- **Touch menus:** Direct-tap selection and contextual pause, resume and back actions. The Android release is touch-only by design, with no physical gamepad racing. Older test APKs may still accept gamepad input until the launch requirement is implemented and verified.
- **Orientation:** The touch-first update defaults to Follow device and keeps explicit portrait and landscape overrides.
- **First-run setup:** Pick your own ROM and watch extraction progress. The app reaches 100% after it saves the game archive on-device.
- **Compatibility:** The project keeps SpaghettiKart's saves and mod support. Save reload, mod loading, and upgrades are part of release testing.

## Planned expansions and achievements

Download community track packs in-game, race them as new Grand Prix cups or pick any installed course for a single Quick Race. Local achievements are planned to work offline without an account. See the [Tour roadmap](docs/TOUR_ROADMAP.md) for scope and testing priorities.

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
