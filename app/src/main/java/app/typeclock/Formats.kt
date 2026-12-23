package app.typeclock

import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale

/** Plain Kotlin (no Android classes), so the unit tests can check it. */
object Formats {
    fun locale(tag: String): Locale =
        if (tag.isBlank()) Locale.getDefault() else Locale.forLanguageTag(tag.trim())

    /** Lets "\n" typed as two characters mean a new line too. */
    fun unescape(pattern: String): String = pattern.replace("\\n", "\n")

    /** null when the pattern is fine, otherwise a short reason. */
    fun error(pattern: String): String? = try {
        DateTimeFormatter.ofPattern(unescape(pattern)).format(ZonedDateTime.now())
        null
    } catch (e: Exception) {
        e.message ?: "Invalid format"
    }

    fun format(pattern: String, localeTag: String, case: TextCase, t: ZonedDateTime): String {
        val loc = locale(localeTag)
        val raw = try {
            DateTimeFormatter.ofPattern(unescape(pattern), loc).format(t)
        } catch (e: Exception) {
            "?"
        }
        return cased(raw, case, loc)
    }

    fun cased(raw: String, case: TextCase, loc: Locale): String = when (case) {
        TextCase.AS_IS -> raw
        TextCase.UPPER -> raw.uppercase(loc)
        TextCase.LOWER -> raw.lowercase(loc)
        TextCase.TITLE -> raw.split(" ").joinToString(" ") { w ->
            w.replaceFirstChar { if (it.isLowerCase()) it.titlecase(loc) else it.toString() }
        }
    }

    private fun num(v: Float): String =
        if (v == v.toInt().toFloat()) v.toInt().toString() else String.format(Locale.US, "%.3f", v).trimEnd('0').trimEnd('.')

    /** CSS-style variation settings: 'wght' 650, 'wdth' 80 */
    fun variations(axes: Map<String, Float>): String =
        axes.filterKeys { it.length == 4 }.entries.joinToString(", ") { "'${it.key}' ${num(it.value)}" }

    /** CSS-style feature settings: 'tnum' 1, 'liga' 0, plus whatever was typed by hand */
    fun features(map: Map<String, Int>, extra: String): String {
        val parts = map.filterKeys { it.length == 4 }.entries.map { "'${it.key}' ${it.value}" }.toMutableList()
        val e = extra.trim().trim(',')
        if (e.isNotEmpty()) parts += e
        return parts.joinToString(", ")
    }
}

/** CSS font-stretch: keywords, OS/2 width classes, and the CSS face-matching rule for width. */
object Stretch {
    val keywords = listOf(
        50f to "ultra-condensed", 62.5f to "extra-condensed", 75f to "condensed", 87.5f to "semi-condensed",
        100f to "normal", 112.5f to "semi-expanded", 125f to "expanded", 150f to "extra-expanded", 200f to "ultra-expanded",
    )

    /** OS/2 usWidthClass 1..9 to a CSS percentage. */
    fun percent(widthClass: Int): Float = keywords[(widthClass.coerceIn(1, 9)) - 1].first

    /**
     * Picks a width the way CSS does: an exact match, else for 100% or less the closest narrower
     * width first and then the closest wider one; above 100% the other way round.
     */
    fun pick(widths: Collection<Float>, want: Float): Float? {
        if (widths.isEmpty()) return null
        widths.firstOrNull { it == want }?.let { return it }
        val below = widths.filter { it < want }.maxOrNull()
        val above = widths.filter { it > want }.minOrNull()
        return if (want <= 100f) below ?: above else above ?: below
    }

    fun label(p: Float): String = keywords.firstOrNull { it.first == p }?.second ?: ""
}
