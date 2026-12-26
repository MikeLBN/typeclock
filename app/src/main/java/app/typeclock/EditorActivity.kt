package app.typeclock

import android.appwidget.AppWidgetManager
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import android.graphics.Bitmap
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.SuggestionChip
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.OffsetMapping
import androidx.compose.ui.text.input.TransformedText
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.material3.Surface
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.ZonedDateTime
import kotlin.concurrent.thread
import androidx.compose.material3.ScrollableTabRow
import androidx.compose.runtime.key
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.size
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import java.util.Locale
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.ui.input.pointer.pointerInput
import kotlin.math.max
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.foundation.shape.RoundedCornerShape
import kotlin.math.abs
import kotlin.math.roundToInt

class EditorActivity : ComponentActivity() {
    private var widgetId = AppWidgetManager.INVALID_APPWIDGET_ID
    private var latest: WidgetStyle? = null

    // Saves what's on screen when the editor leaves the foreground, so nothing waits on a timer.
    override fun onPause() {
        super.onPause()
        val s = latest ?: return
        if (widgetId != AppWidgetManager.INVALID_APPWIDGET_ID) {
            Store.save(applicationContext, widgetId, s)
            WidgetUpdater.update(applicationContext, widgetId)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val id = intent?.getIntExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, AppWidgetManager.INVALID_APPWIDGET_ID)
            ?: AppWidgetManager.INVALID_APPWIDGET_ID
        if (id == AppWidgetManager.INVALID_APPWIDGET_ID) {
            finish()
            return
        }
        // the widget is always kept: going back simply keeps what was set so far
        setResult(RESULT_OK, Intent().putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, id))
        widgetId = id
        val initial = WidgetUpdater.styleFor(this, id)
        val app = applicationContext
        thread {
            // only a brand-new widget gets its starting style saved; anything already saved,
            // even something this version can't read, is left alone until the person changes it
            if (!Store.has(app, id)) Store.save(app, id, initial)
            WidgetUpdater.update(app, id)
            Ticker.schedule(app)
        }
        setContent { AppTheme { EditorScreen(id, initial, onStyle = { latest = it }, onDone = { finish() }) } }
    }
}

private val textPresets = listOf(
    "{time:HH:mm}", "{time:h:mm a}", "{time:HH}\n{time:mm}", "{date:EEEE, d MMMM}", "{date:EEE d MMM}",
    "{date:dd.MM.yyyy}", "{date:EEEE}", "Week {date:w}", "{battery}%", "{battery}% {charging}",
    "Alarm {alarm:EEE HH:mm}", "{network}", "{storage-free} free",
)

private const val FORMAT_HELP = """Codes for {time:…}, {date:…} and {alarm:…}
HH  hour 00–23      H  hour 0–23
hh  hour 01–12      h  hour 1–12
mm  minutes         a  AM / PM
EEEE  Wednesday     EEE  Wed     EEEEE  W
d  16    dd  16     D  day of the year
MMMM  December (inside a date, e.g. Polish "grudnia")
LLLL  December (on its own, e.g. Polish "grudzień")
MMM  Dec    MM  12    yyyy  2026    yy  26
w  week of the year    Q  quarter
Words outside the braces show as they are.
{{ and }} show a brace. A new line (or \n) starts a new line.
Seconds work but the widget redraws once a minute."""

