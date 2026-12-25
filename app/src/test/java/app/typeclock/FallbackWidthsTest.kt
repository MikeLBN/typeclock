package app.typeclock

import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/** How wide the phone's stand-in fonts draw sample texts, per em, for sizing a layout's fallbacks. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34])
class FallbackWidthsTest {
    @Test
    fun widths() {
        val c = RuntimeEnvironment.getApplication()
        val samples = mapOf(
            "weekday" to ("sys:cursive" to listOf("monday", "tuesday", "wednesday", "thursday", "friday", "saturday", "sunday")),
            "digits" to ("sys:sans-serif-thin" to listOf("0123456789")),
            "date" to ("sys:sans-serif-light" to listOf("JANUARY", "FEBRUARY", "MARCH", "APRIL", "MAY", "JUNE", "JULY", "AUGUST", "SEPTEMBER", "OCTOBER", "NOVEMBER", "DECEMBER").map { "$it 24" }),
            "battery" to ("sys:sans-serif-light" to listOf("87% • 31.5°C")),
        )
        val out = StringBuilder()
        for ((k, v) in samples) {
            val p = Renderer.paintFor(c, ClockSection.copy(font = v.first, size = 1000f, weight = 400), 1f)
            val w = v.second.map { p.measureText(it) }.average() / 1000.0
            out.append("$k ${v.first} ${"%.4f".format(w)}\n")
        }
        println(out)
        File("build/test-renders").also { it.mkdirs() }.resolve("fallback-widths.txt").writeText(out.toString())
    }
}
