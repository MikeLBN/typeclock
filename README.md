# Typeclock

Android home screen widgets for a clock and a date, each styled on its own, in any font.

## Install

Open the newest release on the phone (Releases on the right of the repo page), download
`typeclock-1.0.N.apk` and open it. Android asks once to allow installs from your browser or
file manager. Newer releases install over the old one and keep your widgets.

## Widgets

Three entries in the widget list: **Clock + date**, **Clock** and **Date**. They're the same
widget with different starting styles: any of them can show the clock, the date or both.
Placing one opens the editor; later, tap the widget in the app (or long-press it on the home
screen and tap its pencil, Android 12+).

## What the editor controls

For the clock and the date separately:

- **Text**: format pattern (Java date/time codes, new lines allowed, e.g. `HH\nmm` for stacked
  hours), language for day and month names, letter case
- **Font**: Android's built-in families or your own .ttf / .otf / .ttc files, size, weight,
  italic, fake bold, face inside a collection
- **Variable axes**: a slider for every axis the font has (read from its `fvar` table), plus any
  axis by tag
- **OpenType features**: every feature in the font's GSUB/GPOS tables as an on/off chip
  (tabular figures, slashed zero, stylistic sets, character variants…), plus free text for
  values like `'cv05' 2`
- **Spacing and shape**: letter spacing, line height, width stretch, slant, trim to the letters
- **Colour**: solid or two-colour gradient at any angle, opacity, hollow letters
- **Outline**, **shadow / glow**, **alignment** and **nudging** in dp

For the whole widget: clock above, below, beside or on top of the date, gap, keep sizes /
shrink to fit / fill, placement, padding, background colour and corners, and what a tap opens.
Styles can be copied and pasted between widgets.

## How it works

Home screen widgets can't use font files, so each widget is drawn into an image with Android's
own text engine and redrawn at every minute change. The redraw uses a non-waking alarm, so
nothing runs while the screen is off; the minute catches up the moment the screen turns on.

## Build

GitHub Actions runs the unit tests and builds a signed APK on every push to `main`, then
publishes it as release `v1.0.<run>`. The signing key is in the repo so every build updates
the installed app.
