package app.typeclock

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.io.ByteArrayOutputStream
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class LayoutsTest {
    private val c get() = RuntimeEnvironment.getApplication()

    @Test
    fun saveExportAndImportKeepEverything() {
        val style = defaultStyle(Kind.CLOCK_DATE).let { w ->
            w.copy(sections = w.sections + DateSection.copy(text = "{battery}%", rotation = 12f, boxColor = 0x33000000, placement = Placement.NEXT_TO))
        }
        Layouts.put(c, "Night", style)
        assertEquals(listOf("Night"), Layouts.names(c))
        assertEquals(style, Layouts.get(c, "Night"))

        val out = ByteArrayOutputStream()
        Layouts.exportTo(c, "Night", style, out)
        val name = Layouts.importBytes(c, out.toByteArray(), "x")
        assertEquals("Night (2)", name)
        assertEquals(style, Layouts.get(c, name))

        // the text Copy style makes imports too
        val plain = Layouts.importBytes(c, StyleJson.encode(style).toByteArray(), "Pasted")
        assertEquals("Pasted", plain)
        assertEquals(style, Layouts.get(c, plain))

        Layouts.rename(c, "Night (2)", "Day")
        Layouts.delete(c, "Night")
        assertTrue("Day" in Layouts.names(c) && "Night" !in Layouts.names(c))
    }

    @Test
    fun exportCarriesImportedFonts() {
        val real = File("/usr/share/fonts/truetype/dejavu/DejaVuSans.ttf")
        if (!real.isFile) return
        val dir = Fonts.dir(c)
        real.copyTo(File(dir, "Mine.ttf"), overwrite = true)
        val style = WidgetStyle(sections = listOf(ClockSection.copy(font = "file:Mine.ttf")), v = 2)
        val out = ByteArrayOutputStream()
        Layouts.exportTo(c, "With font", style, out)

        // the same font already there is reused
        val same = Layouts.importBytes(c, out.toByteArray(), "x")
        assertEquals("file:Mine.ttf", Layouts.get(c, same)!!.sections[0].font)

        // a different file with the same name: the carried font gets its own name
        File(dir, "Mine.ttf").writeBytes(byteArrayOf(1, 2, 3))
        val name = Layouts.importBytes(c, out.toByteArray(), "x")
        val font = Layouts.get(c, name)!!.sections[0].font
        assertNotEquals("file:Mine.ttf", font)
        assertTrue(Fonts.file(c, font)!!.readBytes().contentEquals(real.readBytes()))
    }

    @Test
    fun aWidgetAddedAfterImportStartsWithTheLayout() {
        val st = WidgetStyle(sections = listOf(ClockSection.copy(color = 0x12345678)), v = 2)
        Store.save(c, 3, defaultStyle(Kind.CLOCK))
        Store.setPending(c, st)
        assertEquals(null, Store.takePending(c, 3))   // a widget that already has a style keeps it
        assertEquals(st, WidgetUpdater.styleFor(c, 7))  // the new one takes the layout
        assertEquals(st, Store.load(c, 7))
        assertEquals(null, Store.takePending(c, 8))   // and only one widget does
    }
}

