package app.typeclock

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PointF
import android.graphics.RectF
import android.graphics.Shader
import android.os.Build
import java.nio.ByteBuffer
import java.time.ZonedDateTime
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Draws a widget into a bitmap. Home screen widgets can't use custom font files in text,
 * so the clock and date are drawn here with full Paint control and shown as an image.
 */
object Renderer {
    private const val SAFE = 2f

    /** One measured element. Coordinates are relative to the top-left of its ink box. */
    class Block(
        val s: ElementStyle,
        val paint: Paint,
        val lines: List<String>,
        val xs: FloatArray,
        val ys: FloatArray,
        val inkW: Float,
        val inkH: Float,
        val padL: Float,
        val padT: Float,
        val padR: Float,
        val padB: Float,
        val density: Float,
        val boxX: Float = 0f,   // the section's own background padding, inside inkW / inkH
        val boxY: Float = 0f,
        val rot: Float = 0f,
        val spans: List<List<IntRange>> = emptyList(),   // accented ranges of each line (old {accent} only)
        val looks: List<Look> = emptyList(),               // with tags: the section's look first, then each tag combination
        val runs: List<List<Run>>? = null,                 // with tags: each line cut into pieces by look
    ) {
        // The box the section takes in the layout: the unrotated box turned by rot.
        val lw: Float
        val lh: Float
        val lpadL: Float
        val lpadT: Float
        val lpadR: Float
        val lpadB: Float

        init {
            if (rot % 360f == 0f) {
                lw = inkW; lh = inkH; lpadL = padL; lpadT = padT; lpadR = padR; lpadB = padB
            } else {
                val a = Math.toRadians(rot.toDouble())
                val c = abs(cos(a)).toFloat()
                val sn = abs(sin(a)).toFloat()
                lw = inkW * c + inkH * sn
                lh = inkW * sn + inkH * c
                val ow = inkW + padL + padR
                val oh = inkH + padT + padB
                val skew = abs(padR - padL) / 2f + abs(padB - padT) / 2f
                val ex = (ow * c + oh * sn - lw) / 2f + skew
                val ey = (ow * sn + oh * c - lh) / 2f + skew
                lpadL = ex; lpadR = ex; lpadT = ey; lpadB = ey
            }
        }
    }

    /** A text style in use in a section (its own, or with tags on top) and the paint that draws it. */
    class Look(val s: ElementStyle, val paint: Paint)
    /** Part of a line, from start to end, drawn with looks[look]. */
    class Run(val start: Int, val end: Int, val look: Int)

    /** Width of a line drawn piece by piece; each piece is shaped within the whole line. */
    fun runsWidth(line: String, runs: List<Run>, looks: List<Look>): Float {
        val n = line.length
        var w = 0f
        for (r in runs) w += looks[r.look].paint.getRunAdvance(line, r.start, r.end, 0, n, false, r.end)
        return w
    }

    private fun drawRuns(cv: Canvas, line: String, runs: List<Run>, looks: List<Look>, x0: Float, y: Float, only: Int, p: Paint) {
        val n = line.length
        var x = x0
        for (r in runs) {
            if (r.look == only) cv.drawTextRun(line, r.start, r.end, 0, n, x, y, false, p)
            x += looks[r.look].paint.getRunAdvance(line, r.start, r.end, 0, n, false, r.end)
        }
    }

