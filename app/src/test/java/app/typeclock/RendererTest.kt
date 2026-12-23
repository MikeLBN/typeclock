package app.typeclock

import android.graphics.Bitmap
import android.graphics.Color
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.time.ZoneId
import java.time.ZonedDateTime
import kotlin.math.abs

/**
 * Draws real widgets with Android's own text engine and checks that no letter reaches the
 * bitmap's edge. With padding 0 and "Shrink to fit", the measured box fills the bitmap exactly,
 * so any letter drawn outside what was measured would touch (and be cut at) an edge.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34])
class RendererTest {
    private val c get() = RuntimeEnvironment.getApplication()
    private val zone = ZoneId.of("Europe/Warsaw")
    private val times = listOf(
        ZonedDateTime.of(2026, 12, 16, 20, 48, 0, 0, zone),
        ZonedDateTime.of(2026, 12, 16, 11, 11, 0, 0, zone),
        ZonedDateTime.of(2026, 5, 3, 7, 7, 0, 0, zone),
    )

    private fun inkOnEdge(b: Bitmap): String? {
        fun ink(x: Int, y: Int) = Color.alpha(b.getPixel(x, y)) != 0
        for (y in 0 until b.height) {
            if (ink(0, y)) return "left edge at y=$y"
            if (ink(b.width - 1, y)) return "right edge at y=$y"
        }
        for (x in 0 until b.width) {
            if (ink(x, 0)) return "top edge at x=$x"
            if (ink(x, b.height - 1)) return "bottom edge at x=$x"
        }
        return null
    }

    private fun anyInk(b: Bitmap): Boolean {
        for (y in 0 until b.height) for (x in 0 until b.width) if (Color.alpha(b.getPixel(x, y)) != 0) return true
        return false
    }

    private val problems = ArrayList<String>()

    private fun check(name: String, style: WidgetStyle, w: Int = 600, h: Int = 260) {
        for (t in times) {
            val b = Renderer.render(c, style, t, w, h, 2f)
            if (!anyInk(b)) { problems += "$name at ${t.toLocalTime()} drew nothing"; continue }
            val edge = inkOnEdge(b) ?: continue
            val el = style.sections.first { it.visible }
            val blk = Renderer.measure(c, el, Renderer.textOf(el, t) { DeviceSnapshot() }, 2f)
            val detail = blk?.let { bl ->
                val line = bl.lines[0]
                val ink = Renderer.inkOf(bl.paint, line, 0f)
                val path = android.graphics.Path()
                bl.paint.getTextPath(line, 0, line.length, 0f, 0f, path)
                val pb = android.graphics.RectF()
                path.computeBounds(pb, true)
                val tb = android.graphics.Rect()
                bl.paint.getTextBounds(line, 0, line.length, tb)
                "'$line' raster=$ink path=$pb textBounds=$tb advance=${bl.paint.measureText(line)} inkW=${bl.inkW}"
            }
            problems += "$name at ${t.toLocalTime()}: ink on the $edge; $detail"
        }
    }

    private fun report() {
        assertTrue("${problems.size} problems:\n" + problems.joinToString("\n"), problems.isEmpty())
    }

    private val layout = LayoutStyle(padding = 0f, bgColor = 0, scaleMode = ScaleMode.SHRINK)

    private fun w(vararg s: ElementStyle) = WidgetStyle(sections = s.toList(), layout = layout, v = 2)

    @Test
    fun oldLayoutsDrawTheSameAfterTheUpgrade() {
        // positions of the clock and the date, as 1.0.6 placed them, for each old arrangement
        for (stack in Stack.values()) {
            val old = StyleJson.decode("""{"layout":{"stack":"$stack","padding":0,"gap":10}}""")!!
            val a = Renderer.arrange(c, old, times[0], 2f)!!
            val clock = a.order.indexOfFirst { it.s.name == "Clock" }
            val date = a.order.indexOfFirst { it.s.name == "Date" }
            val cp = a.pos[clock]; val dp = a.pos[date]
            val cb = a.order[clock]; val db = a.order[date]
            when (stack) {
                Stack.CLOCK_ABOVE -> assertTrue("$stack", dp.y >= cp.y + cb.inkH + 19.9f)
                Stack.DATE_ABOVE -> assertTrue("$stack", cp.y >= dp.y + db.inkH + 19.9f)
                Stack.CLOCK_LEFT -> assertTrue("$stack", dp.x >= cp.x + cb.inkW + 19.9f)
                Stack.DATE_LEFT -> assertTrue("$stack", cp.x >= dp.x + db.inkW + 19.9f)
                Stack.OVERLAP -> assertTrue(
                    "$stack",
                    abs((dp.x + db.inkW / 2) - (cp.x + cb.inkW / 2)) < 1f && abs((dp.y + db.inkH / 2) - (cp.y + cb.inkH / 2)) < 1f,
                )
            }
        }
    }

    @Test
    fun wideLetterSpacingIsNeverCutOff() {
        for (ls in listOf(0f, 0.3f, 0.6f, 1f, -0.2f)) {
            for (font in listOf("sys:sans-serif", "sys:serif", "sys:monospace")) {
                check(
                    "clock $font spacing $ls",
                    w(ClockSection.copy(letterSpacing = ls, font = font)),
                )
                check(
                    "date $font spacing $ls",
                    w(DateSection.copy(letterSpacing = ls, font = font, size = 28f)),
                )
            }
        }
        report()
    }

    @Test
    fun slantBoldOutlineAndShadowAreNeverCutOff() {
        val clock = ClockSection.copy(
            letterSpacing = 0.8f, slant = 0.6f, italic = true, weight = 900, fakeBold = true,
            strokeWidth = 4f, strokeColor = Color.RED, shadowColor = Color.BLACK, shadowRadius = 6f, shadowDx = 5f, shadowDy = -4f,
        )
        check("styled clock", w(clock, DateSection.copy(letterSpacing = 0.8f, slant = -0.6f)))
        check(
            "side by side",
            w(clock, DateSection.copy(letterSpacing = 1f, placement = Placement.NEXT_TO)),
            w = 900, h = 200,
        )
        check("two lines", w(clock.copy(text = "{time:HH}\\n{time:mm}", align = Align.END)))
        check(
            "many sections",
            w(
                clock, DateSection.copy(placement = Placement.NEXT_TO, letterSpacing = 0.5f),
                DateSection.copy(text = "Battery {battery}% {network}", align = Align.START),
                DateSection.copy(text = "{uptime}", placement = Placement.NEXT_TO, slant = 0.5f),
                ClockSection.copy(text = "{time:ss}", size = 30f, placement = Placement.ON_TOP, align = Align.END),
            ),
        )
        report()
    }

    @Test
    fun keepMySizesReportsWhenItDoesNotFit() {
        val big = WidgetStyle(sections = listOf(ClockSection.copy(letterSpacing = 1f), DateSection), layout = layout.copy(scaleMode = ScaleMode.FIXED), v = 2)
        assertFalse(Renderer.fits(c, big, times[0], 300, 120, 2f))
        assertTrue(Renderer.fits(c, big, times[0], 4000, 1200, 2f))
        assertTrue(Renderer.fits(c, big.copy(layout = layout), times[0], 300, 120, 2f))
    }

    @Test
    fun ownGapsAndBackgrounds() {
        val a = DateSection.copy(name = "a", text = "Top")
        val b = DateSection.copy(name = "b", text = "Same", gapBefore = 30f)
        val c2 = DateSection.copy(name = "c", text = "Same", placement = Placement.NEXT_TO, gapBefore = 15f)
        val st = w(a, b, c2)
        val r = Renderer.arrange(c, st, times[0], 2f)!!
        val pa = r.pos[0]; val pb = r.pos[1]; val pc = r.pos[2]
        val rowH = r.order[0].inkH
        assertTrue("row gap", abs(pb.y - (pa.y + rowH + 60f)) < 0.5f)
        assertTrue("side gap", abs(pc.x - (pb.x + r.order[1].inkW + 30f)) < 0.5f)

        val plain = Renderer.measure(c, a, "Top", 2f)!!
        val boxed = Renderer.measure(c, a.copy(boxColor = Color.BLUE, boxPadX = 10f, boxPadY = 4f), "Top", 2f)!!
        assertTrue(abs(boxed.inkW - plain.inkW - 40f) < 0.01f)
        assertTrue(abs(boxed.inkH - plain.inkH - 16f) < 0.01f)
        check("boxed", w(ClockSection.copy(boxColor = Color.BLUE, boxRadius = 20f), DateSection.copy(boxColor = Color.RED)))
        report()
    }

    @Test
    fun rotatedSectionsAreNeverCutOff() {
        for (a in listOf(30f, 90f, -90f, 180f, -135f)) {
            check(
                "rotated $a",
                w(
                    ClockSection.copy(rotation = a, letterSpacing = 0.3f),
                    DateSection.copy(rotation = -a, placement = Placement.NEXT_TO, boxColor = Color.BLUE, shadowColor = Color.BLACK, shadowRadius = 4f, shadowDx = 6f),
                    DateSection.copy(text = "{battery}% {network}", rotation = a / 2),
                ),
            )
        }
        report()
        // a quarter turn swaps width and height in the layout
        val b = Renderer.measure(c, ClockSection.copy(rotation = 90f), "20:48", 2f)!!
        assertTrue(abs(b.lw - b.inkH) < 0.01f && abs(b.lh - b.inkW) < 0.01f)
    }
}

