#!/usr/bin/env bash
# Builds and checks a tester APK (the private tester feed configured) on a
# private machine or in the private feed repository's own Actions. Never run
# it in this public repository's CI with an upload: its artifacts are public.
#
#   tools/tester-feed/build_tester_apk.sh <version-code> [<out.apk>]
#
# By default it only builds and checks the APK: it never touches a device.
# The device tests (instrumentation suite, installed-file check, two-version
# update check) uninstall and overwrite the app and its data, so they run only
# when you opt in for a disposable emulator:
#
#   TOUR_DISPOSABLE_EMULATOR=yes-erase-app-data tools/tester-feed/build_tester_apk.sh 1100
#
# with exactly one target attached, and that target an emulator
# (android/tests/require_disposable_emulator.sh). Anything else (a phone, two
# devices, an offline or unknown target) is refused before the build starts
# and again right before the first device step, with no adb change made.
#
# Needs: the Android SDK and NDK (versions in android/app/build.gradle.kts),
# and android/app/src/main/assets/spaghetti.o2r (the "Generate spaghetti.o2r"
# step of .github/workflows/android-compile.yml). Uses no token and no key:
# the feed URL and public key come from android/tester-feed.properties.
set -euo pipefail
root="$(cd "$(dirname "$0")/../.." && pwd)"
code="${1:?version code, higher than the last tester build}"
out="${2:-$root/spaghettikart-tester.apk}"
gradle="${TOUR_GRADLE_CMD:-./gradlew}"
guard="$root/android/tests/require_disposable_emulator.sh"
device_tests=false
if [ -n "${TOUR_DISPOSABLE_EMULATOR:-}" ]; then
  # Asked for device tests: the target must pass now, before anything is built.
  ANDROID_SERIAL="$(bash "$guard")" || exit 3
  export ANDROID_SERIAL
  device_tests=true
fi
[ -f "$root/android/app/src/main/assets/spaghetti.o2r" ] || { echo "spaghetti.o2r is missing" >&2; exit 1; }
if [ -n "$(git -C "$root" status --porcelain --untracked-files=no)" ]; then
  echo "The source tree has uncommitted changes; a tester APK must be an exact commit." >&2
  exit 1
fi
export TOUR_TESTER_FEED=true
export TOUR_VERSION_CODE="$code"
export TOUR_GIT_SHA="$(git -C "$root" rev-parse HEAD)"
(cd "$root/android" && $gradle -Parm64Only testDebugUnitTest assembleDebug)
cp "$root/android/app/build/outputs/apk/debug/app-debug.apk" "$out"
state="$(bash "$root/android/tests/apk_feed_state.sh" "$out")"
[ "$state" = "feed-enabled" ] || { echo "expected a feed-enabled APK, got $state" >&2; exit 1; }
echo "tester APK: $out"
echo "  commit $TOUR_GIT_SHA, versionCode $code, SHA-256 $(sha256sum "$out" | cut -d' ' -f1)"
if [ "$device_tests" != true ]; then
  echo "No device tests: not opted in (TOUR_DISPOSABLE_EMULATOR=yes-erase-app-data, disposable emulator only)." >&2
  exit 0
fi
# The target again, right before the first device step: it may have changed during the build.
[ "$(bash "$guard")" = "$ANDROID_SERIAL" ] || { echo "REFUSED: the target changed during the build" >&2; exit 3; }
export EVIDENCE="$(dirname "$out")/evidence.txt"
: > "$EVIDENCE"
# The same file Gradle installs for the tests, checked before and after.
bash "$root/android/tests/verify_build_output.sh" "$out"
(cd "$root/android" && $gradle -Parm64Only connectedDebugAndroidTest \
  -Pandroid.testInstrumentationRunnerArguments.expectTesterFeed=true \
  -Pandroid.testInstrumentationRunnerArguments.expectVersionCode="$code" \
  -Pandroid.testInstrumentationRunnerArguments.expectGitSha="$TOUR_GIT_SHA")
bash "$root/android/tests/verify_build_output.sh" "$out"
(cd "$root/android" && $gradle -Parm64Only installDebug)
bash "$root/android/tests/verify_installed_apk.sh" "$out" com.izzy.kart.tour.debug
python3 "$root/android/tests/check_instrumentation_results.py" \
  "$root/android/app/build/outputs/androidTest-results/connected" "$EVIDENCE" "$out"
# The two-version in-place update check: this build (A) and the same commit one version on (B).
(cd "$root/android" && TOUR_VERSION_CODE=$((code + 1)) $gradle -Parm64Only assembleDebug)
cp "$root/android/app/build/outputs/apk/debug/app-debug.apk" "$(dirname "$out")/upgrade-B.apk"
bash "$root/android/tests/upgrade_check.sh" "$out" "$(dirname "$out")/upgrade-B.apk" \
  "$root/android/app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk" "$TOUR_GIT_SHA" "$(dirname "$out")"
