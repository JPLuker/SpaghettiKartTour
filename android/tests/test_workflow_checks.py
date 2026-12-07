"""Self-test for the private-build checkers: the real files pass, and each
mutation that would break a guarantee fails. Run from the repository root.

  python3 android/tests/test_workflow_checks.py
"""
import hashlib
import os
import subprocess
import sys
import tempfile

HERE = os.path.dirname(os.path.abspath(__file__))
PRIVATE = "tools/tester-feed/private-tester-build.yml"
PUBLIC = ".github/workflows/android-compile.yml"
failures = []


def run(*args):
    return subprocess.run([sys.executable, *args], capture_output=True, text=True)


def expect(ok, label, result):
    if (result.returncode == 0) != ok:
        failures.append(f"{label}: expected {'pass' if ok else 'fail'}, got rc={result.returncode}: "
                        f"{(result.stdout + result.stderr).strip()[-300:]}")
    else:
        print(f"ok  {label}")


def private_check(text):
    with tempfile.NamedTemporaryFile("w", suffix=".yml", delete=False) as f:
        f.write(text)
    try:
        return run(f"{HERE}/check_private_tester_workflow.py", f.name, PUBLIC)
    finally:
        os.unlink(f.name)


original = open(PRIVATE).read()
expect(True, "the private workflow as committed", private_check(original))
mutations = {
    "runs in another repository": ('"$REPO" = "JPLuker/SpaghettiKartTour-TesterFeed"', '"$REPO" != ""'),
    "doesn't check it is private": ('[ "$PRIVATE" = "true" ] ||', 'true ||'),
    "accepts a branch name": ("^[0-9a-f]{40}$", "^.+$"),
    "write permissions": ("permissions:\n  contents: read\n\nconcurrency", "permissions:\n  contents: write\n\nconcurrency"),
    "persisted checkout credentials": ("persist-credentials: false", "persist-credentials: true"),
    "uses a secret": ("VERSION_CODE: ${{ inputs.version_code }}", "VERSION_CODE: ${{ secrets.TOKEN }}"),
    "also runs on push": ("on:\n  workflow_dispatch:", "on:\n  push:\n  workflow_dispatch:"),
    "a job without the guard": ("    needs: guard\n    runs-on: ubuntu-22.04", "    runs-on: ubuntu-22.04"),
    "no instrumentation check": ("python3 android/tests/check_instrumentation_results.py", "echo skipped"),
    "no upgrade check": ("bash android/tests/upgrade_check.sh", "echo skipped"),
    "no installed-file check": ("bash android/tests/verify_installed_apk.sh", "echo skipped"),
    "no signature check": ('grep -q "certificate SHA-256 digest"', "true"),
    "tests without the build's expectations": ("-Pandroid.testInstrumentationRunnerArguments.expectGitSha=$TOUR_GIT_SHA", ""),
    "publishes a release": ("    # Private: this repository's artifacts", "    - run: gh release create t \"$TESTER_APK\"\n    # Private: this repository's artifacts"),
    "another commit checked out": ("ref: ${{ inputs.source_sha }}\n        submodules: true\n        persist-credentials: false\n\n    - name: Check the exact source commit\n      env:\n        SOURCE_SHA: ${{ inputs.source_sha }}\n      run: '[ \"$(git rev-parse HEAD)\" = \"$SOURCE_SHA\" ] || { echo \"::error::checked out $(git rev-parse HEAD), not $SOURCE_SHA\"; exit 1; }'\n\n    # One set",
                                   "ref: main\n        submodules: true\n        persist-credentials: false\n\n    - name: Check the exact source commit\n      env:\n        SOURCE_SHA: ${{ inputs.source_sha }}\n      run: '[ \"$(git rev-parse HEAD)\" = \"$SOURCE_SHA\" ] || { echo \"::error::checked out $(git rev-parse HEAD), not $SOURCE_SHA\"; exit 1; }'\n\n    # One set"),
    "O2R built differently": ("-DBUILD_NAUDIO=ON", "-DBUILD_NAUDIO=OFF"),
    "emulator not opted in": ("        TOUR_DISPOSABLE_EMULATOR: yes-erase-app-data\n", ""),
    "no target gate first": ("          bash android/tests/require_disposable_emulator.sh\n", ""),
    "connected tests unwrapped": ("cd android && bash tests/on_disposable_emulator.sh ./gradlew -Parm64Only connectedDebugAndroidTest",
                                  "cd android && ./gradlew -Parm64Only connectedDebugAndroidTest"),
    "install unwrapped": ("cd android && bash tests/on_disposable_emulator.sh ./gradlew -Parm64Only installDebug",
                          "cd android && ./gradlew -Parm64Only installDebug"),
    "a raw adb uninstall": ("          bash android/tests/verify_installed_apk.sh $TESTER_APK",
                            "          adb uninstall com.izzy.kart.tour.debug\n          bash android/tests/verify_installed_apk.sh $TESTER_APK"),
    "a refusal ignored": ("cd android && bash tests/on_disposable_emulator.sh ./gradlew -Parm64Only installDebug",
                          "cd android && bash tests/on_disposable_emulator.sh ./gradlew -Parm64Only installDebug || true"),
    "adb in another step": ("    # Private: this repository's artifacts", "    - run: adb install -r \"$TESTER_APK\"\n    # Private: this repository's artifacts"),
}
for label, (old, new) in mutations.items():
    if old not in original:
        failures.append(f"mutation {label!r} no longer applies; update the test")
        continue
    expect(False, f"refuses: {label}", private_check(original.replace(old, new, 1)))

