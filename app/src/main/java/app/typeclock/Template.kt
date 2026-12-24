package app.typeclock

import java.time.Instant
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale

/** What the phone reports right now. Every value can be missing. Plain Kotlin, so tests can build one. */
data class DeviceSnapshot(
    val battery: Int? = null,               // percent
    val charging: Boolean? = null,
    val full: Boolean? = null,
    val plugged: String? = null,            // "USB", "Charger", "Wireless", "Dock", or null on battery
    val batteryTempC: Float? = null,
    val chargeTimeMs: Long? = null,         // until full, while charging
    val nextAlarm: Long? = null,            // epoch millis
    val network: String? = null,            // "Wi-Fi", "Mobile data", "Ethernet", "VPN", "Offline"
    val ringer: String? = null,             // "Ring", "Vibrate", "Silent"
    val dnd: Boolean? = null,
    val volume: Int? = null,                // media volume, percent
    val deviceName: String? = null,
    val model: String? = null,
    val android: String? = null,
    val uptimeMs: Long? = null,
    val storageFree: Long? = null,
    val storageTotal: Long? = null,
    val memoryFree: Long? = null,
    val memoryTotal: Long? = null,
)

/** One variable a section can show. */
data class Variable(val name: String, val group: String, val example: String, val description: String, val defaultArg: String? = null)

object Variables {
    val all = listOf(
        Variable("time", "Time and date", "{time:HH:mm}", "The time, in any format (see format codes)", "HH:mm"),
        Variable("date", "Time and date", "{date:EEEE, d MMMM}", "The date, in any format; same codes as time", "EEEE, d MMMM"),
        Variable("alarm", "Alarm", "{alarm:EEE HH:mm}", "Your next alarm, in any format; empty when none is set", "EEE HH:mm"),
        Variable("alarm-in", "Alarm", "{alarm-in}", "Time left until your next alarm, like 7 h 20 min"),
        Variable("battery", "Battery", "{battery}", "Battery level as a number, like 87"),
        Variable("charging", "Battery", "{charging}", "Charging or Full while plugged in; empty on battery"),
        Variable("plugged", "Battery", "{plugged}", "What it's plugged into: USB, Charger, Wireless or Dock"),
        Variable("charge-time", "Battery", "{charge-time}", "Time left until full while charging"),
        Variable("battery-temp", "Battery", "{battery-temp}", "Battery temperature in °C, like 31.5"),
        Variable("network", "Connection and sound", "{network}", "Wi-Fi, Mobile data, Ethernet, VPN or Offline"),
        Variable("ringer", "Connection and sound", "{ringer}", "Ring, Vibrate or Silent"),
        Variable("dnd", "Connection and sound", "{dnd}", "Do Not Disturb while it's on; empty otherwise"),
        Variable("volume", "Connection and sound", "{volume}", "Media volume as a number, like 60"),
        Variable("device", "Phone", "{device}", "The phone's name from its settings"),
        Variable("model", "Phone", "{model}", "The phone model"),
        Variable("android", "Phone", "{android}", "Android version"),
        Variable("uptime", "Phone", "{uptime}", "Time since the phone started, like 3 d 4 h"),
        Variable("storage-free", "Phone", "{storage-free}", "Free storage, like 112 GB"),
        Variable("storage-total", "Phone", "{storage-total}", "Total storage"),
        Variable("memory-free", "Phone", "{memory-free}", "Free memory (RAM), like 3.1 GB"),
    )
    private val names = all.map { it.name }.toSet()

    fun known(name: String) = name in names

    fun duration(ms: Long): String {
        val min = (ms / 60_000L).coerceAtLeast(0L)
        val d = min / 1440; val h = (min % 1440) / 60; val m = min % 60
        return when {
            d > 0 -> if (h > 0) "$d d $h h" else "$d d"
            h > 0 -> if (m > 0) "$h h $m min" else "$h h"
            else -> "$m min"
        }
    }

