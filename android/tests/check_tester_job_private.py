"""Fails if the tester-feed job could publish anything from this public repository,
or if any job could touch a device other than its own disposable emulator.

The feed-enabled APK is for testers only; artifacts and releases of a public
repository are public. The job may build and test it, never upload it.
"""
import os
import sys
import yaml

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
from device_steps import device_step_problems  # noqa: E402

workflow = yaml.safe_load(open(sys.argv[1]))
job = workflow["jobs"]["tester-feed-check"]
banned = ("upload-artifact", "upload-release", "action-gh-release", "softprops/", "gh release", "gh api", "curl ", "wget ")
for step in job["steps"]:
    text = " ".join(str(step.get(k, "")) for k in ("uses", "run"))
    for b in banned:
        if b in text:
            sys.exit(f"tester-feed-check step {step.get('name', step.get('uses'))!r} uses {b!r}: it must not publish anything")
# The public job must refuse to upload a feed-enabled APK.
main = workflow["jobs"]["build-android"]
names = [s.get("name", "") for s in main["steps"]]
guard = names.index("Keep feed-enabled APKs out of public artifacts")
uploads = [i for i, s in enumerate(main["steps"]) if "upload-artifact" in str(s.get("uses", "")) and "apk" in str(s.get("with", {}).get("path", "")).lower()]
if not uploads or min(uploads) < guard:
    sys.exit("build-android must check every APK is unconfigured before uploading it")
envs = [s for s in main["steps"] if s.get("name") == "Fix this build's settings"]
if not envs or "TOUR_TESTER_FEED=false" not in envs[0]["run"]:
    sys.exit("build-android must build with TOUR_TESTER_FEED=false")
# Both jobs' emulator steps: a disposable emulator only, every device step gated.
problems = device_step_problems(workflow)
if problems:
    sys.exit("device steps must go through the disposable-emulator gate:\n  " + "\n  ".join(problems))
print("tester-feed-check publishes nothing; build-android uploads only unconfigured APKs; device steps disposable-emulator only")
