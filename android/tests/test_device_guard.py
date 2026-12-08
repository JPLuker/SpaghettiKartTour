"""The disposable-emulator gate (require_disposable_emulator.sh) and every
script that changes a device, against a fake adb that logs each call: unsafe
targets (no opt-in, a phone, two devices, none, offline, unauthorized, a
mismatched pin, a phone named like an emulator) must be refused with zero adb
calls beyond `adb devices` and `getprop`, and without starting Gradle; a
disposable emulator is accepted and pinned. No real device is involved.

  python3 android/tests/test_device_guard.py      (from the repository root)
"""
import json
import os
import stat
import subprocess
import sys
import tempfile

ROOT = os.path.dirname(os.path.dirname(os.path.dirname(os.path.abspath(__file__))))
TESTS = os.path.join(ROOT, "android", "tests")
OPT_IN = "yes-erase-app-data"
EMULATOR = {"ro.kernel.qemu": "1", "ro.boot.qemu": "1", "ro.hardware": "ranchu"}
PIXEL = {"ro.kernel.qemu": "", "ro.boot.qemu": "", "ro.hardware": "zuma"}

FAKE_ADB = r'''#!/usr/bin/env python3
import json, os, sys
scenario = json.load(open(os.environ["FAKE_ADB_SCENARIO"]))
args = sys.argv[1:]
with open(os.environ["FAKE_ADB_LOG"], "a") as log:
    log.write(json.dumps({"args": args, "serial": os.environ.get("ANDROID_SERIAL")}) + "\n")
if args[:1] == ["devices"]:
    print("List of devices attached")
    for serial, state, _ in scenario["devices"]:
        print(f"{serial}\t{state}")
    print()
    sys.exit(0)
serial = None
if args[:1] == ["-s"]:
    serial, args = args[1], args[2:]
if args[:2] == ["shell", "getprop"]:
    props = {s: p for s, _, p in scenario["devices"]}.get(serial)
    if props is None:
        sys.stderr.write("error: device not found\n"); sys.exit(1)
    print(props.get(args[2], ""))
    sys.exit(0)
print("Success")
'''

FAKE_GRADLE = r'''#!/usr/bin/env bash
echo "gradle $*" >> "$FAKE_GRADLE_LOG"
exit 1
'''

READ_ONLY = lambda call: call["args"][:1] == ["devices"] or call["args"][2:4] == ["shell", "getprop"]

failures = []


def check(cond, label):
    print(("ok  " if cond else "FAIL ") + label)
    if not cond:
        failures.append(label)


def run(cmd, devices, env_extra, tmp):
    scenario = os.path.join(tmp, "scenario.json")
    json.dump({"devices": devices}, open(scenario, "w"))
    adb_log = os.path.join(tmp, "adb.log")
    gradle_log = os.path.join(tmp, "gradle.log")
    for f in (adb_log, gradle_log):
        open(f, "w").close()
    env = {"PATH": f"{tmp}/bin:{os.environ['PATH']}", "HOME": tmp,
           "FAKE_ADB_SCENARIO": scenario, "FAKE_ADB_LOG": adb_log, "FAKE_GRADLE_LOG": gradle_log,
           "TOUR_GRADLE_CMD": f"{tmp}/bin/fake-gradle", "ANDROID_HOME": os.path.join(tmp, "sdk")}
    env.update(env_extra)
    result = subprocess.run(cmd, capture_output=True, text=True, env=env, cwd=ROOT)
    calls = [json.loads(l) for l in open(adb_log) if l.strip()]
    gradle = open(gradle_log).read().strip()
    return result, calls, gradle


