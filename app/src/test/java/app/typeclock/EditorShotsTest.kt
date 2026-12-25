package app.typeclock

import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.Looper
import android.view.View
import android.widget.ScrollView
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.unit.dp
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.time.ZoneId
import java.time.ZonedDateTime
import kotlin.math.roundToInt

/**
 * Pictures of the section editor at a phone's width (411 dp), to look at before a release. They go
 * to build/test-renders.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w411dp-h900dp-xhdpi")
class EditorShotsTest {
    private val out = File("build/test-renders").also { it.mkdirs() }
    private val now = ZonedDateTime.of(2026, 12, 24, 20, 17, 0, 0, ZoneId.of("Europe/Warsaw"))

    private val section = ClockSection.copy(
        name = "Clock",
        text = "{time:HH}{minutes}{time:mm}{/minutes} {small}{date:EEE}{/small}",
        weight = 200,
        tags = listOf(
            TagStyle("minutes", JsonObject(mapOf("opacity" to JsonPrimitive(0.6), "weight" to JsonPrimitive(300)))),
            TagStyle("small", JsonObject(mapOf("size" to JsonPrimitive(20), "textCase" to JsonPrimitive("UPPER")))),
        ),
    )

    private fun shoot(name: String, content: @androidx.compose.runtime.Composable () -> Unit): Bitmap {
        // drawn in software: the test machine can't run Android's GPU drawing thread
        val ctrl = Robolectric.buildActivity(MainActivity::class.java).create()
        val act = ctrl.get()
        act.window.clearFlags(android.view.WindowManager.LayoutParams.FLAG_HARDWARE_ACCELERATED)
        val cv = ComposeView(act)
        cv.setContent { AppTheme { Column(Modifier.width(411.dp).background(MaterialTheme.colorScheme.background)) { content() } } }
        val sv = ScrollView(act)
        sv.addView(cv)
        act.setContentView(sv)
        ctrl.start().resume().visible()
        shadowOf(Looper.getMainLooper()).idle()
        val w = (411 * act.resources.displayMetrics.density).roundToInt()
        repeat(2) {
            cv.measure(View.MeasureSpec.makeMeasureSpec(w, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED))
            cv.layout(0, 0, cv.measuredWidth, cv.measuredHeight)
            shadowOf(Looper.getMainLooper()).idle()
        }
        val bmp = Bitmap.createBitmap(cv.measuredWidth, cv.measuredHeight.coerceIn(1, 12000), Bitmap.Config.ARGB_8888)
        cv.draw(Canvas(bmp))
        File(out, "$name.png").outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
        return bmp
    }

    @androidx.compose.runtime.Composable
    private fun editor(tab: String?) {
        ElementEditor(
            section, 0, 3, 0, now, { DeviceSnapshot() }, 6f,
            onChange = {}, onImport = {}, onMove = {}, onDuplicate = {}, onDelete = {}, startTab = tab,
        )
    }

    @Test
    fun editorMasterTab() {
        val b = shoot("editor-master") { editor(null) }
        assertTrue(b.height > 800)
    }

    @Test
    fun editorStyleTab() {
        val b = shoot("editor-style-minutes") { editor("minutes") }
        assertTrue(b.height > 800)
    }

    @Test
    fun previewZoomedIn() {
        val c = org.robolectric.RuntimeEnvironment.getApplication()
        val style = WidgetStyle(sections = listOf(section.copy(size = 72f), DateSection), v = 2)
        val size = 300f to 150f
        val d = 2f * (391f / size.first)
        val outW = (size.first * d).roundToInt()
        val outH = (size.second * d).roundToInt()
        val view = PreviewView(3f, 0.415f, 0.45f).clamped()
        val dz = d * view.zoom
        val fw = (size.first * dz).roundToInt()
        val fh = (size.second * dz).roundToInt()
        val x = (view.cx * fw - outW / 2f).roundToInt().coerceIn(0, fw - outW)
        val y = (view.cy * fh - outH / 2f).roundToInt().coerceIn(0, fh - outH)
        val bmp = Renderer.render(c, style, now, fw, fh, dz, x, y, outW, outH)
        shoot("preview-zoomed") { PreviewArea(Shown(bmp, view), view, size, 0, onZoom = {}, onView = {}, onBg = {}) }
        val whole = Renderer.render(c, style, now, outW, outH, d)
        shoot("preview-whole") { PreviewArea(Shown(whole, PreviewView()), PreviewView(), size, 0, onZoom = {}, onView = {}, onBg = {}) }
    }
}
