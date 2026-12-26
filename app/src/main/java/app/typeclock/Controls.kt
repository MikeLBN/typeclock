package app.typeclock

import android.os.Build
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Icon
import androidx.compose.ui.res.painterResource
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import kotlinx.coroutines.delay
import java.util.Locale
import kotlin.math.abs
import kotlin.math.pow
import kotlin.math.roundToInt

@Composable
fun AppTheme(content: @Composable () -> Unit) {
    val ctx = LocalContext.current
    val dark = isSystemInDarkTheme()
    val scheme = when {
        Build.VERSION.SDK_INT >= 31 && dark -> dynamicDarkColorScheme(ctx)
        Build.VERSION.SDK_INT >= 31 -> dynamicLightColorScheme(ctx)
        dark -> darkColorScheme()
        else -> lightColorScheme()
    }
    MaterialTheme(colorScheme = scheme, content = content)
}

@Composable
fun Section(title: String, initiallyOpen: Boolean = false, content: @Composable ColumnScope.() -> Unit) {
    var open by rememberSaveable(title) { mutableStateOf(initiallyOpen) }
    Card(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 5.dp)) {
        Row(
            Modifier.fillMaxWidth().clickable { open = !open }.padding(16.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(title, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
            Icon(
                painterResource(if (open) R.drawable.ic_fluent_chevron_up_20_regular else R.drawable.ic_fluent_chevron_down_20_regular),
                if (open) "Close" else "Open",
                Modifier.size(20.dp),
            )
        }
        if (open) Column(Modifier.padding(start = 16.dp, end = 16.dp, bottom = 16.dp), content = content)
    }
}

fun fmtNum(v: Float, decimals: Int): String =
    if (decimals <= 0) v.roundToInt().toString() else String.format(Locale.US, "%.${decimals}f", v)

private fun roundTo(v: Float, decimals: Int): Float {
    val f = 10f.pow(decimals)
    return (v * f).roundToInt() / f
}

/** A slider with its value shown; tap the value to type an exact number (even outside the slider's range). */
@Composable
fun ValueSlider(
    label: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    onChange: (Float) -> Unit,
    steps: Int = 0,
    default: Float? = null,
    unit: String = "",
    decimals: Int = 1,
) {
    var typing by remember { mutableStateOf(false) }
    Column(Modifier.fillMaxWidth().padding(top = 4.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(label, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
            if (default != null && abs(value - default) > 1e-4f) {
                TextButton(onClick = { onChange(default) }) { Text("Reset") }
            }
            TextButton(onClick = { typing = true }) { Text(fmtNum(value, decimals) + unit) }
        }
        StepSlider(
            value = value,
            range = range,
            step = if (steps > 0) (range.endInclusive - range.start) / (steps + 1) else 10f.pow(-decimals),
            onChange = onChange,
            steps = steps,
            decimals = decimals,
        )
    }
    if (typing) {
        NumberDialog(label, value, decimals, onDismiss = { typing = false }) { onChange(it); typing = false }
    }
}

@Composable
fun NumberDialog(label: String, value: Float, decimals: Int, onDismiss: () -> Unit, onSet: (Float) -> Unit) {
    var text by remember { mutableStateOf(fmtNum(value, decimals)) }
    val parsed = text.replace(',', '.').trim().toFloatOrNull()
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(label) },
        text = {
            OutlinedTextField(
                value = text,
                onValueChange = { text = it },
                singleLine = true,
                isError = parsed == null,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
            )
        },
        confirmButton = { TextButton(enabled = parsed != null, onClick = { parsed?.let(onSet) }) { Text("Set") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

@Composable
fun SwitchRow(label: String, checked: Boolean, hint: String? = null, onChange: (Boolean) -> Unit) {
    Row(
        Modifier.fillMaxWidth().clickable { onChange(!checked) }.padding(vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(label, style = MaterialTheme.typography.bodyMedium)
            if (hint != null) Text(hint, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Switch(checked = checked, onCheckedChange = onChange)
    }
}

@Composable
fun <T> Choice(label: String?, options: List<Pair<T, String>>, selected: T, onSelect: (T) -> Unit) {
    if (label != null) Text(label, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(top = 8.dp))
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        options.forEach { (v, l) ->
            FilterChip(selected = v == selected, onClick = { onSelect(v) }, label = { Text(l) })
        }
    }
}

@Composable
fun Hint(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(vertical = 4.dp),
    )
}

@Composable
fun ColorRow(label: String, color: Int, onChange: (Int) -> Unit) {
    var picking by remember { mutableStateOf(false) }
    Row(
        Modifier.fillMaxWidth().clickable { picking = true }.padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(label, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
        Text(toHex(color), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(Modifier.width(10.dp))
        Swatch(color, 34)
    }
    if (picking) ColorPickerDialog(color, onDismiss = { picking = false }) { onChange(it); picking = false }
}

@Composable
private fun Swatch(color: Int, sizeDp: Int, modifier: Modifier = Modifier) {
    Box(
        modifier
            .size(sizeDp.dp)
            .clip(RoundedCornerShape(8.dp))
            .background(Color(0xFF808080))
            .background(Color(color))
            .border(1.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(8.dp)),
    )
}

fun toHex(c: Int): String = "#" + String.format(Locale.US, "%08X", c)

fun parseHex(s: String): Int? {
    val t = s.trim().removePrefix("#")
    return when (t.length) {
        6 -> ("FF$t").toLongOrNull(16)?.toInt()
        8 -> t.toLongOrNull(16)?.toInt()
        else -> null
    }
}

private val presets = listOf(
    0xFFFFFFFF, 0xFF000000, 0xFF9E9E9E, 0xFFFFC46B, 0xFFFF6B6B, 0xFFFF8FB1,
    0xFFB388FF, 0xFF7FD3FF, 0xFF64FFDA, 0xFFA5D66B, 0x99000000, 0x00000000,
).map { it.toInt() }

@Composable
fun ColorPickerDialog(initial: Int, onDismiss: () -> Unit, onPick: (Int) -> Unit) {
    val start = remember { FloatArray(3).also { android.graphics.Color.colorToHSV(initial, it) } }
    var h by remember { mutableFloatStateOf(start[0]) }
    var s by remember { mutableFloatStateOf(start[1]) }
    var v by remember { mutableFloatStateOf(start[2]) }
    var a by remember { mutableFloatStateOf(android.graphics.Color.alpha(initial) / 255f) }
    fun current() = android.graphics.Color.HSVToColor((a * 255).roundToInt(), floatArrayOf(h, s, v))
    var hex by remember { mutableStateOf(toHex(initial)) }
    fun set(c: Int) {
        val t = FloatArray(3)
        android.graphics.Color.colorToHSV(c, t)
        h = t[0]; s = t[1]; v = t[2]; a = android.graphics.Color.alpha(c) / 255f
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Color") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                Box(
                    Modifier.fillMaxWidth().height(44.dp).clip(RoundedCornerShape(10.dp))
                        .background(Color(0xFF808080)).background(Color(current())),
                )
                Spacer(Modifier.height(8.dp))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    presets.forEach { p ->
                        Swatch(p, 30, Modifier.clickable { set(p); hex = toHex(p) })
                    }
                }
                Text("Hue ${h.roundToInt()}°", style = MaterialTheme.typography.bodySmall)
                StepSlider(h, 0f..360f, 1f, { h = it; hex = toHex(current()) }, decimals = 0)
                Text("Saturation ${(s * 100).roundToInt()}%", style = MaterialTheme.typography.bodySmall)
                StepSlider(s, 0f..1f, 0.01f, { s = it; hex = toHex(current()) })
                Text("Brightness ${(v * 100).roundToInt()}%", style = MaterialTheme.typography.bodySmall)
                StepSlider(v, 0f..1f, 0.01f, { v = it; hex = toHex(current()) })
                Text("Opacity ${(a * 100).roundToInt()}%", style = MaterialTheme.typography.bodySmall)
                StepSlider(a, 0f..1f, 0.01f, { a = it; hex = toHex(current()) })
                OutlinedTextField(
                    value = hex,
                    onValueChange = { t -> hex = t; parseHex(t)?.let { set(it) } },
                    label = { Text("#AARRGGBB or #RRGGBB") },
                    singleLine = true,
                    isError = parseHex(hex) == null,
                )
            }
        },
        confirmButton = { TextButton(onClick = { onPick(current()) }) { Text("OK") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

/**
 * A slider with − and + buttons either side. A tap moves one step (the smallest shown unit);
 * holding a button keeps stepping, faster the longer it's held.
 */
@Composable
fun StepSlider(
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    step: Float,
    onChange: (Float) -> Unit,
    steps: Int = 0,
    decimals: Int = 2,
) {
    val latest by rememberUpdatedState(value)
    val change by rememberUpdatedState(onChange)
    fun nudge(dir: Int) {
        val raw = latest + dir * step
        val snapped = ((raw - range.start) / step).roundToInt() * step + range.start
        change(roundTo(snapped.coerceIn(range.start, range.endInclusive), decimals))
    }
    Row(verticalAlignment = Alignment.CenterVertically) {
        RepeatButton(R.drawable.ic_fluent_subtract_24_regular, "Decrease", value > range.start + step / 1000f) { nudge(-1) }
        Slider(
            value = value.coerceIn(range.start, range.endInclusive),
            onValueChange = { change(roundTo(it, decimals)) },
            valueRange = range,
            steps = steps,
            modifier = Modifier.weight(1f).padding(horizontal = 4.dp),
        )
        RepeatButton(R.drawable.ic_fluent_add_24_regular, "Increase", value < range.endInclusive - step / 1000f) { nudge(1) }
    }
}

@Composable
private fun RepeatButton(icon: Int, description: String, enabled: Boolean, onStep: () -> Unit) {
    val step by rememberUpdatedState(onStep)
    val canStep by rememberUpdatedState(enabled)
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    var repeated by remember { mutableStateOf(false) }
    LaunchedEffect(pressed) {
        if (!pressed) return@LaunchedEffect
        repeated = false
        delay(450)
        var wait = 90L
        var n = 0
        while (canStep) {
            repeated = true
            step()
            delay(wait)
            n++
            if (n % 8 == 0) wait = (wait * 2 / 3).coerceAtLeast(25L)
        }
    }
    FilledTonalIconButton(
        onClick = { if (!repeated) step(); repeated = false },
        enabled = enabled,
        interactionSource = interaction,
        modifier = Modifier.size(36.dp).semantics { contentDescription = description },
    ) { Icon(painterResource(icon), null, Modifier.size(18.dp)) }
}

/** Two short fields and an Add button, for things like a custom axis or feature. */
@Composable
fun AddPair(tagHint: String, valueHint: String, button: String, onAdd: (String, Float) -> Unit) {
    var tag by remember { mutableStateOf("") }
    var value by remember { mutableStateOf("") }
    val num = value.replace(',', '.').toFloatOrNull()
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedTextField(
            value = tag, onValueChange = { tag = it.take(4) }, singleLine = true,
            label = { Text("Tag") }, placeholder = { Text(tagHint) }, modifier = Modifier.weight(1f),
        )
        OutlinedTextField(
            value = value, onValueChange = { value = it }, singleLine = true,
            label = { Text("Value") }, placeholder = { Text(valueHint) }, modifier = Modifier.weight(1f),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
        )
        OutlinedButton(enabled = tag.length == 4 && num != null, onClick = {
            onAdd(tag, num ?: 0f); tag = ""; value = ""
        }) { Text(button) }
    }
}