@Composable
fun EditorScreen(id: Int, initial: WidgetStyle, onStyle: (WidgetStyle) -> Unit, onDone: () -> Unit) {
    val ctx = LocalContext.current
    val app = ctx.applicationContext
    val scope = rememberCoroutineScope()
    var style by remember { mutableStateOf(initial) }
    var tab by rememberSaveable { mutableIntStateOf(0) }
    var fontsVersion by remember { mutableIntStateOf(0) }
    var importFor by remember { mutableIntStateOf(0) }
    var menu by remember { mutableStateOf(false) }
    var previewBg by rememberSaveable { mutableIntStateOf(0) }
    val kind = remember { WidgetUpdater.kindOf(ctx, id) }
    val size = remember { WidgetUpdater.sizeDp(ctx, id) }
    val density = LocalDensity.current.density

    // save and redraw the real widget shortly after each change
    var history by remember { mutableStateOf(false) }
    LaunchedEffect(style) {
        if (style === initial) return@LaunchedEffect   // opening the editor changes nothing
        onStyle(style)
        delay(300)
        withContext(Dispatchers.IO) {
            Store.save(app, id, style)
            WidgetUpdater.update(app, id)
        }
    }

    val snapNow by produceState(0L) {
        while (true) {
            delay(15_000L)
            value = System.currentTimeMillis()
        }
    }
    val now by produceState(ZonedDateTime.now()) {
        while (true) {
            delay(60_000L - System.currentTimeMillis() % 60_000L + 100L)
            value = ZonedDateTime.now()
        }
    }
    val snap = remember(snapNow) { Renderer.snapshotFor(app) }
    var fits by remember { mutableStateOf(true) }
    // how much the preview is enlarged over the real widget, set by the space the preview gets
    var zoom by remember { mutableFloatStateOf(1f) }
    // zoomed into the content: how far, and the widget point (as fractions) at the preview's center
    var view by remember { mutableStateOf(PreviewView()) }
    val preview by produceState<Shown?>(null, style, now, fontsVersion, snapNow, zoom, view) {
        val v = view
        kotlinx.coroutines.delay(30)   // while pinching, only the last position is drawn
        value = withContext(Dispatchers.Default) {
            runCatching {
                fits = Renderer.fits(app, style, now, (size.first * density).roundToInt(), (size.second * density).roundToInt(), density)
                // drawn at the size it's shown, so the enlarged preview stays sharp
                var d = density * zoom
                val px = size.first * size.second * d * d
                if (px > 6_000_000f) d *= kotlin.math.sqrt(6_000_000f / px)
                val outW = (size.first * d).roundToInt()
                val outH = (size.second * d).roundToInt()
                // zoomed: drawn again at the zoomed size, only the part that shows
                val dz = d * v.zoom
                val fw = (size.first * dz).roundToInt()
                val fh = (size.second * dz).roundToInt()
                val x = (v.cx * fw - outW / 2f).roundToInt().coerceIn(0, max(0, fw - outW))
                val y = (v.cy * fh - outH / 2f).roundToInt().coerceIn(0, max(0, fh - outH))
                Shown(Renderer.render(app, style, now, fw, fh, dz, x, y, outW, outH), v)
            }.getOrNull()
        }
    }

    var layouts by remember { mutableStateOf(false) }
    var saving by remember { mutableStateOf(false) }
    var layoutsVersion by remember { mutableIntStateOf(0) }
    var exportName by remember { mutableStateOf("") }
    var exportStyle by remember { mutableStateOf<WidgetStyle?>(null) }
    var exportAsk by remember { mutableStateOf(false) }
    var exportFonts by remember { mutableStateOf(true) }
    val exporter = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/octet-stream")) { uri ->
        val st = exportStyle
        if (uri != null && st != null) scope.launch {
            val r = withContext(Dispatchers.IO) { runCatching { Layouts.export(app, exportName, st, uri, exportFonts) } }
            Toast.makeText(ctx, if (r.isSuccess) "Exported $exportName" else (r.exceptionOrNull()?.message ?: "Couldn't export"), Toast.LENGTH_SHORT).show()
        }
    }
    fun exportLayout(name: String, st: WidgetStyle) {
        exportName = name
        exportStyle = st
        exportAsk = true
    }
    if (exportAsk) {
        ExportDialog(exportName, exportFonts, onDismiss = { exportAsk = false }) { fonts ->
            exportFonts = fonts
            exportAsk = false
            exporter.launch(exportName.replace(Regex("[^A-Za-z0-9 ._()-]"), "_") + ".typeclock")
        }
    }
    val layoutImporter = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
        if (uris.isNotEmpty()) scope.launch {
            val results = withContext(Dispatchers.IO) { uris.map { u -> runCatching { Layouts.import(app, u, "Imported layout") } } }
            val ok = results.mapNotNull { it.getOrNull() }
            val bad = results.mapNotNull { it.exceptionOrNull()?.message }
            fontsVersion++
            layoutsVersion++
            layouts = ok.isNotEmpty()
            Toast.makeText(
                ctx,
                (if (ok.isNotEmpty()) "Added " + ok.joinToString(", ") + ". " else "") + bad.distinct().joinToString(" "),
                Toast.LENGTH_LONG,
            ).show()
        }
    }
    val importer = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) scope.launch {
            val result = withContext(Dispatchers.IO) { runCatching { Fonts.import(app, uri) } }
            result.onSuccess { ref ->
                fontsVersion++
                style = style.copy(sections = style.sections.mapIndexed { i, x -> if (i == importFor) x.withFont(ref) else x })
                Toast.makeText(ctx, "Font added: ${Fonts.label(app, ref)}", Toast.LENGTH_SHORT).show()
            }.onFailure { Toast.makeText(ctx, it.message ?: "Couldn't add that font", Toast.LENGTH_LONG).show() }
        }
    }

    if (history) {
        HistoryDialog(id, onDismiss = { history = false }) { style = it; history = false }
    }
    if (saving) {
        SaveLayoutDialog(onDismiss = { saving = false }) { name ->
            val n = name.trim().ifBlank { "Layout" }
            val exists = n in Layouts.names(app)
            Layouts.put(app, n, style)
            layoutsVersion++
            saving = false
            Toast.makeText(ctx, if (exists) "Replaced layout $n" else "Saved layout $n", Toast.LENGTH_SHORT).show()
        }
    }
    if (layouts) {
        LayoutsDialog(
            layoutsVersion,
            onDismiss = { layouts = false },
            onApply = { st -> style = st; layouts = false },
            onExport = { n, st -> exportLayout(n, st) },
            onImport = { layoutImporter.launch(arrayOf("*/*")) },
            onChanged = { layoutsVersion++ },
        )
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("${kind.title} widget") },
                navigationIcon = { IconButton(onClick = onDone) { Icon(painterResource(R.drawable.ic_fluent_arrow_left_24_regular), "Back") } },
                actions = {
                    TextButton(onClick = onDone) { Text("Done") }
                    IconButton(onClick = { menu = true }) { Icon(painterResource(R.drawable.ic_fluent_more_vertical_24_regular), "More") }
                    DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                        DropdownMenuItem(text = { Text("Copy style") }, onClick = {
                            menu = false
                            ctx.getSystemService(ClipboardManager::class.java)
                                ?.setPrimaryClip(ClipData.newPlainText("Typeclock style", StyleJson.encode(style)))
                            Toast.makeText(ctx, "Style copied. Paste it into another widget.", Toast.LENGTH_SHORT).show()
                        })
                        DropdownMenuItem(text = { Text("Paste style") }, onClick = {
                            menu = false
                            val clip = ctx.getSystemService(ClipboardManager::class.java)?.primaryClip
                            val text = clip?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.coerceToText(ctx)?.toString()
                            val pasted = text?.let { StyleJson.decode(it) }
                            if (pasted != null) style = pasted
                            else Toast.makeText(ctx, "The clipboard doesn't hold a Typeclock style", Toast.LENGTH_SHORT).show()
                        })
                        DropdownMenuItem(text = { Text("Save as layout") }, onClick = { menu = false; saving = true })
                        DropdownMenuItem(text = { Text("Layouts") }, onClick = { menu = false; layouts = true })
                        DropdownMenuItem(text = { Text("Export this widget") }, onClick = {
                            menu = false
                            exportLayout("${kind.title} widget", style)
                        })
                        DropdownMenuItem(text = { Text("Import layout") }, onClick = { menu = false; layoutImporter.launch(arrayOf("*/*")) })
                        DropdownMenuItem(text = { Text("Earlier versions") }, onClick = {
                            menu = false
                            history = true
                        })
                        DropdownMenuItem(text = { Text("Reset to default") }, onClick = {
                            menu = false
                            style = defaultStyle(kind)
                        })
                    }
                },
            )
        },
    ) { pad ->
        Column(Modifier.padding(pad).fillMaxSize().imePadding()) {
            PreviewArea(preview, view, size, previewBg, onZoom = { zoom = it }, onView = { view = it }) { previewBg = it }
            if (!fits) {
                Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        "Too big for the widget, so the edges are cut off.",
                        Modifier.weight(1f),
                        color = MaterialTheme.colorScheme.error,
                        style = MaterialTheme.typography.bodySmall,
                    )
                    TextButton(onClick = { style = style.copy(layout = style.layout.copy(scaleMode = ScaleMode.SHRINK)) }) { Text("Shrink to fit") }
                }
            }
            val sections = style.sections
            val layoutTab = sections.size
            val shown = tab.coerceIn(0, layoutTab)
            fun setSections(list: List<ElementStyle>) { style = style.copy(sections = list) }
            ScrollableTabRow(selectedTabIndex = shown, edgePadding = 8.dp) {
                sections.forEachIndexed { i, sec ->
                    Tab(selected = shown == i, onClick = { tab = i }, text = { Text(sectionTitle(sec, i), maxLines = 1) })
                }
                Tab(selected = shown == layoutTab, onClick = { tab = layoutTab }, text = { Text("Layout") })
                Tab(selected = false, enabled = sections.size < MAX_SECTIONS, onClick = {
                    setSections(sections + newSection(sections.lastOrNull()))
                    tab = sections.size
                }, text = {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(painterResource(R.drawable.ic_fluent_add_24_regular), null, Modifier.size(18.dp))
                        Text("Add", Modifier.padding(start = 4.dp))
                    }
                })
            }
            Column(Modifier.weight(1f).verticalScroll(rememberScrollState())) {
                Spacer(Modifier.height(6.dp))
                if (shown < layoutTab) {
                    val i = shown
                    key(i, sections.size) {
                        ElementEditor(sections[i], i, sections.size, fontsVersion, now, snap, style.layout.gap,
                            onChange = { e -> setSections(style.sections.mapIndexed { k, x -> if (k == i) e else x }) },
                            onImport = { importFor = i; importer.launch(arrayOf("*/*")) },
                            onMove = { d ->
                                val j = i + d
                                if (j in sections.indices) {
                                    val list = sections.toMutableList()
                                    list[i] = sections[j]; list[j] = sections[i]
                                    setSections(list); tab = j
                                }
                            },
                            onDuplicate = {
                                if (sections.size < MAX_SECTIONS) {
                                    val list = sections.toMutableList()
                                    list.add(i + 1, sections[i].copy(name = "", placement = Placement.NEW_ROW))
                                    setSections(list); tab = i + 1
                                }
                            },
                            onDelete = {
                                setSections(sections.filterIndexed { k, _ -> k != i })
                                tab = (i - 1).coerceAtLeast(0)
                            },
                        )
                    }
                } else {
                    LayoutEditor(style.layout) { style = style.copy(layout = it) }
                }
                Spacer(Modifier.height(40.dp))
            }
        }
    }
}

