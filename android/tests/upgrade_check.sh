#!/usr/bin/env bash
# Two-version in-place update check on a connected emulator or device, with
# synthetic app data and local fixtures only (no token, no real key):
#
#   upgrade_check.sh <A.apk> <B.apk> <androidTest.apk> <source-sha> <out-dir>
#
#  1. installs build A clean and seeds synthetic data in every place real data
#     lives (UpgradeDataTest#seed);
#  2. updates to build B in place (same app ID and signer, higher versionCode)
#     and checks every piece survived, untouched, and that it was an update,
#     not a reinstall (UpgradeDataTest#verify);
#  3. checks Android refuses A again (downgrade), and B signed by another key
#     with no proof of rotation; the data is still there after both;
#  4. signs B with APK Signature Scheme v3 key rotation from the public debug
#     key to a throwaway fixture key, made for this run and deleted, and checks
#     that one does update in place with the data kept, and that the installed
#     signer is then the fixture key;
#  5. writes the exact source, versions, hashes, certificates and results to
#     <out-dir>/upgrade-audit.json and upgrade-results.txt.
# Fails (non-zero) on the first check that doesn't hold.
#
# It uninstalls and overwrites the app, so it runs only on a disposable
# emulator the caller opted in (TOUR_DISPOSABLE_EMULATOR=yes-erase-app-data);
# anything else is refused before a single adb change (require_disposable_emulator.sh).
set -euo pipefail
SERIAL="$(bash "$(dirname "$0")/require_disposable_emulator.sh")" || exit 3
export ANDROID_SERIAL="$SERIAL"
A="$1"; B="$2"; TEST_APK="$3"; SOURCE="$4"; OUT="$5"
PKG=com.izzy.kart.tour.debug
RUNNER=com.izzy.kart.tour.debug.test/androidx.test.runner.AndroidJUnitRunner
ROOT="$(cd "$(dirname "$0")/../.." && pwd)"
TOOLS="$(ls -d "${ANDROID_HOME:?ANDROID_HOME}"/build-tools/*/ | sort -V | tail -1)"
APKSIGNER="${TOOLS}apksigner"; AAPT2="${TOOLS}aapt2"
DEBUG_KS="$ROOT/android/app/tour-debug.keystore"
mkdir -p "$OUT"
RESULTS="$OUT/upgrade-results.txt"; : > "$RESULTS"
WORK="$(mktemp -d)"; trap 'rm -rf "$WORK"' EXIT

say() { echo "$*" | tee -a "$RESULTS"; }
fail() { say "FAIL: $*"; exit 1; }
version_of() { "$AAPT2" dump badging "$1" | sed -n "s/.*versionCode='\([0-9]*\)'.*/\1/p" | head -1; }
package_of() { "$AAPT2" dump badging "$1" | sed -n "s/^package: name='\([^']*\)'.*/\1/p" | head -1; }
signer_of() { "$APKSIGNER" verify --print-certs "$1" | sed -n 's/.*certificate SHA-256 digest: \([0-9a-f]*\).*/\1/p' | tail -1; }
sha_of() { sha256sum "$1" | cut -d' ' -f1; }

# Runs one UpgradeDataTest step; it must really run (not be skipped) and pass.
step() {
  local name="$1"; shift
  local log="$WORK/$name.log"
  adb -s "$SERIAL" shell am instrument -w -r -e class "com.izzy.kart.UpgradeDataTest#$name" -e upgradeStep "$name" "$@" "$RUNNER" > "$log" 2>&1 || true
  if grep -q "AssumptionViolatedException" "$log" || ! grep -q "OK (1 test)" "$log"; then
    cat "$log"
    fail "UpgradeDataTest#$name ($*) did not run and pass"
  fi
  say "PASS UpgradeDataTest#$name $*"
}

# Install, expecting success or a given Android refusal.
install_expect() {
  local apk="$1" want="$2" label="$3" got all
  all="$(adb -s "$SERIAL" install -r "$apk" 2>&1 | tr -d '\r' || true)"
  # adb prints "Success", or "... Failure [INSTALL_FAILED_...]", among other lines.
  got="$(printf '%s\n' "$all" | grep -E 'Success|Failure|INSTALL_' | tail -1 || true)"
  [ -n "$got" ] || { printf '%s\n' "$all"; fail "$label: no result from adb install"; }
  case "$want" in
    Success) [[ "$got" == Success* ]] || fail "$label: expected Success, got: $got" ;;
    *) [[ "$got" == *"$want"* ]] || fail "$label: expected $want, got: $got" ;;
  esac
  say "PASS $label -> ${got}"
}

