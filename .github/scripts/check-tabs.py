"""Inspect the Android emulator using the actual bounds exposed by UI Automator."""
import re
import subprocess
import time
import xml.etree.ElementTree as ET
from pathlib import Path

def adb(*args):
    return subprocess.check_output(["adb", *args], timeout=30)

def inspect(name, expected):
    time.sleep(2)
    Path(name + ".png").write_bytes(adb("exec-out", "screencap", "-p"))
    adb("shell", "uiautomator", "dump", "/sdcard/window.xml")
    xml = adb("exec-out", "cat", "/sdcard/window.xml")
    Path(name + ".xml").write_bytes(xml)
    tree = ET.fromstring(xml)
    nodes = {node.get("resource-id", "").split("/")[-1]: node for node in tree.iter()}
    assert expected in nodes, (expected, sorted(nodes))
    return nodes

nodes = inspect("home", "insightTitle")
for name, expected in [("apps", "txtAppsSubtitle"), ("health", "chartTemp"), ("settings", "tabSettings")]:
    bounds = nodes["nav_" + name].attrib["bounds"]
    x1, y1, x2, y2 = map(int, re.findall(r"\d+", bounds))
    adb("shell", "input", "tap", str((x1+x2)//2), str((y1+y2)//2))
    nodes = inspect(name, expected)

# Return to the home tab before checking diagnostics.
bounds = nodes["nav_home"].attrib["bounds"]
x1, y1, x2, y2 = map(int, re.findall(r"\d+", bounds))
adb("shell", "input", "tap", str((x1+x2)//2), str((y1+y2)//2))
# Open manual diagnostics.
nodes = inspect("home_diagnostics", "btnDetailedDiagnosis")
bounds = nodes["btnDetailedDiagnosis"].attrib["bounds"]
x1, y1, x2, y2 = map(int, re.findall(r"\d+", bounds))
adb("shell", "input", "tap", str((x1+x2)//2), str((y1+y2)//2))
time.sleep(2)
adb("shell", "uiautomator", "dump", "/sdcard/window.xml")
xml = adb("exec-out", "cat", "/sdcard/window.xml")
assert "Medir agora e salvar no histórico" in xml.decode("utf-8")
tree = ET.fromstring(xml)
measure = next(node for node in tree.iter() if node.get("text") == "Medir agora e salvar no histórico")
x1, y1, x2, y2 = map(int, re.findall(r"\d+", measure.attrib["bounds"]))
adb("shell", "input", "tap", str((x1+x2)//2), str((y1+y2)//2))
time.sleep(4)
adb("shell", "input", "swipe", "500", "1800", "500", "500", "500")
time.sleep(1)
adb("shell", "uiautomator", "dump", "/sdcard/window.xml")
xml = adb("exec-out", "cat", "/sdcard/window.xml")
Path("diagnostics.xml").write_bytes(xml)
Path("diagnostics.png").write_bytes(adb("exec-out", "screencap", "-p"))
assert "MEDIÇÃO ATUAL" in xml.decode("utf-8")
