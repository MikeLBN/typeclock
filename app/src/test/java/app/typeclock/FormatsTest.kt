package app.typeclock

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.ZoneId
import java.time.ZonedDateTime

class FormatsTest {
    private val t = ZonedDateTime.of(2026, 12, 16, 18, 5, 0, 0, ZoneId.of("Europe/Warsaw"))

    @Test
    fun clockAndDate() {
        assertEquals("18:05", Formats.format("HH:mm", "en", TextCase.AS_IS, t))
        assertEquals("6:05 PM", Formats.format("h:mm a", "en", TextCase.AS_IS, t))
        assertEquals("18\n05", Formats.format("HH\nmm", "en", TextCase.AS_IS, t))
        assertEquals("18\n05", Formats.format("HH\\nmm", "en", TextCase.AS_IS, t))
        assertEquals("Wednesday, 16 December", Formats.format("EEEE, d MMMM", "en", TextCase.AS_IS, t))
        assertEquals("WEDNESDAY", Formats.format("EEEE", "en", TextCase.UPPER, t))
    }

    @Test
    fun polishMonthForms() {
        assertEquals("16 grudnia", Formats.format("d MMMM", "pl", TextCase.AS_IS, t))
        assertEquals("grudzień", Formats.format("LLLL", "pl", TextCase.AS_IS, t))
        assertEquals("Środa", Formats.format("EEEE", "pl", TextCase.TITLE, t))
    }

    @Test
    fun badPatterns() {
        assertNull(Formats.error("HH:mm"))
        assertNotNull(Formats.error("HH:mm {"))
        assertEquals("?", Formats.format("HH:mm {", "en", TextCase.AS_IS, t))
    }

    @Test
    fun settingsStrings() {
        assertEquals("'wght' 650, 'wdth' 87.5", Formats.variations(linkedMapOf("wght" to 650f, "wdth" to 87.5f)))
        assertEquals("'tnum' 1, 'liga' 0, 'cv05' 2", Formats.features(linkedMapOf("tnum" to 1, "liga" to 0), " 'cv05' 2 "))
        assertEquals("", Formats.features(emptyMap(), ""))
    }

    @Test
    fun styleJsonRoundTrip() {
        val s = defaultStyle(Kind.CLOCK_DATE).let {
            it.copy(sections = it.sections + ClockSection.copy(font = "file:My Font.ttf", axes = mapOf("wdth" to 80f), features = mapOf("tnum" to 1), placement = Placement.NEXT_TO))
        }
        assertEquals(s, StyleJson.decode(StyleJson.encode(s)))
        assertEquals(defaultStyle(Kind.CLOCK_DATE), StyleJson.decode("{}"))
        assertNull(StyleJson.decode("not json"))
    }

    @Test
    fun stretchMatchesCss() {
        val w = listOf(75f, 100f, 125f)
        assertEquals(100f, Stretch.pick(w, 100f))
        // At or below 100%, narrower faces win first, then wider.
        assertEquals(75f, Stretch.pick(w, 95f))
        assertEquals(75f, Stretch.pick(w, 50f))
        assertEquals(100f, Stretch.pick(listOf(100f, 125f), 80f))
        // Above 100%, wider faces win first, then narrower.
        assertEquals(125f, Stretch.pick(w, 105f))
        assertEquals(125f, Stretch.pick(w, 200f))
        assertEquals(100f, Stretch.pick(listOf(75f, 100f), 150f))
        assertNull(Stretch.pick(emptyList(), 100f))
        assertEquals(50f, Stretch.percent(1))
        assertEquals(87.5f, Stretch.percent(4))
        assertEquals(100f, Stretch.percent(5))
        assertEquals(200f, Stretch.percent(9))
        assertEquals("condensed", Stretch.label(75f))
    }

    @Test
    fun stretchSavesAndOldStylesLoad() {
        val s = WidgetStyle(sections = listOf(ClockSection.copy(stretch = 87.5f)), v = 2)
        assertEquals(87.5f, StyleJson.decode(StyleJson.encode(s))!!.sections[0].stretch)
        // Styles saved by 1.0.2 had a squash factor; it's ignored now.
        val old = StyleJson.decode("""{"clock":{"scaleX":1.5,"size":40}}""")!!
        assertEquals(40f, old.sections[0].size)
        assertNull(old.sections[0].stretch)
    }

