package app.typeclock

import android.app.AlarmManager
import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.ContentUris
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.AlarmClock
import android.provider.CalendarContract
import android.widget.RemoteViews
import java.time.ZonedDateTime
import kotlin.concurrent.thread
import kotlin.math.roundToInt
import kotlin.math.sqrt

abstract class BaseWidget : AppWidgetProvider() {
    override fun onUpdate(c: Context, m: AppWidgetManager, ids: IntArray) {
        ids.forEach { WidgetUpdater.update(c, it) }
        Ticker.schedule(c)
    }

    override fun onAppWidgetOptionsChanged(c: Context, m: AppWidgetManager, id: Int, opts: Bundle) {
        WidgetUpdater.update(c, id)
    }

    override fun onDeleted(c: Context, ids: IntArray) {
        ids.forEach { Store.delete(c, it) }
    }

    override fun onEnabled(c: Context) = Ticker.schedule(c)

    override fun onDisabled(c: Context) = Ticker.schedule(c)
}

class ClockDateWidget : BaseWidget()
class ClockWidget : BaseWidget()
class DateWidget : BaseWidget()

/** Redraws every widget at each minute change, and after reboot / time or language changes. */
class TickReceiver : BroadcastReceiver() {
    override fun onReceive(c: Context, i: Intent) {
        val pending = goAsync()
        thread {
            try {
                WidgetUpdater.updateAll(c)
                Ticker.schedule(c)
            } finally {
                pending.finish()
            }
        }
    }
}

object Store {
    private fun prefs(c: Context) = c.getSharedPreferences("widgets", Context.MODE_PRIVATE)

    fun load(c: Context, id: Int): WidgetStyle? = prefs(c).getString("style_$id", null)?.let { StyleJson.decode(it) }

    /** True when something is saved for the widget, even if it can't be read. */
    fun has(c: Context, id: Int): Boolean = prefs(c).contains("style_$id")

    /**
     * Saves the style and writes it to disk before returning, so closing or updating the app right
     * after a change can't lose it. The style it replaces goes into the widget's history, at most
     * one entry a minute, so earlier versions can be brought back.
     */
    @Synchronized
    fun save(c: Context, id: Int, s: WidgetStyle) {
        val p = prefs(c)
        val text = StyleJson.encode(s)
        val old = p.getString("style_$id", null)
        if (old == text) return
        val e = p.edit().putString("style_$id", text)
        if (old != null) {
            val now = System.currentTimeMillis()
            val hist = history(c, id)
            if (hist.isEmpty() || now - hist.first().first > 60_000L) {
                e.putString("hist_$id", History.encode((listOf(now to old) + hist).take(30)))
            }
        }
        e.commit()
    }

    fun history(c: Context, id: Int): List<Pair<Long, String>> = History.decode(prefs(c).getString("hist_$id", null))

    /**
     * A layout waiting for the next widget added to the home screen (from Import with no widget yet).
     * Only a widget added after it was set, within ten minutes, takes it.
     */
    fun setPending(c: Context, s: WidgetStyle) {
        val after = WidgetUpdater.allIds(c).maxOrNull() ?: 0
        prefs(c).edit().putString("pending", StyleJson.encode(s)).putInt("pending_after", after)
            .putLong("pending_at", System.currentTimeMillis()).commit()
    }

    @Synchronized
    fun takePending(c: Context, id: Int): WidgetStyle? {
        val p = prefs(c)
        val text = p.getString("pending", null) ?: return null
        val fresh = System.currentTimeMillis() - p.getLong("pending_at", 0L) < 10 * 60_000L
        if (!fresh) { p.edit().remove("pending").commit(); return null }
        if (id <= p.getInt("pending_after", Int.MAX_VALUE) || has(c, id)) return null
        val s = StyleJson.decode(text) ?: return null
        p.edit().remove("pending").commit()
        save(c, id, s)
        return s
    }

    fun delete(c: Context, id: Int) {
        prefs(c).edit().remove("style_$id").remove("size_$id").remove("hist_$id").apply()
    }

    fun size(c: Context, id: Int): Pair<Float, Float>? {
        val v = prefs(c).getString("size_$id", null) ?: return null
        val parts = v.split(',').mapNotNull { it.toFloatOrNull() }
        return if (parts.size == 2) parts[0] to parts[1] else null
    }

    fun saveSize(c: Context, id: Int, w: Float, h: Float) {
        prefs(c).edit().putString("size_$id", "$w,$h").apply()
    }
}

object WidgetUpdater {
    val providers = listOf(ClockDateWidget::class.java, ClockWidget::class.java, DateWidget::class.java)

    fun allIds(c: Context): IntArray {
        val m = AppWidgetManager.getInstance(c)
        return providers.flatMap { m.getAppWidgetIds(ComponentName(c, it)).toList() }.toIntArray()
    }

