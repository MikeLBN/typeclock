# Typeclock

Android home screen widgets for a clock and a date, each styled on its own, in any font.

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

For each section:

- **Text**: any words, with variables in braces, e.g. `{time:HH:mm}`, `Battery {battery}%` or
  `Alarm {alarm:EEE HH:mm}`. New lines are allowed. A section whose variables are all empty
  (no alarm set, not charging) hides itself. Day and month names follow the phone's language.
  Letter case
- **Variables** (all read without asking for any permission):
  - time and date: `{time:…}`, `{date:…}` with any Java date/time pattern
  - alarm: `{alarm:…}` next alarm in any pattern, `{alarm-in}` time left until it
  - battery: `{battery}` level, `{charging}` (Charging / Full), `{plugged}` (USB, Charger,
    Wireless, Dock), `{charge-time}` until full, `{battery-temp}` in °C
  - connection and sound: `{network}` (Wi-Fi, Mobile data, Ethernet, VPN, Offline), `{ringer}`
    (Ring, Vibrate, Silent), `{dnd}` (Do Not Disturb), `{volume}` media volume
  - phone: `{device}` name, `{model}`, `{android}` version, `{uptime}`, `{storage-free}`,
    `{storage-total}`, `{memory-free}`
  - `{{` and `}}` show a brace
- **Font**: the fonts already on the phone or your own .ttf / .otf / .ttc files (the app ships
  no fonts of its own), size, weight, italic, fake bold, face inside a collection
- **Stretch**: works like CSS `font-stretch`. It uses the font's `wdth` axis, or picks the
  closest-width face of the same family from your imported files (read from each file's OS/2
  width class). Letters are never squashed; a font with one width stays as it is
- **Variable axes**: a slider for every axis the font has (read from its `fvar` table), plus any
  axis by tag
- **Symbols**: a picker, like an emoji picker, with every character the section's font has
  (read from an imported font's own character map), grouped by Unicode block, with search by
  name or code. Icon fonts' private-use glyphs get their own tab
- **Spacing and shape**: letter spacing, line height, slant, trim to the letters
- **Color**: solid or two-color gradient at any angle, opacity, hollow letters
- **Background**: an optional box behind the section, with its own color, padding and corners
- **Outline**, **shadow / glow**, **alignment**, **rotation** (the row makes room for it) and
  **nudging** in dp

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
publishes it as release `v1.0.<run>`. Release builds are shrunk with R8. The signing key is in the repo so every build updates
the installed app.

## Disclaimer

**Made by Claude, Anthropic's AI model, directed by MikeLBN.** MikeLBN decided what it should do and steered the changes; Claude wrote the code.

It is provided "as is", without warranty of any kind, express or implied, including but not limited to the warranties of merchantability, fitness for a particular purpose and noninfringement. In no event shall MikeLBN, or anyone else involved in making it, be liable for any claim, damages, loss of data or other liability arising from the software or from using it. You use it at your own risk, so keep backups of anything that matters.

It is not an official product of Anthropic or of any company whose products it works with. Names and trademarks belong to their owners.

## Dependencies

- [Kotlin](https://kotlinlang.org) (Apache 2.0) and the Android Gradle Plugin
- [Jetpack Compose](https://developer.android.com/compose) with Material 3, and AndroidX Activity (Apache 2.0)
- [kotlinx.serialization](https://github.com/Kotlin/kotlinx.serialization) (Apache 2.0)
- Tests only: [JUnit 4](https://junit.org/junit4/) and [Robolectric](https://robolectric.org)
