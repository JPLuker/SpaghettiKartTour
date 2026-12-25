#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")/../.."
tmp="$(mktemp -d)"
trap 'rm -rf "$tmp"' EXIT
python3 android/tests/extract_c_function.py "$tmp/cup_trophy_engine.inc" src/save.c \
    func_800B54EC func_800B5508 func_800B536C
for platform in desktop android; do
    flags=()
    if [[ "$platform" == android ]]; then flags+=(-D__ANDROID__); fi
    "${CC:-cc}" -std=c11 -Wall -Wextra -Werror -I"$tmp" "${flags[@]}" android/tests/tour_cup_trophy_test.c -o "$tmp/cup-trophy"
    "$tmp/cup-trophy"
    echo "Grand Prix trophy save test passed ($platform)"
done
