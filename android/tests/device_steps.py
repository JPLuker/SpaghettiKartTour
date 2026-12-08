"""Shared check: a workflow touches a device only through the disposable-emulator gate.

device_step_problems(workflow) returns a list of reasons (empty when safe):
- every reactivecircus/android-emulator-runner step sets
  TOUR_DISPOSABLE_EMULATOR=yes-erase-app-data in its own env and starts its
  script with require_disposable_emulator.sh, before any other line;
- in those scripts, every line that runs adb, `am instrument`, or a Gradle
  connected/install/uninstall task goes through on_disposable_emulator.sh,
  with no `||` outside the wrapped command (a refusal must fail the step);
- no other step anywhere runs adb or a Gradle connected/install/uninstall task.
"""
import re

OPT_IN = "yes-erase-app-data"
GATE = "bash android/tests/require_disposable_emulator.sh"
WRAPPERS = ("cd android && bash tests/on_disposable_emulator.sh ", "bash android/tests/on_disposable_emulator.sh ")
DEVICE = re.compile(r"\badb\b|\bam instrument\b|gradlew\b.*\b(connected\w*|install\w*|uninstall\w*)\b")


def device_step_problems(workflow):
    problems = []
    for job_name, job in workflow["jobs"].items():
        for step in job.get("steps", []):
            label = f"{job_name}: {step.get('name', step.get('uses', '?'))!r}"
            if "android-emulator-runner" in str(step.get("uses", "")):
                if (step.get("env") or {}).get("TOUR_DISPOSABLE_EMULATOR") != OPT_IN:
                    problems.append(f"{label} must set TOUR_DISPOSABLE_EMULATOR={OPT_IN} for its own emulator")
                lines = [l.strip() for l in str(step.get("with", {}).get("script", "")).splitlines() if l.strip()]
                if not lines or lines[0] != GATE:
                    problems.append(f"{label} must start its script with {GATE}")
                for line in lines[1:]:
                    if not DEVICE.search(line):
                        continue
                    if not line.startswith(WRAPPERS):
                        problems.append(f"{label} runs a device step without on_disposable_emulator.sh: {line[:80]}")
                    elif "||" in re.sub(r"'[^']*'", "", line):
                        problems.append(f"{label} could ignore a refusal (|| outside the wrapped command): {line[:80]}")
            else:
                code = "\n".join(l for l in str(step.get("run", "")).splitlines() if not l.strip().startswith("#"))
                if DEVICE.search(code):
                    problems.append(f"{label} touches a device outside the disposable-emulator step")
    return problems