    /**
     * Cuts rendered lines into plain text and pieces by tag. Tags nest (an inner tag's settings go
     * on top of the outer one's), a tag left open runs to the end of the text, and an end with no
     * start is ignored.
     */
    private fun tagRuns(c: Context, original: ElementStyle, base: Look, raw: List<String>, density: Float): Triple<List<String>, List<List<Run>>, List<Look>> {
        val looks = arrayListOf(base)
        val byStack = HashMap<List<Int>, Int>().apply { put(emptyList(), 0) }
        fun lookFor(stack: List<Int>): Int = byStack.getOrPut(stack.toList()) {
            var st = original
            for (t in stack) st = if (t < 0) Tags.legacyLook(st) else original.tags.getOrNull(t)?.let { Tags.merge(st, it.set) } ?: st
            val u = Fonts.usable(c, st)
            looks += Look(u, paintFor(c, u, density))
            looks.size - 1
        }
        val stack = ArrayList<Int>()
        val lines = ArrayList<String>()
        val runs = ArrayList<List<Run>>()
        for (line in raw) {
            val sb = StringBuilder()
            val rs = ArrayList<Run>()
            var cur = lookFor(stack)
            var from = 0
            fun mark(change: () -> Unit) {
                if (sb.length > from) rs += Run(from, sb.length, cur)
                from = sb.length
                change()
                cur = lookFor(stack)
            }
            var i = 0
            while (i < line.length) {
                val ch = line[i]
                when (ch) {
                    Template.TAG_OPEN, Template.TAG_CLOSE -> {
                        val end = line.indexOf(Template.TAG_END, i + 1)
                        val t = if (end > i) line.substring(i + 1, end).toIntOrNull() else null
                        if (t != null) mark { if (ch == Template.TAG_OPEN) stack += t else stack.lastIndexOf(t).takeIf { it >= 0 }?.let { stack.removeAt(it) } }
                        i = if (end > i) end + 1 else i + 1
                        continue
                    }
                    Template.ACCENT_ON -> mark { stack += -1 }
                    Template.ACCENT_OFF -> mark { stack.lastIndexOf(-1).takeIf { it >= 0 }?.let { stack.removeAt(it) } }
                    else -> sb.append(ch)
                }
                i++
            }
            if (sb.length > from) rs += Run(from, sb.length, cur)
            lines += sb.toString()
            runs += rs
        }
        return Triple(lines, runs, looks)
    }

    fun paintFor(c: Context, s: ElementStyle, density: Float): Paint {
        val r = Fonts.resolve(c, s)
        val info = r.info
        val p = Paint(Paint.ANTI_ALIAS_FLAG or Paint.SUBPIXEL_TEXT_FLAG or Paint.LINEAR_TEXT_FLAG)
        p.typeface = Fonts.typeface(c, s, r)
        p.textSize = (s.size * density).coerceIn(1f, 40000f)
        p.letterSpacing = s.letterSpacing
        // Unhinted outlines scale exactly, so text shrunk to fit lands where it was measured.
        p.hinting = Paint.HINTING_OFF
        p.textSkewX = -s.slant
        p.isFakeBoldText = s.fakeBold
        val vs = Formats.variations(Fonts.axisValues(s, info))
        if (vs.isNotEmpty()) runCatching { p.setFontVariationSettings(vs) }
        return p
    }

