package app.typeclock

import kotlinx.serialization.Serializable
import kotlinx.serialization.KSerializer
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.long
import kotlinx.serialization.json.put

@Serializable enum class Align { START, CENTER, END }
@Serializable enum class TextCase { AS_IS, UPPER, LOWER, TITLE }
@Serializable enum class Stack { CLOCK_ABOVE, DATE_ABOVE, CLOCK_LEFT, DATE_LEFT, OVERLAP }
@Serializable enum class ScaleMode { FIXED, SHRINK, FILL }
@Serializable enum class TapAction { NONE, ALARMS, CALENDAR, EDIT }
@Serializable enum class FillMode { SOLID, GRADIENT }

/** Where a section goes relative to the section before it. */
@Serializable enum class Placement { NEW_ROW, NEXT_TO, ON_TOP }

/**
 * How a section's box is measured. LETTERS hugs the drawn letters, so it changes with the text.
 * FONT uses the font's own spacing (advance widths, cap height to baseline), so it stays put as
 * digits change. LINE uses the font's full line height.
 */
@Serializable enum class BoxMode { LETTERS, FONT, LINE }

/**
 * One section of a widget: its text (literal words plus {variables}) and how it looks.
 * Sizes are in dp. `format` is only read when moving a widget saved before sections existed.
 */
@Serializable
data class ElementStyle(
    val visible: Boolean = true,
    val format: String = "HH:mm",
    val text: String = "",
    val name: String = "",
    val placement: Placement = Placement.NEW_ROW,
    val gapBefore: Float? = null,          // dp before this section; null = the widget's old shared gap
    val boxColor: Int = 0,                 // background behind this section; fully clear = none
    val boxPadX: Float = 10f,
    val boxPadY: Float = 4f,
    val boxRadius: Float = 12f,
    val rotation: Float = 0f,              // degrees, clockwise, around the section's center
    val boxMode: BoxMode? = null,          // null = from tightBounds, as saved before this existed
    val accentColor: Int? = null,          // text between {accent} and {/accent}; null = the section's color
    val accentOpacity: Float = 0.5f,
    val anchor: Float? = null,             // % of the widget's width where its Line up edge sits; null = in the row's flow
    val fallbackFont: String? = null,      // a phone font to use while the imported font isn't on this phone
    val fallbackScale: Float? = null,      // the fallback's size against the imported font's, so it takes the same width
    val tags: List<TagStyle> = emptyList(), // text styles for parts of the text: {name}…{/name}
    val locale: String = "",              // BCP-47 tag, "" = phone language
    val textCase: TextCase = TextCase.AS_IS,
    val font: String = "sys:sans-serif",  // "sys:<family>" or "file:<imported file name>"
    val ttcIndex: Int = 0,
    val size: Float = 64f,
    val weight: Int = 400,
    val italic: Boolean = false,
    val axes: Map<String, Float> = emptyMap(),
    val features: Map<String, Int> = emptyMap(),
    val extraFeatures: String = "",
    val letterSpacing: Float = 0f,        // em
    val lineHeight: Float = 1f,           // multiple of the font's line spacing
    val stretch: Float? = null,           // CSS font-stretch in %; null = the picked face's own width
    val slant: Float = 0f,                // positive leans right
    val fakeBold: Boolean = false,
    val tightBounds: Boolean = true,
    val fillEnabled: Boolean = true,
    val fillMode: FillMode = FillMode.SOLID,
    val color: Int = 0xFFFFFFFF.toInt(),
    val color2: Int = 0xFF7FD3FF.toInt(),
    val gradientAngle: Float = 90f,
    val opacity: Float = 1f,
    val strokeWidth: Float = 0f,
    val strokeColor: Int = 0xFF000000.toInt(),
    val shadowRadius: Float = 0f,
    val shadowDx: Float = 0f,
    val shadowDy: Float = 0f,
    val shadowColor: Int = 0x99000000.toInt(),
    val align: Align = Align.CENTER,
    val offsetX: Float = 0f,
    val offsetY: Float = 0f,
)

@Serializable
data class LayoutStyle(
    val stack: Stack = Stack.CLOCK_ABOVE,  // only for widgets saved before sections existed
    val gap: Float = 6f,
    val crossAlign: Align = Align.CENTER,
    val scaleMode: ScaleMode = ScaleMode.SHRINK,
    val hAlign: Align = Align.CENTER,
    val vAlign: Align = Align.CENTER,
    val padding: Float = 8f,
    val bgColor: Int = 0,
    val bgRadius: Float = 24f,
    val tapAction: TapAction = TapAction.ALARMS,
)

// The clock and date of widgets saved before sections existed. Keep these exactly as they were:
// saved styles leave out values equal to these, so changing them would change old widgets.
val DefaultClock = ElementStyle(format = "HH:mm", size = 72f, weight = 300)
val DefaultDate = ElementStyle(format = "EEEE, d MMMM", size = 18f, weight = 400, letterSpacing = 0.02f)

val ClockSection = DefaultClock.copy(name = "Clock", text = "{time:HH:mm}")
val DateSection = DefaultDate.copy(name = "Date", text = "{date:EEEE, d MMMM}")

