package app.typeclock

import android.content.Context
import android.graphics.Typeface
import android.net.Uri
import android.provider.OpenableColumns
import java.io.File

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
        infoCache.clear()
    }

    private fun hasAxis(info: FontInfo?, tag: String) = info?.axes?.any { it.tag == tag } == true

    /** Weight and italic come from the typeface unless the font has wght / ital axes. */
    fun typeface(c: Context, s: ElementStyle, info: FontInfo?): Typeface {
        val base = base(c, s.font, s.ttcIndex)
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
        return m
    }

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
