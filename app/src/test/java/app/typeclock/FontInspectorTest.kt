package app.typeclock

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.io.File
import java.nio.ByteBuffer

class FontInspectorTest {
    /** A tiny made-up font: just the tables the inspector reads (fvar, GSUB, name). */
    private fun fakeFont(): ByteBuffer {
        val b = ByteBuffer.allocate(400)
        // offset table
        b.putInt(0x00010000); b.putShort(3); b.putShort(0); b.putShort(0); b.putShort(0)
        val fvarAt = 12 + 3 * 16
        val gsubAt = fvarAt + 16 + 2 * 20
        val nameAt = gsubAt + 10 + 2 + 2 * 6
        fun record(tag: String, at: Int, len: Int) { b.put(tag.toByteArray()); b.putInt(0); b.putInt(at); b.putInt(len) }
        record("fvar", fvarAt, 56); record("GSUB", gsubAt, 24); record("name", nameAt, 60)
        // fvar: 2 axes of 20 bytes
        b.position(fvarAt)
        b.putShort(1); b.putShort(0); b.putShort(16); b.putShort(2); b.putShort(2); b.putShort(20); b.putShort(0); b.putShort(0)
        b.put("wght".toByteArray()); b.putInt(100 shl 16); b.putInt(400 shl 16); b.putInt(900 shl 16); b.putShort(0); b.putShort(256)
        b.put("wdth".toByteArray()); b.putInt(75 shl 16); b.putInt(100 shl 16); b.putInt(125 shl 16); b.putShort(1); b.putShort(300)
        // GSUB: header then a feature list with two features
        b.position(gsubAt)
        b.putShort(1); b.putShort(0); b.putShort(0); b.putShort(10); b.putShort(0)
        b.putShort(2); b.put("tnum".toByteArray()); b.putShort(0); b.put("liga".toByteArray()); b.putShort(0)
        // name: one record, full name (id 4) in UTF-16BE
        val full = "Test Sans".toByteArray(Charsets.UTF_16BE)
        b.position(nameAt)
        b.putShort(0); b.putShort(1); b.putShort(18)
        b.putShort(3); b.putShort(1); b.putShort(0x409); b.putShort(4); b.putShort(full.size.toShort()); b.putShort(0)
        b.put(full)
        b.position(0)
        return b
    }

    @Test
    fun readsAxesFeaturesAndName() {
        val info = FontInspector.parse(fakeFont())
        assertNotNull(info)
        info!!
        assertEquals("Test Sans", info.fullName)
        assertEquals(listOf("wght", "wdth"), info.axes.map { it.tag })
        assertEquals(100f, info.axes[0].min, 0.001f)
        assertEquals(400f, info.axes[0].default, 0.001f)
        assertEquals(900f, info.axes[0].max, 0.001f)
        assertEquals("Weight", info.axes[0].name)
        assertTrue(info.axes[1].hidden)
        assertEquals(listOf("liga", "tnum"), info.features)
    }

    @Test
    fun rejectsSomethingThatIsNotAFont() {
        assertNull(FontInspector.parse(ByteBuffer.wrap("wOF2 definitely not a ttf".toByteArray())))
    }

    @Test
    fun readsARealFontIfTheMachineHasOne() {
        val f = listOf(
            "/usr/share/fonts/truetype/dejavu/DejaVuSans.ttf",
            "/usr/share/fonts/truetype/liberation/LiberationSans-Regular.ttf",
        ).map { File(it) }.firstOrNull { it.isFile }
        assumeTrue(f != null)
        val info = FontInspector.inspect(f!!)
        assertNotNull(info)
        assertTrue(info!!.fullName!!.isNotBlank())
        assertTrue(info.features.isNotEmpty())
    }

    @Test
    fun readsTheCharacterMap() {
        // format 4: A, B and C
        val f4 = ByteBuffer.allocate(64)
        f4.putShort(0); f4.putShort(1)
        f4.putShort(3); f4.putShort(1); f4.putInt(12)
        f4.putShort(4); f4.putShort(32); f4.putShort(0); f4.putShort(4); f4.putShort(4); f4.putShort(1); f4.putShort(0)
        f4.putShort(0x43); f4.putShort(0xFFFF.toShort())       // end codes
        f4.putShort(0)                                         // padding
        f4.putShort(0x41); f4.putShort(0xFFFF.toShort())       // start codes
        f4.putShort((1 - 0x41).toShort()); f4.putShort(1)      // deltas
        f4.putShort(0); f4.putShort(0)                         // range offsets
        assertEquals(listOf(0x41, 0x42, 0x43), FontInspector.cmapOf(f4, 0)!!.toList())

        // format 12: three characters outside the basic plane
        val f12 = ByteBuffer.allocate(64)
        f12.putShort(0); f12.putShort(1)
        f12.putShort(0); f12.putShort(4); f12.putInt(12)
        f12.putShort(12); f12.putShort(0); f12.putInt(28); f12.putInt(0); f12.putInt(1)
        f12.putInt(0x1F600); f12.putInt(0x1F602); f12.putInt(5)
        assertEquals(listOf(0x1F600, 0x1F601, 0x1F602), FontInspector.cmapOf(f12, 0)!!.toList())
    }

    @Test
    fun readsARealFontsCharacters() {
        val f = File("/usr/share/fonts/truetype/dejavu/DejaVuSans.ttf")
        assumeTrue(f.isFile)
        val cps = FontInspector.codepoints(f)!!.toSet()
        assertTrue(0x41 in cps)
        assertTrue(0x2605 in cps)   // black star
        assertTrue(cps.size > 1000)
    }
}
