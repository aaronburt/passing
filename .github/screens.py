"""Temporary: drives the app on an emulator and saves a picture of each screen."""
import json
import math
import os
import re
import subprocess
import sys
import base64
import threading
import time
import urllib.request
import xml.etree.ElementTree as ET

APP = "io.github.aaronburt.passing"
os.makedirs("screens", exist_ok=True)
problems = []


def adb(*args):
    return subprocess.run(["adb", *args], capture_output=True, timeout=120).stdout


def nodes():
    for _ in range(3):
        adb("shell", "uiautomator", "dump", "/sdcard/ui.xml")
        data = adb("exec-out", "cat", "/sdcard/ui.xml")
        try:
            return list(ET.fromstring(data).iter("node"))
        except ET.ParseError:
            time.sleep(2)
    return []


def centre(node):
    x1, y1, x2, y2 = map(int, re.findall(r"\d+", node.get("bounds")))
    return str((x1 + x2) // 2), str((y1 + y2) // 2)


def find(label, wait=20):
    end = time.time() + wait
    while True:
        for node in nodes():
            if label in (node.get("text"), node.get("content-desc")):
                return node
        if time.time() > end:
            return None
        time.sleep(1)


BELOW = {"Recently deleted", "Privacy promise", "Check for update", "Add a shop", "Clear history"}


def tap(label, wait=20, last=False):
    node = find(label, 3)
    if node is None:
        swipe_up() if label in BELOW else None
        node = find(label, wait)
    if last and node is not None:
        node = [n for n in nodes() if label in (n.get("text"), n.get("content-desc"))][-1]
    if node is None:
        problems.append(f"couldn't find {label!r}")
        print(problems[-1], "on screen:", [n.get("text") for n in nodes() if n.get("text")])
        return False
    adb("shell", "input", "tap", *centre(node))
    time.sleep(2)
    return True


def shot(name):
    time.sleep(2)
    with open(f"screens/{name}.png", "wb") as f:
        f.write(adb("exec-out", "screencap", "-p"))
    print(name, [n.get("text") for n in nodes() if n.get("text")])


def both(name):
    """The same screen in light and dark, by switching the phone's own setting."""
    shot(f"{name}-light")
    adb("shell", "cmd", "uimode", "night", "yes")
    time.sleep(4)
    shot(f"{name}-dark")
    adb("shell", "cmd", "uimode", "night", "no")
    time.sleep(4)


def type_text(text):
    adb("shell", "input", "text", text.replace(" ", "%s"))
    time.sleep(1)


def hide_keyboard():
    if b"mInputShown=true" in adb("shell", "dumpsys", "input_method"):
        back()


def back():
    adb("shell", "input", "keyevent", "4")
    time.sleep(2)


def swipe_up():
    adb("shell", "input", "swipe", "500", "1700", "500", "600", "300")
    time.sleep(2)


def start():
    adb("shell", "am", "start", "-W", "-n", f"{APP}/.MainActivity")
    time.sleep(5)


def restart():
    adb("shell", "am", "force-stop", APP)
    start()


spot = []


def feed():
    while True:
        if spot:
            try:
                adb("emu", "geo", "fix", *spot)
            except Exception as e:
                print("geo fix", e)
        time.sleep(1)


def stand_at(lat, lon):
    spot[:] = [str(lon), str(lat)]


def a_tesco():
    base = "https://aaronburt.github.io/passing/v1/"
    zoom = json.load(urllib.request.urlopen(base + "index.json"))["zoom"]
    lat, lon = 52.4800, -1.8950  # central Birmingham
    x = int((lon + 180) / 360 * 2**zoom)
    y = int((1 - math.asinh(math.tan(math.radians(lat))) / math.pi) / 2 * 2**zoom)
    shops = json.load(urllib.request.urlopen(f"{base}tiles/{zoom}/{x}/{y}.json"))["shops"]
    return next(s for s in shops if s["b"] == "tesco" or s["n"].startswith("Tesco"))


shop = a_tesco()
print("Using", shop)
adb("logcat", "-c")
adb("install", "-r", "android/app/build/outputs/apk/debug/app-debug.apk")
adb("shell", "settings", "put", "secure", "location_mode", "3")
for permission in ["ACCESS_FINE_LOCATION", "ACCESS_COARSE_LOCATION", "ACCESS_BACKGROUND_LOCATION", "POST_NOTIFICATIONS"]:
    adb("shell", "pm", "grant", APP, f"android.permission.{permission}")


def tidy_status_bar():
    adb("shell", "settings", "put", "global", "sysui_demo_allowed", "1")
    for extra in [
        "command enter",
        "command clock -e hhmm 1030",
        "command battery -e level 100 -e plugged false",
        "command network -e wifi show -e level 4 -e fully true",
        "command network -e mobile hide",
        "command notifications -e visible false",
    ]:
        adb("shell", f"am broadcast -a com.android.systemui.demo -e {extra}")


def notifications():
    return adb("shell", "cmd", "notification", "list").decode().split()


def fill(things):
    time.sleep(8)  # the lists reorder once distances arrive
    if tap("Add"):
        for thing in things:
            type_text(thing)
            adb("shell", "input", "keyevent", "66")
            time.sleep(1)
        shot(f"typing-{things[0].split()[0].lower()}")
        adb("shell", "input", "keyevent", "66")  # done on an empty row closes it
        time.sleep(2)
        hide_keyboard()
        if find(things[-1], 5) is None:
            problems.append(f"{things[-1]} wasn't added")


threading.Thread(target=feed, daemon=True).start()
stand_at(shop["lat"], shop["lon"])
time.sleep(5)
tidy_status_bar()
start()
tap("Settings")
tap("Wallpaper colours")
tap("New list")
find("Tesco", 40)
tap("Tesco")
fill(["Milk", "Bread", "Bananas"])


def drag(x1, y1, x2, y2):
    adb("shell", "input", "swipe", str(x1), str(y1), str(x2), str(y2), "500")
    time.sleep(4)


def away_button():
    return find("Back to where you are", 3) is not None


def says_off_the_map():
    return any("is off the map" in (n.get("content-desc") or "") for n in nodes())


for _ in range(4):
    restart()
    if find("Closest", 20) is not None:
        break
time.sleep(12)
shot("near-light")
if away_button():
    problems.append("button shows before the map has moved")
drag(400, 500, 700, 800)
shot("dragged-light")
if not away_button():
    problems.append("dragging didn't move the map")
for _ in range(3):
    drag(150, 400, 950, 850)
print("off the map after dragging:", says_off_the_map())
both("dragged-far")
swipe_up()
shot("scrolled-light")
adb("shell", "input", "swipe", "500", "600", "500", "1900", "300")
time.sleep(3)
tap("Back to where you are")
if away_button():
    problems.append("button stayed after going back")
shot("back-light")

stand_at(shop["lat"] + 0.0058, shop["lon"] + 0.003)
time.sleep(5)
for _ in range(4):
    restart()
    if find("Closest", 3) is None and any("m away" in (n.get("text") or "") for n in nodes()):
        break
time.sleep(15)
print("off the map when away:", says_off_the_map())
both("far")

print("MAP ERRORS", adb("logcat", "-d", "-s", "AndroidRuntime:E").decode()[-3000:])
print("PROBLEMS", problems)
subprocess.run([sys.executable, "-m", "pip", "install", "-q", "--break-system-packages", "pillow"], check=True)
import io
import site

sys.path.append(site.getusersitepackages())
from PIL import Image

for name in sorted(os.listdir("screens")):
    if name.endswith(".png"):
        image = Image.open(f"screens/{name}").convert("RGB")
        image = image.resize((720, image.height * 720 // image.width), Image.LANCZOS)
        out = io.BytesIO()
        image.save(out, "JPEG", quality=88)
        text = base64.b64encode(out.getvalue()).decode()
        for i in range(0, len(text), 8000):
            print("IMG", name[:-4], text[i:i + 8000])
