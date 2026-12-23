package app.typeclock

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Settings saved by each earlier release, made with that release's own code (copied into
 * app.typeclock.legacy), must load with every change the person made still there.
 */
class LegacyStylesTest {
    private val json = Json { ignoreUnknownKeys = true; coerceInputValues = true; isLenient = true }
    private fun tree(s: String) = json.parseToJsonElement(s).jsonObject

    /** Every value saved in `old` (at its path) is in `now`, except the keys listed as dropped. */
    private fun assertKept(what: String, old: JsonElement, now: JsonElement?, dropped: Set<String> = emptySet(), path: String = "") {
        when (old) {
            is JsonObject -> {
                assertTrue("$what: $path is missing", now is JsonObject)
                for ((k, v) in old) if (k !in dropped) assertKept(what, v, (now as JsonObject)[k], dropped, "$path.$k")
            }
            is JsonArray -> {
                assertTrue("$what: $path is missing", now is JsonArray && now.size == old.size)
                old.forEachIndexed { i, v -> assertKept(what, v, (now as JsonArray)[i], dropped, "$path[$i]") }
            }
            else -> {
                val a = (old as JsonPrimitive).content
                val b = (now as? JsonPrimitive)?.content
                val same = a == b || (a.toDoubleOrNull() != null && a.toDoubleOrNull() == b?.toDoubleOrNull())
                assertTrue("$what: $path was $a, now $b", same)
            }
        }
    }

    private fun current(saved: String): WidgetStyle {
        // also read strictly, without the salvage path, so a release that can't read older settings shows up here
        json.decodeFromString(WidgetStyle.serializer(), saved)
        val s = StyleJson.decode(saved)
        assertNotNull("couldn't read: $saved", s)
        return s!!
    }

    @Test
    fun release108And1012SectionsKeepEveryChange() {
        val s108 = app.typeclock.legacy.v108.ElementStyle(
            visible = false, format = "H.mm", text = "Hi {time:HH:mm} {battery}%", name = "Mine", placement = app.typeclock.legacy.v108.Placement.NEXT_TO,
            locale = "pl", textCase = app.typeclock.legacy.v108.TextCase.UPPER, font = "file:My Font.ttf", ttcIndex = 2, size = 41f, weight = 650,
            italic = true, axes = mapOf("wdth" to 80f, "GRAD" to -50f), features = mapOf("tnum" to 1), extraFeatures = "'cv05' 2",
            letterSpacing = 0.31f, lineHeight = 1.4f, stretch = 87.5f, slant = 0.2f, fakeBold = true, tightBounds = false,
            fillEnabled = false, fillMode = app.typeclock.legacy.v108.FillMode.GRADIENT, color = 0x11223344, color2 = 0x55667788, gradientAngle = 33f,
            opacity = 0.7f, strokeWidth = 3f, strokeColor = 0x01020304, shadowRadius = 5f, shadowDx = 2f, shadowDy = -3f,
            shadowColor = 0x09080706, align = app.typeclock.legacy.v108.Align.END, offsetX = 7f, offsetY = -9f,
        )
        val layout108 = app.typeclock.legacy.v108.LayoutStyle(
            gap = 17f, crossAlign = app.typeclock.legacy.v108.Align.START, scaleMode = app.typeclock.legacy.v108.ScaleMode.FILL, hAlign = app.typeclock.legacy.v108.Align.END, vAlign = app.typeclock.legacy.v108.Align.START,
            padding = 3f, bgColor = 0x33000000, bgRadius = 5f, tapAction = app.typeclock.legacy.v108.TapAction.EDIT,
        )
        val w108 = app.typeclock.legacy.v108.WidgetStyle(sections = listOf(app.typeclock.legacy.v108.ClockSection, s108, app.typeclock.legacy.v108.DateSection.copy(size = 12f)), layout = layout108, v = 2)
        val saved108 = app.typeclock.legacy.v108.StyleJson.encode(w108)
        val now108 = current(saved108)
        assertKept("1.0.8", tree(saved108), tree(StyleJson.encode(now108)))
        assertEquals("Hi {time:HH:mm} {battery}%", now108.sections[1].text)
        assertEquals(3, now108.sections.size)

        val s1012 = app.typeclock.legacy.v1012.ElementStyle(
            text = "{date:EEEE}", name = "Day", placement = app.typeclock.legacy.v1012.Placement.ON_TOP, gapBefore = 22f,
            boxColor = 0x44112233, boxPadX = 3f, boxPadY = 9f, boxRadius = 1f, size = 33f, color = 0x7F00FF00,
        )
        val w1012 = app.typeclock.legacy.v1012.WidgetStyle(sections = listOf(app.typeclock.legacy.v1012.ClockSection.copy(gapBefore = 0f), s1012), v = 2)
        val saved1012 = app.typeclock.legacy.v1012.StyleJson.encode(w1012)
        assertKept("1.0.12", tree(saved1012), tree(StyleJson.encode(current(saved1012))))
    }