    /**
     * The exact box the line's letters cover when drawn with drawText at (0, y). It draws the line
     * into a scratch mask and looks at the pixels, so letter spacing, synthetic bold or italic,
     * slant, fallback fonts and overhanging glyphs are all counted exactly as they're drawn.
     */
    fun inkOf(p: Paint, line: String, y: Float, runs: List<Run>? = null, looks: List<Look> = emptyList()): RectF {
        fun mask(x: Paint) = Paint(x).also { it.style = Paint.Style.FILL; it.shader = null; it.clearShadowLayer(); it.color = Color.BLACK }
        val q = mask(p)
        val masks = if (runs != null) looks.map { Look(it.s, mask(it.paint)) } else emptyList()
        val all = if (runs != null) masks.map { it.paint } else listOf(q)
        val ts = max(1f, all.maxOf { it.textSize })
        val adv = max(0f, if (runs != null) runsWidth(line, runs, masks) else q.measureText(line))
        val fm = q.fontMetrics
        val big = all.maxBy { it.textSize }.fontMetrics
        fm.top = min(fm.top, big.top); fm.ascent = min(fm.ascent, big.ascent); fm.bottom = max(fm.bottom, big.bottom); fm.descent = max(fm.descent, big.descent)
        var spare = ts * (1.5f + all.maxOf { abs(it.textSkewX) } * 2f + all.maxOf { abs(it.letterSpacing) } * 2f)
        repeat(3) {
            val left = -spare
            val top = min(fm.top, fm.ascent) - spare
            val wF = adv + 2 * spare
            val hF = max(fm.bottom, fm.descent) + spare - top
            val k = min(1f, sqrt(1_500_000f / max(1f, wF * hF)))
            val bw = ceil(wF * k).toInt().coerceIn(1, 8192)
            val bh = ceil(hF * k).toInt().coerceIn(1, 8192)
            val bmp = try {
                Bitmap.createBitmap(bw, bh, Bitmap.Config.ALPHA_8)
            } catch (e: Throwable) {
                return pathInk(p, line, y)
            }
            val cv = Canvas(bmp)
            cv.scale(k, k)
            cv.translate(-left, -top)
            if (runs != null) masks.indices.forEach { k -> drawRuns(cv, line, runs, masks, 0f, 0f, k, masks[k].paint) } else cv.drawText(line, 0f, 0f, q)
            val stride = bmp.rowBytes
            val buf = ByteBuffer.allocate(stride * bh)
            bmp.copyPixelsToBuffer(buf)
            bmp.recycle()
            val a = buf.array()
            var minX = Int.MAX_VALUE; var maxX = -1; var minY = Int.MAX_VALUE; var maxY = -1
            for (row in 0 until bh) {
                val o = row * stride
                var first = -1
                for (col in 0 until bw) if (a[o + col].toInt() != 0) { first = col; break }
                if (first < 0) continue
                var last = first
                for (col in bw - 1 downTo first) if (a[o + col].toInt() != 0) { last = col; break }
                if (row < minY) minY = row
                maxY = row
                if (first < minX) minX = first
                if (last > maxX) maxX = last
            }
            if (maxX < 0) return RectF(0f, y, 0f, y)
            val touches = minX == 0 || minY == 0 || maxX == bw - 1 || maxY == bh - 1
            if (!touches || it == 2) {
                // one scratch pixel of slack on every side, in drawing units
                val px = 1f / k
                return RectF(
                    minX / k + left - px, minY / k + top - px + y,
                    (maxX + 1) / k + left + px, (maxY + 1) / k + top + px + y,
                )
            }
            spare *= 3f
        }
        return pathInk(p, line, y)
    }

    private fun pathInk(p: Paint, line: String, y: Float): RectF {
        val path = Path()
        p.getTextPath(line, 0, line.length, 0f, y, path)
        val ink = RectF()
        path.computeBounds(ink, true)
        return ink
    }

    fun hasShadow(s: ElementStyle) =
        Color.alpha(s.shadowColor) > 0 && (s.shadowRadius > 0f || s.shadowDx != 0f || s.shadowDy != 0f)

    /** The section's text right now, or null when it's hidden. */
    fun textOf(s: ElementStyle, now: ZonedDateTime, snap: () -> DeviceSnapshot): String? =
        if (!s.visible) null else Tags.render(s, now, snap)?.takeIf { it.isNotEmpty() }

