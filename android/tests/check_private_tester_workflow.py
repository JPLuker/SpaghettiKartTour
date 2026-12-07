"""Checks tools/tester-feed/private-tester-build.yml, the private-only tester build workflow.

  check_private_tester_workflow.py <private-workflow.yml> <public android-compile.yml>

Fails (non-zero, with the reason) unless the workflow:
- is started only by hand, with an exact 40-character source commit;
- has a guard job that fails outside JPLuker/SpaghettiKartTour-TesterFeed or
  when that repository isn't private, and every other job depends on it;
- has minimal permissions (contents: read at most) and uses no secrets;
- checks out only the public source at that commit, without persisted
  credentials, and verifies the checked-out commit;
- builds the feed-enabled APK, checks it is present, signed, feed-enabled and
  the right package and versionCode;
- touches a device only on its own disposable emulator: opted in, gated
  first, every device line wrapped (device_steps.py);
- runs connectedDebugAndroidTest with the build expectations, the build-output
  and installed-file checks, and the two-version update check on an emulator;
- checks the instrumentation results against the exact file before it
  uploads anything, uploads only to a retained private artifact, and never
  publishes a release or calls out;
- builds spaghetti.o2r the same way the public workflow does.
"""
import os
import re
import sys
import yaml

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
from device_steps import device_step_problems  # noqa: E402

PRIVATE = "JPLuker/SpaghettiKartTour-TesterFeed"
SOURCE = "JPLuker/SpaghettiKartTour"


def fail(why):
    sys.exit(f"private tester workflow: {why}")


def text(step):
    return " ".join(str(step.get(k, "")) for k in ("uses", "run", "with", "env"))


