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

def locate_resource(resource_id):
    for _ in range(6):
        adb("shell", "uiautomator", "dump", "/sdcard/window.xml")
        data = adb("exec-out", "cat", "/sdcard/window.xml")
        for node in ET.fromstring(data).iter():
            if node.get("resource-id", "").split("/")[-1] == resource_id:
                return node
        display = adb("shell", "wm", "size").decode("utf-8")
        width, height = map(int, re.findall(r"(\d+)x(\d+)", display)[-1])
        adb("shell", "input", "swipe", str(width // 2), str(int(height * 0.8)), str(width // 2), str(int(height * 0.35)), "400")
        time.sleep(1)
    raise AssertionError("Elemento não encontrado: " + resource_id)

nodes = inspect("home", "insightTitle")
for name, expected in [("apps", "txtAppsSubtitle"), ("health", "chartTemp"), ("settings", "tabSettings")]:
    bounds = nodes["nav_" + name].attrib["bounds"]
    x1, y1, x2, y2 = map(int, re.findall(r"\d+", bounds))
    adb("shell", "input", "tap", str((x1+x2)//2), str((y1+y2)//2))
    nodes = inspect(name, expected)
    if name == "health":
        history_link = locate_resource("btnHistoryDetails")
        x1, y1, x2, y2 = map(int, re.findall(r"\d+", history_link.attrib["bounds"]))
        adb("shell", "input", "tap", str((x1+x2)//2), str((y1+y2)//2))
        time.sleep(3)
        adb("shell", "uiautomator", "dump", "/sdcard/window.xml")
        history_xml = adb("exec-out", "cat", "/sdcard/window.xml").decode("utf-8")
        assert "Nenhuma medição salva ainda." in history_xml
        adb("shell", "input", "keyevent", "KEYCODE_BACK")
        nodes = inspect("health_return", "chartTemp")

# Return to the home tab before checking diagnostics.
bounds = nodes["nav_home"].attrib["bounds"]
x1, y1, x2, y2 = map(int, re.findall(r"\d+", bounds))
adb("shell", "input", "tap", str((x1+x2)//2), str((y1+y2)//2))
# Open manual diagnostics.
time.sleep(2)
node = locate_resource("btnDetailedDiagnosis")
bounds = node.attrib["bounds"]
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
adb("shell", "uiautomator", "dump", "/sdcard/window.xml")
xml = adb("exec-out", "cat", "/sdcard/window.xml")
Path("diagnostics.xml").write_bytes(xml)
Path("diagnostics.png").write_bytes(adb("exec-out", "screencap", "-p"))
assert "MEDIÇÃO ATUAL" in xml.decode("utf-8")

def locate_text(label):
    for _ in range(6):
        adb("shell", "uiautomator", "dump", "/sdcard/window.xml")
        data = adb("exec-out", "cat", "/sdcard/window.xml")
        root = ET.fromstring(data)
        for node in root.iter():
            if node.get("text") == label:
                return node
        display = adb("shell", "wm", "size").decode("utf-8")
        width, height = map(int, re.findall(r"(\d+)x(\d+)", display)[-1])
        adb("shell", "input", "swipe", str(width // 2), str(int(height * 0.85)), str(width // 2), str(int(height * 0.3)), "400")
        time.sleep(1)
    raise AssertionError("Elemento não encontrado: " + label)

history = locate_text("Histórico de medições")
x1, y1, x2, y2 = map(int, re.findall(r"\d+", history.attrib["bounds"]))
adb("shell", "input", "tap", str((x1+x2)//2), str((y1+y2)//2))
time.sleep(3)
button = locate_text("Alterar gráfico • Temperatura")
x1, y1, x2, y2 = map(int, re.findall(r"\d+", button.attrib["bounds"]))
adb("shell", "input", "tap", str((x1+x2)//2), str((y1+y2)//2))
time.sleep(1)
adb("shell", "uiautomator", "dump", "/sdcard/window.xml")
xml = adb("exec-out", "cat", "/sdcard/window.xml")
Path("history.png").write_bytes(adb("exec-out", "screencap", "-p"))
Path("history.xml").write_bytes(xml)
assert "Alterar gráfico • Bateria" in xml.decode("utf-8")

observe = locate_text("Observar conexão por 8 segundos")
x1, y1, x2, y2 = map(int, re.findall(r"\d+", observe.attrib["bounds"]))
adb("shell", "input", "tap", str((x1+x2)//2), str((y1+y2)//2))
time.sleep(10)
adb("shell", "uiautomator", "dump", "/sdcard/window.xml")
xml = adb("exec-out", "cat", "/sdcard/window.xml")
assert "OBSERVAÇÃO DA CONEXÃO" in xml.decode("utf-8")