    fun measure(c: Context, original: ElementStyle, text: String?, density: Float): Block? {
        if (text.isNullOrEmpty()) return null
        val s = Fonts.usable(c, original)
        val p = paintFor(c, s, density)
        val raw = text.split('\n')
        // tags draw their pieces in their own looks; a text with only the old {accent} draws as before
        val tagged = raw.any { l -> l.any { it == Template.TAG_OPEN || it == Template.TAG_CLOSE } }
        val spans = if (tagged) emptyList() else raw.map { accentSpans(it) }
        val tr = if (tagged) tagRuns(c, original, Look(s, p), raw, density) else null
        val lines = tr?.first ?: raw.map { Template.plain(it) }
        val runs = tr?.second
        val looks = tr?.third ?: emptyList()
        val used = if (runs != null) runs.flatten().map { it.look }.distinct().map { looks[it].s } + s else listOf(s)
        fun width(i: Int) = if (runs != null) runsWidth(lines[i], runs[i], looks) else p.measureText(lines[i])
        val fm = p.fontMetrics
        val adv = p.fontSpacing * s.lineHeight
        val mode = s.box
        val cap = if (mode == BoxMode.FONT) capHeight(p, fm) else 0f
        val inks = lines.mapIndexed { i, line -> if (line.isNotBlank()) inkOf(p, line, i * adv, runs?.get(i), looks) else RectF() }
        val rects = lines.mapIndexed { i, line ->
            val y = i * adv
            val ink = inks[i]
            val hasInk = ink.width() > 0f || ink.height() > 0f
            when (mode) {
                BoxMode.LETTERS -> if (hasInk) ink else RectF(0f, y, 0f, y)
                // the font's own spacing: from the start of the first letter's advance to the end of
                // the last, and from cap height to the baseline, so the box doesn't move with the digits
                BoxMode.FONT -> RectF(0f, y - cap, width(i), y)
                BoxMode.LINE -> {
                    val r = RectF(0f, y + fm.ascent, width(i), y + fm.descent)
                    if (hasInk) {
                        r.left = min(r.left, ink.left); r.right = max(r.right, ink.right)
                        r.top = min(r.top, ink.top); r.bottom = max(r.bottom, ink.bottom)
                    }
                    r
                }
            }
        }
        val inkW = rects.maxOf { it.width() }
        val top = rects.minOf { it.top }
        val bottom = rects.maxOf { it.bottom }
        if (inkW <= 0f && bottom - top <= 0f) return null
        val xs = FloatArray(lines.size)
        val ys = FloatArray(lines.size)
        for (i in lines.indices) {
            val r = rects[i]
            val w = r.width()
            xs[i] = when (s.align) {
                Align.START -> -r.left
                Align.CENTER -> (inkW - w) / 2f - r.left
                Align.END -> inkW - w - r.left
            }
            ys[i] = i * adv - top
        }
        // outlines, fake bold and shadows reach past the letters: room for the widest of any look used
        val extra = used.maxOf { u ->
            (if (u.strokeWidth > 0f) u.strokeWidth * density / 2f else 0f) + (if (u.fakeBold) u.size * density / 20f else 0f)
        } + 2f
        var padL = extra; var padT = extra; var padR = extra; var padB = extra
        var shL = 0f; var shR = 0f; var shT = 0f; var shB = 0f
        for (u in used) if (hasShadow(u)) {
            val r = u.shadowRadius * density
            val dx = u.shadowDx * density
            val dy = u.shadowDy * density
            shL = max(shL, r - dx); shR = max(shR, r + dx)
            shT = max(shT, r - dy); shB = max(shB, r + dy)
        }
        padL += shL; padR += shR; padT += shT; padB += shB
        // A section background takes room in the layout, so the text sits inside its padding.
        val boxed = Color.alpha(s.boxColor) > 0
        val bx = if (boxed) max(0f, s.boxPadX) * density else 0f
        val by = if (boxed) max(0f, s.boxPadY) * density else 0f
        for (i in lines.indices) { xs[i] += bx; ys[i] += by }
        val w = inkW + 2 * bx
        val h = bottom - top + 2 * by
        // letters that reach past the box (only with the font's spacing) still get room at the
        // widget's edges, without moving their neighbors
        for (i in lines.indices) {
            val k = inks[i]
            if (k.width() <= 0f && k.height() <= 0f) continue
            val dy = ys[i] - i * adv
            padL = max(padL, extra - (k.left + xs[i]))
            padR = max(padR, extra + (k.right + xs[i] - w))
            padT = max(padT, extra - (k.top + dy))
            padB = max(padB, extra + (k.bottom + dy - h))
        }
        return Block(s, p, lines, xs, ys, w, h, padL, padT, padR, padB, density, bx, by, s.rotation, spans, looks, runs)
    }

    private fun alignIn(a: Align, outer: Float, inner: Float) = when (a) {
        Align.START -> 0f
        Align.CENTER -> (outer - inner) / 2f
        Align.END -> outer - inner
    }

