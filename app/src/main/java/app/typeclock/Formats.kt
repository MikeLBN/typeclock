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
        return when (case) {
            TextCase.AS_IS -> raw
            TextCase.UPPER -> raw.uppercase(loc)
            TextCase.LOWER -> raw.lowercase(loc)
            TextCase.TITLE -> raw.split(" ").joinToString(" ") { w ->
                w.replaceFirstChar { if (it.isLowerCase()) it.titlecase(loc) else it.toString() }
            }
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
