"""Tries the switch to a new signing key on the emulator: the last release signed with the old key is installed and
used, then a build signed with the new key and the rotation record installs over it, keeping widgets and layouts,
and a build signed with only the old key is refused afterward. usage: rotation.py old.apk out rotated.apk oldkey.apk"""
import hashlib
import device
from device import *

rotated, oldkey = sys.argv[3], sys.argv[4]
W, H = map(int, re.findall(r"\d+", shell("wm size"))[-2:])
adb("root")
time.sleep(3)
found = {}


def say(k, v):
    found[k] = v
    print(f"RESULT {k}: {v}")


def data():
    """Each saved file of the app and a hash of it."""
    names = shell(f"ls /data/data/{APP}/shared_prefs").split()
    return {n: hashlib.sha1(shell(f"cat /data/data/{APP}/shared_prefs/{n}").encode()).hexdigest()[:10] for n in names}


def install(path):
    r = subprocess.run(["adb", "install", "-r", path], capture_output=True, timeout=180)
    return (r.stdout + r.stderr).decode(errors="replace")


def signer(): return re.findall(r"signatures=PackageSignatures\{[^}]*\}|Signing KeySets.*", shell(f"dumpsys package {APP}"))[:2]


print(adb("install", device.apk))
shell(f"appops set {APP} SCHEDULE_EXACT_ALARM allow")
start()
place("Clock \\+ date")
if find("More"):
    shell("input keyevent BACK"); time.sleep(2)
start()
for _ in range(8):
    n = find("(?s).*Script weekday.*")
    if n and bounds(n)[3] < H * 0.9:
        tap(*middle(n)); break
    shell(f"input swipe {W // 2} {H * 3 // 4} {W // 2} {H // 4} 600"); time.sleep(1.2)
time.sleep(2)
start()
press("(?s).*Clock \\+ date widget.*")
time.sleep(4)
press("More")
press("Save as layout")
time.sleep(1)
field = [n for n in screen() if n.get("class") == "android.widget.EditText"]
if field:
    tap(*middle(field[0]))
shell("input text Kept")
press("Save")
time.sleep(2)
shell("input keyevent BACK")
time.sleep(2)
shell("input keyevent HOME")
time.sleep(3)
shot("1-old-key-home")
before = data()
print("saved before:", before, "signer:", signer())
say("layout saved before", "Kept" in shell(f"cat /data/data/{APP}/shared_prefs/layouts.xml"))

r = install(rotated)
print("install over it:", r.strip())
say("new key installs over the old one", "Success" in r)
after = data()
print("saved after:", after, "signer:", signer())
say("saved data unchanged by the update", before == after)
time.sleep(5)
shell("input keyevent HOME")
time.sleep(3)
shot("2-new-key-home")
start()
time.sleep(3)
shot("3-new-key-app")
for _ in range(6):
    if find("(?s).*Kept.*"):
        break
    shell(f"input swipe {W // 2} {H * 3 // 4} {W // 2} {H // 4} 600"); time.sleep(1.2)
say("layout Kept listed after the update", bool(find("(?s).*Kept.*")))
shot("4-new-key-layouts")

r = install(oldkey)
print("old key only over it:", r.strip())
say("old key only is refused", "Success" not in r)
print("still signed by:", signer())
crashes()
print("SUMMARY", found)
