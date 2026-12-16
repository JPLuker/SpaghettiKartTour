#!/usr/bin/env bash
# Gate for anything that installs, uninstalls, writes app data or runs a
# Gradle connected task: those erase or overwrite com.izzy.kart.tour.debug,
# and on a real phone that means real saves. Passes only for a disposable
# emulator the caller has explicitly opted in, and prints the pinned target:
#
#   TOUR_DISPOSABLE_EMULATOR=yes-erase-app-data [ANDROID_SERIAL=emulator-5554] \
#     require_disposable_emulator.sh          -> prints "emulator-5554", exit 0
#
# Fails (exit 3, nothing printed on stdout) when:
#   - TOUR_DISPOSABLE_EMULATOR isn't exactly "yes-erase-app-data";
#   - no device is attached, or more than one is (even with a serial given:
#     one attached target only, so nothing can be picked by mistake);
#   - the one target isn't in the "device" state (offline, unauthorized, ...);
#   - ANDROID_SERIAL is set and isn't that target;
#   - the target isn't an emulator: serial emulator-<port>, ro.kernel.qemu or
#     ro.boot.qemu = 1, and ro.hardware ranchu or goldfish, all of them.
# It only ever runs `adb devices` and `adb -s <serial> shell getprop`.
set -uo pipefail
deny() { echo "REFUSED (no device changed): $*" >&2; exit 3; }

[ "${TOUR_DISPOSABLE_EMULATOR:-}" = "yes-erase-app-data" ] || \
  deny "set TOUR_DISPOSABLE_EMULATOR=yes-erase-app-data to confirm the target is a disposable emulator whose app data may be erased"
command -v adb >/dev/null || deny "adb isn't installed"

listing="$(adb devices 2>/dev/null | tr -d '\r' | sed '1d' | sed '/^[[:space:]]*$/d' | sed '/^\*/d')" || deny "adb devices failed"
count="$(printf '%s\n' "$listing" | sed '/^$/d' | wc -l | tr -d ' ')"
[ "$count" -ge 1 ] || deny "no device or emulator is attached"
[ "$count" -eq 1 ] || deny "$count devices are attached; attach only the disposable emulator"
serial="$(printf '%s\n' "$listing" | awk '{print $1}')"
state="$(printf '%s\n' "$listing" | awk '{print $2}')"
[ "$state" = "device" ] || deny "$serial is '$state', not ready"
if [ -n "${ANDROID_SERIAL:-}" ] && [ "$ANDROID_SERIAL" != "$serial" ]; then
  deny "ANDROID_SERIAL=$ANDROID_SERIAL isn't the attached target ($serial)"
fi
[[ "$serial" =~ ^emulator-[0-9]+$ ]] || deny "$serial isn't an emulator serial"
prop() { adb -s "$serial" shell getprop "$1" 2>/dev/null | tr -d '\r[:space:]'; }
qemu="$(prop ro.kernel.qemu)"; bootqemu="$(prop ro.boot.qemu)"; hardware="$(prop ro.hardware)"
[ "$qemu" = "1" ] || [ "$bootqemu" = "1" ] || deny "$serial doesn't report itself as an emulator (ro.kernel.qemu/ro.boot.qemu)"
case "$hardware" in ranchu|goldfish) ;; *) deny "$serial has hardware '$hardware', not an emulator's" ;; esac
echo "$serial"
