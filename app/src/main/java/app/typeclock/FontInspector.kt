package app.typeclock

import java.io.File
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.channels.FileChannel

data class FontAxis(val tag: String, val min: Float, val default: Float, val max: Float, val name: String, val hidden: Boolean)

data class FontInfo(
    val fullName: String?,
    val faceCount: Int,
    val axes: List<FontAxis>,
    val features: List<String>,
    val family: String? = null,
    val widthClass: Int = 5,
    val weightClass: Int = 400,
    val italic: Boolean = false,
)

/**
 * Reads what a TrueType/OpenType file offers: its name, its variable axes (fvar)
 * and the OpenType feature tags in its GSUB and GPOS tables. Plain Java, no Android.
 */
object FontInspector {
    private const val TTCF = 0x74746366
    private const val OTTO = 0x4F54544F
    private const val TRUE = 0x74727565
    private const val V1 = 0x00010000

    fun inspect(file: File, index: Int = 0): FontInfo? = try {
        RandomAccessFile(file, "r").use { raf ->
            val buf = raf.channel.map(FileChannel.MapMode.READ_ONLY, 0, raf.length())
            parse(buf, index)
        }
    } catch (e: Exception) {
        null
    }

    fun parse(b: ByteBuffer, index: Int = 0): FontInfo? = try {
        parseOrNull(b, index)
    } catch (e: Exception) {
        null
    }

    private fun parseOrNull(b: ByteBuffer, index: Int): FontInfo? {
        b.order(ByteOrder.BIG_ENDIAN)
        var faces = 1
        var base = 0
        if (b.getInt(0) == TTCF) {
            faces = b.getInt(8)
            if (faces < 1 || faces > 10000) return null
            base = b.getInt(12 + 4 * index.coerceIn(0, faces - 1))
        }
        val ver = b.getInt(base)
        if (ver != V1 && ver != OTTO && ver != TRUE) return null
        val numTables = u16(b, base + 4)
        val tables = HashMap<String, Int>()
        for (t in 0 until numTables) {
            val r = base + 12 + 16 * t
            tables[tag(b, r)] = b.getInt(r + 8)
        }
        val names = tables["name"]?.let { runCatching { names(b, it) }.getOrNull() } ?: emptyMap()
        val axes = tables["fvar"]?.let { runCatching { axes(b, it, names) }.getOrNull() } ?: emptyList()
        val feats = sortedSetOf<String>()
        tables["GSUB"]?.let { runCatching { feats += features(b, it) } }
        tables["GPOS"]?.let { runCatching { feats += features(b, it) } }
        var width = 5
        var weight = 400
        var italic = false
        tables["OS/2"]?.let { o ->
            runCatching {
                weight = u16(b, o + 4)
                width = u16(b, o + 6)
                italic = (u16(b, o + 62) and 0x201) != 0   // italic or oblique bit
            }
        }
        if (width !in 1..9) width = 5
        if (weight !in 1..1000) weight = 400
        return FontInfo(names[4] ?: names[1], faces, axes, feats.toList(), names[16] ?: names[1], width, weight, italic)
    }

    private fun u16(b: ByteBuffer, at: Int) = b.getShort(at).toInt() and 0xFFFF

    private fun tag(b: ByteBuffer, at: Int): String {
        val c = CharArray(4) { (b.get(at + it).toInt() and 0xFF).toChar() }
        return String(c)
    }

    private fun names(b: ByteBuffer, off: Int): Map<Int, String> {
        val count = u16(b, off + 2)
        val storage = off + u16(b, off + 4)
        val out = HashMap<Int, String>()
        val score = HashMap<Int, Int>()
        for (i in 0 until count) {
            val r = off + 6 + 12 * i
            val platform = u16(b, r)
            val enc = u16(b, r + 2)
            val lang = u16(b, r + 4)
            val id = u16(b, r + 6)
            val len = u16(b, r + 8)
            val so = u16(b, r + 10)
            val charset = when {
                platform == 3 && (enc == 1 || enc == 10) -> Charsets.UTF_16BE
                platform == 0 -> Charsets.UTF_16BE
                platform == 1 && enc == 0 -> Charsets.ISO_8859_1
                else -> continue
            }
            val sc = (if (platform == 3) 2 else 1) + (if (platform == 3 && lang == 0x409) 2 else 0)
            if (sc > (score[id] ?: -1)) {
                val bytes = ByteArray(len) { b.get(storage + so + it) }
                out[id] = String(bytes, charset).trim()
                score[id] = sc
            }
        }
        return out
    }

