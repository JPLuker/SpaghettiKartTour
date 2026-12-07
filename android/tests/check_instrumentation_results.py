"""Fails unless the instrumentation suite really ran, passed, and ran on the given APK file.

  check_instrumentation_results.py <connected-results-dir> <evidence-file> <apk>

- results: at least MIN_TESTS test cases PASSED in the JUnit XML that
  connectedDebugAndroidTest wrote (skipped ones don't count toward it),
  none failed or errored, and
  BuildUnderTestTest (the installed app is the build CI made: feed state,
  versionCode, commit) passed rather than being skipped;
- evidence (lines appended by verify_build_output.sh and
  verify_installed_apk.sh): Gradle's output was this APK's exact SHA-256
  before and after the run, and the installed file was too.
Prints a short summary.
"""
import glob
import hashlib
import sys
import xml.etree.ElementTree as ET

MIN_TESTS = 40
REQUIRED = "com.izzy.kart.BuildUnderTestTest.theInstalledAppIsTheBuildCiPackaged"


def main(results_dir, evidence_path, apk):
    sha = hashlib.sha256(open(apk, "rb").read()).hexdigest()
    files = glob.glob(f"{results_dir}/**/*.xml", recursive=True)
    if not files:
        sys.exit("FAIL: no instrumentation results: the suite did not run")
    cases = {}
    for f in files:
        for case in ET.parse(f).getroot().iter("testcase"):
            state = "skipped" if case.find("skipped") is not None else \
                "failed" if case.find("failure") is not None or case.find("error") is not None else "passed"
            cases[f"{case.get('classname')}.{case.get('name')}"] = state
    failed = sorted(k for k, v in cases.items() if v == "failed")
    passed = sum(1 for v in cases.values() if v == "passed")
    if failed:
        sys.exit("FAIL: instrumentation failures: " + ", ".join(failed))
    if passed < MIN_TESTS:
        sys.exit(f"FAIL: only {passed} instrumentation tests passed of {len(cases)} "
                 f"(the rest skipped; expected at least {MIN_TESTS} passed)")
    if cases.get(REQUIRED) != "passed":
        sys.exit(f"FAIL: {REQUIRED} is {cases.get(REQUIRED, 'missing')}: the run is not tied to this build")
    evidence = open(evidence_path).read().splitlines() if evidence_path else []
    built = [l for l in evidence if l.startswith("Gradle's output is the packaged APK: SHA-256 ")]
    installed = [l for l in evidence if " on the emulator is the packaged APK: SHA-256 " in l]
    if len(built) < 2 or any(not l.endswith(sha) for l in built):
        sys.exit(f"FAIL: Gradle's output was not shown to be {sha} before and after the run: {built}")
    if not installed or any(not l.endswith(sha) for l in installed):
        sys.exit(f"FAIL: the installed file was not shown to be {sha}: {installed}")
    skipped = sum(1 for v in cases.values() if v == "skipped")
    print(f"instrumentation: {passed} passed, 0 failed, {skipped} skipped (of {len(cases)}), on APK SHA-256 {sha}")
    print(f"{REQUIRED}: passed")


if __name__ == "__main__":
    main(*sys.argv[1:4])
