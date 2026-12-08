# Tester updates (Android)

A way for testers to update the review build in place. It starts from **Settings › Data › Tester
updates › Check for updates**, or from a quiet check when the game starts.

**Startup check (2026-12-07):** in a tester build with a saved token, the game looks at the feed once
when it starts, on a background thread, at most every 15 minutes. It never blocks anything:
- It is silent unless the signed feed offers a verified newer build. Being up to date, offline, a
  refused feed or a token problem show nothing; Settings › Check for updates still explains them.
- The offer waits for a calm moment: the title or Game Select, after setup and course art, never
  in a race or over another dialog.
- Each version is offered once. **Not now** closes it, and the manual check still works.
- Installing is unchanged: download, the same checks (SHA-256, package, version, signer), then
  Android asks the tester to confirm.
- Without a token, or in a public/PR build, nothing is sent (`StartupPrompts`,
  `StartupPromptsTest`).

The flow is separate from any public alpha. It has its own channel (`tester`), and the feed is
set only when a build is made.

**Status (2026-12-06, evening):**
- **Feed:** Joseph chose a private feed, the private repository `JPLuker/SpaghettiKartTour-TesterFeed`. It holds a signed, non-installable bootstrap marker. The app reads the feed through GitHub's API with each tester's own token.
- **Build config:** the feed URL and the feed's public key (both non-secret) are in `android/tester-feed.properties`. Only a tester build gets them (`TOUR_TESTER_FEED=true`).
  - Public CI builds that only in the `tester-feed-check` job, which never uploads anything.
  - Every APK the public repository publishes stays unconfigured.
- **Not done here:** no live feed, APK or token was published, created or used. The publishing job isn't written yet.

## Building and testing the tester APK

See `tools/tester-feed/PRIVATE_BUILD.md`.

- **Public CI never uploads a feed-enabled APK.** `build-android` builds with
  `TOUR_TESTER_FEED=false` and refuses to upload any APK carrying the feed.
- **The feed-enabled build is tested in public CI.** `tester-feed-check` builds it with the exact
  settings it ships with, tests that very file, and uploads nothing.
- **Testers' copies are built privately.** Use `tools/tester-feed/build_tester_apk.sh`, or the
  template for the private repository's Actions.
- **Device tests run only on a disposable emulator.** The instrumentation suite, the installed-file
  check and the update check uninstall and overwrite the app. They refuse every target except a
  single opted-in emulator (`TOUR_DISPOSABLE_EMULATOR=yes-erase-app-data`,
  `android/tests/require_disposable_emulator.sh`) before any adb change. Never point them at a
  phone with saves on it.
- **Every Gradle call in a job uses the same settings.** Version code, commit and feed are written
  to `$GITHUB_ENV` once, the APK is copied (not moved) so Gradle's output stays in place, and the
  tests check it:
  - `verify_build_output.sh` confirms Gradle's output is the packaged file, before and after the
    tests;
  - `BuildUnderTestTest` confirms the installed app reports the expected feed state, version and
    commit;
  - `verify_installed_apk.sh` confirms the file on the emulator is the packaged one.

## Private access (GitHub)

- **Token:** each tester makes their own fine-grained personal access token, with read-only Contents on `JPLuker/SpaghettiKartTour-TesterFeed` and nothing else. They paste it into Settings › Data › Tester access.
  - The field is masked and never prefilled, and a saved token is never shown again.
  - It is stored encrypted with an AES-256-GCM key that lives in the Android Keystore (`TesterToken.kt`). Only the ciphertext is in the app's private preferences.
  - Those preferences are kept out of backups and device transfers (`res/xml/data_extraction_rules.xml`, `backup_rules.xml`, `allowBackup="false"`).
  - Remove deletes the ciphertext and the Keystore key. "Remove and open GitHub" also opens GitHub's token page, so the tester can revoke it there.
- **Never stored or sent elsewhere:** no token is ever in the APK, a URL, this repository, CI or a log.
- **Where the token is sent** (`GitHubAccess.kt`): only to exactly two kinds of address, checked before the header is added. The scheme must be `https` and the authority exactly `api.github.com`, with no port, user info, query or fragment. The repository is fixed in code.
  - `/repos/JPLuker/SpaghettiKartTour-TesterFeed/contents/feed.json`, with `Accept: application/vnd.github.raw+json`. A redirect here is never followed.
  - `/repos/JPLuker/SpaghettiKartTour-TesterFeed/releases/assets/<id>`, with `Accept: application/octet-stream`. GitHub answers 200 (the file) or 302 to its download host.
- **Redirects:** an asset redirect is followed only over HTTPS, never back to `api.github.com`, and at most 3 hops. The request carries no `Authorization` and no header other than `Accept` and `User-Agent`.
- **Errors, reported separately:**
  - no token saved: nothing is sent;
  - 401: GitHub refused the token;
  - 403 or 404: the token can't read the repository or file;
  - rate limit, or the network: offline.
