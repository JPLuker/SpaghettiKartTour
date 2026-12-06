# Building tester APKs privately

A tester APK is the app built with the private tester feed configured
(`TOUR_TESTER_FEED=true`). This source repository is public, and so are its
Actions artifacts and releases. So:

- **Public CI** (`.github/workflows/android-compile.yml`):
  - `build-android` builds the ordinary APK (`TOUR_TESTER_FEED=false`). Before any upload it
    refuses an APK that carries the feed (`android/tests/apk_feed_state.sh`).
  - `tester-feed-check` builds the tester APK with the exact settings it ships with. It runs the
    unit tests and the full instrumentation suite on that file (`BuildUnderTestTest` ties the
    results to the build), checks the installed file is the built one, and **uploads nothing**.
    `android/tests/check_tester_job_private.py` fails the run if anyone adds an upload or release
    step to that job.
- **A tester APK for testers** is built from an exact public commit somewhere private: a private
  machine with `tools/tester-feed/build_tester_apk.sh`, or the private feed repository's own
  Actions (`tools/tester-feed/tester-build.yml.example`).
  - It uses no token and no key: the feed URL and public key are in
    `android/tester-feed.properties`.
  - Its artifact is private there.
  - Publishing it means uploading it as a release asset of the private repository and signing
    `feed.json` (`make_feed.py sign`) with the feed's private key. That stays a separate step
    for whoever holds the key.