def main():
    with tempfile.TemporaryDirectory() as tmp:
        os.makedirs(f"{tmp}/bin")
        for name, body in (("adb", FAKE_ADB), ("fake-gradle", FAKE_GRADLE)):
            path = f"{tmp}/bin/{name}"
            open(path, "w").write(body)
            os.chmod(path, os.stat(path).st_mode | stat.S_IEXEC)
        apk = os.path.join(tmp, "a.apk")
        open(apk, "wb").write(b"fixture")

        entry_points = {
            "upgrade_check.sh": ["bash", f"{TESTS}/upgrade_check.sh", apk, apk, apk, "0" * 40, f"{tmp}/out"],
            "verify_installed_apk.sh": ["bash", f"{TESTS}/verify_installed_apk.sh", apk, "com.izzy.kart.tour.debug"],
            "on_disposable_emulator.sh": ["bash", f"{TESTS}/on_disposable_emulator.sh", "adb", "uninstall",
                                          "com.izzy.kart.tour.debug"],
            "build_tester_apk.sh": ["bash", f"{ROOT}/tools/tester-feed/build_tester_apk.sh", "1100", f"{tmp}/t.apk"],
        }
        unsafe = {
            "not opted in": ([("emulator-5554", "device", EMULATOR)], {}),
            "a wrong opt-in value": ([("emulator-5554", "device", EMULATOR)], {"TOUR_DISPOSABLE_EMULATOR": "yes"}),
            "no target": ([], {"TOUR_DISPOSABLE_EMULATOR": OPT_IN}),
            "a physical phone": ([("2A121FDH300ABC", "device", PIXEL)], {"TOUR_DISPOSABLE_EMULATOR": OPT_IN}),
            "a phone and an emulator": ([("2A121FDH300ABC", "device", PIXEL), ("emulator-5554", "device", EMULATOR)],
                                        {"TOUR_DISPOSABLE_EMULATOR": OPT_IN}),
            "a phone and an emulator, emulator pinned": (
                [("2A121FDH300ABC", "device", PIXEL), ("emulator-5554", "device", EMULATOR)],
                {"TOUR_DISPOSABLE_EMULATOR": OPT_IN, "ANDROID_SERIAL": "emulator-5554"}),
            "two emulators": ([("emulator-5554", "device", EMULATOR), ("emulator-5556", "device", EMULATOR)],
                              {"TOUR_DISPOSABLE_EMULATOR": OPT_IN}),
            "a phone named like an emulator": ([("emulator-5554", "device", PIXEL)], {"TOUR_DISPOSABLE_EMULATOR": OPT_IN}),
            "qemu but unknown hardware": ([("emulator-5554", "device", dict(EMULATOR, **{"ro.hardware": "zuma"}))],
                                          {"TOUR_DISPOSABLE_EMULATOR": OPT_IN}),
            "an offline emulator": ([("emulator-5554", "offline", EMULATOR)], {"TOUR_DISPOSABLE_EMULATOR": OPT_IN}),
            "an unauthorized device": ([("emulator-5554", "unauthorized", EMULATOR)], {"TOUR_DISPOSABLE_EMULATOR": OPT_IN}),
            "a pin to a missing serial": ([("emulator-5554", "device", EMULATOR)],
                                          {"TOUR_DISPOSABLE_EMULATOR": OPT_IN, "ANDROID_SERIAL": "emulator-5556"}),
            "a pin to the phone": ([("2A121FDH300ABC", "device", PIXEL)],
                                   {"TOUR_DISPOSABLE_EMULATOR": OPT_IN, "ANDROID_SERIAL": "2A121FDH300ABC"}),
        }
        for case, (devices, env) in unsafe.items():
            for name, cmd in entry_points.items():
                result, calls, gradle = run(cmd, devices, env, tmp)
                changes = [c for c in calls if not READ_ONLY(c)]
                if name == "build_tester_apk.sh" and case.startswith("not opted in") or \
                        (name == "build_tester_apk.sh" and case == "a wrong opt-in value"):
                    # Not opted in (or not properly): build only, never a device step of any kind.
                    if case == "a wrong opt-in value":
                        check(result.returncode == 3 and not gradle, f"{name}, {case}: refused before building")
                    check(not calls, f"{name}, {case}: no adb call at all ({calls})")
                    continue
                check(result.returncode != 0, f"{name}, {case}: refused (rc={result.returncode})")
                check(not changes, f"{name}, {case}: zero adb changes ({changes})")
                check(not gradle, f"{name}, {case}: Gradle not started ({gradle})")
                check("REFUSED" in result.stderr, f"{name}, {case}: says why")

        # A disposable emulator, opted in: accepted and pinned.
        devices = [("emulator-5554", "device", EMULATOR)]
        env = {"TOUR_DISPOSABLE_EMULATOR": OPT_IN}
        result, calls, _ = run(["bash", f"{TESTS}/require_disposable_emulator.sh"], devices, env, tmp)
        check(result.returncode == 0 and result.stdout.strip() == "emulator-5554", "a disposable emulator is accepted")
        result, calls, _ = run(entry_points["on_disposable_emulator.sh"], devices, env, tmp)
        ran = [c for c in calls if not READ_ONLY(c)]
        check(result.returncode == 0 and len(ran) == 1 and ran[0]["serial"] == "emulator-5554",
              f"the command runs pinned to it ({ran})")
        result, calls, _ = run(["bash", f"{TESTS}/require_disposable_emulator.sh"], devices,
                               dict(env, ANDROID_SERIAL="emulator-5554"), tmp)
        check(result.returncode == 0, "a matching pin is accepted")
        result, calls, _ = run(["bash", f"{TESTS}/require_disposable_emulator.sh"],
                               [("emulator-5554", "device", {"ro.kernel.qemu": "", "ro.boot.qemu": "1", "ro.hardware": "goldfish"})],
                               env, tmp)
        check(result.returncode == 0, "an older emulator image (goldfish, ro.boot.qemu) is accepted")

    if failures:
        print(f"{len(failures)} failure(s)")
        sys.exit(1)
    print("device guard: every unsafe target refused with zero adb changes")


if __name__ == "__main__":
    main()
