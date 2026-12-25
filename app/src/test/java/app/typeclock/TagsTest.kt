package app.typeclock

import android.graphics.Bitmap
import android.graphics.Color
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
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
class TagsTest {
    private val c get() = RuntimeEnvironment.getApplication()
    private val zone = ZoneId.of("Europe/Warsaw")
    private val snap = { DeviceSnapshot() }
    private val out = File("build/test-renders").also { it.mkdirs() }
    private fun at(h: Int, m: Int) = ZonedDateTime.of(2026, 12, 24, h, m, 0, 0, zone)
    private fun set(vararg kv: Pair<String, Any>) = JsonObject(kv.associate { (k, v) ->
        k to when (v) { is Number -> JsonPrimitive(v); is Boolean -> JsonPrimitive(v); else -> JsonPrimitive(v.toString()) }
    })

    @Test
    fun tagsNestAndAnOpenTagRunsToTheEnd() {
        val s = ClockSection.copy(
            text = "{a}x{b}y{/b}z\nw",
            tags = listOf(TagStyle("a", set("weight" to 700)), TagStyle("b", set("size" to 30))),
        )
        val b = Renderer.measure(c, s, Renderer.textOf(s, at(20, 17), snap), 2f)!!
        assertEquals(listOf("xyz", "w"), b.lines)
        val r = b.runs!!
        val lx = r[0][0].look; val ly = r[0][1].look; val lz = r[0][2].look
        assertEquals(700, b.looks[lx].s.weight)
        assertEquals(700, b.looks[ly].s.weight)             // inner tag on top of the outer one
        assertEquals(30f, b.looks[ly].s.size, 0f)
        assertEquals(s.size, b.looks[lx].s.size, 0f)
        assertEquals(lx, lz)                                // back to the outer tag after {/b}
        assertEquals(700, b.looks[r[1][0].look].s.weight)  // never closed: runs to the end
    }

    @Test
    fun eachTagCanHaveItsOwnLetterCase() {
        val s = DateSection.copy(text = "Ab {t}Cd{/t} Ef", textCase = TextCase.UPPER, tags = listOf(TagStyle("t", set("textCase" to "LOWER"))))
        assertEquals("AB cd EF", Template.plain(Renderer.textOf(s, at(1, 1), snap)!!))
        val title = s.copy(text = "ab{t}cd ef{/t}", textCase = TextCase.AS_IS, tags = listOf(TagStyle("t", set("textCase" to "TITLE"))))
        assertEquals("abcd Ef", Template.plain(Renderer.textOf(title, at(1, 1), snap)!!))
    }

    @Test
    fun aTagThatChangesNothingDrawsLikePlainText() {
        val plain = ClockSection.copy(text = "{time:HH:mm}", weight = 200)
        val tagged = plain.copy(text = "{time:HH}:{m}{time:mm}{/m}", tags = listOf(TagStyle("m", set("opacity" to 0.4))))
        for ((h, m) in listOf(20 to 17, 11 to 27)) {
            val bp = Renderer.measure(c, plain, Renderer.textOf(plain, at(h, m), snap), 2f)!!
            val bt = Renderer.measure(c, tagged, Renderer.textOf(tagged, at(h, m), snap), 2f)!!
            assertEquals(bp.inkW, bt.inkW, 0.5f)
            assertEquals(bp.inkH, bt.inkH, 0.5f)
        }
    }

