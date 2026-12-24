package app.typeclock

import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.material3.OutlinedTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.ZonedDateTime
import kotlin.concurrent.thread
import kotlin.math.roundToInt

class MainActivity : ComponentActivity() {
    private val refresh = mutableIntStateOf(0)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent { AppTheme { MainScreen(refresh.intValue) } }
    }

    override fun onResume() {
        super.onResume()
        refresh.intValue++
        val app = applicationContext
        thread {
            WidgetUpdater.updateAll(app)
            Ticker.schedule(app)
        }
    }
}

@Composable
fun MainScreen(refresh: Int) {
    var fonts by remember { mutableStateOf(false) }
    var local by remember { mutableIntStateOf(0) }
    if (fonts) {
        BackHandler { fonts = false }
        FontsScreen(onBack = { fonts = false })
    } else {
        HomeScreen(refresh + local, onFonts = { fonts = true }, onChanged = { local++ })
    }
}

private fun pin(c: Context, cls: Class<*>) {
    val m = AppWidgetManager.getInstance(c)
    if (!m.isRequestPinAppWidgetSupported || !m.requestPinAppWidget(ComponentName(c, cls), null, null)) {
        Toast.makeText(c, "Your home screen doesn't allow this. Long-press the home screen, open Widgets and find Typeclock.", Toast.LENGTH_LONG).show()
    }
}