- **Feed shape:** a manifest's `apkUrl` must be a release asset of that repository, so a signed manifest can't point the token anywhere else, or send the update anywhere public.
- **Bootstrap marker:** a signed manifest with no installable build (`versionCode` ≤ 0 or no `apkUrl`) reads as "no tester build has been published yet".

## How a check works

1. **Configuration (fail closed):** the build must carry `BuildConfig.TESTER_FEED_URL` (HTTPS)
   and `BuildConfig.TESTER_FEED_KEY`. The key is the hex DER SubjectPublicKeyInfo of an ECDSA
   P-256 key. If either is missing or invalid, nothing is fetched.
2. **Feed:** `feed.json` in the private repository, fetched as above (at most 64 KiB):
   ```json
   {"manifest": "<manifest JSON as a string>", "signature": "<hex DER ECDSA/SHA-256 over the string's UTF-8 bytes>"}
   ```
3. **Signature:** it must verify with the pinned key. Otherwise the feed is refused.
4. **Manifest:** these checks run against the installed app:
   - `schema` is 1, `channel` is `tester` and `packageName` is this app;
   - `apkUrl` is HTTPS, `apkSha256` is 64 hex digits and `apkSize` is between 1 byte and 1 GiB;
   - `signerSha256` is the installed app's signing certificate, or `signerLineage` contains it
     (a key rotation);
   - `versionCode`: lower is refused (no downgrade), equal means up to date, higher is offered.
5. **Download:** the APK, a release asset of the private repository, is fetched as above. It is
   never read past `apkSize`, goes into this dialog's own folder in the cache, and its SHA-256 is
   computed while downloading.
6. **APK checks:**
   - the SHA-256 equals the signed manifest's;
   - PackageManager reads the file as this package, at exactly the manifest's version, and newer
     than the installed build;
   - it is signed by `signerSha256`;
   - the installed signer is its current signer or appears in its proof of rotation.
7. **Install:** `PackageInstaller` session, with the SHA-256 checked again while the file is
   copied into the session.
   - Android shows its own confirmation (`STATUS_PENDING_USER_ACTION`; user action is required on
     Android 12+).
   - The first time, Android asks the tester to allow installs from this app.
   - The update installs over the app, so its data (ROM, game files, saves, settings, mods) stays.

**Why the public debug key isn't the trust anchor.** Review APKs are signed with
`android/app/tour-debug.keystore`, which is public. Anyone can sign an APK with it, so "signed
by the debug key" proves nothing. Trust comes from the feed key's signature over a manifest that
pins the exact APK by SHA-256. The signer checks only make sure Android will accept the update.

## Code and tests

- `TesterUpdates.kt`: the rules, kept pure so they can be unit-tested.
- `TesterInstall.kt`: HTTPS transport, PackageManager facts, PackageInstaller and the status
  receiver.
- `TesterUpdateDialog.kt`: the Settings dialog.
- `tools/tester-feed/make_feed.py`: makes, verifies and prints the key for a feed. It uses
  openssl and needs the private key, which is never in the repository.

JVM tests (`TesterUpdatesTest`, local fixtures; keys are made per test run and never saved):

| Case | Covered by |
|---|---|
| Not configured (no URL, no key, http URL, another host, bad key), nothing fetched | `notConfiguredChecksNothing`, `thisBuildIsNotConfiguredUnlessItIsATesterBuild`, `theTesterFeedsPublicKeyReads` |
| Bootstrap marker reads as "nothing published" | `aSignedBootstrapMarkerMeansNothingPublished` |
| Only the two exact GitHub addresses (host, port, user info, path, query, fragment, case, other repos) | `GitHubAccessTest.onlyTheTwoExactPlacesAreAccepted`, `nothingIsSentAnywhereElse` |
| No token configured: nothing sent | `GitHubAccessTest.withoutATokenNothingIsSent` |
| Token, raw media type, API version on the feed; never in a URL; feed redirects refused | `theFeedIsAskedForRawWithTheToken`, `theFeedIsNeverFollowedThroughARedirect` |
| Asset 302: token and other headers stripped on the redirect; bad, looping or API-bound redirects refused; 200 accepted | `anAssetRedirectDropsTheTokenAndEveryOtherCredential`, `badAssetRedirectsAreRefused`, `anAssetAnsweredDirectlyIsAccepted` |
| 401 / 403 / 404 / rate limit reported apart; token never in a message | `authPermissionAndMissingAreReportedApart` |
| A valid signed build through the fake GitHub, and the same build tampered | `aValidSignedBuildDownloadsAndPassesEveryCheck` |
| Normal flow: signed newer build offered, downloaded, accepted | `aSignedNewerBuildIsOfferedDownloadedAndAccepted` |
| Up to date | `theSameBuildIsUpToDate` |
| Offline; download cut off leaves no file | `offlineIsSaidAndNothingElseHappens`, `aDownloadCutOffLeavesNoFile` |
| Altered metadata, another key, unsigned or broken feed, unusable manifest | `anAlteredManifestIsRefused`, `aFeedSignedByAnotherKeyIsRefused`, `anUnsignedOrBrokenFeedIsRefused`, `signedButUnusableManifestsAreRefused` |
| Altered APK (checksum, oversize, not an app, other package, wrong version) | `anAlteredApkIsNotInstalled`, `thePublicDebugKeyAloneProvesNothing` |
| Downgrade | `anOlderBuildIsRefused` |
| Wrong signer; key rotation accepted only with proof | `aWrongSignerIsRefused`, `aKeyRotationFromThisAppsKeyIsAccepted` |
| The feed tool's output verifies in the app (openssl to Java) | `feedsMadeByTheToolVerify` |

