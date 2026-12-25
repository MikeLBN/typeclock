package app.typeclock

import android.content.Context
import android.net.Uri
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream
import kotlin.math.roundToInt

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

    /** Every font a layout uses: each section's and each of its tags'. */
    fun fontRefs(s: WidgetStyle): List<String> =
        (s.sections + s.clock + s.date).flatMap { x -> listOf(x.font) + x.tags.mapNotNull { Tags.fontOf(it) } }.distinct()

    private fun fontFiles(c: Context, s: WidgetStyle): List<File> = fontRefs(s).mapNotNull { Fonts.file(c, it) }

    /** Writes the layout and the imported fonts it uses into one zip file. */
    /** Records, for each imported font, the phone font to use where that font isn't installed. */
    fun withFallbacks(c: Context, s: WidgetStyle): WidgetStyle = s.copy(sections = s.sections.map { x0 ->
        var x = if (x0.font.startsWith("file:") && x0.fallbackFont == null && !Fonts.missing(c, x0.font)) {
            x0.copy(fallbackFont = Fonts.fallbackFor(Fonts.info(c, x0.font, x0.ttcIndex)))
        } else x0
        if (x.font.startsWith("file:") && x.fallbackScale == null && !Fonts.missing(c, x.font)) {
            x = x.copy(fallbackScale = fallbackScale(c, x))
        }
        x.copy(tags = x.tags.map { t ->
            val f = Tags.fontOf(t)
            if (f != null && f.startsWith("file:") && t.set["fallbackFont"].let { it == null || it is JsonNull } && !Fonts.missing(c, f)) {
                t.copy(set = JsonObject(t.set + ("fallbackFont" to JsonPrimitive(Fonts.fallbackFor(Fonts.info(c, f, Tags.ttcOf(t)))))))
            } else t
        })
    })

    /**
     * How much bigger or smaller the fallback has to be drawn to take the width the imported font takes, measured
     * on the section's own text (with a sample when it's empty), so a layout keeps its shape on a phone without it.
     */
    fun fallbackScale(c: Context, x: ElementStyle): Float? = runCatching {
        val text = Template.plain(Tags.render(x, java.time.ZonedDateTime.now(), Renderer.snapshotFor(c)).orEmpty()).ifBlank { "Typeclock 0123456789" }
        val own = Renderer.paintFor(c, x.copy(size = 100f), 1f).measureText(text)
        val stand = Renderer.paintFor(c, x.copy(size = 100f, font = x.fallbackFont ?: "sys:sans-serif", ttcIndex = 0, axes = emptyMap()), 1f).measureText(text)
        if (own > 0f && stand > 0f) ((own / stand) * 1000f).roundToInt() / 1000f else null
    }.getOrNull()?.coerceIn(0.2f, 5f)

    fun export(c: Context, name: String, s0: WidgetStyle, uri: Uri, includeFonts: Boolean = true) {
        val s = withFallbacks(c, s0)
        val head = buildJsonObject {
            put("app", "Typeclock")
            put("format", 1)
            put("name", name)
            put("style", json.parseToJsonElement(StyleJson.encode(s)))
        }
        val out = c.contentResolver.openOutputStream(uri) ?: error("Couldn't write the file")
        exportTo(c, head, s, out, includeFonts)
    }

    fun exportTo(c: Context, name: String, s0: WidgetStyle, out: java.io.OutputStream, includeFonts: Boolean = true) = withFallbacks(c, s0).let { s -> exportTo(
        c,
        buildJsonObject {
            put("app", "Typeclock")
            put("format", 1)
            put("name", name)
            put("style", json.parseToJsonElement(StyleJson.encode(s)))
        },
        s, out, includeFonts,
    ) }

    private fun exportTo(c: Context, head: JsonObject, s: WidgetStyle, out: java.io.OutputStream, includeFonts: Boolean) {
        ZipOutputStream(out).use { z ->
            z.putNextEntry(ZipEntry("layout.json"))
            z.write(head.toString().toByteArray())
            z.closeEntry()
            for (f in if (includeFonts) fontFiles(c, s) else emptyList()) {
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
            style = style.copy(sections = style.sections.map { s0 ->
                val s = renamed[s0.font]?.let { s0.copy(font = it) } ?: s0
                s.copy(tags = s.tags.map { t -> Tags.fontOf(t)?.let { renamed[it] }?.let { t.copy(set = JsonObject(t.set + ("font" to JsonPrimitive(it)))) } ?: t })
            })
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

/**
 * Layouts that come with the app. They name imported fonts by file name: a phone that has a font
 * of that name imported uses it, any other phone draws with the fallback named next to it.
 */
object StandardLayouts {
    val all: List<Pair<String, WidgetStyle>> by lazy {
        listOfNotNull(
            "Classic" to defaultStyle(Kind.CLOCK_DATE),
            "Stacked" to WidgetStyle(
                sections = listOf(
                    ClockSection.copy(name = "Hours", text = "{time:HH}", size = 96f, weight = 200, boxMode = BoxMode.FONT),
                    ClockSection.copy(name = "Minutes", text = "{time:mm}", size = 96f, weight = 200, opacity = 0.6f, gapBefore = -6f, boxMode = BoxMode.FONT),
                    DateSection.copy(text = "{date:EEE d MMM}", textCase = TextCase.UPPER, letterSpacing = 0.3f, size = 14f, gapBefore = 8f),
                ),
                v = 2,
            ),
            StyleJson.decode("{\"sections\": [{\"text\": \"{date:EEEE}\", \"name\": \"Weekday\", \"placement\": \"ON_TOP\", \"rotation\": -6.0, \"textCase\": \"LOWER\", \"font\": \"file:la Compagnie des Ombres.ttf\", \"fallbackFont\": \"sys:cursive\", \"fallbackScale\": 0.643, \"size\": 188.0, \"fillMode\": \"GRADIENT\", \"color\": 1426063359, \"color2\": -1459617793, \"opacity\": 0.2, \"offsetY\": 67.0}, {\"text\": \"{time:HH}\", \"name\": \"Hours\", \"placement\": \"ON_TOP\", \"anchor\": 50.0, \"font\": \"file:blinkmacsystemfont-ultralight.ttf\", \"fallbackFont\": \"sys:sans-serif-thin\", \"fallbackScale\": 0.984, \"size\": 170.0, \"letterSpacing\": -0.05, \"shadowColor\": -16777216, \"align\": \"END\"}, {\"text\": \"{time:mm}\", \"name\": \"Minutes\", \"placement\": \"ON_TOP\", \"gapBefore\": 0.0, \"anchor\": 50.0, \"font\": \"file:blinkmacsystemfont-ultralight.ttf\", \"fallbackFont\": \"sys:sans-serif-thin\", \"fallbackScale\": 0.984, \"size\": 170.0, \"weight\": 300, \"letterSpacing\": -0.05, \"opacity\": 0.66, \"shadowColor\": -16777216, \"align\": \"START\"}, {\"text\": \"{date:MMMM dd}\", \"name\": \"Date\", \"gapBefore\": -12.0, \"textCase\": \"UPPER\", \"font\": \"file:blinkmacsystemfont-light.ttf\", \"fallbackFont\": \"sys:sans-serif-light\", \"fallbackScale\": 0.968, \"size\": 22.0, \"letterSpacing\": 0.8, \"lineHeight\": 1.2}, {\"text\": \"{battery}% • {battery-temp}°C\", \"name\": \"Battery\", \"gapBefore\": 14.0, \"boxColor\": 1291845632, \"boxPadY\": 6.0, \"font\": \"file:blinkmacsystemfont-light.ttf\", \"fallbackFont\": \"sys:sans-serif-light\", \"fallbackScale\": 0.985, \"size\": 12.0, \"weight\": 600, \"lineHeight\": 1.2, \"opacity\": 0.6}], \"layout\": {\"gap\": 30.0, \"scaleMode\": \"FIXED\", \"vAlign\": \"START\"}, \"v\": 2}")?.let { "Script weekday" to it },
        )
    }
}

