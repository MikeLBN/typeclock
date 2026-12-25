# Layouts

A layout is a whole widget's look, saved by name to reuse on any widget.

<img src="https://raw.githubusercontent.com/MikeLBN/typeclock/main/wiki/images/library.webp" width="240" alt="The layout library with previews">

## The library

The app's main screen lists **Your layouts** and the **Standard layouts** (Classic, Stacked, Script weekday), each with a preview. Tap one, or **Apply**:

- With one widget, it takes the layout straight away.
- With several, you pick which one.
- With none, Android asks to add a widget, and the new widget starts with the layout.

A widget's old look stays in its **Earlier versions**.

## Saving, export and import

- **Save as layout** in the editor's menu keeps the widget's look in the library.
- **Export** on a layout, or **Export this widget** in the editor's menu, writes a `.typeclock` file. **Include fonts** (on by default) puts the imported fonts it uses into the file.
- **Import layout** on the main screen reads a `.typeclock` file and applies it as above. Several files at once go into the library.

A `.typeclock` file is a zip with `layout.json` and a `fonts` folder.

## Earlier versions

Each widget keeps its last 30 looks, at most one a minute. **Earlier versions** in the editor's menu brings one back.