val ElementStyle.box: BoxMode get() = boxMode ?: if (tightBounds) BoxMode.LETTERS else BoxMode.LINE

/** A new section looks like the one before it, with its own text and on a row of its own. */
fun newSection(after: ElementStyle?): ElementStyle =
    (after ?: DateSection).copy(
        visible = true, name = "", text = "{battery}%", placement = Placement.NEW_ROW, boxMode = BoxMode.FONT,
        size = 18f, offsetX = 0f, offsetY = 0f,
    )

@Serializable
data class WidgetStyle(
    val sections: List<ElementStyle> = emptyList(),
    val layout: LayoutStyle = LayoutStyle(),
    val v: Int = 1,
    // Before sections: a fixed clock and date. Only read to move old widgets over.
    val clock: ElementStyle = DefaultClock,
    val date: ElementStyle = DefaultDate,
) {
    /** Turns a widget saved before sections into the same-looking sections; leaves new ones alone. */
    fun upgraded(): WidgetStyle {
        if (v >= 2) return this
        val c = clock.copy(name = "Clock", text = "{time:" + clock.format + "}")
        val d = date.copy(name = "Date", text = "{date:" + date.format + "}")
        val dateFirst = layout.stack == Stack.DATE_ABOVE || layout.stack == Stack.DATE_LEFT
        val second = when (layout.stack) {
            Stack.CLOCK_ABOVE, Stack.DATE_ABOVE -> Placement.NEW_ROW
            Stack.CLOCK_LEFT, Stack.DATE_LEFT -> Placement.NEXT_TO
            Stack.OVERLAP -> Placement.ON_TOP
        }
        val list = if (dateFirst) listOf(d, c.copy(placement = second)) else listOf(c, d.copy(placement = second))
        return WidgetStyle(sections = list, layout = layout.copy(stack = Stack.CLOCK_ABOVE), v = 2)
    }
}

enum class Kind(val title: String) { CLOCK_DATE("Clock + date"), CLOCK("Clock"), DATE("Date") }

fun defaultStyle(kind: Kind): WidgetStyle = when (kind) {
    Kind.CLOCK_DATE -> WidgetStyle(sections = listOf(ClockSection, DateSection), v = 2)
    Kind.CLOCK -> WidgetStyle(sections = listOf(ClockSection), v = 2)
    Kind.DATE -> WidgetStyle(sections = listOf(DateSection.copy(size = 28f)), v = 2)
}

object StyleJson {
    private val json = Json { ignoreUnknownKeys = true; coerceInputValues = true; isLenient = true }
    fun encode(s: WidgetStyle): String = json.encodeToString(WidgetStyle.serializer(), s)
    /**
     * Reads a saved style. A value that can't be read (a wrong type, junk) is dropped on its own,
     * so one bad value never throws away the rest. null only when the text isn't a style at all.
     */
    fun decode(text: String): WidgetStyle? {
        val root = runCatching { json.parseToJsonElement(text.trim()) }.getOrNull() as? JsonObject ?: return null
        runCatching { return json.decodeFromJsonElement(WidgetStyle.serializer(), root).upgraded() }
        val fixed = LinkedHashMap<String, JsonElement>()
        for ((k, v) in root) when (k) {
            "sections" -> (v as? JsonArray)?.let { arr ->
                fixed[k] = JsonArray(arr.mapNotNull { e -> (e as? JsonObject)?.let { clean(it, ElementStyle.serializer()) } })
            }
            "clock", "date" -> (v as? JsonObject)?.let { fixed[k] = clean(it, ElementStyle.serializer()) }
            "layout" -> (v as? JsonObject)?.let { fixed[k] = clean(it, LayoutStyle.serializer()) }
            else -> fixed[k] = v
        }
        val obj = clean(JsonObject(fixed), WidgetStyle.serializer())
        return runCatching { json.decodeFromJsonElement(WidgetStyle.serializer(), obj).upgraded() }.getOrNull()
    }

    private fun <T> reads(o: JsonObject, ser: KSerializer<T>) = runCatching { json.decodeFromJsonElement(ser, o) }.isSuccess

    /** Keeps each key that can be read on its own; every field has a default, so the rest fill in. */
    private fun <T> clean(o: JsonObject, ser: KSerializer<T>): JsonObject =
        if (reads(o, ser)) o else JsonObject(o.filter { (k, v) -> reads(JsonObject(mapOf(k to v)), ser) })
}

/** Earlier saved versions of a widget's style, newest first: (time saved, style text). */
object History {
    private val json = Json { ignoreUnknownKeys = true; isLenient = true }

    fun encode(list: List<Pair<Long, String>>): String = buildJsonArray {
        list.forEach { (t, s) -> add(buildJsonObject { put("t", t); put("s", s) }) }
    }.toString()

    fun decode(text: String?): List<Pair<Long, String>> = runCatching {
        (json.parseToJsonElement(text ?: return emptyList()) as JsonArray).mapNotNull { e ->
            val o = e.jsonObject
            val t = o["t"]?.jsonPrimitive?.long ?: return@mapNotNull null
            val s = (o["s"] as? JsonPrimitive)?.content ?: return@mapNotNull null
            t to s
        }
    }.getOrDefault(emptyList())
}
