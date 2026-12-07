#!/usr/bin/env bash
# Runs a command only against the validated disposable emulator, with
# ANDROID_SERIAL pinned to it (adb and Gradle's connected tasks both honour
# it). Refuses before running anything otherwise.
#   on_disposable_emulator.sh <command> [args...]
set -euo pipefail
here="$(cd "$(dirname "$0")" && pwd)"
serial="$(bash "$here/require_disposable_emulator.sh")" || exit 3
export ANDROID_SERIAL="$serial"
echo "on disposable emulator $serial: $*" >&2
exec "$@"
