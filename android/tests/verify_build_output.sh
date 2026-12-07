#!/usr/bin/env bash
# Proves Gradle's debug APK output (what connectedDebugAndroidTest and
# installDebug install) is still the packaged APK: nothing was rebuilt with
# other settings between packaging and testing.
#   verify_build_output.sh <packaged.apk> [<build output apk>]
set -euo pipefail
apk="$1"
out="${2:-android/app/build/outputs/apk/debug/app-debug.apk}"
expected="$(sha256sum "$apk" | cut -d' ' -f1)"
actual="$(sha256sum "$out" | cut -d' ' -f1)"
if [ "$actual" != "$expected" ]; then
  echo "FAIL: Gradle's output $out ($actual) is not the packaged APK ($expected)" >&2
  exit 1
fi
line="Gradle's output is the packaged APK: SHA-256 $actual"
echo "$line"
# Evidence for check_instrumentation_results.py, when the job collects it.
[ -z "${EVIDENCE:-}" ] || echo "$line" >> "$EVIDENCE"