def main(path, public_path):
    raw = open(path).read()
    wf = yaml.safe_load(raw)
    public = yaml.safe_load(open(public_path))
    triggers = wf.get(True, wf.get("on"))
    if set(triggers) != {"workflow_dispatch"}:
        fail(f"must be started by hand only, not {sorted(triggers)}")
    if "secrets." in raw or "pull_request_target" in raw:
        fail("must use no secrets")
    allowed = {"contents": "read"}

    def check_permissions(perms, where):
        if perms is None:
            fail(f"{where} must declare its permissions")
        for k, v in (perms or {}).items():
            if allowed.get(k) != v:
                fail(f"{where} asks for {k}: {v}; only contents: read is allowed")

    check_permissions(wf.get("permissions"), "the workflow")
    jobs = wf["jobs"]
    guard = jobs.get("guard") or fail("needs a guard job")
    guard_run = " ".join(str(s.get("run", "")) for s in guard["steps"])
    for needle in (f'"$REPO" = "{PRIVATE}"', '"$PRIVATE" = "true"', "^[0-9a-f]{40}$", "exit 1"):
        if needle not in guard_run:
            fail(f"guard must check {needle!r}")
    envs = guard["steps"][0].get("env", {})
    if envs.get("REPO") != "${{ github.repository }}" or envs.get("PRIVATE") != "${{ github.event.repository.private }}":
        fail("guard must read the repository and its visibility from the event")

    def depends_on_guard(name, seen=()):
        needs = jobs[name].get("needs", [])
        needs = [needs] if isinstance(needs, str) else needs
        return "guard" in needs or any(depends_on_guard(n, seen + (name,)) for n in needs if n not in seen)

    for name, job in jobs.items():
        check_permissions(job.get("permissions"), f"job {name}")
        if name != "guard" and not depends_on_guard(name):
            fail(f"job {name} must depend on the guard")
        steps = job["steps"]
        for i, step in enumerate(steps):
            uses = str(step.get("uses", ""))
            t = text(step)
            for banned in ("action-gh-release", "softprops/", "gh release", "gh api", "curl ", "wget ", "upload-release"):
                if banned in t:
                    fail(f"job {name} must not publish or call out ({banned})")
            if uses.startswith("actions/checkout"):
                w = step.get("with", {})
                if w.get("repository") != SOURCE or w.get("ref") != "${{ inputs.source_sha }}":
                    fail(f"job {name} must check out {SOURCE} at inputs.source_sha")
                if w.get("persist-credentials") is not False:
                    fail(f"job {name} must not persist checkout credentials")
                after = " ".join(text(s) for s in steps[i + 1:i + 2])
                if "git rev-parse HEAD" not in after or "$SOURCE_SHA" not in after:
                    fail(f"job {name} must verify the checked-out commit right after checkout")

    build = jobs.get("build-test") or fail("needs a build-test job")
    steps = build["steps"]
    whole = [text(s) for s in steps]

    def index(needle):
        for i, t in enumerate(whole):
            if needle in t:
                return i
        fail(f"build-test must run {needle!r}")

    settings = index("TOUR_TESTER_FEED=true")
    for needle in ("TOUR_VERSION_CODE=$VERSION_CODE", "TOUR_GIT_SHA=$SOURCE_SHA", "EVIDENCE="):
        if needle not in whole[settings]:
            fail(f"the settings step must set {needle}")
    built = index("assembleDebug")
    signed = index("apksigner")
    for needle in ("apk_feed_state.sh", "certificate SHA-256 digest", "versionCode='$TOUR_VERSION_CODE'", "[ -s \"$TESTER_APK\" ]"):
        if needle not in whole[signed]:
            fail(f"the APK check must include {needle!r}")
    emulator = index("android-emulator-runner")
    script = steps[emulator]["with"]["script"]
    order = ["verify_build_output.sh $TESTER_APK", "connectedDebugAndroidTest", "expectTesterFeed=$TOUR_TESTER_FEED",
             "expectVersionCode=$TOUR_VERSION_CODE", "expectGitSha=$TOUR_GIT_SHA", "verify_build_output.sh $TESTER_APK",
             "verify_installed_apk.sh $TESTER_APK", "upgrade_check.sh $TESTER_APK"]
    pos = 0
    for needle in order:
        found = script.find(needle, pos)
        if found < 0:
            fail(f"the emulator script must run {needle!r} in order")
        pos = found + len(needle)
    for problem in device_step_problems(wf):
        fail(problem)
    checked = index("check_instrumentation_results.py")
    if "$TESTER_APK" not in whole[checked] or "$EVIDENCE" not in whole[checked]:
        fail("the instrumentation check must be against the exact APK and its evidence")
    uploads = [i for i, s in enumerate(steps) if str(s.get("uses", "")).startswith("actions/upload-artifact")]
    if len(uploads) != 1:
        fail("build-test must upload exactly one (private) artifact")
    up = uploads[0]
    if not (settings < built < signed < emulator < checked < up):
        fail("build-test must build, check the APK, test on the emulator and check the results before uploading")
    w = steps[up]["with"]
    if not w.get("retention-days") or w.get("if-no-files-found") != "error":
        fail("the private artifact must have a retention period and fail when empty")
    for name, job in jobs.items():
        if name not in ("build-test", "o2r") and any("upload-artifact" in str(s.get("uses", "")) for s in job["steps"]):
            fail(f"job {name} must not upload anything")

    # spaghetti.o2r made as the public workflow makes it.
    def runs(job, name):
        for s in job["steps"]:
            if s.get("name") == name:
                return re.sub(r"\s+", " ", s["run"].replace('export PATH="/usr/lib/ccache:/usr/local/opt/ccache/libexec:$PATH"', "")).strip()
        fail(f"{name!r} missing")

    for name in ("Build Torch", "Generate spaghetti.o2r"):
        if runs(jobs["o2r"], name) != runs(public["jobs"]["generate-port-o2r"], name):
            fail(f"{name!r} differs from the public workflow's")
    print("private tester workflow: private-only, minimal permissions, exact commit, tested on the exact file before its private upload")


if __name__ == "__main__":
    main(sys.argv[1], sys.argv[2])