    @Test
    fun release102And106ClockAndDateKeepEveryChange() {
        val clock106 = app.typeclock.legacy.v106.DefaultClock.copy(
            format = "h:mm a", font = "sys:serif", size = 90f, weight = 200, italic = true, letterSpacing = 0.5f, stretch = 75f,
            color = 0x11223344, shadowRadius = 3f, align = app.typeclock.legacy.v106.Align.START, offsetX = 4f, axes = mapOf("opsz" to 30f),
        )
        val date106 = app.typeclock.legacy.v106.DefaultDate.copy(format = "EEE d MMM", size = 22f, visible = false, color = 0x55667788, tightBounds = false)
        for (stack in app.typeclock.legacy.v106.Stack.values()) {
            val w = app.typeclock.legacy.v106.WidgetStyle(clock106, date106, app.typeclock.legacy.v106.LayoutStyle(stack = stack, gap = 13f, padding = 2f, tapAction = app.typeclock.legacy.v106.TapAction.NONE))
            val saved = app.typeclock.legacy.v106.StyleJson.encode(w)
            val now = current(saved)
            val t = tree(saved)
            val clock = now.sections.first { it.name == "Clock" }
            val date = now.sections.first { it.name == "Date" }
            assertEquals("{time:h:mm a}", clock.text)
            assertEquals("{date:EEE d MMM}", date.text)
            // every other clock, date and layout value is kept
            val nowTree = tree(StyleJson.encode(now))
            val sections = nowTree["sections"] as JsonArray
            val ci = now.sections.indexOf(clock)
            val di = now.sections.indexOf(date)
            t["clock"]?.let { assertKept("1.0.6 clock $stack", it, sections[ci], setOf("format")) }
            t["date"]?.let { assertKept("1.0.6 date $stack", it, sections[di], setOf("format")) }
            t["layout"]?.let { assertKept("1.0.6 layout $stack", it, nowTree["layout"], setOf("stack")) }
            assertEquals(13f, now.layout.gap)
        }

        val w102 = app.typeclock.legacy.v102.WidgetStyle(
            app.typeclock.legacy.v102.DefaultClock.copy(format = "HH:mm", scaleX = 1.3f, size = 50f, color = 0x12345678),
            app.typeclock.legacy.v102.DefaultDate.copy(size = 30f),
            app.typeclock.legacy.v102.LayoutStyle(stack = app.typeclock.legacy.v102.Stack.CLOCK_LEFT),
        )
        val now102 = current(app.typeclock.legacy.v102.StyleJson.encode(w102))
        assertEquals(50f, now102.sections[0].size)
        assertEquals(0x12345678, now102.sections[0].color)
        assertEquals(30f, now102.sections[1].size)
        assertEquals(Placement.NEXT_TO, now102.sections[1].placement)
    }

    @Test
    fun oneBadValueDoesNotLoseTheRest() {
        val good = StyleJson.encode(defaultStyle(Kind.CLOCK_DATE).let { it.copy(sections = it.sections.map { s -> s.copy(color = 0x0A0B0C0D) }) })
        // a value of the wrong type in one section, and junk in the layout
        val bad = good.replaceFirst("\"color\":168496141", "\"color\":\"red\"").replace("\"v\":2", "\"v\":2,\"layout\":{\"gap\":[1,2]}")
        val s = StyleJson.decode(bad)
        assertNotNull(s)
        assertEquals(2, s!!.sections.size)
        assertEquals("{time:HH:mm}", s.sections[0].text)
        assertEquals(0x0A0B0C0D, s.sections[1].color)
    }
}
