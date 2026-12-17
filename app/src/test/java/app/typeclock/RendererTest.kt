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
            val el = if (style.clock.visible) style.clock else style.date
            val blk = Renderer.measure(c, el, t, 2f)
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

    @Test
    fun wideLetterSpacingIsNeverCutOff() {
        for (ls in listOf(0f, 0.3f, 0.6f, 1f, -0.2f)) {
            for (font in listOf("sys:sans-serif", "sys:serif", "sys:monospace")) {
                check(
                    "clock $font spacing $ls",
                    WidgetStyle(clock = DefaultClock.copy(letterSpacing = ls, font = font), date = DefaultDate.copy(visible = false), layout = layout),
                )
                check(
                    "date $font spacing $ls",
                    WidgetStyle(clock = DefaultClock.copy(visible = false), date = DefaultDate.copy(letterSpacing = ls, font = font, size = 28f), layout = layout),
                )
            }
        }
        report()
    }

    @Test
    fun slantBoldOutlineAndShadowAreNeverCutOff() {
        val clock = DefaultClock.copy(
            letterSpacing = 0.8f, slant = 0.6f, italic = true, weight = 900, fakeBold = true,
            strokeWidth = 4f, strokeColor = Color.RED, shadowColor = Color.BLACK, shadowRadius = 6f, shadowDx = 5f, shadowDy = -4f,
        )
        check("styled clock", WidgetStyle(clock = clock, date = DefaultDate.copy(letterSpacing = 0.8f, slant = -0.6f), layout = layout))
        check(
            "side by side",
            WidgetStyle(clock = clock, date = DefaultDate.copy(letterSpacing = 1f), layout = layout.copy(stack = Stack.CLOCK_LEFT)),
            w = 900, h = 200,
        )
        check("two lines", WidgetStyle(clock = clock.copy(format = "HH\\nmm", align = Align.END), date = DefaultDate.copy(visible = false), layout = layout))
        report()
    }

    @Test
    fun keepMySizesReportsWhenItDoesNotFit() {
        val big = WidgetStyle(clock = DefaultClock.copy(letterSpacing = 1f), date = DefaultDate, layout = layout.copy(scaleMode = ScaleMode.FIXED))
        assertFalse(Renderer.fits(c, big, times[0], 300, 120, 2f))
        assertTrue(Renderer.fits(c, big, times[0], 4000, 1200, 2f))
        assertTrue(Renderer.fits(c, big.copy(layout = layout), times[0], 300, 120, 2f))
    }
}