Emulator tests (run in CI): `TesterTokenTest` covers Keystore round trip, no plain text at rest, complete removal, fine-grained format only, backup and transfer exclusion, and a masked dialog that is never prefilled. `TesterUpdateDialogTest` covers the dialog's per-attempt state (above). `TesterInstallTest`:
- PackageManager facts for this app and its own APK: package, version and the debug signer
  `6780caa6…2504ec`;
- the same build is refused as not newer;
- another app's APK and a non-APK are refused;
- the Settings dialog says "aren't set up" in a build with no feed.

**Pixel only:** a real update from the real feed through Android's confirmation, once a tester build and a published feed exist.

## Version numbers

CI builds now use `versionCode = 1000 + run number` (`TOUR_VERSION_CODE`), so each tester build
is newer than the last. Earlier review builds were all 7, so this one installs over them as an
ordinary upgrade. A local build without `TOUR_VERSION_CODE` is 7. Android won't install it over
a CI build without uninstalling first, so don't hand local builds to testers.

## Dialog state

Each Check for updates dialog is one attempt, with its own cache folder, cancel flag and
install-session listener (`TesterUpdateDialog.Attempt`).
- **Closing it, or its screen going away:**
  - cancels the download;
  - drops its install session (the receiver abandons a session whose dialog is gone instead of
    opening Android's screen);
  - deletes its files.
- **Reopening** starts clean. Leftover folders from attempts no longer open are swept.
- **Rotation:** the activities handle it themselves, so the attempt carries on.
- **Tests:** `TesterUpdateDialogTest` covers the normal flow, closing mid-download and reopening,
  and rotation, then closing the screen.

## What's left before testers can update (exact blockers)

1. **Publishing:** someone with the feed's private key has to:
   - build a tester APK privately (`tools/tester-feed/PRIVATE_BUILD.md`);
   - upload it as a release asset of the private repository;
   - sign `feed.json` with `tools/tester-feed/make_feed.py sign`, with `--apk-url` set to the
     asset's API URL;
   - commit the feed to that repository.

   Not done here: this session must not publish or touch credentials. It can be scripted as a
   workflow in the private repository, with the private key as a secret there.
2. **Testers' tokens:** each tester makes their own token (above). None is created here.
3. **The first tester build has to be installed by hand.** This review build is a PR build, so
   its updater says "not set up". Installing a tester build over it is an ordinary upgrade with
   the same signer and a higher versionCode, so data is kept. From then on, updates come through
   the app.

## Which signer the distributed builds used (verified 2026-12-06)

Public certificate fingerprints only, from `apksigner verify --print-certs` in each build's own
CI log, and from the committed keystore with `keytool -list` (no private key was read):

| Review build | Commit | versionCode | Signing certificate SHA-256 |
|---|---|---|---|
| [run 47690017920](https://github.com/JPLuker/SpaghettiKartTour/actions/runs/47690017920) | `4e2a7fb` | 7 | `6780caa63625977c27f0ede9713a721d009d2822c5e24b0aaf3d889cea2504ec` |
| [run 47693626920](https://github.com/JPLuker/SpaghettiKartTour/actions/runs/47693626920) | `b6b983e` | 7 | same |
| [run 47699175670](https://github.com/JPLuker/SpaghettiKartTour/actions/runs/47699175670) | `c5cc4f2` | 1058 | same |
| [run 47705104088](https://github.com/JPLuker/SpaghettiKartTour/actions/runs/47705104088) | `2919493` | 1060 | same |
| [run 47712143997](https://github.com/JPLuker/SpaghettiKartTour/actions/runs/47712143997) | `e2bfe51` | 1061 | same |
| `android/app/tour-debug.keystore` (`androiddebugkey`, CN=SpaghettiKartTour Debug, O=Android, C=US) | | | same |

So every review APK since the keystore was committed (2026-12-03) is signed by that public debug
certificate.

**Not verified from here:** which of these, if any, is installed on Joseph's Pixel. It can be
read from the phone without any secret:
- `adb shell dumpsys package com.izzy.kart.tour.debug | grep -A3 signatures`;
- or `apksigner verify --print-certs` on the APK file he installed.

A build from before 2026-12-03 was signed by CI's random debug key and would not take any of
these as an update.

## If a stronger signer is wanted

The emulator results below come from `upgrade_check.sh` in CI on every PR, with fixture keys
only.

- **Keep the public debug key; the feed key is the trust anchor** (current design).
  - Updates install in place and keep all data.
  - The update flow never trusts the APK signature on its own: the signed manifest pins the
    exact APK by SHA-256.
  - Weakness: anyone could hand-sideload an APK signed with the public key over the app.
- **Rotate to a private key with APK Signature Scheme v3 proof of rotation** (Android 9+; the
  Pixel qualifies). Shown on the emulator: an APK signed with a lineage from the debug key to a
  new key updates the debug-signed install in place with all data kept, and the installed signer
  becomes the new key. In practice:
  - The new key's owner makes it (Joseph).
  - The lineage needs the old (public) debug key, which is in the repository.
  - Only the first rotated build has to carry the lineage. TesterUpdates accepts it through
    `signerLineage`, and the APK's proof of rotation is checked.
  - Later APKs signed only with the old public key can be refused, if the lineage drops the old
    key's rollback capability. Not yet exercised: the emulator check doesn't test rollback.
- **A different key with no rotation.** Shown on the emulator: Android refuses it over the
  existing install (`INSTALL_FAILED_UPDATE_INCOMPATIBLE`), and the data stays. The only ways over
  are:
  - uninstall, which loses the app's data; not to be asked of testers;
  - or a second app with a new application ID beside the old one. That means setting it up
    again from the ROM and moving saves with the existing Saves export/import. App settings and
    achievements have no export yet.

  Avoid this route.

## Migration audit: the current debug-signed install

What is installed today:
- package `com.izzy.kart.tour.debug`, versionCode 7;
- signed with the public debug key (certificate SHA-256 `6780caa6…2504ec`);
- `android:allowBackup="false"`.

Where its data lives:

| Data | Where | Kept by an in-place update | Exportable today |
|---|---|---|---|
| ROM (the imported copy) | `getExternalFilesDir()` (game dir) | yes | no (the player still has their ROM) |
| Extracted game (`mk64.o2r`) | game dir | yes | not needed: rebuilt from the ROM |
| Saves (`default.sav`, Controller Pak `.sav`) | game dir | yes | yes: Settings › Saves, export one or a zip bundle |
| Game settings (CVars, libultraship config) | game dir | yes | no |
| App settings (`com.izzy.kart.prefs`) | shared prefs | yes | no |
| Achievements (`com.izzy.kart.achievements`) | shared prefs | yes | no (rebuilt from saves for trophies and records; the "seen" list would reset) |
| Course pictures (`scenes2/`) | internal files | yes | not needed: setup makes them again |
| Mods | game dir `mods/` | yes | re-importable from the original files |
| Race log | internal files | yes | shared on request |

How each signing choice affects that data:

- **A. Keep signing tester APKs with the debug key; trust comes from the feed key**
  (recommended now).
  - Android sees the same signer, so every update installs in place and all data stays.
  - Nothing to migrate, and no uninstall.
  - Limit: anyone could still sideload an APK signed with the public debug key over the app by
    hand. That is true today too. The updater never installs one that the signed feed doesn't
    name by hash.
- **B. Rotate to a private tester key with APK Signature Scheme v3 proof-of-rotation (Android
  9+; the Pixel qualifies).**
  - Sign the next tester APK with the new key and a lineage signed by the old debug key
    (`apksigner rotate`, then `apksigner sign --lineage`).
  - Android accepts it as an in-place update and keeps all data.
  - Once a device has installed it, APKs signed only with the old public key are refused,
    provided the lineage drops the old key's rollback capability.
  - The updater already accepts this through `signerLineage` and the APK's proof of rotation.
  - Needs: the new private key (a decision for Joseph) and one test on a device.
  - Never assume it works until a rotated APK has installed over a debug-signed one on the Pixel.
- **C. A new key without a lineage, or a new package id.**
  - Android refuses to install it over the existing app ("App not installed", the signatures
    don't match).
  - The only way across is a second app beside the old one: a new package id, with the
    ROM imported again and setup run again.
  - Saves could come across with the existing Saves export/import. App settings and achievement
    "seen" state would need an export/import bundle that doesn't exist yet. Game settings would
    need the same.
  - This loses the most; avoid it.

Nothing here asks a tester to clear app data or uninstall.
