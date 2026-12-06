# Tester updates (Android)

A way for testers to update the review build in place. It starts from **Settings › Data › Tester
updates › Check for updates**. Nothing is checked unless the tester taps it.

The flow is separate from any public alpha. It has its own channel (`tester`), and the feed is
set only when a build is made.

**Status (2026-12-06):** the app side is implemented and tested with local fixtures. It is not
switched on. No feed or key is configured, so review builds say "Tester updates aren't set up in
this build" and fetch nothing. Two decisions are needed first (see **Decisions needed** below).

## How a check works

1. **Configuration (fail closed):** the build must carry `BuildConfig.TESTER_FEED_URL` (HTTPS)
   and `BuildConfig.TESTER_FEED_KEY`. The key is the hex DER SubjectPublicKeyInfo of an ECDSA
   P-256 key. If either is missing or invalid, nothing is fetched.
2. **Feed:** one small JSON file, at most 64 KiB, fetched over HTTPS. Every redirect hop must
   also be HTTPS:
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
5. **Download:** the APK is fetched over HTTPS, never past `apkSize`, into the app's cache. The
   SHA-256 is computed while downloading.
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
| Not configured (no URL, no key, http URL, bad key), nothing fetched | `notConfiguredChecksNothing`, `thisBuildIsNotConfigured` |
| Normal flow: signed newer build offered, downloaded, accepted | `aSignedNewerBuildIsOfferedDownloadedAndAccepted` |
| Up to date | `theSameBuildIsUpToDate` |
| Offline; download cut off leaves no file | `offlineIsSaidAndNothingElseHappens`, `aDownloadCutOffLeavesNoFile` |
| Altered metadata, another key, unsigned or broken feed, unusable manifest | `anAlteredManifestIsRefused`, `aFeedSignedByAnotherKeyIsRefused`, `anUnsignedOrBrokenFeedIsRefused`, `signedButUnusableManifestsAreRefused` |
| Altered APK (checksum, oversize, not an app, other package, wrong version) | `anAlteredApkIsNotInstalled`, `thePublicDebugKeyAloneProvesNothing` |
| Downgrade | `anOlderBuildIsRefused` |
| Wrong signer; key rotation accepted only with proof | `aWrongSignerIsRefused`, `aKeyRotationFromThisAppsKeyIsAccepted` |
| The feed tool's output verifies in the app (openssl to Java) | `feedsMadeByTheToolVerify` |

Emulator tests (`TesterInstallTest`, run in CI):
- PackageManager facts for this app and its own APK: package, version and the debug signer
  `6780caa6…2504ec`;
- the same build is refused as not newer;
- another app's APK and a non-APK are refused;
- the Settings dialog says "aren't set up" in a build with no feed.

**Pixel only:** a real update from a real feed through Android's confirmation. That needs the
decisions below.

## Version numbers

CI builds now use `versionCode = 1000 + run number` (`TOUR_VERSION_CODE`), so each tester build
is newer than the last. Earlier review builds were all 7, so this one installs over them as an
ordinary upgrade. A local build without `TOUR_VERSION_CODE` is 7. Android won't install it over
a CI build without uninstalling first, so don't hand local builds to testers.

## Decisions needed (exact blockers)

1. **Feed-signing key (owner: Joseph).**
   - Someone has to make the ECDSA P-256 key pair and keep the private key: as a GitHub Actions
     secret if CI publishes, or offline if Joseph publishes by hand. For example:
     `openssl ecparam -name prime256v1 -genkey -noout -out feed-key.pem`.
   - Its public key (`make_feed.py public-key --key feed-key.pem`) then becomes
     `TOUR_TESTER_FEED_KEY` for tester builds, for example as a repository variable.
   - Not done here: this session must not create production credentials.
2. **Durable hosting for the feed and APKs (owner: Joseph).** It needs fixed HTTPS URLs that
   don't expire and don't need a login.
   - GitHub Actions artifacts don't qualify: they expire and need authentication.
   - Options:
     - prereleases on a separate repository kept for tester builds;
     - an object-storage bucket;
     - a static site.
   - Either way it stays apart from any public alpha release.
   - The feed URL becomes `TOUR_TESTER_FEED_URL`. Nothing has been deployed.
3. **APK signing key.** See the audit below. The recommended path needs no new decision for the
   first tester feed (keep the debug key and rely on the feed key). Moving off the public debug
   key later is a separate decision.

Once 1 and 2 exist, a publishing job:
- builds with both values set;
- runs `make_feed.py sign` with the private key;
- uploads the APK and then the feed.

The job isn't written yet, because its shape depends on where the files are hosted.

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
