# SpaghettiKartTour Android interface assets

SpaghettiKartTour's Android interface (title, Game Select, pickers, pause,
results, Settings, race HUD row) is its own. This file lists every asset it
ships and every asset it borrows from the player's game data.

## Shipped in the APK

| Asset | Where | Source | License |
|---|---|---|---|
| Barlow Condensed ExtraBold Italic | `android/app/src/main/res/font/barlow_condensed_extrabold_italic.ttf` | [jpt/barlow](https://github.com/jpt/barlow) v1.422 | SIL Open Font License 1.1 (notice: `android/app/src/main/assets/licenses/Barlow-OFL.txt`) |
| Barlow Regular | `android/app/src/main/res/font/barlow_regular.ttf` | same | same |
| Barlow SemiBold | `android/app/src/main/res/font/barlow_semibold.ttf` | same | same |
| Icons (pause bars, gear, back chevron, cup, clock, flag) | drawn in code, `UiKit.kt` | original to this project | same as the project |
| Angled buttons, panels, checker accents | drawn in code, `UiKit.kt`, `Brand.kt` | original, styled after the [project website](../docs/index.html) | same as the project |
| Spaghetti Kart Tour wordmark | `android/app/src/main/res/drawable-nodpi/tour_wordmark.webp` | the project's own logo, supplied and approved by the project owner (commit 0315f78, PR #2) | the project's own |
| Course cards (cup and course previews) | drawn in code, `CourseCards.kt` | original: cup colour over the brand navy, the brand stripes and checker band, Barlow type; no game art | same as the project |
| Title sky gradient and missing-texture cloud fallback | drawn in code, `ClassicMenuView.kt` | Project UI; no stock sky bitmap is packaged | same as the project |

Private build 1107 injects the supplied 640×480 JPEG from the private tester repository. SHA-256: `4065ef3268c938777a7c14ae17fbb36c5685fb5f6bb826b2ad9a42ea2f73c6fc`. Public redistribution is uncleared. The private input is excluded from public source, APKs, screenshots and CI artifacts. Old local title copies remain on disk and are ignored. The 1106 racing photograph is absent. From 1109 the title uses the new sky scene and this prior private JPEG is no longer staged.

**Not shipped, by design:** no course stills, screenshots, captures or other
game imagery are in the APK or this repository, and none are made on the phone
any more (the course-art capture step was removed). No AI-generated art.

The Barlow notice is also shown in Settings › Credits › License notices.

Considered as references, not shipped: [Pixel Racing UI](https://opengameart.org/content/pixel-racing-ui),
[Kenney Racing Pack](https://kenney.nl/assets/racing-pack) and
[Kenney Game Icons](https://kenney.nl/assets/game-icons) (all CC0). If any of
their files are added later, list each one here with its pack and license.

## Read from the player's own game data (never shipped)

These come from the `mk64.o2r` the app builds on the phone from the player's
ROM (`MenuArt.kt`). Before a ROM is imported, and whenever one is missing, the
interface falls back to the project's own colours and type.

| Asset | Used for |
|---|---|
| `textures/player_selection/*_face_*` | Driver picker faces |
| `textures/texture_tkmk00/gTextureMenu*Cup` | Cup symbols in the cup picker |
| `textures/texture_tkmk00/*`, game font | Fallback labels only |
| `textures/other_textures/exhaust_5`, Mario Raceway cloud strip | The Android title’s two one-way cloud layers |

The cup and course selectors look for the game's own 128x78 previews
(`textures/player_selection/gTextureCoursePreview*`) in the player's
existing local archive. These are original-resolution art, not new HD
screenshots. The offline branded cards remain the fallback for missing
textures and custom courses. No art-preparation screen, capture, fetch, or
separate install step is used.

## Public alpha review

Public alpha builds opt in with `-PpublicAlpha=true`. Review the issue list and version in `android/app/src/main/res/values/alpha_notice.xml` before distributing an alpha. The list is currently empty pending review. The private tester configuration rejects this flag.

The Credits section reads packaged license texts offline. Before public distribution, review the complete native dependency and bundled course-asset inventory and corresponding source obligations. In particular, Torch at `2d474ddb` calls Chocobo1/Hash in `src/Companion.cpp`; the bundled SHA-1 header carries GPL-3.0-or-later. Its notice and license text are included. The root checkout has no top-level license file.