# The public workflow: both emulator steps gated the same way.
def public_check(text):
    with tempfile.NamedTemporaryFile("w", suffix=".yml", delete=False) as f:
        f.write(text)
    try:
        return run(f"{HERE}/check_tester_job_private.py", f.name)
    finally:
        os.unlink(f.name)


public_text = open(PUBLIC).read()
expect(True, "the public workflow as committed", public_check(public_text))
for label, (old, new) in {
    "public: an emulator step not opted in": ("        TOUR_DISPOSABLE_EMULATOR: yes-erase-app-data\n", ""),
    "public: no target gate first": ("          bash android/tests/require_disposable_emulator.sh\n", ""),
    "public: connected tests unwrapped": ("cd android && bash tests/on_disposable_emulator.sh ./gradlew -Parm64Only connectedDebugAndroidTest",
                                          "cd android && ./gradlew -Parm64Only connectedDebugAndroidTest"),
    "public: screenshot adb unwrapped": ("cd android && bash tests/on_disposable_emulator.sh sh -c 'adb shell am instrument",
                                         "cd android && sh -c 'adb shell am instrument"),
    "public: the old screenshot line": ("cd android && bash tests/on_disposable_emulator.sh ./gradlew -Parm64Only installDebug installDebugAndroidTest\n",
                                        "cd android && ./gradlew -Parm64Only installDebug installDebugAndroidTest && adb shell true || true\n"),
}.items():
    if old not in public_text:
        failures.append(f"mutation {label!r} no longer applies; update the test")
        continue
    expect(False, f"refuses: {label}", public_check(public_text.replace(old, new, 1)))

# The guard itself, run as the workflow would run it.
import yaml
guard = yaml.safe_load(original)["jobs"]["guard"]["steps"][0]["run"]
sha40 = "e2bfe518fa2e03075e83bc8f821332d25e908921"
for label, env, ok in [
    ("guard: the private repo, a commit and a version", ("JPLuker/SpaghettiKartTour-TesterFeed", "true", sha40, "1062"), True),
    ("guard: the public source repo", ("JPLuker/SpaghettiKartTour", "false", sha40, "1062"), False),
    ("guard: a fork named alike", ("someone/SpaghettiKartTour-TesterFeed", "true", sha40, "1062"), False),
    ("guard: the tester repo made public", ("JPLuker/SpaghettiKartTour-TesterFeed", "false", sha40, "1062"), False),
    ("guard: visibility unknown", ("JPLuker/SpaghettiKartTour-TesterFeed", "", sha40, "1062"), False),
    ("guard: a branch instead of a commit", ("JPLuker/SpaghettiKartTour-TesterFeed", "true", "tour-controls", "1062"), False),
    ("guard: a short commit", ("JPLuker/SpaghettiKartTour-TesterFeed", "true", sha40[:7], "1062"), False),
    ("guard: no version", ("JPLuker/SpaghettiKartTour-TesterFeed", "true", sha40, "0"), False),
]:
    repo, private, source, code = env
    result = subprocess.run(["bash", "-c", guard], capture_output=True, text=True,
                            env={"PATH": os.environ["PATH"], "REPO": repo, "PRIVATE": private,
                                 "SOURCE_SHA": source, "VERSION_CODE": code})
    expect(ok, label, result)