    /** Where each block goes, before scaling. u is the box that everything, padding included, covers. */
    class Arranged(val order: List<Block>, val pos: List<PointF>, val u: RectF, val anchored: List<AnchorGroup> = emptyList())

    /**
     * A section pinned by its anchor, with anything drawn on top of it. `blocks` index into order;
     * their pos.x is relative to the group's left edge until the widget's size is known.
     */
    class AnchorGroup(val blocks: List<Int>, val w: Float, val anchor: Float, val align: Align, val padL: Float, val padR: Float)

    private fun frac(a: Align) = when (a) { Align.START -> 0f; Align.CENTER -> 0.5f; Align.END -> 1f }

    /** Reads the phone's values once, and only if a section uses a variable that needs them. */
    fun snapshotFor(c: Context): () -> DeviceSnapshot {
        var cached: DeviceSnapshot? = null
        return { cached ?: DeviceInfo.snapshot(c).also { cached = it } }
    }

    /**
     * Lays sections out in rows. A section either starts a new row, sits next to the previous one
     * in the same row, or sits on top of the previous one. Rows stack top to bottom; each row lines
     * up left, center or right by its first section's Line up setting, and sections in a row line
     * up top, middle or bottom by the widget's setting.
     */
    fun arrange(c: Context, style: WidgetStyle, now: ZonedDateTime, density: Float): Arranged? {
        val l = style.layout
        val snap = snapshotFor(c)
        val gap = l.gap * density
        // rows of groups; a group is one section plus any drawn on top of it
        val rows = ArrayList<ArrayList<ArrayList<Block>>>()
        for (s in style.sections) {
            val b = measure(c, s, textOf(s, now, snap), density) ?: continue
            when {
                rows.isEmpty() || s.placement == Placement.NEW_ROW -> rows += arrayListOf(arrayListOf(b))
                s.placement == Placement.NEXT_TO -> rows.last() += arrayListOf(b)
                // on top of the previous section but anchored: pinned on its own, in the same row
                s.anchor != null -> rows.last() += arrayListOf(b)
                else -> rows.last().last() += b
            }
        }
        if (rows.isEmpty()) return null
        val order = ArrayList<Block>()
        val pos = ArrayList<PointF>()
        class RowBox(val start: Int, val w: Float, val h: Float, val align: Align)
        val boxes = ArrayList<RowBox>()
        val anchoredIdx = ArrayList<Pair<Int, ArrayList<Int>>>()   // row index, block indices
        var y = 0f
        for ((ri, row) in rows.withIndex()) {
            if (ri > 0) y += (row.first().first().s.gapBefore?.times(density)) ?: gap
            val start = order.size
            val rowH = row.maxOf { g -> g.maxOf { it.lh } }
            var x = 0f
            var flowed = 0
            for (g in row) {
                val gw = g.maxOf { it.lw }
                val gh = g.maxOf { it.lh }
                val gy = alignIn(l.crossAlign, rowH, gh)
                // an anchored section keeps its row's height but takes no room in the row's flow
                val pinned = g.first().s.anchor != null
                if (!pinned && flowed > 0) x += (g.first().s.gapBefore?.times(density)) ?: gap
                val gx = if (pinned) 0f else x
                val idx = ArrayList<Int>()
                for (b in g) {
                    idx += order.size
                    order += b
                    pos += PointF(gx + alignIn(b.s.align, gw, b.lw), y + gy + alignIn(l.crossAlign, gh, b.lh))
                }
                if (pinned) anchoredIdx += ri to idx else { x += gw; flowed++ }
            }
            boxes += RowBox(start, x, rowH, row.first().first().s.align)
            y += rowH
        }
        val contentW = boxes.maxOf { it.w }
        val pinnedSet = anchoredIdx.flatMap { it.second }.toSet()
        for ((ri, r) in boxes.withIndex()) {
            val end = if (ri + 1 < boxes.size) boxes[ri + 1].start else order.size
            val dx = alignIn(r.align, contentW, r.w)
            for (k in r.start until end) if (k !in pinnedSet) pos[k].offset(dx, 0f)
        }
        // u: the flowing sections across, every section down
        var u: RectF? = null
        var top = Float.MAX_VALUE
        var bottom = -Float.MAX_VALUE
        order.forEachIndexed { i, b ->
            val p = pos[i]
            p.offset(b.s.offsetX * density, b.s.offsetY * density)
            val r = RectF(p.x - b.lpadL, p.y - b.lpadT, p.x + b.lw + b.lpadR, p.y + b.lh + b.lpadB)
            top = min(top, r.top); bottom = max(bottom, r.bottom)
            if (i !in pinnedSet) { if (u == null) u = RectF(r) else u!!.union(r) }
        }
        val box = u?.let { RectF(it.left, top, it.right, bottom) } ?: RectF(0f, top, 0f, bottom)
        val groups = anchoredIdx.map { (_, idx) ->
            val first = order[idx.first()]
            val gw = idx.maxOf { order[it].lw }
            AnchorGroup(
                idx, gw, first.s.anchor!!.coerceIn(0f, 100f), first.s.align,
                idx.maxOf { order[it].lpadL - pos[it].x }.coerceAtLeast(0f),
                idx.maxOf { pos[it].x + order[it].lw + order[it].lpadR - gw }.coerceAtLeast(0f),
            )
        }
        return Arranged(order, pos, box, groups)
    }

