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
            adb("emu", "geo", "fix", *spot)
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

start()
shot("01-welcome")

for permission in ["ACCESS_FINE_LOCATION", "ACCESS_COARSE_LOCATION", "ACCESS_BACKGROUND_LOCATION", "POST_NOTIFICATIONS"]:
    adb("shell", "pm", "grant", APP, f"android.permission.{permission}")
threading.Thread(target=feed, daemon=True).start()
stand_at(shop["lat"], shop["lon"] + 0.01)
restart()
shot("02-empty")

tap("New list")
find("Tesco", 40)
shot("03-picker")
tap("Tesco")
for thing in ["Milk", "Bread", "Washing up liquid"]:
    if tap("Add something"):
        type_text(thing)
        tap("Add")
hide_keyboard()
shot("04-list")
tap("Bread")
shot("05-ticked")
tap("Remove Washing up liquid")
shot("06-removed")

stand_at(shop["lat"], shop["lon"])
time.sleep(5)
restart()
for _ in range(3):
    if find("You're here", 20) is not None:
        break
    restart()
shot("07-near")
time.sleep(45)  # geofences take a while
adb("shell", "cmd", "statusbar", "expand-notifications")
shot("08-notification")
adb("shell", "cmd", "statusbar", "collapse")

tap("New list")
tap("Shop not listed? Add it")
if tap("Shop name"):
    type_text("Village Butcher")
    hide_keyboard()
tap("Use my current location")
find("Location saved", 45)
shot("09-add-shop")
tap("Save shop")
shot("10-own-shop-list")

tap("Settings")
shot("11-settings")
swipe_up()
shot("12-settings-more")
tap("Check for update")
shot("13-update")
tap("Privacy promise")
shot("14-privacy")
back()
tap("Recently deleted")
shot("15-deleted")
tap("Clear history")
shot("16-clear")
tap("Cancel")
back()

restart()
tap("Settings")
tap("Dark")
shot("17-settings-dark")
tap("Wallpaper colours")
shot("18-settings-navy-dark")
tap("Lists")
shot("19-lists-navy-dark")
tap("Settings")
tap("Light")
tap("Lists")
shot("20-lists-navy")

crash = adb("logcat", "-d", "-s", "AndroidRuntime:E").decode(errors="replace")
with open("screens/log.txt", "w") as f:
    f.write("\n".join(problems) + "\n\n" + crash)
print("PROBLEMS", problems)
print(crash[-6000:])

# Small copies in the log, for looking at without downloading the artifact.
subprocess.run([sys.executable, "-m", "pip", "install", "-q", "--break-system-packages", "pillow"], check=True)
import io
import site

sys.path.append(site.getusersitepackages())
from PIL import Image

for name in sorted(os.listdir("screens")):
    if name.endswith(".png"):
        image = Image.open(f"screens/{name}").convert("RGB")
        image = image.resize((360, image.height * 360 // image.width))
        out = io.BytesIO()
        image.save(out, "JPEG", quality=70)
        print("IMG", name[:-4], base64.b64encode(out.getvalue()).decode())
if "FATAL EXCEPTION" in crash:
    raise SystemExit("the app crashed")
