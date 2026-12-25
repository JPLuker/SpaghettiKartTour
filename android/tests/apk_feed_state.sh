#!/usr/bin/env bash
# Prints "feed-enabled" if the APK carries the private tester feed's public key
# (BuildConfig.TESTER_FEED_KEY, set only with TOUR_TESTER_FEED=true), else
# "unconfigured". The key itself is not secret; a feed-enabled APK is meant
# only for testers and must never be a public artifact (see android-compile.yml).
set -euo pipefail
apk="$1"
here="$(cd "$(dirname "$0")" && pwd)"
key="$(sed -n 's/^feedKey=//p' "$here/../tester-feed.properties")"
[ -n "$key" ] || { echo "no feedKey in tester-feed.properties" >&2; exit 2; }
unzip -l "$apk" 'classes*.dex' >/dev/null || { echo "can't read the dex files of $apk" >&2; exit 2; }
if unzip -p "$apk" 'classes*.dex' | grep -a -F "$key" >/dev/null; then echo feed-enabled; else echo unconfigured; fi