    /** Where the arranged content goes in a widget of w × h: final = (tx, ty) + scale × content. */
    class Placed(val a: Arranged, val scale: Float, val fit: Float, val tx: Float, val ty: Float)

    /**
     * Scales and places the content in the widget. An anchored section's Line up edge goes at its
     * percentage of the widget's width (inside the padding), whatever the other sections do.
     */
    fun place(a: Arranged, l: LayoutStyle, w: Int, h: Int, density: Float): Placed {
        val pad = l.padding * density + SAFE
        val aw = max(1f, w - 2 * pad)
        val ah = max(1f, h - 2 * pad)
        val u = a.u
        var fit = min(aw / max(1f, u.width()), ah / max(1f, u.height()))
        for (g in a.anchored) {
            val at = g.anchor / 100f * aw
            val left = frac(g.align) * g.w + g.padL
            val right = (1f - frac(g.align)) * g.w + g.padR
            if (left > 0f) fit = min(fit, max(at, 1f) / left)
            if (right > 0f) fit = min(fit, max(aw - at, 1f) / right)
        }
        val scale = when (l.scaleMode) {
            ScaleMode.FIXED -> 1f
            ScaleMode.SHRINK -> min(1f, fit)
            ScaleMode.FILL -> fit
        }
        val tx = pad + alignIn(l.hAlign, aw, u.width() * scale) - u.left * scale
        val ty = pad + alignIn(l.vAlign, ah, u.height() * scale) - u.top * scale
        for (g in a.anchored) {
            val edge = pad + g.anchor / 100f * aw
            val groupLeft = (edge - tx) / scale - frac(g.align) * g.w
            for (i in g.blocks) a.pos[i].offset(groupLeft, 0f)
        }
        return Placed(a, scale, fit, tx, ty)
    }

    /** False when "Keep my sizes" is on and the text is bigger than the widget, so it gets cut off. */
    fun fits(c: Context, style: WidgetStyle, now: ZonedDateTime, w: Int, h: Int, density: Float): Boolean {
        if (style.layout.scaleMode != ScaleMode.FIXED) return true
        val a = arrange(c, style, now, density) ?: return true
        return place(a, style.layout, w, h, density).fit >= 0.999f
    }

