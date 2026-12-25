"""What the emulator scripts share: they use the app through its own buttons, and keep screenshots."""
import json, math, re, struct, subprocess, sys, time, zlib
import xml.etree.ElementTree as ET

apk, out = sys.argv[1:3]
# an older version to update from, where the script tries that
old = sys.argv[3] if len(sys.argv) > 3 else None
APP = "app.typeclock"


def adb(*a, binary=False, check=False):
    r = subprocess.run(["adb", *a], capture_output=True, timeout=120, check=check)
    return r.stdout if binary else r.stdout.decode(errors="replace")


def shell(c): return adb("shell", c)


def shot(name):
    with open(f"{out}/{name}.png", "wb") as f:
        f.write(adb("exec-out", "screencap", "-p", binary=True))
    print("picture", name)


def screen():
    for _ in range(5):
        shell("uiautomator dump /sdcard/ui.xml")
        t = shell("cat /sdcard/ui.xml")
        if t.lstrip().startswith("<?xml"):
            return [n.attrib for n in ET.fromstring(t.strip()).iter("node")]
        time.sleep(1)
    return []


def middle(n):
    a, b, c, d = map(int, re.findall(r"\d+", n["bounds"]))
    return (a + c) // 2, (b + d) // 2


def find(text, nodes=None):
    for n in nodes or screen():
        if re.fullmatch(text, n.get("text", "")) or re.fullmatch(text, n.get("content-desc", "")):
            return n


def tap(x, y): shell(f"input tap {x} {y}"); time.sleep(1.5)


def press(text, wait=15, must=True):
    end = time.time() + wait
    while time.time() < end:
        n = find(text)
        if n:
            tap(*middle(n))
            return True
        time.sleep(1)
    if must:
        shot("stuck")
        print("not there:", text, [n["text"] for n in screen() if n.get("text")])
        sys.exit(1)
    return False


def start(activity=".MainActivity"):
    shell(f"am start -W -n {APP}/{activity}")
    time.sleep(4)


def bounds(n): return list(map(int, re.findall(r"\d+", n["bounds"])))



def crashes(): print("crashes:", [l for l in shell("logcat -d -s AndroidRuntime:E").splitlines() if re.search("FATAL|Process:|Caused by|app.typeclock", l)][-20:])
