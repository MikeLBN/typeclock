# Styles

A style gives part of a section's text its own look: another font, size, weight, color, outline or anything else in [Font features and Font effects](https://github.com/MikeLBN/typeclock/wiki/Fonts).

<img src="https://raw.githubusercontent.com/MikeLBN/typeclock/main/wiki/images/styles.webp" width="240" alt="A style tag in the text and the style's own tab">

## Adding one

1. In the text, select the part that gets the style.
2. Tap **+** in the style tabs.

The text gets `{style1}` before it and `{/style1}` after it, shown as pink tags, and the new style's tab opens. With nothing selected, an empty pair goes in at the cursor.

To give more text an existing style, select it and tap that style's pink tag under the text. Typing `{name}…{/name}` by hand works too.

## How a style works

- Every setting you don't change follows **Master**.
- Styles can sit inside each other; the inner one's settings go on top of the outer one's.
- A style that's never closed runs to the end of the text. A closing tag with no opening one is ignored.
- A section can have as many styles as you like. **Duplicate** copies them.
- **Rename** changes the tags in the text too. **Delete** keeps the text, in Master's look.

Line height, **Size it by**, background, position, anchor and rotation belong to the whole section, so they're not in the style tabs.

Text written as `{accent}…{/accent}` in older versions shows as a style named accent and looks as it did.