    /**
     * Draws the widget at w×h. With a crop, only the outW×outH part starting at (cropX, cropY) is
     * drawn, at full sharpness: the editor's zoomed-in preview.
     */
    fun render(c: Context, style: WidgetStyle, now: ZonedDateTime, w: Int, h: Int, density: Float,
               cropX: Int = 0, cropY: Int = 0, outW: Int = w, outH: Int = h): Bitmap {
        val bw = max(1, w)
        val bh = max(1, h)
        val bmp = Bitmap.createBitmap(max(1, outW), max(1, outH), Bitmap.Config.ARGB_8888)
        val cv = Canvas(bmp)
        cv.translate(-cropX.toFloat(), -cropY.toFloat())
        val l = style.layout
        if (Color.alpha(l.bgColor) > 0) {
            val bp = Paint(Paint.ANTI_ALIAS_FLAG)
            bp.color = l.bgColor
            val rr = l.bgRadius * density
            cv.drawRoundRect(0f, 0f, bw.toFloat(), bh.toFloat(), rr, rr, bp)
        }
        val a = arrange(c, style, now, density) ?: return bmp
        // two spare pixels on every side (SAFE), so antialiasing at the outermost letter is never cut
        val pl = place(a, l, bw, bh, density)
        cv.save()
        cv.translate(pl.tx, pl.ty)
        cv.scale(pl.scale, pl.scale)
        a.order.forEachIndexed { i, b -> drawBlock(cv, b, a.pos[i].x, a.pos[i].y) }
        cv.restore()
        return bmp
    }

    private fun gradient(s: ElementStyle, w: Float, h: Float, ox: Float, oy: Float): Shader {
        val a = Math.toRadians(s.gradientAngle.toDouble())
        val cs = cos(a).toFloat()
        val sn = sin(a).toFloat()
        val half = max(1f, (abs(w * cs) + abs(h * sn)) / 2f)
        val cx = ox + w / 2f
        val cy = oy + h / 2f
        return LinearGradient(cx - cs * half, cy - sn * half, cx + cs * half, cy + sn * half, s.color, s.color2, Shader.TileMode.CLAMP)
    }

    /** Accented ranges of a rendered line, in the line's text once the markers are taken out. */
    fun accentSpans(line: String): List<IntRange> {
        val out = ArrayList<IntRange>()
        var pos = 0
        var start = -1
        for (ch in line) {
            when (ch) {
                Template.ACCENT_ON -> if (start < 0) start = pos
                Template.ACCENT_OFF -> if (start >= 0) { if (pos > start) out += start until pos; start = -1 }
                else -> pos++
            }
        }
        if (start in 0 until pos) out += start until pos
        return out
    }

    /** Height of capitals above the baseline, from the font's own "H" (or most of its ascent). */
    private fun capHeight(p: Paint, fm: Paint.FontMetrics): Float {
        val r = android.graphics.Rect()
        val h = runCatching { if (p.hasGlyph("H")) { p.getTextBounds("H", 0, 1, r); -r.top.toFloat() } else 0f }.getOrDefault(0f)
        return if (h > 0f) h else -fm.ascent * 0.72f
    }

    /**
     * Draws each line as one text run, so spacing and kerning are the font's own; accented parts are
     * drawn within the same run with the accent's color and opacity.
     */
    private fun drawLines(cv: Canvas, b: Block, fill: Boolean = false) {
        val p = b.paint
        for (i in b.lines.indices) {
            val line = b.lines[i]
            val acc = b.spans.getOrNull(i).orEmpty()
            if (acc.isEmpty() || Build.VERSION.SDK_INT < 23) {
                cv.drawText(line, b.xs[i], b.ys[i], p)
                continue
            }
            val n = line.length
            val color = p.color
            val alpha = p.alpha
            val shader = p.shader
            var at = 0
            fun run(from: Int, to: Int, accent: Boolean) {
                if (to <= from) return
                if (accent) {
                    val ac = b.s.accentColor
                    if (fill && ac != null) { p.shader = null; p.color = ac }
                    p.alpha = (alpha * b.s.accentOpacity.coerceIn(0f, 1f) * (if (fill && ac != null) android.graphics.Color.alpha(ac) / 255f else 1f)).roundToInt()
                } else {
                    p.shader = shader; p.color = color; p.alpha = alpha
                }
                val x = b.xs[i] + p.getRunAdvance(line, 0, n, 0, n, false, from)
                cv.drawTextRun(line, from, to, 0, n, x, b.ys[i], false, p)
            }
            for (r in acc) {
                run(at, r.first, false)
                run(r.first, r.last + 1, true)
                at = r.last + 1
            }
            run(at, n, false)
            p.shader = shader; p.color = color; p.alpha = alpha
        }
    }

