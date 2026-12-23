package app.typeclock

import android.content.Context
import android.net.Uri
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

/**
 * Saved layouts: whole widget styles kept by name, to reuse on any widget. A layout exports as one
 * .typeclock file (a zip) that also carries the imported fonts it uses, so it looks the same on
 * another phone.
 */
object Layouts {
    private val json = Json { ignoreUnknownKeys = true; isLenient = true }
    private fun prefs(c: Context) = c.getSharedPreferences("layouts", Context.MODE_PRIVATE)

    fun names(c: Context): List<String> = prefs(c).all.keys.filter { it.startsWith("layout:") }
        .map { it.removePrefix("layout:") }.sortedBy { it.lowercase() }

    fun get(c: Context, name: String): WidgetStyle? = prefs(c).getString("layout:$name", null)?.let { StyleJson.decode(it) }

    fun put(c: Context, name: String, s: WidgetStyle) {
        prefs(c).edit().putString("layout:$name", StyleJson.encode(s)).commit()
    }

    fun delete(c: Context, name: String) {
        prefs(c).edit().remove("layout:$name").commit()
    }

    fun rename(c: Context, from: String, to: String) {
        val s = get(c, from) ?: return
        put(c, to, s)
        if (to != from) delete(c, from)
    }

    /** A name not used yet: the name itself, or "name (2)", "name (3)"… */
    fun freeName(c: Context, wanted: String): String {
        val base = wanted.trim().ifBlank { "Layout" }.take(60)
        val used = names(c).toSet()
        if (base !in used) return base
        var n = 2
        while ("$base ($n)" in used) n++
        return "$base ($n)"
    }

    private fun fontFiles(c: Context, s: WidgetStyle): List<File> =
        (s.sections + s.clock + s.date).map { it.font }.distinct().mapNotNull { Fonts.file(c, it) }

    /** Writes the layout and the imported fonts it uses into one zip file. */
    fun export(c: Context, name: String, s: WidgetStyle, uri: Uri) {
        val head = buildJsonObject {
            put("app", "Typeclock")
            put("format", 1)
            put("name", name)
            put("style", json.parseToJsonElement(StyleJson.encode(s)))
        }
        val out = c.contentResolver.openOutputStream(uri) ?: error("Couldn't write the file")
        exportTo(c, head, s, out)
    }

    fun exportTo(c: Context, name: String, s: WidgetStyle, out: java.io.OutputStream) = exportTo(
        c,
        buildJsonObject {
            put("app", "Typeclock")
            put("format", 1)
            put("name", name)
            put("style", json.parseToJsonElement(StyleJson.encode(s)))
        },
        s, out,
    )

    private fun exportTo(c: Context, head: JsonObject, s: WidgetStyle, out: java.io.OutputStream) {
        ZipOutputStream(out).use { z ->
            z.putNextEntry(ZipEntry("layout.json"))
            z.write(head.toString().toByteArray())
            z.closeEntry()
            for (f in fontFiles(c, s)) {
                z.putNextEntry(ZipEntry("fonts/" + f.name))
                f.inputStream().use { it.copyTo(z) }
                z.closeEntry()
            }
        }
    }

    /**
     * Reads a .typeclock file (or a plain style text, as Copy style makes) into a new saved layout,
     * adding any fonts it carries. Returns the new layout's name.
     */
    fun import(c: Context, uri: Uri, fallbackName: String): String {
        val bytes = c.contentResolver.openInputStream(uri)?.use { it.readBytes() } ?: error("Couldn't open the file")
        return importBytes(c, bytes, fallbackName)
    }

    fun importBytes(c: Context, bytes: ByteArray, fallbackName: String): String {
        if (bytes.size > 120_000_000) error("That file is too big to be a layout")
        var head: JsonObject? = null
        val fonts = LinkedHashMap<String, ByteArray>()
        val isZip = bytes.size > 4 && bytes[0] == 'P'.code.toByte() && bytes[1] == 'K'.code.toByte()
        if (isZip) {
            ZipInputStream(bytes.inputStream()).use { z ->
                var e = z.nextEntry
                var count = 0
                while (e != null && count < 300) {
                    count++
                    val n = e.name.replace('\\', '/')
                    if (!e.isDirectory) {
                        if (n == "layout.json") {
                            head = json.parseToJsonElement(readLimited(z, 5_000_000).decodeToString()).jsonObject
                        } else if (n.startsWith("fonts/")) {
                            val file = n.substringAfterLast('/').replace(Regex("[^A-Za-z0-9._ ()+-]"), "_").take(80)
                            if (file.isNotBlank()) fonts[file] = readLimited(z, 60_000_000)
                        }
                    }
                    e = z.nextEntry
                }
            }
        } else {
            val text = bytes.decodeToString().trim()
            val o = runCatching { json.parseToJsonElement(text).jsonObject }.getOrNull() ?: error("That isn't a Typeclock layout")
            head = if (o["style"] != null) o else buildJsonObject { put("style", o) }
        }
        val h = head ?: error("That file has no layout in it")
        val styleText = h["style"]?.toString() ?: error("That file has no layout in it")
        var style = StyleJson.decode(styleText) ?: error("That layout couldn't be read")

        // add the fonts it carries; a font already here with the same contents is reused
        val renamed = HashMap<String, String>()
        for ((file, data) in fonts) {
            val tmp = File(c.cacheDir, "layout-font.tmp")
            tmp.writeBytes(data)
            if (FontInspector.inspect(tmp) == null) { tmp.delete(); continue }
            val dir = Fonts.dir(c)
            var target = File(dir, file)
            if (target.exists() && !target.readBytes().contentEquals(data)) {
                val stem = file.substringBeforeLast('.')
                val ext = file.substringAfterLast('.', "ttf")
                var n = 2
                do { target = File(dir, "$stem ($n).$ext"); n++ } while (target.exists() && !target.readBytes().contentEquals(data))
            }
            if (!target.exists()) tmp.copyTo(target)
            tmp.delete()
            if (target.name != file) renamed["file:$file"] = "file:" + target.name
            Fonts.forget("file:" + target.name)
        }
        if (renamed.isNotEmpty()) {
            style = style.copy(sections = style.sections.map { s -> renamed[s.font]?.let { s.copy(font = it) } ?: s })
        }
        val name = freeName(c, h["name"]?.jsonPrimitive?.content ?: fallbackName)
        put(c, name, style)
        return name
    }

    private fun readLimited(z: ZipInputStream, max: Int): ByteArray {
        val out = ByteArrayOutputStream()
        val buf = ByteArray(64 * 1024)
        while (true) {
            val n = z.read(buf)
            if (n < 0) break
            out.write(buf, 0, n)
            if (out.size() > max) error("Part of that file is too big")
        }
        return out.toByteArray()
    }
}
