package app.typeclock

import android.graphics.Bitmap
import android.graphics.Color
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.ByteArrayOutputStream
import java.io.File
import java.time.ZoneId
import java.time.ZonedDateTime
import java.util.zip.ZipInputStream

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34])
class StandardLayoutsTest {
    private val c get() = RuntimeEnvironment.getApplication()
    private val zone = ZoneId.of("Europe/Warsaw")
    private val out = File("build/test-renders").also { it.mkdirs() }

    private fun script() = StandardLayouts.all.first { it.first == "Script weekday" }.second

    private fun save(b: Bitmap, name: String) {
        // on a dark backdrop, like a home screen, so light text shows
        val bg = Bitmap.createBitmap(b.width, b.height, Bitmap.Config.ARGB_8888)
        val cv = android.graphics.Canvas(bg)
        cv.drawColor(0xFF1B2430.toInt())
        cv.drawBitmap(b, 0f, 0f, null)
        File(out, "$name.png").outputStream().use { bg.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    private fun check(label: String) {
        val st = script()
        val ends = ArrayList<Float>()
        for ((h, m) in listOf(20 to 17, 11 to 27)) {
            val t = ZonedDateTime.of(2026, 12, 24, h, m, 0, 0, zone)
            val img = Renderer.render(c, st, t, 900, 560, 2.5f)
            save(img, "script-weekday-$label-%02d%02d".format(h, m))
            var ink = 0
            for (y in 0 until img.height step 4) for (x in 0 until img.width step 4) if (Color.alpha(img.getPixel(x, y)) > 0) ink++
            assertTrue("$label $h:$m drew nothing", ink > 100)
            val a = Renderer.arrange(c, st, t, 2.5f)!!
            val pl = Renderer.place(a, st.layout, 900, 560, 2.5f)
            val hi = a.order.indexOfFirst { it.s.name == "Hours" }
            val b = a.order[hi]
            ends += pl.tx + pl.scale * (a.pos[hi].x + b.xs[0] + Renderer.inkOf(b.paint, b.lines[0], 0f).right)
        }
        // the hours end at the widget's middle (the anchor) at both times
        ends.forEach { assertEquals("$label hours end", 450f, it, 2.5f) }
    }

    @Test
    fun scriptWeekdayWithoutItsFonts() {
        listOf("la Compagnie des Ombres.ttf", "blinkmacsystemfont-ultralight.ttf", "blinkmacsystemfont-light.ttf")
            .forEach { File(Fonts.dir(c), it).delete() }
        val st = script()
        assertTrue(st.sections.all { Fonts.missing(c, it.font) })
        assertEquals("sys:cursive", Fonts.usable(c, st.sections[0]).font)
        assertEquals("sys:sans-serif-thin", Fonts.usable(c, st.sections[1]).font)
        assertEquals("sys:sans-serif-light", Fonts.usable(c, st.sections[3]).font)
        check("fallback-fonts")
    }

    @Test
    fun scriptWeekdayWithFontsOfTheSameNames() {
        // stand-ins under the layout's file names (the real fonts aren't in the repo)
        val thin = File("/usr/share/fonts/truetype/dejavu/DejaVuSans-ExtraLight.ttf")
        val sans = File("/usr/share/fonts/truetype/dejavu/DejaVuSans.ttf")
        val serif = File("/usr/share/fonts/truetype/dejavu/DejaVuSerif.ttf")
        if (!thin.isFile || !sans.isFile || !serif.isFile) return
        serif.copyTo(File(Fonts.dir(c), "la Compagnie des Ombres.ttf"), overwrite = true)
        thin.copyTo(File(Fonts.dir(c), "blinkmacsystemfont-ultralight.ttf"), overwrite = true)
        sans.copyTo(File(Fonts.dir(c), "blinkmacsystemfont-light.ttf"), overwrite = true)
        val st = script()
        assertTrue(st.sections.none { Fonts.missing(c, it.font) })
        assertEquals(st.sections[1], Fonts.usable(c, st.sections[1]))
        check("named-fonts")
    }

    @Test
    fun exportWithoutFontsKeepsFallbacks() {
        val sans = File("/usr/share/fonts/truetype/dejavu/DejaVuSans-ExtraLight.ttf")
        if (!sans.isFile) return
        sans.copyTo(File(Fonts.dir(c), "Thin.ttf"), overwrite = true)
        val st = WidgetStyle(sections = listOf(ClockSection.copy(font = "file:Thin.ttf")), v = 2)
        val bytes = ByteArrayOutputStream().also { Layouts.exportTo(c, "No fonts", st, it, includeFonts = false) }.toByteArray()
        val entries = ArrayList<String>()
        ZipInputStream(bytes.inputStream()).use { z -> var e = z.nextEntry; while (e != null) { entries += e.name; e = z.nextEntry } }
        assertEquals(listOf("layout.json"), entries)
        File(Fonts.dir(c), "Thin.ttf").delete()
        val name = Layouts.importBytes(c, bytes, "x")
        val sec = Layouts.get(c, name)!!.sections[0]
        assertEquals("file:Thin.ttf", sec.font)
        assertNotNull(sec.fallbackFont)
        assertTrue(sec.fallbackFont!!.startsWith("sys:sans-serif"))
        // and with fonts (the default), the font travels along
        File(Fonts.dir(c), "Thin.ttf").let { sans.copyTo(it, overwrite = true) }
        val withFonts = ByteArrayOutputStream().also { Layouts.exportTo(c, "Fonts", st, it) }.toByteArray()
        val names = ArrayList<String>()
        ZipInputStream(withFonts.inputStream()).use { z -> var e = z.nextEntry; while (e != null) { names += e.name; e = z.nextEntry } }
        assertTrue("fonts/Thin.ttf" in names)
    }

    @Test
    fun standInFontsTakeTheWidthOfMikesFonts() {
        // his script font draws the weekdays 1.877 em wide on average (measured from the font file); the phone's
        // cursive font, scaled by the layout, should come out about as wide
        val weekday = script().sections.first { it.name == "Weekday" }
        val days = (21..27).map { ZonedDateTime.of(2026, 12, it, 12, 0, 0, 0, zone) }
        val dp = days.map { t -> Renderer.measure(c, weekday.copy(rotation = 0f, boxMode = BoxMode.FONT), Renderer.textOf(weekday, t) { DeviceSnapshot() }, 1f)!!.inkW }.average()
        assertEquals(1.877 * weekday.size, dp, 1.877 * weekday.size * 0.06)
    }
}
