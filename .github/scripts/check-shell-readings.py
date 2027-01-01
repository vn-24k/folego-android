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