@Composable
fun HomeScreen(refresh: Int, onFonts: () -> Unit, onChanged: () -> Unit) {
    val ctx = LocalContext.current
    val app = ctx.applicationContext
    val scope = rememberCoroutineScope()
    val ids = remember(refresh) { WidgetUpdater.allIds(ctx).toList() }
    val layouts = remember(refresh) { Layouts.names(app) }
    // a layout waiting for the person to pick which widget gets it
    var choosing by remember { mutableStateOf<Pair<String, WidgetStyle>?>(null) }
    var renaming by remember { mutableStateOf<String?>(null) }
    var deleting by remember { mutableStateOf<String?>(null) }

    fun applyTo(id: Int, name: String, st: WidgetStyle) {
        scope.launch {
            withContext(Dispatchers.IO) {
                Store.save(app, id, st)   // the old look goes into Earlier versions
                WidgetUpdater.update(app, id)
            }
            onChanged()
            Toast.makeText(ctx, "Applied $name. Earlier versions in the widget's editor brings the old look back.", Toast.LENGTH_LONG).show()
        }
    }

    /** One widget: apply now. Several: ask which. None: add a widget that starts with it. */
    fun use(name: String, st: WidgetStyle) {
        val now = WidgetUpdater.allIds(app).toList()
        when (now.size) {
            0 -> {
                Store.setPending(app, st)
                pin(ctx, ClockDateWidget::class.java)
            }
            1 -> applyTo(now[0], name, st)
            else -> choosing = name to st
        }
    }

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
    val importer = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
        if (uris.isNotEmpty()) scope.launch {
            val results = withContext(Dispatchers.IO) { uris.map { u -> runCatching { Layouts.import(app, u, "Imported layout") } } }
            val ok = results.mapNotNull { it.getOrNull() }
            val bad = results.mapNotNull { it.exceptionOrNull()?.message }.distinct()
            onChanged()
            if (bad.isNotEmpty()) Toast.makeText(ctx, bad.joinToString(" "), Toast.LENGTH_LONG).show()
            when {
                ok.size == 1 -> Layouts.get(app, ok[0])?.let { use(ok[0], it) }
                ok.size > 1 -> Toast.makeText(ctx, "Added ${ok.size} layouts to your library", Toast.LENGTH_SHORT).show()
            }
        }
    }

    if (exportAsk) {
        ExportDialog(exportName, exportFonts, onDismiss = { exportAsk = false }) { f ->
            exportFonts = f
            exportAsk = false
            exporter.launch(exportName.replace(Regex("[^A-Za-z0-9 ._()-]"), "_") + ".typeclock")
        }
    }
    choosing?.let { (name, st) ->
        AlertDialog(
            onDismissRequest = { choosing = null },
            title = { Text("Apply $name to which widget?") },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    ids.forEach { id ->
                        WidgetCard(id, refresh, onClick = { choosing = null; applyTo(id, name, st) })
                    }
                }
            },
            confirmButton = { TextButton(onClick = { choosing = null }) { Text("Keep it in the library") } },
        )
    }
    renaming?.let { n ->
        var to by remember(n) { mutableStateOf(n) }
        AlertDialog(
            onDismissRequest = { renaming = null },
            title = { Text("Rename layout") },
            text = { OutlinedTextField(value = to, onValueChange = { to = it.take(60) }, singleLine = true) },
            confirmButton = {
                TextButton(onClick = {
                    val t = to.trim()
                    if (t.isNotEmpty() && t != n) Layouts.rename(app, n, if (t in Layouts.names(app)) Layouts.freeName(app, t) else t)
                    renaming = null; onChanged()
                }, enabled = to.isNotBlank()) { Text("Rename") }
            },
            dismissButton = { TextButton(onClick = { renaming = null }) { Text("Cancel") } },
        )
    }
    deleting?.let { n ->
        AlertDialog(
            onDismissRequest = { deleting = null },
            title = { Text("Delete layout $n?") },
            text = { Text("Widgets that use it keep their look.") },
            confirmButton = { TextButton(onClick = { Layouts.delete(app, n); deleting = null; onChanged() }) { Text("Delete") } },
            dismissButton = { TextButton(onClick = { deleting = null }) { Text("Cancel") } },
        )
    }
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Typeclock") },
                actions = { TextButton(onClick = onFonts) { Text("Fonts") } },
            )
        },
    ) { pad ->
        LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(top = pad.calculateTopPadding() + 4.dp, bottom = pad.calculateBottomPadding() + 24.dp)) {
            item {
                Column(Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
                    Text(
                        if (ids.isEmpty()) "No Typeclock widgets on your home screen yet." else "Your widgets. Tap one to style it.",
                        style = MaterialTheme.typography.bodyLarge,
                    )
                    Text("Add a widget", style = MaterialTheme.typography.labelLarge, modifier = Modifier.padding(top = 12.dp, bottom = 4.dp))
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(onClick = { pin(ctx, ClockDateWidget::class.java) }) { Text("Clock + date") }
                        OutlinedButton(onClick = { pin(ctx, ClockWidget::class.java) }) { Text("Clock") }
                        OutlinedButton(onClick = { pin(ctx, DateWidget::class.java) }) { Text("Date") }
                    }
                    Hint("Or long-press your home screen, open Widgets and find Typeclock. On Android 12 and newer you can also long-press a placed widget and tap its pencil to restyle it.")
                    Button(onClick = { importer.launch(arrayOf("*/*")) }, modifier = Modifier.padding(top = 10.dp)) { Text("Import layout") }
                    Hint(
                        when (ids.size) {
                            0 -> "Pick a .typeclock file and a widget with that look goes on your home screen."
                            1 -> "Pick a .typeclock file and your widget takes its look straight away."
                            else -> "Pick a .typeclock file, then the widget to give it to."
                        },
                    )
                }
            }
            if (Build.VERSION.SDK_INT >= 31 && !Ticker.canExact(ctx)) {
                item {
                    Card(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp)) {
                        Column(Modifier.padding(16.dp)) {
                            Text("Alarms and reminders permission is off", style = MaterialTheme.typography.titleSmall)
                            Hint("Without it the widgets may change minute a few seconds late.")
                            Button(onClick = {
                                ctx.startActivity(
                                    Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM, Uri.parse("package:" + ctx.packageName)),
                                )
                            }) { Text("Allow") }
                        }
                    }
                }
            }
            items(ids) { id ->
                WidgetCard(id, refresh, onClick = {
                    ctx.startActivity(Intent(ctx, EditorActivity::class.java).putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, id))
                })
            }
            item {
                Text(
                    if (layouts.isEmpty()) "Your layouts: none yet. Save one from a widget's editor, or import a file." else "Your layouts",
                    style = MaterialTheme.typography.titleSmall,
                    modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 14.dp, bottom = 2.dp),
                )
            }
            items(layouts, key = { "mine:$it" }) { n ->
                LayoutCard(
                    n, "mine:$n#$refresh", { Layouts.get(app, n) },
                    onApply = { Layouts.get(app, n)?.let { use(n, it) } },
                    onExport = { Layouts.get(app, n)?.let { exportName = n; exportStyle = it; exportAsk = true } },
                    onRename = { renaming = n },
                    onDelete = { deleting = n },
                )
            }
            item {
                Text("Standard layouts", style = MaterialTheme.typography.titleSmall, modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 14.dp, bottom = 2.dp))
            }
            items(StandardLayouts.all, key = { "std:" + it.first }) { (n, st) ->
                LayoutCard(
                    n, "std:$n#$refresh", { st },
                    onApply = { use(n, st) },
                    onExport = { exportName = n; exportStyle = st; exportAsk = true },
                    onRename = null,
                    onDelete = null,
                )
            }
            item {
                Card(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp)) {
                    Column(Modifier.padding(16.dp)) {
                        Text("Clock late after unlocking?", style = MaterialTheme.typography.titleSmall)
                        Hint("Some phones hold back apps to save battery. Setting Typeclock's battery use to Unrestricted fixes it.")
                        OutlinedButton(onClick = {
                            ctx.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", ctx.packageName, null)))
                        }) { Text("Open app settings") }
                        Hint("Version " + BuildConfig.VERSION_NAME)
                    }
                }
            }
        }
    }
}

