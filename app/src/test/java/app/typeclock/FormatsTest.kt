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
        val s = WidgetStyle(clock = DefaultClock.copy(font = "file:My Font.ttf", axes = mapOf("wdth" to 80f), features = mapOf("tnum" to 1)))
        assertEquals(s, StyleJson.decode(StyleJson.encode(s)))
        assertEquals(WidgetStyle(), StyleJson.decode("{}"))
        assertNull(StyleJson.decode("not json"))
    }
}
