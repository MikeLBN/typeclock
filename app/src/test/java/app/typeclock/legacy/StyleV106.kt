package app.typeclock.legacy.v106

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

@Serializable enum class Align { START, CENTER, END }
@Serializable enum class TextCase { AS_IS, UPPER, LOWER, TITLE }
@Serializable enum class Stack { CLOCK_ABOVE, DATE_ABOVE, CLOCK_LEFT, DATE_LEFT, OVERLAP }
@Serializable enum class ScaleMode { FIXED, SHRINK, FILL }
@Serializable enum class TapAction { NONE, ALARMS, CALENDAR, EDIT }
@Serializable enum class FillMode { SOLID, GRADIENT }

/** Everything about how one element (the clock or the date) looks. Sizes are in dp. */
@Serializable
data class ElementStyle(
    val visible: Boolean = true,
    val format: String = "HH:mm",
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
    val stack: Stack = Stack.CLOCK_ABOVE,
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

val DefaultClock = ElementStyle(format = "HH:mm", size = 72f, weight = 300)
val DefaultDate = ElementStyle(format = "EEEE, d MMMM", size = 18f, weight = 400, letterSpacing = 0.02f)

@Serializable
data class WidgetStyle(
    val clock: ElementStyle = DefaultClock,
    val date: ElementStyle = DefaultDate,
    val layout: LayoutStyle = LayoutStyle(),
)

enum class Kind(val title: String) { CLOCK_DATE("Clock + date"), CLOCK("Clock"), DATE("Date") }

fun defaultStyle(kind: Kind): WidgetStyle = when (kind) {
    Kind.CLOCK_DATE -> WidgetStyle()
    Kind.CLOCK -> WidgetStyle(date = DefaultDate.copy(visible = false))
    Kind.DATE -> WidgetStyle(clock = DefaultClock.copy(visible = false), date = DefaultDate.copy(size = 28f))
}

object StyleJson {
    private val json = Json { ignoreUnknownKeys = true; coerceInputValues = true; isLenient = true }
    fun encode(s: WidgetStyle): String = json.encodeToString(WidgetStyle.serializer(), s)
    fun decode(text: String): WidgetStyle? =
        runCatching { json.decodeFromString(WidgetStyle.serializer(), text.trim()) }.getOrNull()
}
