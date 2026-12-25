package app.typeclock

import android.content.Context
import android.graphics.Typeface
import android.net.Uri
import android.provider.OpenableColumns
import java.io.File
import kotlin.math.abs

/** Built-in Android families plus font files the user imported into the app. */
object Fonts {
    val families = listOf(
        "sans-serif", "sans-serif-thin", "sans-serif-light", "sans-serif-medium", "sans-serif-black",
        "sans-serif-condensed", "sans-serif-condensed-light", "sans-serif-condensed-medium",
        "serif", "monospace", "serif-monospace", "casual", "cursive", "sans-serif-smallcaps",
    )

    fun dir(c: Context): File = File(c.filesDir, "fonts").also { it.mkdirs() }

    fun imported(c: Context): List<String> =
        dir(c).listFiles()?.filter { it.isFile }?.sortedBy { it.name.lowercase() }?.map { "file:" + it.name } ?: emptyList()

    fun all(c: Context): List<String> = families.map { "sys:$it" } + imported(c)

    fun file(c: Context, ref: String): File? =
        if (ref.startsWith("file:")) File(dir(c), ref.removePrefix("file:")).takeIf { it.isFile } else null

    private val infoCache = HashMap<String, FontInfo?>()
    private val baseCache = HashMap<String, Typeface>()

    @Synchronized
    fun info(c: Context, ref: String, ttc: Int = 0): FontInfo? {
        val f = file(c, ref) ?: return null
        val key = "${f.path}#$ttc#${f.lastModified()}"
        if (infoCache.containsKey(key)) return infoCache[key]
        val i = FontInspector.inspect(f, ttc)
        infoCache[key] = i
        return i
    }

    fun label(c: Context, ref: String, ttc: Int = 0): String = when {
        ref.startsWith("sys:") -> ref.removePrefix("sys:")
        else -> info(c, ref, ttc)?.fullName?.takeIf { it.isNotBlank() } ?: ref.removePrefix("file:")
    }

    @Synchronized
    fun base(c: Context, ref: String, ttc: Int = 0): Typeface {
        val key = "$ref#$ttc"
        baseCache[key]?.let { return it }
        val tf = if (ref.startsWith("file:")) {
            file(c, ref)?.let { f ->
                runCatching { Typeface.Builder(f).setTtcIndex(ttc).build() }.getOrNull()
                    ?: runCatching { Typeface.createFromFile(f) }.getOrNull()
            }
        } else {
            runCatching { Typeface.create(ref.removePrefix("sys:"), Typeface.NORMAL) }.getOrNull()
        }
        val result = tf ?: Typeface.DEFAULT
        baseCache[key] = result
        return result
    }

    @Synchronized
    fun forget(ref: String) {
        baseCache.keys.removeAll { it.startsWith("$ref#") }
        synchronized(symbolCache) { symbolCache.keys.removeAll { it.startsWith("$ref#") } }
        infoCache.clear()
    }

    private fun hasAxis(info: FontInfo?, tag: String) = info?.axes?.any { it.tag == tag && it.max > it.min } == true

    /** One face of a family at a given width, for CSS-style font-stretch matching. */
    data class Face(val ref: String, val ttc: Int, val width: Float, val weight: Int)

    /** The face to draw with once font-stretch has picked a width. */
    data class Resolved(val ref: String, val ttc: Int, val info: FontInfo?)

    private val sysGroups = listOf(
        listOf("sans-serif" to 100f, "sans-serif-condensed" to 75f),
        listOf("sans-serif-light" to 100f, "sans-serif-condensed-light" to 75f),
        listOf("sans-serif-medium" to 100f, "sans-serif-condensed-medium" to 75f),
    )

