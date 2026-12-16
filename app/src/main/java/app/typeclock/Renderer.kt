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
import java.time.ZonedDateTime
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * Draws a widget into a bitmap. Home screen widgets can't use custom font files in text,
 * so the clock and date are drawn here with full Paint control and shown as an image.
 */
object Renderer {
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
    )

    fun paintFor(c: Context, s: ElementStyle, density: Float): Paint {
        val info = Fonts.info(c, s.font, s.ttcIndex)
        val p = Paint(Paint.ANTI_ALIAS_FLAG or Paint.SUBPIXEL_TEXT_FLAG or Paint.LINEAR_TEXT_FLAG)
        p.typeface = Fonts.typeface(c, s, info)
        p.textSize = (s.size * density).coerceIn(1f, 5000f)
        p.letterSpacing = s.letterSpacing
        p.textScaleX = s.scaleX.coerceIn(0.05f, 10f)
        p.textSkewX = -s.slant
        p.isFakeBoldText = s.fakeBold
        val vs = Formats.variations(Fonts.axisValues(s, info))
        if (vs.isNotEmpty()) runCatching { p.setFontVariationSettings(vs) }
        val fs = Formats.features(s.features, s.extraFeatures)
        if (fs.isNotEmpty()) runCatching { p.fontFeatureSettings = fs }
        return p
    }

    fun hasShadow(s: ElementStyle) =
        Color.alpha(s.shadowColor) > 0 && (s.shadowRadius > 0f || s.shadowDx != 0f || s.shadowDy != 0f)

    fun measure(c: Context, s: ElementStyle, now: ZonedDateTime, density: Float): Block? {
        if (!s.visible) return null
        val text = Formats.format(s.format, s.locale, s.textCase, now)
        if (text.isEmpty()) return null
        val p = paintFor(c, s, density)
        val lines = text.split('\n')
        val fm = p.fontMetrics
        val adv = p.fontSpacing * s.lineHeight
        val path = Path()
        val rects = lines.mapIndexed { i, line ->
            val y = i * adv
            val ink = RectF()
            if (line.isNotBlank()) {
                path.reset()
                p.getTextPath(line, 0, line.length, 0f, y, path)
                path.computeBounds(ink, true)
            }
            val hasInk = ink.width() > 0f || ink.height() > 0f
            if (s.tightBounds) {
                if (hasInk) ink else RectF(0f, y, 0f, y)
            } else {
                val r = RectF(0f, y + fm.ascent, p.measureText(line), y + fm.descent)
                if (hasInk) {
                    r.left = min(r.left, ink.left); r.right = max(r.right, ink.right)
                    r.top = min(r.top, ink.top); r.bottom = max(r.bottom, ink.bottom)
                }
                r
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
        val sw = if (s.strokeWidth > 0f) s.strokeWidth * density / 2f else 0f
        val extra = sw + (if (s.fakeBold) p.textSize / 20f else 0f) + 2f
        var padL = extra; var padT = extra; var padR = extra; var padB = extra
        if (hasShadow(s)) {
            val r = s.shadowRadius * density
            val dx = s.shadowDx * density
            val dy = s.shadowDy * density
            padL += max(0f, r - dx); padR += max(0f, r + dx)
            padT += max(0f, r - dy); padB += max(0f, r + dy)
        }
        return Block(s, p, lines, xs, ys, inkW, bottom - top, padL, padT, padR, padB, density)
    }

    private fun alignIn(a: Align, outer: Float, inner: Float) = when (a) {
        Align.START -> 0f
        Align.CENTER -> (outer - inner) / 2f
        Align.END -> outer - inner
    }

    fun render(c: Context, style: WidgetStyle, now: ZonedDateTime, w: Int, h: Int, density: Float): Bitmap {
        val bw = max(1, w)
        val bh = max(1, h)
        val bmp = Bitmap.createBitmap(bw, bh, Bitmap.Config.ARGB_8888)
        val cv = Canvas(bmp)
        val l = style.layout
        if (Color.alpha(l.bgColor) > 0) {
            val bp = Paint(Paint.ANTI_ALIAS_FLAG)
            bp.color = l.bgColor
            val rr = l.bgRadius * density
            cv.drawRoundRect(0f, 0f, bw.toFloat(), bh.toFloat(), rr, rr, bp)
        }
        val clock = measure(c, style.clock, now, density)
        val date = measure(c, style.date, now, density)
        val order = when (l.stack) {
            Stack.DATE_ABOVE, Stack.DATE_LEFT -> listOfNotNull(date, clock)
            else -> listOfNotNull(clock, date)
        }
        if (order.isEmpty()) return bmp

        val gap = l.gap * density
        val pos = ArrayList<PointF>()
        when (l.stack) {
            Stack.CLOCK_ABOVE, Stack.DATE_ABOVE -> {
                val cw = order.maxOf { it.inkW }
                var y = 0f
                for (b in order) {
                    pos += PointF(alignIn(b.s.align, cw, b.inkW), y)
                    y += b.inkH + gap
                }
            }
            Stack.CLOCK_LEFT, Stack.DATE_LEFT -> {
                val ch = order.maxOf { it.inkH }
                var x = 0f
                for (b in order) {
                    pos += PointF(x, alignIn(l.crossAlign, ch, b.inkH))
                    x += b.inkW + gap
                }
            }
            Stack.OVERLAP -> {
                val cw = order.maxOf { it.inkW }
                val ch = order.maxOf { it.inkH }
                for (b in order) pos += PointF(alignIn(b.s.align, cw, b.inkW), alignIn(l.crossAlign, ch, b.inkH))
            }
        }
        val u = RectF()
        order.forEachIndexed { i, b ->
            val p = pos[i]
            p.offset(b.s.offsetX * density, b.s.offsetY * density)
            val r = RectF(p.x - b.padL, p.y - b.padT, p.x + b.inkW + b.padR, p.y + b.inkH + b.padB)
            if (i == 0) u.set(r) else u.union(r)
        }
        val pad = l.padding * density
        val aw = max(1f, bw - 2 * pad)
        val ah = max(1f, bh - 2 * pad)
        val fit = min(aw / max(1f, u.width()), ah / max(1f, u.height()))
        val scale = when (l.scaleMode) {
            ScaleMode.FIXED -> 1f
            ScaleMode.SHRINK -> min(1f, fit)
            ScaleMode.FILL -> fit
        }
        cv.save()
        cv.translate(pad + alignIn(l.hAlign, aw, u.width() * scale), pad + alignIn(l.vAlign, ah, u.height() * scale))
        cv.scale(scale, scale)
        cv.translate(-u.left, -u.top)
        order.forEachIndexed { i, b -> drawBlock(cv, b, pos[i].x, pos[i].y) }
        cv.restore()
        return bmp
    }

    private fun gradient(s: ElementStyle, w: Float, h: Float): Shader {
        val a = Math.toRadians(s.gradientAngle.toDouble())
        val cs = cos(a).toFloat()
        val sn = sin(a).toFloat()
        val half = max(1f, (abs(w * cs) + abs(h * sn)) / 2f)
        val cx = w / 2f
        val cy = h / 2f
        return LinearGradient(cx - cs * half, cy - sn * half, cx + cs * half, cy + sn * half, s.color, s.color2, Shader.TileMode.CLAMP)
    }

    private fun drawLines(cv: Canvas, b: Block) {
        for (i in b.lines.indices) cv.drawText(b.lines[i], b.xs[i], b.ys[i], b.paint)
    }

    private fun drawBlock(cv: Canvas, b: Block, x: Float, y: Float) {
        val s = b.s
        val p = b.paint
        val d = b.density
        cv.save()
        cv.translate(x, y)
        val layered = s.opacity < 0.999f
        if (layered) {
            cv.saveLayerAlpha(-b.padL, -b.padT, b.inkW + b.padR, b.inkH + b.padB, (s.opacity.coerceIn(0f, 1f) * 255).roundToInt())
        }
        val stroke = s.strokeWidth > 0f
        val shader = if (s.fillMode == FillMode.GRADIENT) gradient(s, b.inkW, b.inkH) else null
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
            drawLines(cv, b)
            p.clearShadowLayer()
        }
        if (stroke) { setStroke(); drawLines(cv, b) }
        if (s.fillEnabled) { setFill(); drawLines(cv, b) }
        if (layered) cv.restore()
        cv.restore()
    }

    /** What a screen reader says for the widget. */
    fun description(style: WidgetStyle, now: ZonedDateTime): String = listOf(style.clock, style.date)
        .filter { it.visible }
        .joinToString(", ") { Formats.format(it.format, it.locale, TextCase.AS_IS, now).replace('\n', ' ') }
}
