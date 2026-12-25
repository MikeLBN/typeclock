package app.typeclock

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonObject
import java.time.ZonedDateTime

/**
 * A named text style inside a section: text between {name} and {/name} uses it. `set` holds only
 * the settings changed from the section, by their field names; everything else follows the section.
 */
@Serializable
data class TagStyle(val name: String, val set: JsonObject = JsonObject(emptyMap()))

object Tags {
    /** The settings a tag can change: everything about how letters look. Placement stays with the section. */
    val KEYS = listOf(
        "font", "ttcIndex", "fallbackFont", "fallbackScale", "size", "weight", "italic", "axes", "features", "extraFeatures",
        "letterSpacing", "stretch", "slant", "fakeBold", "textCase", "fillEnabled", "fillMode", "color", "color2",
        "gradientAngle", "opacity", "strokeWidth", "strokeColor", "shadowRadius", "shadowDx", "shadowDy", "shadowColor",
    )

    /** The old single accent, kept for texts that use {accent} without a tag of that name. */
    const val LEGACY = "accent"

    private val full = Json { encodeDefaults = true; explicitNulls = true; ignoreUnknownKeys = true; coerceInputValues = true; isLenient = true }
    private val NAME = Regex("[a-z][a-z0-9-]{0,23}")

    private fun json(s: ElementStyle): JsonObject = full.encodeToJsonElement(ElementStyle.serializer(), s).jsonObject

    /** The section's style with a tag's changes on top. */
    fun merge(s: ElementStyle, set: JsonObject): ElementStyle {
        if (set.isEmpty()) return s
        val o = json(s).toMutableMap()
        // a style with a font of its own doesn't take the section's fallback for its font
        if ("font" in set) { o["fallbackFont"] = JsonNull; o["fallbackScale"] = JsonNull }
        for ((k, v) in set) if (k in KEYS) o[k] = v
        return runCatching { full.decodeFromJsonElement(ElementStyle.serializer(), JsonObject(o)) }.getOrElse { s }
    }

    /** The settings that differ between the section and how the tag should look. */
    fun diff(base: ElementStyle, edited: ElementStyle): JsonObject {
        val a = json(base)
        val b = json(edited)
        return JsonObject(KEYS.mapNotNull { k ->
            val v = b[k] ?: JsonNull
            if (v != (a[k] ?: JsonNull)) k to v else null
        }.toMap())
    }

    fun usesLegacyAccent(s: ElementStyle) = s.tags.none { it.name == LEGACY } && Template.mentions(s.text, LEGACY)

    /** How the old accent looked: the section with its accent color and opacity. */
    fun legacyLook(s: ElementStyle): ElementStyle = s.copy(
        opacity = s.opacity * s.accentOpacity.coerceIn(0f, 1f),
        fillMode = if (s.accentColor != null) FillMode.SOLID else s.fillMode,
        color = s.accentColor ?: s.color,
    )

    /** The tags the editor lists: the section's own, plus an old {accent} shown as a tag. */
    fun listed(s: ElementStyle): List<String> = s.tags.map { it.name } + if (usesLegacyAccent(s)) listOf(LEGACY) else emptyList()

    /** How text in the tag looks (on its own, not inside another tag). */
    fun look(s: ElementStyle, name: String): ElementStyle =
        s.tags.firstOrNull { it.name == name }?.let { merge(s, it.set) } ?: if (name == LEGACY) legacyLook(s) else s

    /** Sets the tag to look like `edited`, keeping only what differs from the section. */
    fun withLook(s: ElementStyle, name: String, edited: ElementStyle): ElementStyle {
        val d = diff(s, edited)
        val list = if (s.tags.any { it.name == name }) s.tags.map { if (it.name == name) it.copy(set = d) else it } else s.tags + TagStyle(name, d)
        return s.copy(tags = list)
    }

    fun caseOf(t: TagStyle): TextCase? = (t.set["textCase"] as? JsonPrimitive)?.contentOrNull?.let { v -> TextCase.entries.firstOrNull { it.name == v } }
    fun fontOf(t: TagStyle): String? = (t.set["font"] as? JsonPrimitive)?.contentOrNull
    fun ttcOf(t: TagStyle): Int = (t.set["ttcIndex"] as? JsonPrimitive)?.intOrNull ?: 0

    /** null when the name can be used, otherwise why not. */
    fun nameError(s: ElementStyle, name: String, renaming: String? = null): String? = when {
        !NAME.matches(name) -> "Use lowercase letters, digits and -, starting with a letter"
        name != renaming && name in listed(s) -> "There's already a style called $name"
        Variables.known(name) -> "{$name} is a variable"
        else -> null
    }

    fun freeName(s: ElementStyle): String {
        val used = listed(s).toSet()
        var n = 1
        while ("style$n" in used) n++
        return "style$n"
    }

    private fun marks(name: String) = Regex("\\{\\s*(/?)\\s*" + Regex.escape(name) + "\\s*\\}", RegexOption.IGNORE_CASE)

    fun rename(s: ElementStyle, from: String, to: String): ElementStyle {
        val s0 = if (s.tags.none { it.name == from } && from == LEGACY) withLook(s, LEGACY, legacyLook(s)) else s
        return s0.copy(
            tags = s0.tags.map { if (it.name == from) it.copy(name = to) else it },
            text = s0.text.replace(marks(from)) { m -> "{" + m.groupValues[1] + to + "}" },
        )
    }

    /** Removes the tag; its text stays, in the section's style. */
    fun delete(s: ElementStyle, name: String): ElementStyle =
        s.copy(tags = s.tags.filter { it.name != name }, text = s.text.replace(marks(name), ""))

    /** The section's text right now, with its tags marked. */
    fun render(s: ElementStyle, now: ZonedDateTime, snap: () -> DeviceSnapshot, case: TextCase = s.textCase): String? =
        Template.render(s.text, "", case, now, s.tags.map { it.name }, s.tags.map { caseOf(it) }, snap)
}