[ "$(package_of "$A")" = "$PKG" ] && [ "$(package_of "$B")" = "$PKG" ] || fail "both APKs must be $PKG"
VA="$(version_of "$A")"; VB="$(version_of "$B")"
[ "$VB" -gt "$VA" ] || fail "B ($VB) must be newer than A ($VA)"
SA="$(signer_of "$A")"; SB="$(signer_of "$B")"
[ -n "$SA" ] && [ "$SA" = "$SB" ] || fail "A and B must have the same signer ($SA / $SB)"
say "A: versionCode $VA, SHA-256 $(sha_of "$A"), signer $SA"
say "B: versionCode $VB, SHA-256 $(sha_of "$B"), signer $SB"

# 1. A, clean, with synthetic data.
adb -s "$SERIAL" uninstall "$PKG" >/dev/null 2>&1 || true
install_expect "$A" Success "install A"
adb -s "$SERIAL" install -r "$TEST_APK" >/dev/null
step seed -e expectVersionCode "$VA"

# 2. In-place update to B.
install_expect "$B" Success "update A -> B in place"
step verify -e expectVersionCode "$VB" -e expectSigner "$SB"

# 3. Refusals, and the data still there afterwards.
install_expect "$A" INSTALL_FAILED_VERSION_DOWNGRADE "downgrade B -> A refused"
FIXTURE_PASS="$(openssl rand -hex 16)"
keytool -genkeypair -keystore "$WORK/fixture.jks" -storetype PKCS12 -storepass "$FIXTURE_PASS" -keypass "$FIXTURE_PASS" \
  -alias fixture -keyalg RSA -keysize 2048 -validity 2 -dname "CN=Upgrade check fixture, O=Not for distribution" >/dev/null 2>&1
FIXTURE_SIGNER="$(keytool -list -v -keystore "$WORK/fixture.jks" -storepass "$FIXTURE_PASS" -alias fixture \
  | sed -n 's/.*SHA256: //p' | tr -d ':' | tr 'A-F' 'a-f')"
"$APKSIGNER" sign --ks "$WORK/fixture.jks" --ks-pass "pass:$FIXTURE_PASS" --ks-key-alias fixture --key-pass "pass:$FIXTURE_PASS" \
  --out "$WORK/B-other-signer.apk" "$B"
install_expect "$WORK/B-other-signer.apk" INSTALL_FAILED_UPDATE_INCOMPATIBLE "B signed by another key (no rotation) refused"
step verify -e expectVersionCode "$VB" -e expectSigner "$SB"

# 4. Key rotation (v3 proof of rotation, debug key -> fixture key): updates in place.
"$APKSIGNER" rotate --out "$WORK/lineage" \
  --old-signer --ks "$DEBUG_KS" --ks-pass pass:android --ks-key-alias androiddebugkey --key-pass pass:android \
  --new-signer --ks "$WORK/fixture.jks" --ks-pass "pass:$FIXTURE_PASS" --ks-key-alias fixture --key-pass "pass:$FIXTURE_PASS"
"$APKSIGNER" sign --ks "$DEBUG_KS" --ks-pass pass:android --ks-key-alias androiddebugkey --key-pass pass:android \
  --next-signer --ks "$WORK/fixture.jks" --ks-pass "pass:$FIXTURE_PASS" --ks-key-alias fixture --key-pass "pass:$FIXTURE_PASS" \
  --lineage "$WORK/lineage" --rotation-min-sdk-version 28 --out "$WORK/B-rotated.apk" "$B"
install_expect "$WORK/B-rotated.apk" Success "B with key rotation debug -> fixture updates in place"
step verify -e expectVersionCode "$VB" -e expectSigner "$FIXTURE_SIGNER"
say "after rotation the installed signer is the fixture key $FIXTURE_SIGNER (was $SA)"

step clean
adb -s "$SERIAL" uninstall "$PKG" >/dev/null 2>&1 || true

python3 - "$OUT/upgrade-audit.json" <<PY
import json, sys
json.dump({
  "source": "$SOURCE",
  "package": "$PKG",
  "A": {"apk": "$(basename "$A")", "versionCode": $VA, "sha256": "$(sha_of "$A")", "signerSha256": "$SA"},
  "B": {"apk": "$(basename "$B")", "versionCode": $VB, "sha256": "$(sha_of "$B")", "signerSha256": "$SB"},
  "otherSignerWithoutRotation": "INSTALL_FAILED_UPDATE_INCOMPATIBLE",
  "rotatedTo": {"signerSha256": "$FIXTURE_SIGNER", "note": "throwaway fixture key, made for this run and deleted"},
  "results": open("$RESULTS").read().splitlines(),
}, open(sys.argv[1], "w"), indent=1)
PY
say "upgrade check passed; audit in $OUT/upgrade-audit.json"
