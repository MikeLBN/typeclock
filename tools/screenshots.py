"""The pictures for the README, the website and the wiki: the app as built, installed on Android's emulator and used
through its own buttons and the home screen's. Nothing in them is drawn by anything else. The clock is set to the same
moment at the start of every run, so it reads a minute or two later in the pictures."""
from device import *

W, H = map(int, re.findall(r"\d+", shell("wm size"))[-2:])
adb("root")
time.sleep(3)
# the same moment in every run: Christmas Eve, 20:17 in Warsaw
shell("settings put global auto_time 0")
shell("cmd alarm set-timezone Europe/Warsaw")
shell("date -u 122419172026.00")
adb("install", "-r", apk, check=True)
shell(f"appops set {APP} SCHEDULE_EXACT_ALARM allow")


def home(): shell("input keyevent HOME"); time.sleep(2)


def up(times=1):
    for _ in range(times):
        shell(f"input swipe {W // 2} {H * 3 // 4} {W // 2} {H // 4} 600")
        time.sleep(1.2)


def scroll_to(text, tries=8):
    for _ in range(tries):
        n = find(text)
        if n and bounds(n)[3] < H * 0.9:
            return n
        up()
    return find(text)


def in_editor(): return bool(find("Master") or find("Section") or find("Earlier versions"))


def add(button):
    """Adds a widget with the app's own button, the way a person would."""
    start()
    if not taken:
        press(button)
        time.sleep(3)
        shot_once("pin-dialog")
        shell("input keyevent BACK")
        time.sleep(2)
    place(button)
    # some home screens open the widget's editor once it's placed
    if in_editor():
        shot_once("editor-on-place")
        shell("input keyevent BACK")
        time.sleep(2)


taken = set()


def shot_once(name):
    if name not in taken:
        taken.add(name)
        shot(name)


def apply_layout(name, widget=None):
    """Applies a standard layout from the library; with several widgets, picks which one gets it."""
    start()
    n = scroll_to(f"(?s).*{name}.*")
    if not n:
        print("no layout called", name)
        return
    tap(*middle(n))
    time.sleep(2)
    if widget is not None and find(f"Apply {name} to which widget\\?"):
        shot_once("apply-choose")
        cards = [m for m in screen() if re.search(r"widget", m.get("text", "")) and m.get("clickable") == "true" or re.fullmatch(r"(?s).*widget.*", m.get("text", ""))]
        cards = [m for m in cards if "which widget" not in m.get("text", "")]
        print("widgets to pick from:", [c.get("text") for c in cards])
        if len(cards) > widget:
            tap(*middle(cards[widget]))
            time.sleep(2)


start()
shot("app-first")
# the Clock + date widget keeps its own look (the Classic layout); the Clock widget gets Stacked
add("Clock \\+ date")
add("Clock")
apply_layout("Stacked", widget=1)
add("Date")
home()
time.sleep(3)
shot("home")
shell(f"input swipe {W * 9 // 10} {H // 2} {W // 10} {H // 2} 300")
time.sleep(2)
shot("home-2")

start()
time.sleep(3)
shot("app-widgets")
n = scroll_to("Standard layouts")
if n:
    # the library's header near the top of the screen
    a, b, c, d = bounds(n)
    shell(f"input swipe {W // 2} {b} {W // 2} {H // 6} 800")
    time.sleep(1.5)
shot("app-library")

# the editor of the Stacked widget
start()
press("(?s).*Clock widget.*")
time.sleep(5)
shot("editor")
press("Minutes", must=False)
time.sleep(2)
shot("editor-section")
for _ in range(10):
    n = find("Master")
    if n and bounds(n)[1] < H * 0.8:
        break
    shell(f"input swipe {W // 2} {H * 85 // 100} {W // 2} {H * 55 // 100} 600")
    time.sleep(1.2)
shot("editor-tabs")
if press("New style", wait=3, must=False):
    time.sleep(2)
    shot("editor-new-style")
    # back up to the text, so the new style tag shows in it and under it
    for _ in range(8):
        f = [m for m in screen() if m.get("class") == "android.widget.EditText"]
        if f and bounds(f[0])[1] > H * 0.42 and bounds(f[0])[3] < H * 0.8:
            break
        shell(f"input swipe {W // 2} {H * 55 // 100} {W // 2} {H * 70 // 100} 600")
        time.sleep(1.2)
    shot("editor-style-tag")

# the same screens in dark mode
shell("cmd uimode night yes")
time.sleep(3)
start()
time.sleep(3)
shot("app-widgets-dark")
press("(?s).*Clock widget.*")
time.sleep(5)
shot("editor-dark")
shell("cmd uimode night no")
crashes()
print("pictures:", sorted(taken))