@Composable
private fun WidgetCard(id: Int, refresh: Int, onClick: () -> Unit) {
    val ctx = LocalContext.current
    val app = ctx.applicationContext
    val density = LocalDensity.current.density
    val kind = remember(id) { WidgetUpdater.kindOf(ctx, id) }
    val bmp by produceState<Bitmap?>(null, id, refresh) {
        value = withContext(Dispatchers.Default) {
            runCatching {
                val (w, h) = WidgetUpdater.sizeDp(app, id)
                Renderer.render(app, WidgetUpdater.styleFor(app, id), ZonedDateTime.now(), (w * density).roundToInt(), (h * density).roundToInt(), density)
            }.getOrNull()
        }
    }
    Card(
        onClick = onClick,
        modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp),
    ) {
        Column(Modifier.padding(12.dp)) {
            Text("${kind.title} widget", style = MaterialTheme.typography.titleSmall)
            Box(
                Modifier.fillMaxWidth().padding(top = 8.dp).height(140.dp).clip(RoundedCornerShape(12.dp)).background(Color(0xFF1B2430)),
                contentAlignment = Alignment.Center,
            ) {
                bmp?.let { Image(it.asImageBitmap(), "Preview", Modifier.fillMaxSize().padding(8.dp), contentScale = ContentScale.Fit) }
            }
        }
    }
}

