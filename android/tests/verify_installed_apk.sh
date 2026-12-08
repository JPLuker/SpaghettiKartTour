#!/usr/bin/env bash
# Proves the APK installed on the connected device is byte-for-byte the
# packaged one: pulls the installed base.apk and compares SHA-256s.
#   verify_installed_apk.sh <packaged.apk> <package>
set -euo pipefail
apk="$1"; package="$2"
# Read-only, but pinned to the same validated target as everything else.
SERIAL="$(bash "$(dirname "$0")/require_disposable_emulator.sh")" || exit 3
expected="$(sha256sum "$apk" | cut -d' ' -f1)"
path="$(adb -s "$SERIAL" shell pm path "$package" | tr -d '\r' | sed -n 's/^package://p' | grep 'base.apk$' | head -1 || true)"
[ -n "$path" ] || { echo "FAIL: $package is not installed" >&2; exit 1; }
tmp="$(mktemp -d)"
adb -s "$SERIAL" pull "$path" "$tmp/installed.apk" >/dev/null
actual="$(sha256sum "$tmp/installed.apk" | cut -d' ' -f1)"
rm -rf "$tmp"
if [ "$actual" != "$expected" ]; then
  echo "FAIL: installed $package is $actual, packaged APK is $expected" >&2
  exit 1
fi
line="Installed $package on the emulator is the packaged APK: SHA-256 $actual"
echo "$line"
[ -z "${EVIDENCE:-}" ] || echo "$line" >> "$EVIDENCE"
