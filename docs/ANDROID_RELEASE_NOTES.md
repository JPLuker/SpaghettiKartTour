# In-game update notes

For each release, add `android/app/src/main/assets/release-notes/<versionCode>.txt`
before building the APK. Use the numeric Android versionCode for that exact
build, not the versionName, with one short plain-text bullet per line. The
game uses only matching notes; if no notes are bundled for the installed code,
it shows the build identification and a neutral fallback.

Players who upgrade an existing install see the notes once, on a quiet title
or Game Select screen. Continue or Android Back dismisses them. Clean installs
get first-run setup instead, and notes never reset saves or preferences.
The screen works offline and does not require tester access.

For an update introducing or changing controls, put `@controls` on its own
line above the notes. It adds an optional interactive Try Controls step
without changing the player's saved controls. Unmarked builds display
version notes only.