    /** Every face of this font's family that differs only in width (same italic), this one included. */
    fun widthFaces(c: Context, ref: String, ttc: Int): List<Face> {
        if (ref.startsWith("sys:")) {
            val fam = ref.removePrefix("sys:")
            val group = sysGroups.firstOrNull { g -> g.any { it.first == fam } } ?: return listOf(Face(ref, 0, 100f, 400))
            return group.map { Face("sys:" + it.first, 0, it.second, 400) }
        }
        val own = info(c, ref, ttc) ?: return listOf(Face(ref, ttc, 100f, 400))
        val fam = own.family?.takeIf { it.isNotBlank() } ?: return listOf(Face(ref, ttc, Stretch.percent(own.widthClass), own.weightClass))
        val out = ArrayList<Face>()
        for (r in imported(c)) {
            val first = info(c, r, 0) ?: continue
            for (i in 0 until first.faceCount.coerceAtMost(64)) {
                val fi = if (i == 0) first else info(c, r, i) ?: continue
                if (fi.family.equals(fam, ignoreCase = true) && fi.italic == own.italic) {
                    out += Face(r, i, Stretch.percent(fi.widthClass), fi.weightClass)
                }
            }
        }
        if (out.none { it.ref == ref && it.ttc == ttc }) out += Face(ref, ttc, Stretch.percent(own.widthClass), own.weightClass)
        return out
    }

    /** The picked face's own width in %, or its width axis default. */
    fun ownWidth(c: Context, ref: String, ttc: Int): Float {
        val info = info(c, ref, ttc)
        info?.axes?.firstOrNull { it.tag == "wdth" && it.max > it.min }?.let { return it.default }
        return widthFaces(c, ref, ttc).firstOrNull { it.ref == ref && it.ttc == ttc }?.width ?: 100f
    }

    /**
     * Applies font-stretch like CSS: a width axis if the font has one, otherwise the closest-width
     * face of the same family. Letters are never squashed; with one width only, nothing changes.
     */
    fun resolve(c: Context, s: ElementStyle): Resolved {
        val info = info(c, s.font, s.ttcIndex)
        val here = Resolved(s.font, s.ttcIndex, info)
        val want = s.stretch ?: return here
        if (hasAxis(info, "wdth")) return here
        val faces = widthFaces(c, s.font, s.ttcIndex)
        if (faces.size < 2) return here
        val w = Stretch.pick(faces.map { it.width }.distinct(), want) ?: return here
        val ownWeight = info?.weightClass ?: 400
        val f = faces.filter { it.width == w }
            .minWithOrNull(compareBy<Face>({ abs(it.weight - ownWeight) }, { if (it.ref == s.font && it.ttc == s.ttcIndex) 0 else 1 }))
            ?: return here
        if (f.ref == s.font && f.ttc == s.ttcIndex) return here
        return Resolved(f.ref, f.ttc, info(c, f.ref, f.ttc))
    }

    /** Weight and italic come from the typeface unless the font has wght / ital axes. */
    fun typeface(c: Context, s: ElementStyle, r: Resolved): Typeface {
        val info = r.info
        val base = base(c, r.ref, r.ttc)
        val weight = if (hasAxis(info, "wght")) 400 else s.weight.coerceIn(1, 1000)
        val italic = s.italic && !hasAxis(info, "ital")
        if (weight == 400 && !italic) return base
        return runCatching { Typeface.create(base, weight, italic) }.getOrDefault(base)
    }

    /** The axis values to send: the user's sliders, plus weight/italic for variable fonts. */
    fun axisValues(s: ElementStyle, info: FontInfo?): Map<String, Float> {
        val m = LinkedHashMap(s.axes)
        info?.axes?.firstOrNull { it.tag == "wght" }?.let { a ->
            m["wght"] = s.weight.toFloat().coerceIn(minOf(a.min, a.max), maxOf(a.min, a.max))
        }
        if (hasAxis(info, "ital")) m["ital"] = if (s.italic) 1f else 0f
        val want = s.stretch
        info?.axes?.firstOrNull { it.tag == "wdth" && it.max > it.min }?.let { a ->
            if (want != null) m["wdth"] = want.coerceIn(a.min, a.max)
        }
        return m
    }

    private val symbolCache = HashMap<String, IntArray>()