fun ElementStyle.withFont(ref: String) = copy(font = ref, ttcIndex = 0, axes = emptyMap(), features = emptyMap(), stretch = null)

private val previewBackgrounds = listOf("Dark", "Light", "Colorful")

/** How far the preview is zoomed into the widget, and the widget point (as fractions) at its center. */
data class PreviewView(val zoom: Float = 1f, val cx: Float = 0.5f, val cy: Float = 0.5f) {
    /** Keeps the view inside the widget. */
    fun clamped(): PreviewView {
        val z = zoom.coerceIn(1f, MAX_ZOOM)
        val half = 0.5f / z
        return PreviewView(z, cx.coerceIn(half, 1f - half), cy.coerceIn(half, 1f - half))
    }
}

/** A drawn preview and the view it was drawn for. */
class Shown(val bmp: Bitmap, val view: PreviewView)

const val MAX_ZOOM = 8f

@Composable
internal fun PreviewArea(
    shown: Shown?, view: PreviewView, size: Pair<Float, Float>, bg: Int,
    onZoom: (Float) -> Unit, onView: (PreviewView) -> Unit, onBg: (Int) -> Unit,
) {
    val brush = when (bg) {
        1 -> Brush.linearGradient(listOf(Color(0xFFECEFF4), Color(0xFFCFD8E3)))
        2 -> Brush.linearGradient(listOf(Color(0xFF3A1C71), Color(0xFFD76D77), Color(0xFFFFAF7B)))
        else -> Brush.linearGradient(listOf(Color(0xFF1B2430), Color(0xFF0E1116)))
    }
    val ctx = LocalContext.current
    val prefs = remember { ctx.getSharedPreferences("editor", android.content.Context.MODE_PRIVATE) }
    // 1 = fit the screen's width (and 45% of its height); dragging the bar changes it
    var scale by remember { mutableFloatStateOf(prefs.getFloat("previewScale", 1f)) }
    fun save() = prefs.edit().putFloat("previewScale", scale).apply()
    val screenH = LocalConfiguration.current.screenHeightDp.toFloat()
    val fitMaxH = (screenH * 0.45f).dp
    val ratio = (size.first / size.second).coerceIn(0.1f, 20f)
    val pxPerDp = LocalDensity.current.density
    val latest by rememberUpdatedState(view)
    Column(Modifier.fillMaxWidth().background(brush).padding(start = 8.dp, end = 8.dp, top = 8.dp)) {
        BoxWithConstraints(Modifier.fillMaxWidth()) {
            var fw = maxWidth
            var fh = fw / ratio
            if (fh > fitMaxH) { fh = fitMaxH; fw = fh * ratio }
            // the preview can grow until it's 85% of the screen's height, or shrink to a third
            val maxScale = max(1f, screenH * 0.85f / fh.value)
            val sc = scale.coerceIn(0.3f, maxScale)
            val w = fw * sc
            val h = fh * sc
            val z = w.value / size.first
            LaunchedEffect(z) { onZoom(z) }
            val fitH by rememberUpdatedState(fh.value)
            val top by rememberUpdatedState(maxScale)
            Box(
                Modifier.fillMaxWidth().then(if (w > maxWidth) Modifier.horizontalScroll(rememberScrollState()) else Modifier),
                contentAlignment = Alignment.Center,
            ) {
                Box(
                    Modifier.size(w, h).clipToBounds().border(1.dp, Color(0x55FFFFFF))
                        .pointerInput(Unit) { detectTapGestures(onDoubleTap = { onView(PreviewView()) }) }
                        .pointerInput(Unit) {
                            // pinch zooms into the widget around the fingers; a drag moves around it
                            detectTransformGestures { centroid, pan, zoomBy, _ ->
                                val v = latest
                                val pw = this.size.width.toFloat()
                                val ph = this.size.height.toFloat()
                                val nz = (v.zoom * zoomBy).coerceIn(1f, MAX_ZOOM)
                                val ux = v.cx + (centroid.x - pw / 2f) / (v.zoom * pw)
                                val uy = v.cy + (centroid.y - ph / 2f) / (v.zoom * ph)
                                val next = PreviewView(
                                    nz,
                                    ux - (centroid.x - pw / 2f) / (nz * pw) - pan.x / (nz * pw),
                                    uy - (centroid.y - ph / 2f) / (nz * ph) - pan.y / (nz * ph),
                                ).clamped()
                                if (next != v) onView(next)
                            }
                        },
                ) {
                    if (shown != null) {
                        // until the new drawing is ready, the last one is moved and scaled to match
                        val b = shown.view
                        Image(
                            shown.bmp.asImageBitmap(), "Widget preview",
                            Modifier.fillMaxSize().graphicsLayer {
                                val k = view.zoom / b.zoom
                                scaleX = k; scaleY = k
                                translationX = (b.cx - view.cx) * view.zoom * this.size.width
                                translationY = (b.cy - view.cy) * view.zoom * this.size.height
                            },
                            contentScale = ContentScale.Fit,
                        )
                    }
                    if (view.zoom > 1.01f) {
                        Surface(
                            onClick = { onView(PreviewView()) },
                            shape = RoundedCornerShape(14.dp),
                            color = Color(0xCC000000),
                            contentColor = Color.White,
                            modifier = Modifier.align(Alignment.TopEnd).padding(6.dp),
                        ) {
                            Text("${fmtNum(view.zoom, 1)}×  Whole widget", Modifier.padding(horizontal = 10.dp, vertical = 5.dp), fontSize = 12.sp)
                        }
                    }
                }
            }
            Spacer(Modifier.height(h))
            // drag bar under the preview resizes it
            Box(
                Modifier.fillMaxWidth().padding(top = h).height(26.dp)
                    .pointerInput(Unit) {
                        detectVerticalDragGestures(onDragEnd = { save() }) { change, dy ->
                            change.consume()
                            val cur = scale.coerceIn(0.3f, top) * fitH
                            scale = ((cur + dy / pxPerDp) / fitH).coerceIn(0.3f, top)
                        }
                    },
                contentAlignment = Alignment.Center,
            ) {
                Box(Modifier.size(width = 44.dp, height = 5.dp).background(Color(0x88FFFFFF), RoundedCornerShape(3.dp)))
            }
        }
        // readable on each backdrop: dark letters on the light one, light letters on the others
        val ink = if (bg == 1) Color(0xDD000000) else Color(0xEEFFFFFF)
        Row(Modifier.padding(bottom = 6.dp), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
            previewBackgrounds.forEachIndexed { i, name ->
                FilterChip(
                    selected = bg == i, onClick = { onBg(i) }, label = { Text(name, fontSize = 12.sp) },
                    colors = FilterChipDefaults.filterChipColors(labelColor = ink),
                    border = FilterChipDefaults.filterChipBorder(enabled = true, selected = bg == i, borderColor = ink.copy(alpha = 0.6f)),
                )
            }
            Text("Pinch to zoom", fontSize = 11.sp, color = ink.copy(alpha = 0.75f), modifier = Modifier.weight(1f))
        }
    }
}

/**
 * Colors the text field's markup: style tags as filled pills, variables in the accent color, so the
 * two never look alike. The text itself doesn't change.
 */