@Composable
fun FontsScreen(onBack: () -> Unit) {
    val ctx = LocalContext.current
    val app = ctx.applicationContext
    val scope = rememberCoroutineScope()
    var version by remember { mutableIntStateOf(0) }
    var deleting by remember { mutableStateOf<String?>(null) }
    val fonts = remember(version) { Fonts.imported(ctx) }
    val importer = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
        if (uris.isNotEmpty()) scope.launch {
            val results = withContext(Dispatchers.IO) { uris.map { runCatching { Fonts.import(app, it) } } }
            version++
            val bad = results.mapNotNull { it.exceptionOrNull()?.message }
            val ok = results.count { it.isSuccess }
            Toast.makeText(ctx, (if (ok > 0) "Added $ok font(s). " else "") + bad.joinToString(" "), Toast.LENGTH_LONG).show()
        }
    }
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Fonts") },
                navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back") } },
                actions = { TextButton(onClick = { importer.launch(arrayOf("*/*")) }) { Text("Add") } },
            )
        },
    ) { pad ->
        LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(top = pad.calculateTopPadding(), bottom = pad.calculateBottomPadding() + 24.dp)) {
            item {
                Column(Modifier.padding(16.dp)) {
                    Hint("Add .ttf, .otf or .ttc font files (several at once is fine). They're copied into the app, so you can delete the downloads afterwards. Variable fonts get a slider for every axis in the editor.")
                    Button(onClick = { importer.launch(arrayOf("*/*")) }) { Text("Add font files") }
                }
            }
            items(fonts) { ref ->
                val info = remember(ref, version) { Fonts.info(app, ref) }
                val family = remember(ref, version) { FontFamily(Fonts.base(app, ref)) }
                Card(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp)) {
                    Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(Fonts.label(app, ref), style = MaterialTheme.typography.titleSmall)
                            Text("12:45 Wednesday", fontFamily = family, fontSize = 26.sp, maxLines = 1)
                            val axes = info?.axes.orEmpty()
                            val detail = buildList {
                                add(ref.removePrefix("file:"))
                                if ((info?.faceCount ?: 1) > 1) add("${info?.faceCount} faces")
                                if (axes.isNotEmpty()) add("axes: " + axes.joinToString { "${it.tag} ${fmtNum(it.min, 0)}–${fmtNum(it.max, 0)}" })
                            }.joinToString(" · ")
                            Hint(detail)
                        }
                        IconButton(onClick = { deleting = ref }) { Icon(Icons.Filled.Delete, "Delete") }
                    }
                }
            }
        }
    }
    deleting?.let { ref ->
        AlertDialog(
            onDismissRequest = { deleting = null },
            title = { Text("Delete ${Fonts.label(app, ref)}?") },
            text = { Text("Widgets using it will switch to the standard font.") },
            confirmButton = {
                TextButton(onClick = {
                    Fonts.delete(app, ref)
                    deleting = null
                    version++
                    thread { WidgetUpdater.updateAll(app) }
                }) { Text("Delete") }
            },
            dismissButton = { TextButton(onClick = { deleting = null }) { Text("Cancel") } },
        )
    }
}

/** A saved layout with a real render of it (its own fonts included) and what can be done with it. */
@Composable
private fun LayoutCard(
    name: String,
    key: String,
    load: () -> WidgetStyle?,
    onApply: () -> Unit,
    onExport: () -> Unit,
    onRename: (() -> Unit)?,
    onDelete: (() -> Unit)?,
) {
    val app = LocalContext.current.applicationContext
    val density = LocalDensity.current.density
    val bmp by produceState<Bitmap?>(null, key) {
        value = withContext(Dispatchers.Default) {
            runCatching {
                val st = load() ?: return@runCatching null
                Renderer.render(app, st, ZonedDateTime.now(), (320 * density).roundToInt(), (160 * density).roundToInt(), density)
            }.getOrNull()
        }
    }
    Card(onClick = onApply, modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp)) {
        Column(Modifier.padding(12.dp)) {
            Text(name, style = MaterialTheme.typography.titleSmall)
            Box(
                Modifier.fillMaxWidth().padding(top = 8.dp).height(140.dp).clip(RoundedCornerShape(12.dp)).background(Color(0xFF1B2430)),
                contentAlignment = Alignment.Center,
            ) {
                bmp?.let { Image(it.asImageBitmap(), "Preview of $name", Modifier.fillMaxSize().padding(8.dp), contentScale = ContentScale.Fit) }
            }
            FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                TextButton(onClick = onApply) { Text("Apply") }
                TextButton(onClick = onExport) { Text("Export") }
                onRename?.let { TextButton(onClick = it) { Text("Rename") } }
                onDelete?.let { TextButton(onClick = it) { Text("Delete") } }
            }
        }
    }
}
