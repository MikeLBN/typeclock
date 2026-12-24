package app.typeclock

import android.graphics.Color
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.time.ZoneId
import java.time.ZonedDateTime
import kotlin.math.abs

/**
 * Hours and minutes as two sections next to each other, as on Mike's widget. The visible gap is
 * from the right edge of the last hour digit's ink to the left edge of the first minute digit's.
 * Written into one string, the font itself would put them `natural` apart.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34])
class SpacingTest {
    private val c get() = RuntimeEnvironment.getApplication()
    private val zone = ZoneId.of("Europe/Warsaw")
    private val times = listOf(20 to 17, 11 to 27, 14 to 12, 11 to 11, 20 to 0)

    private fun fonts(): List<String> {
        val list = mutableListOf("sys:sans-serif-light", "sys:serif", "sys:monospace")
        val dv = File("/usr/share/fonts/truetype/dejavu/DejaVuSans-ExtraLight.ttf").takeIf { it.isFile }
            ?: File("/usr/share/fonts/truetype/dejavu/DejaVuSans.ttf").takeIf { it.isFile }
        if (dv != null) { dv.copyTo(File(Fonts.dir(c), dv.name), overwrite = true); list += "file:" + dv.name }
        return list
    }

    private class Gap(val visible: Float, val natural: Float)

    private fun gap(font: String, mode: BoxMode?, gapDp: Float, h: Int, m: Int): Gap {
        val hours = ClockSection.copy(text = "{time:HH}", font = font, weight = 200, boxMode = mode)
        val minutes = hours.copy(text = "{time:mm}", placement = Placement.NEXT_TO, gapBefore = gapDp, color = 0x99FFFFFF.toInt())
        val st = WidgetStyle(sections = listOf(hours, minutes), layout = LayoutStyle(padding = 0f), v = 2)
        val t = ZonedDateTime.of(2026, 12, 24, h, m, 0, 0, zone)
        val a = Renderer.arrange(c, st, t, 2f)!!
        val b1 = a.order[0]; val b2 = a.order[1]
        val ink1 = Renderer.inkOf(b1.paint, b1.lines[0], 0f)
        val ink2 = Renderer.inkOf(b2.paint, b2.lines[0], 0f)
        val visible = (a.pos[1].x + b2.xs[0] + ink2.left) - (a.pos[0].x + b1.xs[0] + ink1.right)
        val natural = b1.paint.measureText(b1.lines[0]) + ink2.left - ink1.right
        return Gap(visible, natural)
    }

    @Test
    fun sectionsNextToEachOtherKeepTheFontsSpacing() {
        val report = StringBuilder("\nVisible gap between hours and minutes, in px at 2x (gap setting 4 dp = 8 px):\n")
        for (font in fonts()) {
            for (mode in listOf(BoxMode.LETTERS, BoxMode.FONT)) {
                val row = times.map { (h, m) -> gap(font, mode, 4f, h, m) }
                report.append(String.format("%-34s %-8s ", font, mode))
                row.forEachIndexed { i, g ->
                    val (h, m) = times[i]
                    report.append(String.format("%02d:%02d %6.1f (font %5.1f)  ", h, m, g.visible, g.natural))
                }
                report.append('\n')
                if (mode == BoxMode.LETTERS) {
                    // hugging the letters: always exactly the gap setting, whatever the font would do
                    row.forEach { assertEquals(8f, it.visible, 0.6f) }
                } else {
                    // the font's spacing: the gap the font itself puts between the digits, plus the setting
                    row.forEach { assertEquals(it.natural + 8f, it.visible, 0.6f) }
                }
            }
        }
        println(report)
    }

    @Test
    fun oldSectionsKeepTheirLayout() {
        // no saved box mode: Trim to the letters on means letters, off means the full line
        assertEquals(BoxMode.LETTERS, ClockSection.box)
        assertEquals(BoxMode.LINE, ClockSection.copy(tightBounds = false).box)
        val t = ZonedDateTime.of(2026, 12, 24, 11, 27, 0, 0, zone)
        val a = ClockSection.copy(text = "{time:HH:mm}")
        val b1 = Renderer.measure(c, a, Renderer.textOf(a, t) { DeviceSnapshot() }, 2f)!!
        val b2 = Renderer.measure(c, a.copy(boxMode = BoxMode.LETTERS), Renderer.textOf(a, t) { DeviceSnapshot() }, 2f)!!
        assertEquals(b1.inkW, b2.inkW, 0.001f)
        assertEquals(b1.inkH, b2.inkH, 0.001f)
    }

    @Test
    fun accentedMinutesAreOneRunAndLighter() {
        val t = ZonedDateTime.of(2026, 12, 24, 20, 17, 0, 0, zone)
        val plain = ClockSection.copy(text = "{time:HH:mm}", color = Color.WHITE)
        val acc = plain.copy(text = "{time:HH}:{accent}{time:mm}{/accent}", accentOpacity = 0.4f)
        val snap = { DeviceSnapshot() }
        assertEquals("20:17", Template.plain(Renderer.textOf(acc, t, snap)!!))
        val bp = Renderer.measure(c, plain, Renderer.textOf(plain, t, snap), 2f)!!
        val ba = Renderer.measure(c, acc, Renderer.textOf(acc, t, snap), 2f)!!
        assertEquals(bp.inkW, ba.inkW, 0.001f)   // same width: same single run of text
        assertEquals(listOf(3 until 5), ba.spans[0])
        val w = 600; val h = 260
        val img = Renderer.render(c, WidgetStyle(sections = listOf(acc), layout = LayoutStyle(padding = 0f), v = 2), t, w, h, 2f)
        fun maxAlpha(x0: Int, x1: Int): Int {
            var mx = 0
            for (y in 0 until h) for (x in x0 until x1) mx = maxOf(mx, Color.alpha(img.getPixel(x, y)))
            return mx
        }
        val left = maxAlpha(0, w / 3)
        val right = maxAlpha(w * 2 / 3, w)
        assertTrue("hours $left, minutes $right", left > 240 && right in 80..120)
    }

    /** Final x of the hours' right ink edge and the minutes' left one, in widget pixels. */
    private fun anchoredEdges(font: String, mode: BoxMode, h: Int, m: Int): Pair<Float, Float> {
        val hours = ClockSection.copy(text = "{time:HH}", font = font, weight = 200, boxMode = mode, align = Align.END, anchor = 50f)
        val minutes = hours.copy(text = "{time:mm}", placement = Placement.NEXT_TO, align = Align.START, offsetX = 4f, color = 0x99FFFFFF.toInt())
        val date = DateSection.copy(boxMode = mode)
        val st = WidgetStyle(sections = listOf(hours, minutes, date), layout = LayoutStyle(padding = 0f), v = 2)
        val t = ZonedDateTime.of(2026, 12, 24, h, m, 0, 0, zone)
        val a = Renderer.arrange(c, st, t, 2f)!!
        val pl = Renderer.place(a, st.layout, 600, 260, 2f)
        fun fx(i: Int, inkX: Float) = pl.tx + pl.scale * (a.pos[i].x + a.order[i].xs[0] + inkX)
        val r = fx(0, Renderer.inkOf(a.order[0].paint, a.order[0].lines[0], 0f).right)
        val l = fx(1, Renderer.inkOf(a.order[1].paint, a.order[1].lines[0], 0f).left)
        return r to l
    }

    @Test
    fun anchoredHoursAndMinutesMeetAtTheSamePoint() {
        val report = StringBuilder("\nAnchored at 50% (hours Line up Right, minutes Left, minutes nudged 4 dp), widget 600 px wide:\n")
        for (font in fonts()) {
            for (mode in listOf(BoxMode.LETTERS, BoxMode.FONT)) {
                val e = times.map { (h, m) -> anchoredEdges(font, mode, h, m) }
                report.append(String.format("%-34s %-8s ", font, mode))
                e.forEachIndexed { i, (r, l) ->
                    val (h, m) = times[i]
                    report.append(String.format("%02d:%02d hours end %6.1f, gap %5.1f  ", h, m, r, l - r))
                }
                report.append('\n')
                if (mode == BoxMode.LETTERS) {
                    val gaps = e.map { it.second - it.first }
                    assertTrue("$font gaps $gaps", gaps.max() - gaps.min() < 0.6f)
                    val ends = e.map { it.first }
                    assertTrue("$font ends $ends", ends.max() - ends.min() < 0.6f)
                    assertEquals(300f, ends.first(), 2.5f)
                }
            }
        }
        println(report)
    }
}