private class Markup(val tags: Set<String>, val tagBg: Color, val tagFg: Color, val varFg: Color) : VisualTransformation {
    override fun filter(text: AnnotatedString): TransformedText {
        val b = AnnotatedString.Builder(text.text)
        MARKUP.findAll(text.text).forEach { m ->
            val v = m.value
            if (v == "{{" || v == "}}") return@forEach
            val body = v.substring(1, v.length - 1).trim()
            val name = body.removePrefix("/").trim().lowercase()
            val style = if (':' !in body && name in tags) SpanStyle(background = tagBg, color = tagFg, fontWeight = FontWeight.Bold)
            else SpanStyle(color = varFg)
            b.addStyle(style, m.range.first, m.range.last + 1)
        }
        return TransformedText(b.toAnnotatedString(), OffsetMapping.Identity)
    }
    override fun equals(other: Any?) = other is Markup && other.tags == tags && other.tagBg == tagBg && other.varFg == varFg
    override fun hashCode() = tags.hashCode()
}

private val MARKUP = Regex("\\{\\{|\\}\\}|\\{[^{}]*\\}")

/** A style's name drawn as a tag, the same way it shows in the text. */
@Composable
private fun StyleTagChip(name: String, onClick: () -> Unit) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(6.dp),
        color = MaterialTheme.colorScheme.tertiaryContainer,
        contentColor = MaterialTheme.colorScheme.onTertiaryContainer,
    ) {
        Text("{$name}", Modifier.padding(horizontal = 10.dp, vertical = 6.dp), fontWeight = FontWeight.Bold, style = MaterialTheme.typography.bodyMedium)
    }
}

@Composable
fun ElementEditor(
    s: ElementStyle,
    index: Int,
    count: Int,
    fontsVersion: Int,
    now: ZonedDateTime,
    snap: () -> DeviceSnapshot,
    sharedGap: Float,
    onChange: (ElementStyle) -> Unit,
    onImport: () -> Unit,
    onMove: (Int) -> Unit,
    onDuplicate: () -> Unit,
    onDelete: () -> Unit,
    startTab: String? = null,
) {
    val ctx = LocalContext.current
    var showFormats by remember { mutableStateOf(false) }
    var showVars by remember { mutableStateOf(false) }
    var showSymbols by remember { mutableStateOf(false) }
    var confirmDelete by remember { mutableStateOf(false) }
    var styleTab by remember(index) { mutableStateOf(startTab) }   // null = Master
    var renaming by remember(index) { mutableStateOf<String?>(null) }
    val styles = Tags.listed(s)
    val sectionFamily = remember(s.font, s.ttcIndex, fontsVersion) { FontFamily(Fonts.base(ctx, s.font, s.ttcIndex)) }

    // the text field's state lives here, so the style + button can wrap what's selected
    var field by remember(index) { mutableStateOf(TextFieldValue(s.text, TextRange(s.text.length))) }
    LaunchedEffect(s.text) {
        if (s.text != field.text) field = TextFieldValue(s.text, TextRange(s.text.length))
    }
    fun cur() = if (field.text == s.text) field else TextFieldValue(s.text, TextRange(s.text.length))
    // adds at the cursor (or the end) and never removes anything already there, even selected text
    fun insert(token: String) {
        val c = cur()
        val at = c.selection.max.coerceIn(0, c.text.length)
        val before = c.text.getOrNull(at - 1)
        val after = c.text.getOrNull(at)
        val add = (if (before != null && !before.isWhitespace()) " " else "") + token +
            (if (after != null && !after.isWhitespace()) " " else "")
        val t = c.text.substring(0, at) + add + c.text.substring(at)
        field = TextFieldValue(t, TextRange(at + add.length))
        onChange(s.copy(text = t))
    }
    // wraps the selected text in {name}…{/name}, or adds an empty pair at the cursor
    fun wrap(name: String, base: ElementStyle = s) {
        val c = cur()
        val a = c.selection.min.coerceIn(0, c.text.length)
        val z = c.selection.max.coerceIn(0, c.text.length)
        val on = "{$name}"
        val off = "{/$name}"
        val t = c.text.substring(0, a) + on + c.text.substring(a, z) + off + c.text.substring(z)
        field = TextFieldValue(t, if (a == z) TextRange(a + on.length) else TextRange(a, z + on.length + off.length))
        onChange(base.copy(text = t))
    }
    // a picked symbol goes in exactly as it is; a brace is doubled so it shows as a brace
    fun insertSymbol(cp: Int) {
        val ch = String(Character.toChars(cp)).let { if (it == "{" || it == "}") it + it else it }
        val c = cur()
        val at = c.selection.max.coerceIn(0, c.text.length)
        val t = c.text.substring(0, at) + ch + c.text.substring(at)
        field = TextFieldValue(t, TextRange(at + ch.length))
        onChange(s.copy(text = t))
    }

    // ---- the whole section ----
    Section("Section", initiallyOpen = true) {
        OutlinedTextField(
            value = s.name,
            onValueChange = { onChange(s.copy(name = it)) },
            label = { Text("Name") },
            placeholder = { Text("Section ${index + 1}") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
        )
        if (index > 0) {
            Choice(
                "Place it",
                listOf(Placement.NEW_ROW to "New row", Placement.NEXT_TO to "Next to previous", Placement.ON_TOP to "On top of previous"),
                s.placement,
            ) { onChange(s.copy(placement = it)) }
            if (s.placement != Placement.ON_TOP && s.anchor == null) {
                ValueSlider(
                    if (s.placement == Placement.NEW_ROW) "Gap above" else "Gap before",
                    s.gapBefore ?: sharedGap, -60f..120f, decimals = 0, unit = " dp",
                    onChange = { onChange(s.copy(gapBefore = it)) },
                )
            }
        }
        SwitchRow("Anchor to a point", s.anchor != null) { onChange(s.copy(anchor = if (it) 50f else null)) }
        s.anchor?.let { a ->
            ValueSlider("Anchor", a, 0f..100f, decimals = 1, unit = "% of width", default = 50f, onChange = { onChange(s.copy(anchor = it)) })
        }
        Choice("Line up", listOf(Align.START to "Left", Align.CENTER to "Center", Align.END to "Right"), s.align) { onChange(s.copy(align = it)) }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            TextButton(onClick = { onMove(-1) }, enabled = index > 0) { Text("Earlier") }
            TextButton(onClick = { onMove(1) }, enabled = index < count - 1) { Text("Later") }
            TextButton(onClick = onDuplicate, enabled = count < MAX_SECTIONS) { Text("Duplicate") }
            TextButton(onClick = { confirmDelete = true }, enabled = count > 1) { Text("Delete") }
        }
    }
    if (confirmDelete) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            title = { Text("Delete ${sectionTitle(s, index)}?") },
            confirmButton = { TextButton(onClick = { confirmDelete = false; onDelete() }) { Text("Delete") } },
            dismissButton = { TextButton(onClick = { confirmDelete = false }) { Text("Cancel") } },
        )
    }

    Section("Text", initiallyOpen = true) {
        SwitchRow("Show this section", s.visible) { onChange(s.copy(visible = it)) }
        val err = remember(s.text, styles) { Template.error(s.text, styles) }
        val shows = Tags.render(s, now, snap)
        val markup = Markup(
            styles.toSet(),
            MaterialTheme.colorScheme.tertiaryContainer, MaterialTheme.colorScheme.onTertiaryContainer, MaterialTheme.colorScheme.primary,
        )
        OutlinedTextField(
            value = field,
            onValueChange = { field = it; if (it.text != s.text) onChange(s.copy(text = it.text)) },
            isError = err != null,
            supportingText = {
                Text(
                    err ?: when {
                        shows == null -> "Hidden now: its variables are empty"
                        shows.isEmpty() -> "Type words, add variables, or both"
                        else -> "Shows: " + Template.plain(shows).replace("\n", " ↵ ")
                    },
                )
            },
            textStyle = MaterialTheme.typography.bodyLarge.copy(fontFamily = sectionFamily),
            visualTransformation = markup,
            modifier = Modifier.fillMaxWidth(),
            maxLines = 5,
        )
        if (styles.isNotEmpty()) {
            Text("Styles", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                styles.forEach { name -> StyleTagChip(name) { wrap(name); styleTab = name } }
            }
        }
        Row {
            TextButton(onClick = { showVars = !showVars }) { Text(if (showVars) "Hide variables" else "Variables") }
            TextButton(onClick = { showSymbols = true }) { Text("Symbols") }
            TextButton(onClick = { showFormats = !showFormats }) { Text("Format codes") }
        }
        if (showSymbols) {
            SymbolPicker(s.font, s.ttcIndex, fontsVersion, onPick = { insertSymbol(it) }, onDismiss = { showSymbols = false })
        }
        if (showVars) {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                textPresets.forEach { p -> SuggestionChip(onClick = { insert(p) }, label = { Text(p.replace("\n", "↵")) }) }
            }
            VariableList("", now, snap) { insert(it) }
        }
        if (showFormats) {
            Text(FORMAT_HELP, style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace))
        }
    }

    Section("Position and size") {
        Choice(
            "Size it by",
            listOf(BoxMode.FONT to "Font spacing", BoxMode.LETTERS to "The letters", BoxMode.LINE to "Full line"),
            s.box,
        ) { onChange(s.copy(boxMode = it)) }
        ValueSlider("Line height", s.lineHeight, 0.4f..2.5f, decimals = 2, unit = "×", default = 1f,
            onChange = { onChange(s.copy(lineHeight = it)) })
        ValueSlider("Rotate", s.rotation, -180f..180f, decimals = 0, unit = "°", default = 0f, onChange = { onChange(s.copy(rotation = it)) })
        ValueSlider("Nudge right", s.offsetX, -300f..300f, decimals = 0, unit = " dp", default = 0f, onChange = { onChange(s.copy(offsetX = it)) })
        ValueSlider("Nudge down", s.offsetY, -300f..300f, decimals = 0, unit = " dp", default = 0f, onChange = { onChange(s.copy(offsetY = it)) })
    }

    Section("Background") {
        val on = android.graphics.Color.alpha(s.boxColor) > 0
        SwitchRow("Background", on) { onChange(s.copy(boxColor = if (it) 0x66000000 else 0)) }
        if (on) {
            ColorRow("Color", s.boxColor) { onChange(s.copy(boxColor = it)) }
            ValueSlider("Padding left and right", s.boxPadX, 0f..60f, decimals = 0, unit = " dp", default = 10f, onChange = { onChange(s.copy(boxPadX = it)) })
            ValueSlider("Padding top and bottom", s.boxPadY, 0f..60f, decimals = 0, unit = " dp", default = 4f, onChange = { onChange(s.copy(boxPadY = it)) })
            ValueSlider("Corner radius", s.boxRadius, 0f..80f, decimals = 0, unit = " dp", default = 12f, onChange = { onChange(s.copy(boxRadius = it)) })
        }
    }

    // ---- styles: Master is the section's own look; each other tab is a style for tagged text ----
    val tab = styleTab?.takeIf { it in styles }
    val tabs = listOf<String?>(null) + styles
    Spacer(Modifier.height(8.dp))
    ScrollableTabRow(selectedTabIndex = tabs.indexOf(tab).coerceAtLeast(0), edgePadding = 12.dp) {
        tabs.forEach { name ->
            Tab(selected = tab == name, onClick = { styleTab = name }, text = { Text(name ?: "Master", maxLines = 1) })
        }
        Tab(selected = false, onClick = {
            val n = Tags.freeName(s)
            wrap(n, s.copy(tags = s.tags + TagStyle(n)))
            styleTab = n
        }, icon = { Icon(painterResource(R.drawable.ic_fluent_add_24_regular), "New style") })
    }
    if (tab != null) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("{$tab}", Modifier.weight(1f), fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.tertiary)
            TextButton(onClick = { renaming = tab }) { Text("Rename") }
            TextButton(onClick = { onChange(Tags.delete(s, tab)); styleTab = null }) { Text("Delete") }
        }
        StyleGroups(Tags.look(s, tab), fontsVersion, onImport) { onChange(Tags.withLook(s, tab, it)) }
    } else {
        StyleGroups(s, fontsVersion, onImport, onChange)
    }

    renaming?.let { old ->
        var v by remember(old) { mutableStateOf(old) }
        val err = if (v == old) null else Tags.nameError(s, v, old)
        AlertDialog(
            onDismissRequest = { renaming = null },
            title = { Text("Rename {$old}") },
            text = {
                OutlinedTextField(
                    value = v,
                    onValueChange = { v = it.trim().lowercase() },
                    singleLine = true,
                    isError = err != null,
                    supportingText = { err?.let { Text(it) } },
                )
            },
            confirmButton = {
                TextButton(enabled = err == null, onClick = {
                    if (v != old) { onChange(Tags.rename(s, old, v)); styleTab = v }
                    renaming = null
                }) { Text("Rename") }
            },
            dismissButton = { TextButton(onClick = { renaming = null }) { Text("Cancel") } },
        )
    }
}