    fun kindOf(c: Context, id: Int): Kind =
        when (AppWidgetManager.getInstance(c).getAppWidgetInfo(id)?.provider?.className) {
            ClockWidget::class.java.name -> Kind.CLOCK
            DateWidget::class.java.name -> Kind.DATE
            else -> Kind.CLOCK_DATE
        }

    fun styleFor(c: Context, id: Int): WidgetStyle = Store.load(c, id) ?: Store.takePending(c, id) ?: defaultStyle(kindOf(c, id))

    /** The widget's size on the home screen in dp (portrait: narrowest width, tallest height). */
    fun sizeDp(c: Context, id: Int): Pair<Float, Float> {
        val m = AppWidgetManager.getInstance(c)
        val o = runCatching { m.getAppWidgetOptions(id) }.getOrNull()
        val w = o?.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH, 0) ?: 0
        val h = o?.getInt(AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT, 0) ?: 0
        if (w > 0 && h > 0) {
            Store.saveSize(c, id, w.toFloat(), h.toFloat())
            return w.toFloat() to h.toFloat()
        }
        Store.size(c, id)?.let { return it }
        return when (kindOf(c, id)) {
            Kind.CLOCK_DATE -> 300f to 160f
            Kind.CLOCK -> 260f to 110f
            Kind.DATE -> 260f to 70f
        }
    }

    fun updateAll(c: Context) = allIds(c).forEach { update(c, it) }

    fun update(c: Context, id: Int) {
        try {
            val m = AppWidgetManager.getInstance(c)
            val style = styleFor(c, id)
            val (wDp, hDp) = sizeDp(c, id)
            var density = c.resources.displayMetrics.density
            var w = wDp * density
            var h = hDp * density
            val maxPixels = 1_600_000f
            if (w * h > maxPixels) {
                val f = sqrt(maxPixels / (w * h))
                density *= f; w *= f; h *= f
            }
            val now = ZonedDateTime.now()
            for (attempt in 0 until 3) {
                val f = if (attempt == 0) 1f else if (attempt == 1) 0.6f else 0.35f
                try {
                    val bmp = Renderer.render(c, style, now, (w * f).roundToInt(), (h * f).roundToInt(), density * f)
                    val views = RemoteViews(c.packageName, R.layout.widget)
                    views.setImageViewBitmap(R.id.image, bmp)
                    views.setContentDescription(R.id.image, Renderer.description(c, style, now))
                    views.setOnClickPendingIntent(R.id.image, tapIntent(c, id, style.layout.tapAction))
                    m.updateAppWidget(id, views)
                    return
                } catch (e: IllegalArgumentException) {
                    // bitmap too large for the home screen: try again smaller
                }
            }
        } catch (e: Exception) {
            // never crash the widget host's broadcast
        }
    }

    private fun tapIntent(c: Context, id: Int, action: TapAction): PendingIntent? {
        val intent = when (action) {
            TapAction.NONE -> return null
            TapAction.ALARMS -> Intent(AlarmClock.ACTION_SHOW_ALARMS)
            TapAction.CALENDAR -> {
                val uri: Uri = CalendarContract.CONTENT_URI.buildUpon().appendPath("time").build()
                Intent(Intent.ACTION_VIEW, ContentUris.withAppendedId(uri, System.currentTimeMillis()))
            }
            TapAction.EDIT -> Intent(c, EditorActivity::class.java)
                .putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, id)
                .setData(Uri.parse("typeclock://widget/$id"))
        }
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        return PendingIntent.getActivity(
            c, id * 4 + action.ordinal, intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }
}

object Ticker {
    private fun pending(c: Context): PendingIntent = PendingIntent.getBroadcast(
        c, 1, Intent(c, TickReceiver::class.java).setAction("app.typeclock.TICK"),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
    )

    fun canExact(c: Context): Boolean {
        val am = c.getSystemService(AlarmManager::class.java) ?: return false
        return Build.VERSION.SDK_INT < 31 || am.canScheduleExactAlarms()
    }

    fun schedule(c: Context) {
        val am = c.getSystemService(AlarmManager::class.java) ?: return
        if (WidgetUpdater.allIds(c).isEmpty()) {
            am.cancel(pending(c))
            return
        }
        // just after the next minute change; RTC (not _WAKEUP) so it waits while the screen is off
        val next = (System.currentTimeMillis() / 60_000L + 1) * 60_000L + 100L
        try {
            if (canExact(c)) am.setExact(AlarmManager.RTC, next, pending(c))
            else am.setWindow(AlarmManager.RTC, next, 15_000L, pending(c))
        } catch (e: SecurityException) {
            am.setWindow(AlarmManager.RTC, next, 15_000L, pending(c))
        }
    }
}