    @Test
    fun oldClockAndDateBecomeSections() {
        // 1.0.6 saved only what differed from its defaults
        val plain = StyleJson.decode("{}")!!
        assertEquals(2, plain.v)
        assertEquals(listOf("{time:HH:mm}", "{date:EEEE, d MMMM}"), plain.sections.map { it.text })
        assertEquals(listOf(72f, 18f), plain.sections.map { it.size })
        assertEquals(Placement.NEW_ROW, plain.sections[1].placement)

        val side = StyleJson.decode("""{"clock":{"format":"h:mm a","color":-65536},"date":{"visible":false},"layout":{"stack":"DATE_LEFT","gap":12}}""")!!
        assertEquals(listOf("Date", "Clock"), side.sections.map { it.name })
        assertEquals("{time:h:mm a}", side.sections[1].text)
        assertEquals(-65536, side.sections[1].color)
        assertEquals(Placement.NEXT_TO, side.sections[1].placement)
        assertEquals(false, side.sections[0].visible)
        assertEquals(12f, side.layout.gap)

        val over = StyleJson.decode("""{"layout":{"stack":"OVERLAP"}}""")!!
        assertEquals(Placement.ON_TOP, over.sections[1].placement)

        // upgrading twice changes nothing, and the upgraded style saves and loads the same
        assertEquals(side, side.upgraded())
        assertEquals(side, StyleJson.decode(StyleJson.encode(side)))
        val t = ZonedDateTime.of(2026, 12, 16, 18, 5, 0, 0, ZoneId.of("Europe/Warsaw"))
        assertEquals("6:05 PM", Template.render(side.sections[1].text, "en", TextCase.AS_IS, t) { DeviceSnapshot() })
        assertEquals("Wednesday, 16 December", Template.render(plain.sections[1].text, "en", TextCase.AS_IS, t) { DeviceSnapshot() })
    }

    @Test
    fun templates() {
        val t = ZonedDateTime.of(2026, 12, 16, 18, 5, 0, 0, ZoneId.of("Europe/Warsaw"))
        val snap = DeviceSnapshot(
            battery = 87, charging = true, plugged = "USB", chargeTimeMs = 80 * 60_000L,
            nextAlarm = t.plusHours(13).plusMinutes(25).toInstant().toEpochMilli(),
            network = "Wi-Fi", ringer = "Vibrate", dnd = false, storageFree = 112_400_000_000L, memoryFree = 3_140_000_000L,
            uptimeMs = (3 * 24 + 4) * 3_600_000L + 5 * 60_000L,
        )
        fun r(text: String, s: DeviceSnapshot = snap, case: TextCase = TextCase.AS_IS) = Template.render(text, "en", case, t) { s }
        assertEquals("18:05", r("{time:HH:mm}"))
        assertEquals("18:05", r("{time}"))
        assertEquals("Battery 87% Charging", r("Battery {battery}% {charging}"))
        assertEquals("Thu 07:30", r("{alarm:EEE HH:mm}"))
        assertEquals("13 h 25 min", r("{alarm-in}"))
        assertEquals("USB, 1 h 20 min", r("{plugged}, {charge-time}"))
        assertEquals("Wi-Fi Vibrate", r("{network} {ringer}"))
        assertEquals("112 GB free, 3.1 GB RAM", r("{storage-free} free, {memory-free} RAM"))
        assertEquals("3 d 4 h", r("{uptime}"))
        assertEquals("18\n05", r("{time:HH}\\n{time:mm}"))
        assertEquals("{braces} 18", r("{{braces}} {time:HH}"))
        assertEquals("Just words", r("Just words"))
        assertEquals("TODAY IS WEDNESDAY", r("Today is {date:EEEE}", case = TextCase.UPPER))
        // a section with variables hides while all of them are empty
        assertNull(r("Alarm {alarm}", DeviceSnapshot()))
        assertNull(r("{charging}", snap.copy(charging = false, plugged = null)))
        assertEquals("Alarm  · 87", r("Alarm {alarm} · {battery}", snap.copy(nextAlarm = null)))
        assertEquals("{nope?}", r("{nope}"))
        assertNull(Template.error("Hi {time:HH:mm} {battery}%"))
        assertNotNull(Template.error("{nope}"))
        assertNotNull(Template.error("{time:HH:mm {}"))
        assertEquals("Not { closed", r("Not { closed"))
    }
}