/**
 * One style's settings, in two groups. Font features are what the font itself draws: which font,
 * its size, weight, width, italic, axes, spacing and case. Font effects are drawn onto the letters
 * by the phone: color, opacity, fake bold, slant, outline and shadow.
 */
@Composable
private fun StyleGroups(t: ElementStyle, fontsVersion: Int, onImport: () -> Unit, onChange: (ElementStyle) -> Unit) {
    val ctx = LocalContext.current
    val info = remember(t.font, t.ttcIndex, fontsVersion) { Fonts.info(ctx, t.font, t.ttcIndex) }
    var picking by remember { mutableStateOf(false) }

    Section("Font features", initiallyOpen = true) {
        val family = remember(t.font, t.ttcIndex, fontsVersion) { FontFamily(Fonts.base(ctx, t.font, t.ttcIndex)) }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(Fonts.label(ctx, t.font, t.ttcIndex), style = MaterialTheme.typography.bodySmall)
                if (Fonts.missing(ctx, t.font)) {
                    Text("Not on this phone. Showing " + Fonts.label(ctx, t.fallbackFont ?: "sys:sans-serif") + ".",
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
                }
                Text("12:45 Wed", fontFamily = family, fontSize = 26.sp, maxLines = 1)
            }
            Button(onClick = { picking = true }) { Text("Change") }
        }
        val faces = info?.faceCount ?: 1
        if (faces > 1) {
            ValueSlider("Face", t.ttcIndex.toFloat(), 0f..(faces - 1).toFloat(), steps = (faces - 2).coerceAtLeast(0), decimals = 0,
                onChange = { onChange(t.copy(ttcIndex = it.roundToInt(), axes = emptyMap())) })
        }
        ValueSlider("Size", t.size, 4f..240f, unit = " dp", decimals = 0, onChange = { onChange(t.copy(size = it)) })
        val wAxis = info?.axes?.firstOrNull { it.tag == "wght" && it.max > it.min }
        if (wAxis != null) {
            ValueSlider("Weight", t.weight.toFloat(), wAxis.min..wAxis.max, decimals = 0, default = wAxis.default,
                onChange = { onChange(t.copy(weight = it.roundToInt())) })
        } else {
            ValueSlider("Weight", t.weight.toFloat(), 100f..900f, steps = 7, decimals = 0, default = 400f,
                onChange = { onChange(t.copy(weight = it.roundToInt())) })
        }
        StretchControls(t, info, fontsVersion, onChange)
        SwitchRow("Italic", t.italic) { onChange(t.copy(italic = it)) }
        ValueSlider("Letter spacing", t.letterSpacing, -0.3f..1f, decimals = 2, unit = " em", default = 0f,
            onChange = { onChange(t.copy(letterSpacing = it)) })
        Choice("Case", listOf(TextCase.AS_IS to "As is", TextCase.UPPER to "UPPER", TextCase.LOWER to "lower", TextCase.TITLE to "Title"), t.textCase) {
            onChange(t.copy(textCase = it))
        }
        val axes = info?.axes.orEmpty().filter { it.tag != "wght" && it.tag != "ital" && it.tag != "wdth" }
        axes.forEach { a ->
            val range = if (a.max > a.min) a.min..a.max else a.min..(a.min + 1f)
            ValueSlider(
                "${a.name} (${a.tag})", t.axes[a.tag] ?: a.default, range,
                default = a.default,
                decimals = if (a.max - a.min > 20f) 0 else 2,
                onChange = { onChange(t.copy(axes = t.axes + (a.tag to it))) },
            )
        }
        val known = info?.axes.orEmpty().map { it.tag }.toSet()
        t.axes.filterKeys { it !in known }.forEach { (tag, v) ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("'$tag' ${fmtNum(v, 2)}", Modifier.weight(1f), fontFamily = FontFamily.Monospace)
                TextButton(onClick = { onChange(t.copy(axes = t.axes - tag)) }) { Text("Remove") }
            }
        }
    }

    Section("Font effects", initiallyOpen = true) {
        SwitchRow("Fill", t.fillEnabled) { onChange(t.copy(fillEnabled = it)) }
        if (t.fillEnabled) {
            Choice(null, listOf(FillMode.SOLID to "Solid", FillMode.GRADIENT to "Gradient"), t.fillMode) { onChange(t.copy(fillMode = it)) }
            ColorRow(if (t.fillMode == FillMode.GRADIENT) "First color" else "Color", t.color) { onChange(t.copy(color = it)) }
            if (t.fillMode == FillMode.GRADIENT) {
                ColorRow("Second color", t.color2) { onChange(t.copy(color2 = it)) }
                ValueSlider("Angle", t.gradientAngle, 0f..360f, decimals = 0, unit = "°", default = 90f,
                    onChange = { onChange(t.copy(gradientAngle = it)) })
            }
        }
        ValueSlider("Opacity", t.opacity, 0f..1f, decimals = 2, default = 1f, onChange = { onChange(t.copy(opacity = it)) })
        SwitchRow("Fake bold", t.fakeBold) { onChange(t.copy(fakeBold = it)) }
        ValueSlider("Slant", t.slant, -1f..1f, decimals = 2, default = 0f, onChange = { onChange(t.copy(slant = it)) })
        val outline = t.strokeWidth > 0f
        SwitchRow("Outline", outline) { onChange(t.copy(strokeWidth = if (it) 2f else 0f)) }
        if (outline) {
            ValueSlider("Width", t.strokeWidth, 0.5f..20f, decimals = 1, unit = " dp", default = 2f, onChange = { onChange(t.copy(strokeWidth = it)) })
            ColorRow("Color", t.strokeColor) { onChange(t.copy(strokeColor = it)) }
        }
        val shadow = Renderer.hasShadow(t)
        SwitchRow("Shadow or glow", shadow) {
            onChange(if (it) t.copy(shadowRadius = 6f, shadowColor = if (android.graphics.Color.alpha(t.shadowColor) == 0) 0x99000000.toInt() else t.shadowColor)
                else t.copy(shadowRadius = 0f, shadowDx = 0f, shadowDy = 0f))
        }
        if (shadow) {
            ValueSlider("Blur", t.shadowRadius, 0f..25f, decimals = 1, unit = " dp", default = 0f, onChange = { onChange(t.copy(shadowRadius = it)) })
            ValueSlider("Move right", t.shadowDx, -30f..30f, decimals = 1, unit = " dp", default = 0f, onChange = { onChange(t.copy(shadowDx = it)) })
            ValueSlider("Move down", t.shadowDy, -30f..30f, decimals = 1, unit = " dp", default = 0f, onChange = { onChange(t.copy(shadowDy = it)) })
            ColorRow("Color", t.shadowColor) { onChange(t.copy(shadowColor = it)) }
        }
    }

    if (picking) {
        FontPickerDialog(
            current = t.font,
            version = fontsVersion,
            onDismiss = { picking = false },
            onPick = { onChange(t.withFont(it)); picking = false },
            onImport = { picking = false; onImport() },
        )
    }
}