    private fun drawBlock(cv: Canvas, b: Block, x: Float, y: Float) {
        val s = b.s
        val p = b.paint
        val d = b.density
        cv.save()
        cv.translate(x, y)
        if (b.rot % 360f != 0f) {
            cv.translate(b.lw / 2f, b.lh / 2f)
            cv.rotate(b.rot)
            cv.translate(-b.inkW / 2f, -b.inkH / 2f)
        }
        if (Color.alpha(s.boxColor) > 0) {
            val bp = Paint(Paint.ANTI_ALIAS_FLAG)
            bp.color = s.boxColor
            val r = max(0f, s.boxRadius) * d
            cv.drawRoundRect(0f, 0f, b.inkW, b.inkH, r, r, bp)
        }
        val runs = b.runs
        if (runs != null) {
            // tagged text: each look draws its own pieces, with its own opacity, outline, shadow and fill
            for (k in b.looks.indices) {
                if (runs.none { line -> line.any { it.look == k } }) continue
                passes(cv, b, b.looks[k].s, b.looks[k].paint) { q, _ ->
                    for (i in b.lines.indices) drawRuns(cv, b.lines[i], runs[i], b.looks, b.xs[i], b.ys[i], k, q)
                }
            }
        } else {
            passes(cv, b, s, p) { _, fill -> drawLines(cv, b, fill) }
        }
        cv.restore()
    }

    /** Draws one look's text: shadow, then outline, then fill, inside a layer when it's see-through. */
    private fun passes(cv: Canvas, b: Block, s: ElementStyle, p: Paint, draw: (Paint, Boolean) -> Unit) {
        val d = b.density
        val layered = s.opacity < 0.999f
        if (layered) {
            cv.saveLayerAlpha(-b.padL, -b.padT, b.inkW + b.padR, b.inkH + b.padB, (s.opacity.coerceIn(0f, 1f) * 255).roundToInt())
        }
        val stroke = s.strokeWidth > 0f
        val shader = if (s.fillMode == FillMode.GRADIENT) gradient(s, b.inkW - 2 * b.boxX, b.inkH - 2 * b.boxY, b.boxX, b.boxY) else null
        fun setFill() {
            p.style = Paint.Style.FILL
            if (shader != null) { p.color = Color.BLACK; p.shader = shader } else { p.shader = null; p.color = s.color }
        }
        fun setStroke() {
            p.style = Paint.Style.STROKE
            p.strokeWidth = s.strokeWidth * d
            p.strokeJoin = Paint.Join.ROUND
            p.strokeCap = Paint.Cap.ROUND
            p.shader = null
            p.color = s.strokeColor
        }
        // shadow first, from the outermost shape, so it sits under the outline and the fill
        if (hasShadow(s) && (stroke || s.fillEnabled)) {
            if (stroke) {
                setStroke()
                if (s.fillEnabled) p.style = Paint.Style.FILL_AND_STROKE
            } else {
                setFill()
            }
            p.setShadowLayer(max(0.01f, s.shadowRadius * d), s.shadowDx * d, s.shadowDy * d, s.shadowColor)
            draw(p, false)
            p.clearShadowLayer()
        }
        if (stroke) { setStroke(); draw(p, false) }
        if (s.fillEnabled) { setFill(); draw(p, true) }
        if (layered) cv.restore()
    }

    /** What a screen reader says for the widget. */
    fun description(c: Context, style: WidgetStyle, now: ZonedDateTime): String {
        val snap = snapshotFor(c)
        return style.sections.mapNotNull { s ->
            if (!s.visible) null else Tags.render(s, now, snap, TextCase.AS_IS)?.let { Template.plain(it) }?.replace('\n', ' ')
        }.joinToString(", ")
    }
}