    private fun axes(b: ByteBuffer, off: Int, names: Map<Int, String>): List<FontAxis> {
        val arrayOff = u16(b, off + 4)
        val count = u16(b, off + 8)
        val size = u16(b, off + 10)
        return (0 until count).map { i ->
            val p = off + arrayOff + i * size
            val t = tag(b, p)
            val min = b.getInt(p + 4) / 65536f
            val def = b.getInt(p + 8) / 65536f
            val max = b.getInt(p + 12) / 65536f
            val flags = u16(b, p + 16)
            val nameId = u16(b, p + 18)
            FontAxis(t, min, def, max, names[nameId] ?: FeatureNames.axis(t), (flags and 1) != 0)
        }
    }

    private fun features(b: ByteBuffer, off: Int): List<String> {
        val list = off + u16(b, off + 6)
        val count = u16(b, list)
        return (0 until count).map { tag(b, list + 2 + 6 * it) }
            .filter { t -> t.all { it.code in 0x20..0x7E } }
    }
}

object FeatureNames {
    private val axisNames = mapOf(
        "wght" to "Weight", "wdth" to "Width", "slnt" to "Slant", "ital" to "Italic",
        "opsz" to "Optical size", "GRAD" to "Grade", "XTRA" to "Counter width", "XOPQ" to "Thick stroke",
        "YOPQ" to "Thin stroke", "YTUC" to "Uppercase height", "YTLC" to "Lowercase height",
        "YTAS" to "Ascender height", "YTDE" to "Descender depth", "YTFI" to "Figure height",
        "CASL" to "Casual", "MONO" to "Monospace", "CRSV" to "Cursive", "SOFT" to "Softness", "WONK" to "Wonky",
        "FILL" to "Fill",
    )

    fun axis(tag: String) = axisNames[tag] ?: tag

    private val names = mapOf(
        "liga" to "Ligatures", "dlig" to "Extra ligatures", "hlig" to "Historic ligatures", "calt" to "Contextual alternates",
        "clig" to "Contextual ligatures", "kern" to "Kerning", "tnum" to "Tabular figures", "pnum" to "Proportional figures",
        "lnum" to "Lining figures", "onum" to "Oldstyle figures", "zero" to "Slashed zero", "frac" to "Fractions",
        "afrc" to "Stacked fractions", "case" to "Case forms", "cpsp" to "Capital spacing", "smcp" to "Small caps",
        "c2sc" to "Caps to small caps", "pcap" to "Petite caps", "c2pc" to "Caps to petite caps", "unic" to "Unicase",
        "titl" to "Titling", "salt" to "Stylistic alternates", "swsh" to "Swash", "cswh" to "Contextual swash",
        "sups" to "Superscript", "subs" to "Subscript", "sinf" to "Scientific inferiors", "ordn" to "Ordinals",
        "numr" to "Numerators", "dnom" to "Denominators", "hist" to "Historic forms", "ornm" to "Ornaments",
        "nalt" to "Alternate annotation", "aalt" to "All alternates", "ital" to "Italic forms",
        "pwid" to "Proportional widths", "fwid" to "Full widths", "hwid" to "Half widths", "lfbd" to "Left bounds",
        "rtbd" to "Right bounds", "jalt" to "Justification alternates", "mgrk" to "Math Greek", "rand" to "Randomize",
    )

    fun name(tag: String): String? = names[tag] ?: when {
        tag.startsWith("ss") && tag.drop(2).toIntOrNull() != null -> "Stylistic set ${tag.drop(2).toInt()}"
        tag.startsWith("cv") && tag.drop(2).toIntOrNull() != null -> "Character variant ${tag.drop(2).toInt()}"
        else -> null
    }

    /** Shaping features meant for scripts and accents: listed, but hidden unless asked for. */
    val technical = setOf(
        "abvf", "abvm", "abvs", "akhn", "blwf", "blwm", "blws", "ccmp", "cfar", "cjct", "curs", "dist", "fin2",
        "fin3", "fina", "half", "haln", "init", "isol", "ljmo", "locl", "mark", "med2", "medi", "mkmk", "nukt",
        "pref", "pres", "pstf", "psts", "rclt", "rkrf", "rlig", "rphf", "rvrn", "tjmo", "vatu", "vert", "vhal",
        "vjmo", "vkrn", "vpal", "vrt2", "valt", "vrtr", "chws", "vchw", "stch", "size", "ljmo",
    )

    /** Shown when the font's own list isn't known (Android's built-in families). */
    val common = listOf(
        "tnum", "pnum", "lnum", "onum", "zero", "case", "smcp", "c2sc", "frac", "sups", "subs",
        "liga", "dlig", "calt", "kern", "salt", "ss01", "ss02", "ss03", "ss04", "ss05",
    )
}