@Composable
fun FontPickerDialog(current: String, version: Int, onDismiss: () -> Unit, onPick: (String) -> Unit, onImport: () -> Unit) {
    val ctx = LocalContext.current
    val mine = remember(version) { Fonts.imported(ctx) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Font") },
        text = {
            LazyColumn(Modifier.heightIn(max = 460.dp)) {
                item { Text("Your fonts", style = MaterialTheme.typography.labelLarge, modifier = Modifier.padding(vertical = 6.dp)) }
                if (mine.isEmpty()) item { Hint("None yet. Add a .ttf or .otf file with \"Add font file\".") }
                items(mine) { ref -> FontRow(ref, ref == current) { onPick(ref) } }
                item { Text("Android fonts", style = MaterialTheme.typography.labelLarge, modifier = Modifier.padding(vertical = 6.dp)) }
                items(Fonts.families.map { "sys:$it" }) { ref -> FontRow(ref, ref == current) { onPick(ref) } }
            }
        },
        confirmButton = { TextButton(onClick = onImport) { Text("Add font file") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Close") } },
    )
}

@Composable
private fun FontRow(ref: String, selected: Boolean, onClick: () -> Unit) {
    val ctx = LocalContext.current
    val family = remember(ref) { FontFamily(Fonts.base(ctx, ref)) }
    Row(Modifier.fillMaxWidth().clickable(onClick = onClick).padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        RadioButton(selected = selected, onClick = onClick)
        Column {
            Text(Fonts.label(ctx, ref), style = MaterialTheme.typography.bodySmall)
            Text("12:45 Wednesday", fontFamily = family, fontSize = 22.sp, maxLines = 1)
        }
    }
}

@Composable
fun LayoutEditor(l: LayoutStyle, onChange: (LayoutStyle) -> Unit) {
    Section("Arrangement", initiallyOpen = true) {
        Choice("Sections side by side or on top line up", listOf(Align.START to "Top", Align.CENTER to "Middle", Align.END to "Bottom"), l.crossAlign) {
            onChange(l.copy(crossAlign = it))
        }
        Hint("Each section's tab says whether it starts a new row, sits next to the previous section, or sits on top of it, and sets its own gap. Each row lines up left, center or right by its first section's Line up setting (Position).")
    }
    Section("Size and place in the widget", initiallyOpen = true) {
        Choice(null, listOf(ScaleMode.FIXED to "Keep my sizes", ScaleMode.SHRINK to "Shrink to fit", ScaleMode.FILL to "Fill the widget"), l.scaleMode) {
            onChange(l.copy(scaleMode = it))
        }
        Hint(
            when (l.scaleMode) {
                ScaleMode.FIXED -> "Sizes stay exactly as set; anything bigger than the widget is cut off."
                ScaleMode.SHRINK -> "Sizes stay as set, but everything shrinks together if the widget is too small."
                ScaleMode.FILL -> "Everything grows or shrinks together to fill the widget; your sizes set the proportions."
            }
        )
        Choice("Across", listOf(Align.START to "Left", Align.CENTER to "Center", Align.END to "Right"), l.hAlign) { onChange(l.copy(hAlign = it)) }
        Choice("Up and down", listOf(Align.START to "Top", Align.CENTER to "Middle", Align.END to "Bottom"), l.vAlign) { onChange(l.copy(vAlign = it)) }
        ValueSlider("Padding", l.padding, 0f..60f, decimals = 0, unit = " dp", default = 8f, onChange = { onChange(l.copy(padding = it)) })
    }
    Section("Background") {
        val on = android.graphics.Color.alpha(l.bgColor) > 0
        SwitchRow("Background", on) { onChange(l.copy(bgColor = if (it) 0x88000000.toInt() else 0)) }
        if (on) {
            ColorRow("Color", l.bgColor) { onChange(l.copy(bgColor = it)) }
            ValueSlider("Corner radius", l.bgRadius, 0f..80f, decimals = 0, unit = " dp", default = 24f, onChange = { onChange(l.copy(bgRadius = it)) })
        }
    }
    Section("When tapped") {
        Choice(
            null,
            listOf(TapAction.ALARMS to "Open alarms", TapAction.CALENDAR to "Open calendar", TapAction.EDIT to "Edit this widget", TapAction.NONE to "Nothing"),
            l.tapAction,
        ) { onChange(l.copy(tapAction = it)) }
    }
}

private fun pct(x: Float): String = (if (x % 1f == 0f) x.roundToInt().toString() else fmtNum(x, 1)) + "%"

/** CSS font-stretch: a width axis if the font has one, else the closest-width face of its family. */
@Composable
private fun StretchControls(s: ElementStyle, info: FontInfo?, fontsVersion: Int, onChange: (ElementStyle) -> Unit) {
    val ctx = LocalContext.current
    val wdAxis = info?.axes?.firstOrNull { it.tag == "wdth" && it.max > it.min }
    val faces = remember(s.font, s.ttcIndex, fontsVersion) { Fonts.widthFaces(ctx, s.font, s.ttcIndex) }
    val own = remember(s.font, s.ttcIndex, fontsVersion) { Fonts.ownWidth(ctx, s.font, s.ttcIndex) }
    val widths = faces.map { it.width }.distinct().sorted()
    val range = if (wdAxis != null) minOf(wdAxis.min, wdAxis.max)..maxOf(wdAxis.min, wdAxis.max) else 50f..200f
    val value = s.stretch ?: own
    // a font with one width can't be stretched (the same as CSS), so the control only shows when it can
    if (wdAxis == null && widths.size < 2) return
    val word = Stretch.keywords.firstOrNull { abs(it.first - value) < 0.05f }?.second
    ValueSlider(if (word != null) "Stretch · $word" else "Stretch", value, range, decimals = 1, unit = "%", default = own,
        onChange = { onChange(s.copy(stretch = if (abs(it - own) < 0.05f) null else it)) })
}

const val MAX_SECTIONS = 20

fun sectionTitle(s: ElementStyle, i: Int): String = s.name.ifBlank { "Section ${i + 1}" }

/** Every variable, grouped, with what it shows right now. Tap one to put it in the text. */
@Composable
private fun VariableList(localeTag: String, now: ZonedDateTime, snap: () -> DeviceSnapshot, onPick: (String) -> Unit) {
    val loc = Formats.locale(localeTag)
    Column(Modifier.fillMaxWidth()) {
        Variables.all.groupBy { it.group }.forEach { (group, vars) ->
            Text(group, style = MaterialTheme.typography.labelLarge, modifier = Modifier.padding(top = 8.dp, bottom = 2.dp))
            vars.forEach { v ->
                val current = Variables.value(v.name, v.defaultArg, now, loc, snap).orEmpty()
                Row(
                    Modifier.fillMaxWidth().clickable { onPick(v.example) }.padding(vertical = 5.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(v.example, fontFamily = FontFamily.Monospace, style = MaterialTheme.typography.bodyMedium)
                        Text(v.description, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Text(
                        current.ifEmpty { "empty now" }.replace("\n", " "),
                        style = MaterialTheme.typography.bodySmall,
                        maxLines = 1,
                        modifier = Modifier.padding(start = 8.dp),
                    )
                }
            }
        }
        Hint("Values refresh when the widget redraws, once a minute.")
    }
}

private fun isPrivateUse(cp: Int) = cp in 0xE000..0xF8FF || cp >= 0xF0000

private fun isMark(cp: Int): Boolean {
    val t = Character.getType(cp)
    return t == Character.NON_SPACING_MARK.toInt() || t == Character.ENCLOSING_MARK.toInt() || t == Character.COMBINING_SPACING_MARK.toInt()
}

private fun blockName(cp: Int): String =
    if (isPrivateUse(cp)) "Icons (private use)"
    else (runCatching { Character.UnicodeBlock.of(cp)?.toString() }.getOrNull() ?: "Other")
        .split('_').joinToString(" ") { w -> w.lowercase(Locale.US).replaceFirstChar { it.titlecase(Locale.US) } }

private fun codeLabel(cp: Int) = "U+" + Integer.toHexString(cp).uppercase(Locale.US).padStart(4, '0')

/** Like an emoji picker, but for the characters the section's own font has. */
@Composable
private fun SymbolPicker(font: String, ttc: Int, fontsVersion: Int, onPick: (Int) -> Unit, onDismiss: () -> Unit) {
    val ctx = LocalContext.current
    val app = ctx.applicationContext
    val family = remember(font, ttc, fontsVersion) { FontFamily(Fonts.base(app, font, ttc)) }
    val chars by produceState<IntArray?>(null, font, ttc, fontsVersion) {
        value = withContext(Dispatchers.Default) { runCatching { Fonts.characters(app, font, ttc) }.getOrDefault(IntArray(0)) }
    }
    var kind by remember { mutableIntStateOf(-1) }   // 0 symbols, 1 icons, 2 everything
    var query by remember { mutableStateOf("") }
    var last by remember { mutableStateOf<Int?>(null) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Symbols in " + Fonts.label(app, font, ttc), maxLines = 2) },
        text = {
            Column {
                val all = chars
                if (all == null) {
                    Text("Reading the font…")
                } else {
                    val symbols = remember(all) { all.filter { !Character.isLetterOrDigit(it) && !isPrivateUse(it) && !isMark(it) } }
                    val icons = remember(all) { all.filter { isPrivateUse(it) } }
                    val k = if (kind >= 0) kind else if (icons.size > symbols.size) 1 else if (symbols.isNotEmpty()) 0 else 2
                    Choice(null, buildList {
                        add(0 to "Symbols (${symbols.size})")
                        if (icons.isNotEmpty()) add(1 to "Icons (${icons.size})")
                        add(2 to "Everything (${all.size})")
                    }, k) { kind = it }
                    OutlinedTextField(
                        value = query,
                        onValueChange = { query = it },
                        label = { Text("Search by name or code") },
                        placeholder = { Text("star, arrow, U+2605") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    val base = when (k) { 0 -> symbols; 1 -> icons; else -> all.toList() }
                    val q = query.trim()
                    val shown = remember(base, q) {
                        if (q.isEmpty()) base else {
                            val hex = q.removePrefix("U+").removePrefix("u+").toIntOrNull(16)
                            base.filter { cp ->
                                cp == hex || String(Character.toChars(cp)) == q ||
                                    (q.length > 1 && (runCatching { Character.getName(cp) }.getOrNull()?.contains(q, ignoreCase = true) == true))
                            }
                        }
                    }
                    val groups = remember(shown) { shown.groupBy { blockName(it) } }
                    if (shown.isEmpty()) {
                        Text(if (all.isEmpty()) "Couldn't read this font's characters." else "Nothing matches.", Modifier.padding(vertical = 12.dp))
                    }
                    LazyVerticalGrid(
                        columns = GridCells.Adaptive(48.dp),
                        modifier = Modifier.fillMaxWidth().height(340.dp),
                    ) {
                        groups.forEach { (name, cps) ->
                            item(span = { GridItemSpan(maxLineSpan) }) {
                                Text(name, style = MaterialTheme.typography.labelMedium, modifier = Modifier.padding(top = 8.dp, bottom = 2.dp))
                            }
                            items(cps) { cp ->
                                Box(
                                    Modifier.size(48.dp).clickable { onPick(cp); last = cp },
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Text(String(Character.toChars(cp)), fontFamily = family, fontSize = 24.sp, maxLines = 1)
                                }
                            }
                        }
                    }
                    val l = last
                    Text(
                        if (l == null) "Tap a symbol to add it where the cursor is." else
                            "Added " + String(Character.toChars(l)) + "  " + (runCatching { Character.getName(l) }.getOrNull()?.lowercase(Locale.US) ?: "") + " " + codeLabel(l),
                        style = MaterialTheme.typography.bodySmall,
                        modifier = Modifier.padding(top = 6.dp),
                        maxLines = 2,
                    )
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Done") } },
    )
}

/** Styles this widget had before, one a minute at most, to bring one back. */
@Composable
private fun HistoryDialog(id: Int, onDismiss: () -> Unit, onPick: (WidgetStyle) -> Unit) {
    val app = LocalContext.current.applicationContext
    val list = remember { Store.history(app, id).mapNotNull { (t, text) -> StyleJson.decode(text)?.let { t to it } } }
    val fmt = remember { java.time.format.DateTimeFormatter.ofPattern("EEE d MMM, HH:mm") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Earlier versions") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                if (list.isEmpty()) Text("No earlier versions yet. From now on, the style a widget had before each round of changes is kept here.")
                list.forEach { (t, st) ->
                    val whenText = fmt.format(java.time.Instant.ofEpochMilli(t).atZone(java.time.ZoneId.systemDefault()))
                    val what = st.sections.joinToString(" · ") { sectionTitle(it, st.sections.indexOf(it)) }
                    Column(Modifier.fillMaxWidth().clickable { onPick(st) }.padding(vertical = 8.dp)) {
                        Text("Before $whenText", style = MaterialTheme.typography.bodyMedium)
                        Text(what, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 2)
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Close") } },
    )
}

@Composable
private fun SaveLayoutDialog(onDismiss: () -> Unit, onSave: (String) -> Unit) {
    val app = LocalContext.current.applicationContext
    var name by remember { mutableStateOf(Layouts.freeName(app, "My layout")) }
    val exists = name.trim() in Layouts.names(app)
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Save as layout") },
        text = {
            OutlinedTextField(
                value = name,
                onValueChange = { name = it.take(60) },
                label = { Text("Name") },
                supportingText = { Text(if (exists) "A layout with this name gets replaced" else "Saves every section and the layout settings") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
        },
        confirmButton = { TextButton(onClick = { onSave(name) }, enabled = name.isNotBlank()) { Text(if (exists) "Replace" else "Save") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

/** Saved layouts: apply one to this widget, export it to a file, rename or delete it. */
@Composable
private fun LayoutsDialog(
    version: Int,
    onDismiss: () -> Unit,
    onApply: (WidgetStyle) -> Unit,
    onExport: (String, WidgetStyle) -> Unit,
    onImport: () -> Unit,
    onChanged: () -> Unit,
) {
    val app = LocalContext.current.applicationContext
    val names = remember(version) { Layouts.names(app) }
    var deleting by remember { mutableStateOf<String?>(null) }
    var renaming by remember { mutableStateOf<String?>(null) }
    var newName by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Layouts") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                Text("Standard", style = MaterialTheme.typography.labelLarge)
                StandardLayouts.all.forEach { (n, st) ->
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Text(n, Modifier.weight(1f), style = MaterialTheme.typography.titleSmall)
                        TextButton(onClick = { onApply(st) }) { Text("Apply") }
                    }
                }
                Text("Yours", style = MaterialTheme.typography.labelLarge, modifier = Modifier.padding(top = 8.dp))
                if (names.isEmpty()) Text("No saved layouts yet. Use Save as layout in the menu, or import a .typeclock file.")
                names.forEach { n ->
                    val st = remember(n, version) { Layouts.get(app, n) }
                    Column(Modifier.fillMaxWidth().padding(vertical = 6.dp)) {
                        Text(n, style = MaterialTheme.typography.titleSmall)
                        if (st != null) {
                            Text(
                                st.sections.mapIndexed { i, x -> sectionTitle(x, i) }.joinToString(" · "),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 2,
                            )
                        }
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                            TextButton(onClick = { st?.let(onApply) }, enabled = st != null) { Text("Apply") }
                            TextButton(onClick = { st?.let { onExport(n, it) } }, enabled = st != null) { Text("Export") }
                            TextButton(onClick = { renaming = n; newName = n }) { Text("Rename") }
                            TextButton(onClick = { deleting = n }) { Text("Delete") }
                        }
                    }
                }
                Hint("Apply replaces this widget's sections and layout. Earlier versions in the menu brings the previous look back. An exported file carries the imported fonts the layout uses.")
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Close") } },
        dismissButton = { TextButton(onClick = onImport) { Text("Import") } },
    )
    deleting?.let { n ->
        AlertDialog(
            onDismissRequest = { deleting = null },
            title = { Text("Delete layout $n?") },
            text = { Text("Widgets that use it keep their look. Only the saved layout goes away.") },
            confirmButton = { TextButton(onClick = { Layouts.delete(app, n); deleting = null; onChanged() }) { Text("Delete") } },
            dismissButton = { TextButton(onClick = { deleting = null }) { Text("Cancel") } },
        )
    }
    renaming?.let { n ->
        AlertDialog(
            onDismissRequest = { renaming = null },
            title = { Text("Rename layout") },
            text = { OutlinedTextField(value = newName, onValueChange = { newName = it.take(60) }, singleLine = true) },
            confirmButton = {
                TextButton(
                    onClick = {
                        val to = newName.trim()
                        if (to.isNotEmpty() && to != n) Layouts.rename(app, n, if (to in Layouts.names(app)) Layouts.freeName(app, to) else to)
                        renaming = null
                        onChanged()
                    },
                    enabled = newName.isNotBlank(),
                ) { Text("Rename") }
            },
            dismissButton = { TextButton(onClick = { renaming = null }) { Text("Cancel") } },
        )
    }
}

/** Asks whether the export carries its imported fonts, then exports. */
@Composable
fun ExportDialog(name: String, fonts: Boolean, onDismiss: () -> Unit, onExport: (Boolean) -> Unit) {
    var include by remember { mutableStateOf(fonts) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Export $name") },
        text = {
            SwitchRow("Include fonts", include, if (include) "The file carries the imported fonts it uses" else "Smaller file. A phone without the fonts uses close phone fonts") {
                include = it
            }
        },
        confirmButton = { TextButton(onClick = { onExport(include) }) { Text("Export") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