    /** Decimal units, as Android's own settings show them. */
    fun bytes(b: Long): String {
        val gb = b / 1e9
        return when {
            gb >= 100 -> String.format(Locale.US, "%.0f GB", gb)
            gb >= 1 -> String.format(Locale.US, "%.1f GB", gb)
            else -> String.format(Locale.US, "%.0f MB", b / 1e6)
        }
    }

    private fun pattern(arg: String?, fallback: String) = arg?.takeIf { it.isNotBlank() } ?: fallback

    /** The variable's text now, "" when it has nothing to show, or null when the name is unknown. */
    fun value(name: String, arg: String?, now: ZonedDateTime, loc: Locale, snap: () -> DeviceSnapshot): String? = when (name) {
        "time", "date" -> try {
            DateTimeFormatter.ofPattern(pattern(arg, if (name == "time") "HH:mm" else "EEEE, d MMMM"), loc).format(now)
        } catch (e: Exception) {
            "?"
        }
        "alarm" -> snap().nextAlarm?.let {
            try {
                DateTimeFormatter.ofPattern(pattern(arg, "EEE HH:mm"), loc).format(Instant.ofEpochMilli(it).atZone(now.zone))
            } catch (e: Exception) {
                "?"
            }
        } ?: ""
        "alarm-in" -> snap().nextAlarm?.let { duration(it - now.toInstant().toEpochMilli() + 59_999L) } ?: ""
        "battery" -> snap().battery?.toString() ?: ""
        "charging" -> snap().let { s -> if (s.full == true && s.plugged != null) "Full" else if (s.charging == true) "Charging" else "" }
        "plugged" -> snap().plugged ?: ""
        "charge-time" -> snap().let { s -> if (s.charging == true) s.chargeTimeMs?.takeIf { it > 0 }?.let { duration(it) } ?: "" else "" }
        "battery-temp" -> snap().batteryTempC?.let { String.format(Locale.US, "%.1f", it) } ?: ""
        "network" -> snap().network ?: ""
        "ringer" -> snap().ringer ?: ""
        "dnd" -> if (snap().dnd == true) "Do Not Disturb" else ""
        "volume" -> snap().volume?.toString() ?: ""
        "device" -> snap().deviceName ?: ""
        "model" -> snap().model ?: ""
        "android" -> snap().android ?: ""
        "uptime" -> snap().uptimeMs?.let { duration(it) } ?: ""
        "storage-free" -> snap().storageFree?.let { bytes(it) } ?: ""
        "storage-total" -> snap().storageTotal?.let { bytes(it) } ?: ""
        "memory-free" -> snap().memoryFree?.let { bytes(it) } ?: ""
        else -> null
    }
}

/**
 * A section's text: any words, with {variables} in braces. {name:arg} passes a format, as in
 * {time:HH:mm}. {{ and }} give a plain brace, and a new line (or \n typed out) starts a new line.
 */
object Template {
    /** Marks where accented text starts and ends inside rendered text; noncharacters, never real text. */
    const val ACCENT_ON = '\uFDD0'
    const val ACCENT_OFF = '\uFDD1'
    /** A tag starts (TAG_OPEN, its number, TAG_END) or ends (TAG_CLOSE, its number, TAG_END). */
    const val TAG_OPEN = '\uFDD2'
    const val TAG_CLOSE = '\uFDD3'
    const val TAG_END = '\uFDD4'
    private val MARKS = Regex("[\uFDD2\uFDD3][0-9]*\uFDD4|[\uFDD0\uFDD1]")

    fun plain(t: String): String = t.replace(MARKS, "")

    /** True when the text uses {name} or {/name}. */
    fun mentions(t: String, name: String): Boolean =
        parse(Formats.unescape(t)).any { it is Var && it.arg == null && (it.name == name || it.name == "/$name") }

    sealed interface Part
    data class Lit(val text: String) : Part
    data class Var(val name: String, val arg: String?) : Part

