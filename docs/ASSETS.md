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

The Barlow notice is also shown in Settings › Data › Licenses.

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
| `textures/player_selection/gTextureCoursePreview*` (16 courses) | Title shot, crossfading menu backdrop, course picker |
| `textures/player_selection/*_face_*` | Driver picker faces |
| `textures/texture_tkmk00/*`, game font | Fallback labels only |
