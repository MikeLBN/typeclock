# Fonts

Each style tab, Master included, has two groups.

## Font features

What the font itself draws.

- **Font**: the fonts on the phone, or your own. **Face** picks a face inside a .ttc collection.
- **Size**, **Weight**
- **Stretch**: like CSS `font-stretch`. It uses the font's width axis, or the closest-width face of the same family among your imported files. Letters are never squashed. It only shows when the font has more than one width.
- **Italic**: the font's italic axis or italic face.
- **Letter spacing**, **Case** (as is, UPPER, lower, Title)
- A slider for every other axis of a variable font, like optical size or grade.

A font file with one weight only gets bolder at 600 and up, because Android thickens it; lighter weights look the same.

## Font effects

What the phone draws onto the letters.

- **Fill**: solid or a two-color gradient at any angle. Off with an outline gives hollow letters.
- **Opacity**
- **Fake bold**: thickens any font.
- **Slant**: leans the letters.
- **Outline**: width and color.
- **Shadow or glow**: blur, offset, color. A blur with no offset gives a glow.

## Your own fonts

**Fonts** in the app's top bar, then **Add font files**. Typeclock ships no fonts of its own.

A layout that uses an imported font remembers a close phone font for each one. On a phone without that font, the widget draws with that phone font until you import the file. The editor says when this happens.
