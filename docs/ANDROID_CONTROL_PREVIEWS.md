# Android control previews

Record the current Android build in Practice Drive. Show the controls in the
frame and keep the gameplay at normal speed. Use the same driver, course and
orientation for all four clips to make the input differences clear. About
five seconds per clip is enough:

- `signature.mp4`: steer with a road swipe, then hold and release Drift.
- `tour-steering.mp4`: a road swipe turns; start from Drift to slide.
- `tour-drifting.mp4`: a road swipe slides; start from Steer to turn.
- `tilt.mp4`: tilt a real phone to turn; hold Drift to slide. Use a short
  on-screen tilt cue or a phone inset so it is not just a kart turning.

Trim to a complete gesture, without the Android status or recording UI. Use
silent H.264 / yuv420p MP4 at about 480p and preserve the recorded aspect
ratio; do not stretch or crop out controls. Put the four files into
`android/app/src/main/assets/control-previews/`. The player chooses the
matching clip in Settings and onboarding and stops when that view is hidden.
Development builds with missing clips keep the diagram. Do not call a
release's previews "gameplay" until all four actual captures are bundled.

Verify on Android: switch through all four presets, confirm the right
video replaces the diagram, confirm its muted loop, and close/reopen
Settings without hearing audio or keeping playback active. Check both
screen orientations and preserve the original race footage.