    /**
     * The characters the font can draw, for the Symbols picker. Imported files are read from their
     * own character map; for the phone's built-in fonts each likely character is tried in turn.
     */
    fun characters(c: Context, ref: String, ttc: Int): IntArray {
        val key = "$ref#$ttc"
        synchronized(symbolCache) { symbolCache[key]?.let { return it } }
        val all = file(c, ref)?.let { FontInspector.codepoints(it, ttc) } ?: run {
            val p = android.graphics.Paint()
            p.typeface = base(c, ref, ttc)
            val ranges = listOf(
                0x21..0x7E, 0xA1..0x24F, 0x2B0..0x2FF, 0x370..0x3FF, 0x400..0x4FF,
                0x2000..0x2BFF, 0x2E00..0x2E7F, 0x3000..0x303F, 0xFB00..0xFB06,
            )
            ranges.flatMap { r -> r.filter { cp -> runCatching { p.hasGlyph(String(Character.toChars(cp))) }.getOrDefault(false) } }.toIntArray()
        }
        val shown = all.filter { cp ->
            cp >= 0x20 && !Character.isISOControl(cp) && !Character.isSpaceChar(cp) && !Character.isWhitespace(cp) &&
                Character.getType(cp) != Character.FORMAT.toInt() && Character.getType(cp) != Character.SURROGATE.toInt()
        }.toIntArray()
        synchronized(symbolCache) { symbolCache[key] = shown }
        return shown
    }

    /**
     * The phone font closest to an imported one, for when a layout's font isn't on a phone:
     * a script face for handwriting, serif or monospace when the font is one, else sans of the
     * same weight.
     */
    fun fallbackFor(info: FontInfo?): String {
        if (info == null) return "sys:sans-serif"
        val p = info.panose
        val kind = p.getOrNull(0) ?: 0
        val serif = p.getOrNull(1) ?: 0
        val proportion = p.getOrNull(3) ?: 0
        return when {
            kind == 3 -> "sys:cursive"                       // handwritten
            kind == 2 && proportion == 9 -> "sys:monospace"
            kind == 2 && serif in 2..10 -> "sys:serif"
            info.weightClass <= 150 -> "sys:sans-serif-thin"
            info.weightClass <= 350 -> "sys:sans-serif-light"
            info.weightClass <= 450 -> "sys:sans-serif"
            info.weightClass <= 650 -> "sys:sans-serif-medium"
            else -> "sys:sans-serif-black"
        }
    }

    /** True when the section names an imported font that isn't on this phone. */
    fun missing(c: Context, ref: String) = ref.startsWith("file:") && file(c, ref) == null

    /** The section as it can be drawn here: its own font, or its fallback while that's missing. */
    fun usable(c: Context, s: ElementStyle): ElementStyle =
        if (missing(c, s.font)) {
            s.copy(font = s.fallbackFont ?: "sys:sans-serif", ttcIndex = 0, axes = emptyMap(), size = s.size * (s.fallbackScale ?: 1f).coerceIn(0.2f, 5f))
        } else s

    /** Copies a picked file into the app. Returns the new font's ref, or throws with a readable message. */
    fun import(c: Context, uri: Uri): String {
        val cr = c.contentResolver
        var name = runCatching {
            cr.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use {
                if (it.moveToFirst()) it.getString(0) else null
            }
        }.getOrNull() ?: "font.ttf"
        name = name.replace(Regex("[^A-Za-z0-9._ ()+-]"), "_").take(80).ifBlank { "font.ttf" }
        val tmp = File(c.cacheDir, "import.tmp")
        val input = cr.openInputStream(uri) ?: error("Couldn't open $name")
        input.use { inp -> tmp.outputStream().use { inp.copyTo(it) } }
        if (FontInspector.inspect(tmp) == null) {
            tmp.delete()
            error("$name isn't a TrueType or OpenType font (.ttf, .otf, .ttc). Web fonts (.woff, .woff2) don't work on Android.")
        }
        if (!name.contains('.')) name += ".ttf"
        val stem = name.substringBeforeLast('.')
        val ext = name.substringAfterLast('.')
        var target = File(dir(c), name)
        var n = 2
        while (target.exists()) {
            target = File(dir(c), "$stem ($n).$ext")
            n++
        }
        tmp.copyTo(target)
        tmp.delete()
        return "file:" + target.name
    }

    fun delete(c: Context, ref: String) {
        file(c, ref)?.delete()
        forget(ref)
    }
}
