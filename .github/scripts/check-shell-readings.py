"""Check the read-only shell commands used by diagnostics on the emulator."""
import re
import subprocess


def shell(*args):
    return subprocess.run(["adb", "shell", *args], capture_output=True, text=True, timeout=20)


result = shell("cmd", "appops", "get", "br.com.itzreal.folego", "RUN_ANY_IN_BACKGROUND")
if result.returncode != 0:
    raise AssertionError("AppOps query failed: " + result.stderr)
text = result.stdout.strip()
if not re.fullmatch(r"(?is)No operations\.(?:\s+Default mode:\s*(?:allow|ignore|deny|default|foreground))?\s*", text) and not re.search(r"(?im)^\s*RUN_ANY_IN_BACKGROUND:\s*(allow|ignore|deny|default|foreground)\b", text):
    raise AssertionError("Unrecognized AppOps response: " + text)

for name, args in [
    ("thermalservice", ("dumpsys", "thermalservice")),
    ("power", ("dumpsys", "power")),
    ("top", ("top", "-b", "-n", "1", "-o", "USER,PID,%CPU,RES,NAME")),
]:
    result = shell(*args)
    if result.returncode != 0 or not result.stdout.strip():
        raise AssertionError(f"{name} read failed: {result.stderr}")
    print(f"{name} returned output")

# The emulator app is disposable. Verify the same reversible AppOps commands used by Fôlego.
package = "br.com.itzreal.folego"
try:
    changed = shell("cmd", "appops", "set", package, "RUN_ANY_IN_BACKGROUND", "ignore")
    if changed.returncode != 0:
        raise AssertionError("Could not set emulator AppOp: " + changed.stderr)
    current = shell("cmd", "appops", "get", package, "RUN_ANY_IN_BACKGROUND")
    if current.returncode != 0 or not re.search(r"(?im)^\s*RUN_ANY_IN_BACKGROUND:\s*ignore\b", current.stdout):
        raise AssertionError("Emulator did not report the temporary setting: " + current.stdout)
finally:
    restored = shell("cmd", "appops", "set", package, "RUN_ANY_IN_BACKGROUND", "default")
    if restored.returncode != 0:
        raise AssertionError("Could not restore emulator AppOp: " + restored.stderr)
restored_state = shell("cmd", "appops", "get", package, "RUN_ANY_IN_BACKGROUND")
if restored_state.returncode != 0 or not (
    restored_state.stdout.strip().lower().startswith("no operations.")
    or re.search(r"(?im)^\s*RUN_ANY_IN_BACKGROUND:\s*default\b", restored_state.stdout)
):
    raise AssertionError("Default emulator AppOp was not restored: " + restored_state.stdout)
print("Emulator AppOp changed and restored")

# The platform may keep an app exempt or decline a bucket change.
# The application must report a change only when the subsequent read confirms it.
initial = shell("am", "get-standby-bucket", package)
original = initial.stdout.strip().lower()
buckets = {"10": "active", "20": "working_set", "30": "frequent", "40": "rare", "45": "restricted",
           "active": "active", "working_set": "working_set", "frequent": "frequent", "rare": "rare", "restricted": "restricted"}
if initial.returncode != 0:
    raise AssertionError("Could not read emulator standby bucket")
if original not in buckets:
    print("Standby bucket is exempt or unavailable; change correctly skipped")
else:
    try:
        changed = shell("am", "set-standby-bucket", package, "restricted")
        if changed.returncode != 0:
            print("Emulator refused standby bucket change")
        else:
            current = shell("am", "get-standby-bucket", package)
            if current.returncode != 0:
                raise AssertionError("Could not verify emulator standby bucket")
            if current.stdout.strip().lower() in {"restricted", "45"}:
                print("Emulator confirmed restricted bucket")
            else:
                print("Emulator declined the bucket; the app must report it as unconfirmed")
    finally:
        restored = shell("am", "set-standby-bucket", package, buckets[original])
        if restored.returncode != 0:
            raise AssertionError("Could not request emulator bucket restoration")
