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
  Actions with `tools/tester-feed/private-tester-build.yml` (see below).
  - It uses no token and no key: the feed URL and public key are in
    `android/tester-feed.properties`.
  - On a private machine it only builds and checks the APK unless you opt in to device tests on
    a disposable emulator: `TOUR_DISPOSABLE_EMULATOR=yes-erase-app-data`, with that emulator the
    only attached target. They erase the app's data, so never on a phone.
  - Its artifact is private there.
  - Publishing it means uploading it as a release asset of the private repository and signing
    `feed.json` (`make_feed.py sign`) with the feed's private key. That stays a separate step
    for whoever holds the key.

## The private workflow (`private-tester-build.yml`)

It goes in the private repository as `.github/workflows/tester-build.yml` and nowhere else. It is
not installed there yet: that is the repository owner's step.

**Run it** by hand with the exact 40-character commit of `JPLuker/SpaghettiKartTour` and a
versionCode higher than the last tester build.

**It refuses to run (fails, doesn't skip)** unless all of these hold:
- it is in `JPLuker/SpaghettiKartTour-TesterFeed`;
- that repository is private, according to the run's own event;
- the commit is a full 40-character SHA;
- the version is a positive number.

**Every other job depends on that guard.**

**What it uses:**
- `contents: read` only, and no secrets;
- checkouts of the public source at that commit, with `persist-credentials: false`, each
  followed by a check that the checked-out HEAD is that commit.

**What it builds:**
- `spaghetti.o2r`, exactly as the public workflow does;
- the feed-enabled APK, with one set of settings (`TOUR_TESTER_FEED`, `TOUR_VERSION_CODE`,
  `TOUR_GIT_SHA`) for every Gradle call.

**It checks the APK:** present, signed (`apksigner verify`), feed-enabled, and the right package
and versionCode.

**On its own disposable emulator only.** The emulator step sets
`TOUR_DISPOSABLE_EMULATOR=yes-erase-app-data`, runs `require_disposable_emulator.sh` first, and
wraps every device line in `on_disposable_emulator.sh`. Any other target (a phone, two devices,
an offline or unknown one) is refused before a single adb change.

**There, it runs:**
- the full instrumentation suite on that file (`BuildUnderTestTest` ties the results to the
  build);
- the build-output and installed-file SHA-256 checks;
- the two-version update check (`android/tests/upgrade_check.sh`).

**It fails unless:**
- the suite ran (40 or more tests passed, none failed; skipped tests don't count);
- `BuildUnderTestTest` passed rather than being skipped;
- the evidence shows Gradle's output and the installed file were that APK's exact SHA-256
  (`check_instrumentation_results.py`).

**Only then does it upload one private artifact** (30 days):
- the APK;
- `build-record.json` with the source, versionCode, APK SHA-256 and size, signer certificate,
  instrumentation summary, upgrade audit and run link;
- the signature report, the raw instrumentation results and the evidence.

It never publishes a release or a feed.

**How it is checked:** `android/tests/check_private_tester_workflow.py` verifies all of the
above in the public CI. `android/tests/test_workflow_checks.py` shows that each broken guarantee
fails the check:
- a mutated workflow;
- the guard run against the wrong repository, a public repository, or a branch name;
- tampered or incomplete test results.

## The two-version update check (`android/tests/upgrade_check.sh`)

It needs no secrets: synthetic data and throwaway fixtures only.

1. **Install A clean and seed synthetic data** in each place real data lives (`UpgradeDataTest`):
   - app settings and achievements preferences;
   - a save-sized file in the game folder;
   - a course picture in internal files;
   - a fixture tester token under its Android Keystore key.
2. **Update to B in place** (same app ID and signer, versionCode + 1). Everything is still there,
   unchanged, and the first install time is unchanged, so it was an update, not a reinstall.
3. **Refusals:** Android refuses A over B (`INSTALL_FAILED_VERSION_DOWNGRADE`) and B signed by
   another key (`INSTALL_FAILED_UPDATE_INCOMPATIBLE`). The data is checked again after both.
4. **Key rotation:** B signed with APK Signature Scheme v3 proof of rotation, from the public
   debug key to a fixture key generated for the run and deleted after it, updates in place with
   the data kept. Afterwards the installed signer is the fixture key.
5. **Record:** the source commit, both versions, hashes and signer certificates, and every
   result, written to `upgrade-audit.json`.

It runs in the public `tester-feed-check` job on every PR, on the feed-enabled build, and in the
private workflow.
