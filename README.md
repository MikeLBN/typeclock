# Typeclock

Android home screen widgets for the time, the date and anything else the phone can tell, each part in any font, size,
weight, color and effect, including your own font files.

**[Website](https://mikelbn.github.io/typeclock/)** · **[Wiki](https://github.com/MikeLBN/typeclock/wiki)** · **[Download](https://github.com/MikeLBN/typeclock/releases/latest)**

<img src="docs/img/home.webp" width="200" alt="Three Typeclock widgets on the home screen"> <img src="docs/img/app.webp" width="200" alt="The main screen with your widgets"> <img src="docs/img/library.webp" width="200" alt="The layout library with previews"> <img src="docs/img/editor.webp" width="200" alt="The editor"> <img src="docs/img/styles.webp" width="200" alt="A style tag in the text and its own tab">

Screenshots from Android's emulator, taken by GitHub Actions from the app as built (`tools/screenshots.py`).

## Install

Open the newest release on the phone (Releases on the right of the repo page), download
`typeclock-1.0.N.apk` and open it. Android asks once to allow installs from your browser or
file manager. Newer releases install over the old one and keep your widgets.

## Widgets

Three entries in the widget list: **Clock + date**, **Clock** and **Date**. They're the same
widget with different starting sections; any of them can hold whatever sections you like.
Placing one opens the editor; later, tap the widget in the app (or long-press it on the home
screen and tap its pencil, Android 12+).

## What the editor controls

A widget is made of **sections**, up to 20. Each section has its own text and its own style, and
goes on a new row, next to the previous section, or on top of it. Sections can be added,
duplicated, moved and deleted.

The section editor has the section's own settings on top (name, placement, anchor, line up, text,
position, size, background), then a tab bar of **styles**: **Master** is the section's own look, and
**+** adds a style. A style applies to part of the text, written `{name}…{/name}` and shown in the
text as a colored tag, apart from variables. Styles nest, and any setting a style doesn't change
follows Master. Every style, Master included, has the same two groups:

- **Font features**, what the font itself draws: font (the phone's fonts or your own .ttf / .otf /
  .ttc files; the app ships no fonts), face inside a collection, size, weight, stretch (like CSS
  `font-stretch`: the font's `wdth` axis or the closest-width face of the same family, never
  squashed), italic, letter spacing, letter case and a slider for every variable axis the font has
- **Font effects**, drawn onto the letters: solid or two-color gradient fill, opacity, fake bold,
  slant, outline and shadow / glow

The text takes any words and **variables** in braces (all read without asking for any permission):

- time and date: `{time:…}`, `{date:…}` with any Java date/time pattern
- alarm: `{alarm:…}` next alarm in any pattern, `{alarm-in}` time left until it
- battery: `{battery}` level, `{charging}` (Charging / Full), `{plugged}` (USB, Charger, Wireless,
  Dock), `{charge-time}` until full, `{battery-temp}` in °C
- connection and sound: `{network}` (Wi-Fi, Mobile data, Ethernet, VPN, Offline), `{ringer}`
  (Ring, Vibrate, Silent), `{dnd}` (Do Not Disturb), `{volume}` media volume
- phone: `{device}` name, `{model}`, `{android}` version, `{uptime}`, `{storage-free}`,
  `{storage-total}`, `{memory-free}`
- `{{` and `}}` show a brace

A section whose variables are all empty (no alarm set, not charging) hides itself. **Symbols**
opens a picker with every character the section's font has. The preview zooms in with a pinch and
is drawn sharp at that zoom; drag moves around, and **Whole widget** or a double-tap goes back.

For the whole widget: gap between sections and rows, how sections in a row line up, keep sizes /
shrink to fit / fill, placement, padding, background color and corners, and what a tap opens.
Styles can be copied and pasted between widgets, and saved as **layouts** by name. The main
screen has **Import layout** and a **layout library** with a preview of each layout. Importing
one file applies it straight away: to your widget if you have one, to the one you pick if you
have several, or to a new widget if you have none. Earlier versions in the editor undoes it. A layout
exports as one `.typeclock` file that carries the imported fonts it uses, and imports back on any
phone. Each widget also keeps its earlier versions (Earlier versions in the editor's menu). Every number has − and + buttons
(hold to repeat), and tapping the number lets you type an exact value.

## How it works

Home screen widgets can't use font files, so each widget is drawn into an image with Android's
own text engine and redrawn at every minute change. Variables refresh at the same time. The redraw uses a non-waking alarm, so
nothing runs while the screen is off; the minute catches up the moment the screen turns on.

## Build

GitHub Actions runs the unit tests and builds a signed APK on every push to `main`, then
publishes it as release `v1.0.<run>`. Release builds are shrunk with R8. The pictures above come from the `screenshots`
workflow, the website from `docs/` and the wiki from `wiki/`.

Releases are moving to a signing key that exists only inside the build, made from a repository secret by
`tools/signkey.py`, with an APK Signature Scheme v3 rotation record (`signing/lineage.bin`) so installed copies update
without a reinstall. The old key was kept in this repository and is no longer trusted for updates once a phone has a
release signed with the new one. Install Typeclock only from this repository's Releases page.

## Disclaimer

**Made by Claude, Anthropic's AI model, directed by MikeLBN.** MikeLBN decided what it should do and steered the changes; Claude wrote the code.

It is provided "as is", without warranty of any kind, express or implied, including but not limited to the warranties of merchantability, fitness for a particular purpose and noninfringement. In no event shall MikeLBN, or anyone else involved in making it, be liable for any claim, damages, loss of data or other liability arising from the software or from using it. You use it at your own risk, so keep backups of anything that matters.

It is not an official product of Anthropic or of any company whose products it works with. Names and trademarks belong to their owners.

## Dependencies

- [Kotlin](https://kotlinlang.org) (Apache 2.0) and the Android Gradle Plugin
- [Jetpack Compose](https://developer.android.com/compose) with Material 3, and AndroidX Activity (Apache 2.0)
- [kotlinx.serialization](https://github.com/Kotlin/kotlinx.serialization) (Apache 2.0)
- [Fluent UI System Icons](https://github.com/microsoft/fluentui-system-icons) (MIT): the app's interface icons, as vector
  drawables named `ic_fluent_*` in `app/src/main/res/drawable`. Copyright (c) 2020 Microsoft Corporation. Licensed under
  the MIT License: permission is granted, free of charge, to use, copy, modify, merge, publish, distribute, sublicense
  and/or sell copies, provided the copyright notice and permission notice are included; the icons are provided "as is",
  without warranty of any kind. Full text: https://github.com/microsoft/fluentui-system-icons/blob/main/LICENSE
- Tests only: [JUnit 4](https://junit.org/junit4/) and [Robolectric](https://robolectric.org)