    fun parse(t: String): List<Part> {
        val out = ArrayList<Part>()
        val sb = StringBuilder()
        var i = 0
        while (i < t.length) {
            val ch = t[i]
            if ((ch == '{' || ch == '}') && i + 1 < t.length && t[i + 1] == ch) {
                sb.append(ch); i += 2; continue
            }
            if (ch == '{') {
                val end = t.indexOf('}', i + 1)
                if (end > i) {
                    if (sb.isNotEmpty()) { out += Lit(sb.toString()); sb.clear() }
                    val body = t.substring(i + 1, end)
                    val colon = body.indexOf(':')
                    val name = (if (colon >= 0) body.substring(0, colon) else body).trim().lowercase(Locale.ROOT)
                    out += Var(name, if (colon >= 0) body.substring(colon + 1) else null)
                    i = end + 1
                    continue
                }
            }
            sb.append(ch); i++
        }
        if (sb.isNotEmpty()) out += Lit(sb.toString())
        return out
    }

    /**
     * The text to draw, or null to hide the section: a section with variables hides while all of
     * them are empty, so "Alarm {alarm}" disappears when no alarm is set.
     */
    fun render(
        t: String, localeTag: String, case: TextCase, now: ZonedDateTime,
        tags: List<String> = emptyList(), tagCases: List<TextCase?> = emptyList(),
        snap: () -> DeviceSnapshot,
    ): String? {
        val loc = Formats.locale(localeTag)
        var vars = 0
        var filled = 0
        val sb = StringBuilder()
        val open = ArrayList<Int>()   // tags open here, for letter case
        val text = StringBuilder()    // text since the last mark, cased when the next mark comes
        fun flush() {
            if (text.isEmpty()) return
            val c = open.asReversed().firstNotNullOfOrNull { tagCases.getOrNull(it) } ?: case
            val prev = plain(sb.toString()).lastOrNull()
            val piece = text.toString()
            // Title case starts words, so a piece that starts inside a word isn't capitalized
            sb.append(if (c == TextCase.TITLE && prev != null && prev != ' ' && prev != '\n') Formats.cased("a$piece", c, loc).drop(1) else Formats.cased(piece, c, loc))
            text.clear()
        }
        for (p in parse(Formats.unescape(t))) when (p) {
            is Lit -> text.append(p.text)
            is Var -> {
                val tag = if (p.arg == null) tags.indexOf(p.name.removePrefix("/")) else -1
                when {
                    tag >= 0 && !p.name.startsWith("/") -> { flush(); sb.append(TAG_OPEN).append(tag).append(TAG_END); open += tag }
                    tag >= 0 -> { flush(); sb.append(TAG_CLOSE).append(tag).append(TAG_END); open.lastIndexOf(tag).takeIf { it >= 0 }?.let { open.removeAt(it) } }
                    p.name == "accent" && p.arg == null -> { flush(); sb.append(ACCENT_ON) }
                    p.name == "/accent" && p.arg == null -> { flush(); sb.append(ACCENT_OFF) }
                    else -> {
                        vars++
                        val v = Variables.value(p.name, p.arg, now, loc, snap)
                        when {
                            v == null -> { filled++; text.append("{").append(p.name).append("?}") }
                            v.isNotEmpty() -> { filled++; text.append(v) }
                        }
                    }
                }
            }
        }
        flush()
        if (vars > 0 && filled == 0) return null
        return sb.toString()
    }

    /** null when the text is fine, otherwise a short reason. */
    fun error(t: String, tags: List<String> = emptyList()): String? {
        for (p in parse(Formats.unescape(t))) {
            if (p !is Var) continue
            if (p.name == "accent" || p.name == "/accent") continue
            if (p.arg == null && p.name.removePrefix("/") in tags) continue
            if (p.name.startsWith("/")) return "There's no tag called {${p.name.drop(1)}}"
            if (!Variables.known(p.name)) return "There's no variable called {${p.name}}"
            if ((p.name == "time" || p.name == "date" || p.name == "alarm") && !p.arg.isNullOrBlank()) {
                Formats.error(p.arg)?.let { return "{${p.name}}: $it" }
            }
        }
        return null
    }
}