    @Test
    fun biggerBolderTagIsMeasuredAndNeverClipped() {
        val st0 = ClockSection.copy(text = "{time:HH}{m}{time:mm}{/m}", size = 60f, weight = 200, letterSpacing = 0.2f)
        val bold = st0.copy(tags = listOf(TagStyle("m", set("weight" to 900, "size" to 90, "letterSpacing" to 0.4, "slant" to 0.3, "strokeWidth" to 4, "strokeColor" to Color.RED, "shadowRadius" to 8, "shadowColor" to Color.BLACK))))
        val t = at(20, 17)
        val plain = st0.copy(text = "{time:HH}{time:mm}")
        val bp = Renderer.measure(c, plain, Renderer.textOf(plain, t, snap), 2f)!!
        val bb = Renderer.measure(c, bold, Renderer.textOf(bold, t, snap), 2f)!!
        val dbg = ("plain ${bp.inkW}x${bp.inkH} bold ${bb.inkW}x${bb.inkH} lines=${bb.lines} runs=${bb.runs?.map { l -> l.map { "${it.start}-${it.end}:${it.look}" } }} looks=${bb.looks.map { "${it.s.size}/${it.s.weight}/${it.paint.textSize}" }}")
        assertTrue("wider with the bigger tag: $dbg", bb.inkW > bp.inkW + 20f)
        assertTrue("taller with the bigger tag", bb.inkH > bp.inkH + 20f)
        assertTrue("room for the outline and shadow", bb.padR >= 8f * 2f)
        // drawn at any size, nothing touches the widget's edges
        // the same look on a whole section, without tags, for comparison
        val whole = st0.copy(text = "{time:HH}{time:mm}", size = 90f, weight = 900, letterSpacing = 0.4f, slant = 0.3f, strokeWidth = 4f, strokeColor = Color.RED, shadowRadius = 8f, shadowColor = Color.BLACK)
        fun edges(sec: ElementStyle, w: Int, h: Int): String {
            val img = Renderer.render(c, WidgetStyle(sections = listOf(sec), layout = LayoutStyle(padding = 0f), v = 2), t, w, h, 2f)
            var l = 0; var r = 0; var tp = 0; var bt = 0
            for (y in 0 until h) { if (Color.alpha(img.getPixel(0, y)) > 0) l++; if (Color.alpha(img.getPixel(w - 1, y)) > 0) r++ }
            for (x in 0 until w) { if (Color.alpha(img.getPixel(x, 0)) > 0) tp++; if (Color.alpha(img.getPixel(x, h - 1)) > 0) bt++ }
            return if (l + r + tp + bt == 0) "" else "left $l right $r top $tp bottom $bt"
        }
        // (a shadow's faint outer edge can reach past its blur setting, with or without tags, so
        // the edge check is on the letters and their outline)
        val noShadow = bold.copy(tags = listOf(TagStyle("m", JsonObject(bold.tags[0].set - "shadowRadius" - "shadowColor"))))
        for ((w, h) in listOf(500 to 200, 300 to 300, 900 to 160)) {
            assertEquals("ink at the edges at $w×$h (whole section: ${edges(whole.copy(shadowRadius = 0f), w, h)})", "", edges(noShadow, w, h))
        }
    }