# The instrumentation-results checker.
with tempfile.TemporaryDirectory() as tmp:
    apk = os.path.join(tmp, "a.apk")
    open(apk, "wb").write(b"fixture apk")
    sha = hashlib.sha256(b"fixture apk").hexdigest()
    other = "0" * 64

    def results(cases):
        d = os.path.join(tmp, "results")
        os.makedirs(d, exist_ok=True)
        rows = "".join(f'<testcase classname="com.izzy.kart.{c}" name="{n}">{body}</testcase>' for c, n, body in cases)
        open(os.path.join(d, "r.xml"), "w").write(f"<testsuite>{rows}</testsuite>")
        return d

    def evidence(lines):
        p = os.path.join(tmp, "evidence.txt")
        open(p, "w").write("\n".join(lines) + "\n")
        return p

    good_cases = [("BuildUnderTestTest", "theInstalledAppIsTheBuildCiPackaged", "")] + \
        [("SomeTest", f"t{i}", "") for i in range(45)]
    good_evidence = [f"Gradle's output is the packaged APK: SHA-256 {sha}"] * 2 + \
        [f"Installed com.izzy.kart.tour.debug on the emulator is the packaged APK: SHA-256 {sha}"]
    check = f"{HERE}/check_instrumentation_results.py"
    expect(True, "results: all passed on this file", run(check, results(good_cases), evidence(good_evidence), apk))
    expect(False, "results: a failure", run(check, results(good_cases + [("X", "y", "<failure/>")]), evidence(good_evidence), apk))
    expect(False, "results: the build check skipped",
           run(check, results([("BuildUnderTestTest", "theInstalledAppIsTheBuildCiPackaged", "<skipped/>")] + good_cases[1:]),
               evidence(good_evidence), apk))
    # Enough cases in the XML, but mostly skipped: 46 cases, 10 passed.
    mostly_skipped = good_cases[:10] + [(c, n, "<skipped/>") for c, n, _ in good_cases[10:]]
    expect(False, "results: a mostly skipped suite", run(check, results(mostly_skipped), evidence(good_evidence), apk))
    # The threshold exactly: MIN_TESTS (40) passed, the rest skipped.
    at_threshold = good_cases[:40] + [(c, n, "<skipped/>") for c, n, _ in good_cases[40:]]
    expect(True, "results: 40 passed, 6 skipped", run(check, results(at_threshold), evidence(good_evidence), apk))
    expect(False, "results: 39 passed, 7 skipped",
           run(check, results(good_cases[:39] + [(c, n, "<skipped/>") for c, n, _ in good_cases[39:]]),
               evidence(good_evidence), apk))
    expect(False, "results: too few tests", run(check, results(good_cases[:5]), evidence(good_evidence), apk))
    expect(False, "results: none", run(check, os.path.join(tmp, "empty"), evidence(good_evidence), apk))
    expect(False, "results: another file installed",
           run(check, results(good_cases), evidence(good_evidence[:2] + [good_evidence[2].replace(sha, other)]), apk))
    expect(False, "results: output checked once only", run(check, results(good_cases), evidence(good_evidence[1:]), apk))

if failures:
    print("\n".join("FAIL " + f for f in failures))
    sys.exit(1)
print("workflow checks: all mutations caught")