    private fun save(b: Bitmap, name: String) {
        val bg = Bitmap.createBitmap(b.width, b.height, Bitmap.Config.ARGB_8888)
        val cv = android.graphics.Canvas(bg)
        cv.drawColor(0xFF1B2430.toInt())
        cv.drawBitmap(b, 0f, 0f, null)
        File(out, "$name.png").outputStream().use { bg.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    @Test
    fun anchoredSectionWithTagsStaysOnItsAnchor() {
        // hours and minutes in one section, minutes in a lighter, thinner, smaller tag; the section
        // ends at the widget's middle whatever the digits
        val clock = ClockSection.copy(
            text = "{time:HH}{min}:{time:mm}{/min}", font = "sys:sans-serif-thin", size = 80f, anchor = 50f, align = Align.END,
            tags = listOf(TagStyle("min", set("font" to "sys:serif", "size" to 52, "weight" to 700, "italic" to true, "color" to 0xFF7FD3FF.toInt(), "opacity" to 0.7))),
        )
        val day = DateSection.copy(text = "{date:EEEE} {d}{date:d MMMM}{/d}", size = 22f, tags = listOf(TagStyle("d", set("textCase" to "UPPER", "letterSpacing" to 0.3, "fakeBold" to true))))
        val st = WidgetStyle(sections = listOf(clock, day), layout = LayoutStyle(scaleMode = ScaleMode.FIXED), v = 2)
        for ((h, m) in listOf(20 to 17, 11 to 27)) {
            val t = at(h, m)
            save(Renderer.render(c, st, t, 900, 500, 2.5f), "tags-%02d%02d".format(h, m))
            val a = Renderer.arrange(c, st, t, 2.5f)!!
            val pl = Renderer.place(a, st.layout, 900, 500, 2.5f)
            val b = a.order[0]
            val right = pl.tx + pl.scale * (a.pos[0].x + b.xs[0] + Renderer.inkOf(b.paint, b.lines[0], 0f, b.runs?.get(0), b.looks).right)
            assertEquals("$h:$m ends at the anchor", 450f, right, 3f)
        }
    }

    @Test
    fun oldAccentStillDrawsTheOldWayAndBecomesATagWhenEdited() {
        val s = ClockSection.copy(text = "{time:HH}:{accent}{time:mm}{/accent}", opacity = 0.8f, accentOpacity = 0.5f, accentColor = Color.RED)
        val b = Renderer.measure(c, s, Renderer.textOf(s, at(20, 17), snap), 2f)!!
        assertNull(b.runs)                          // the old drawing path, unchanged
        assertEquals(listOf(3 until 5), b.spans[0])
        assertEquals(listOf("accent"), Tags.listed(s))
        val look = Tags.look(s, "accent")
        assertEquals(0.4f, look.opacity, 0.0001f)
        assertEquals(Color.RED, look.color)
        // changing it makes it a real tag that looks the same, plus the change
        val edited = Tags.withLook(s, "accent", look.copy(weight = 700))
        assertEquals(1, edited.tags.size)
        val l2 = Tags.look(edited, "accent")
        assertEquals(0.4f, l2.opacity, 0.0001f); assertEquals(Color.RED, l2.color); assertEquals(700, l2.weight)
        assertNotNull(Renderer.measure(c, edited, Renderer.textOf(edited, at(20, 17), snap), 2f)!!.runs)
        // a setting set back to the section's value follows the section again
        val back = Tags.withLook(edited, "accent", l2.copy(weight = s.weight))
        assertTrue("weight" !in back.tags[0].set)
    }

    @Test
    fun renameDeleteAndNames() {
        val s = ClockSection.copy(text = "{time:HH}{m}{time:mm}{/m} {m}x{/m}", tags = listOf(TagStyle("m", set("size" to 20))))
        val r = Tags.rename(s, "m", "small")
        assertEquals("{time:HH}{small}{time:mm}{/small} {small}x{/small}", r.text)
        assertEquals("small", r.tags[0].name)
        val d = Tags.delete(r, "small")
        assertEquals("{time:HH}{time:mm} x", d.text)
        assertTrue(d.tags.isEmpty())
        assertNotNull(Tags.nameError(s, "time"))     // a variable's name
        assertNotNull(Tags.nameError(s, "m"))        // already used
        assertNotNull(Tags.nameError(s, "Big one"))
        assertNull(Tags.nameError(s, "big-2"))
        assertNull(Template.error(s.text, listOf("m")))
        assertNotNull(Template.error("{x}a{/x}"))
        assertEquals("style1", Tags.freeName(s))
    }

    @Test
    fun tagsSurviveSaveExportAndImportWithTheirFonts() {
        val real = File("/usr/share/fonts/truetype/dejavu/DejaVuSerif.ttf")
        if (!real.isFile) return
        val dir = Fonts.dir(c)
        real.copyTo(File(dir, "TagFont.ttf"), overwrite = true)
        val sec = ClockSection.copy(text = "{time:HH}{m}{time:mm}{/m}", tags = listOf(TagStyle("m", set("font" to "file:TagFont.ttf", "weight" to 300, "opacity" to 0.6))))
        val st = WidgetStyle(sections = listOf(sec), v = 2)
        assertEquals(st, StyleJson.decode(StyleJson.encode(st)))
        val bytes = ByteArrayOutputStream().also { Layouts.exportTo(c, "Tagged", st, it) }.toByteArray()
        val names = ArrayList<String>()
        ZipInputStream(bytes.inputStream()).use { z -> var e = z.nextEntry; while (e != null) { names += e.name; e = z.nextEntry } }
        assertTrue("fonts/TagFont.ttf" in names)
        // another phone has a different file of that name: the tag points at the carried copy
        File(dir, "TagFont.ttf").writeBytes(byteArrayOf(1, 2, 3))
        val got = Layouts.get(c, Layouts.importBytes(c, bytes, "x"))!!.sections[0]
        val font = Tags.fontOf(got.tags[0])!!
        assertTrue(font != "file:TagFont.ttf")
        assertTrue(Fonts.file(c, font)!!.readBytes().contentEquals(real.readBytes()))
        assertEquals(300, Tags.look(got, "m").weight)
        assertTrue((got.tags[0].set["fallbackFont"] as JsonPrimitive).content.startsWith("sys:"))
        // without fonts, the tag draws with its fallback
        File(dir, "TagFont.ttf").delete()
        val bare = ByteArrayOutputStream().also { Layouts.exportTo(c, "Bare", st, it, includeFonts = false) }.toByteArray()
        val g2 = Layouts.get(c, Layouts.importBytes(c, bare, "y"))!!.sections[0]
        val b = Renderer.measure(c, g2, Renderer.textOf(g2, at(20, 17), snap), 2f)!!
        assertTrue(b.looks.drop(1).all { !it.s.font.startsWith("file:") })
    }
}
