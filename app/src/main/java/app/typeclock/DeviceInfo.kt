package app.typeclock

import android.app.ActivityManager
import android.app.AlarmManager
import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.media.AudioManager
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.BatteryManager
import android.os.Build
import android.os.Environment
import android.os.StatFs
import android.os.SystemClock
import android.provider.Settings

/** Reads what Android shares with any app, with no extra permissions to ask for. */
object DeviceInfo {
    private inline fun <T> safe(block: () -> T): T? = try { block() } catch (e: Throwable) { null }

    fun snapshot(context: Context): DeviceSnapshot {
        val c = context.applicationContext ?: context
        val bat = safe {
            val f = IntentFilter(Intent.ACTION_BATTERY_CHANGED)
            if (Build.VERSION.SDK_INT >= 33) c.registerReceiver(null, f, Context.RECEIVER_NOT_EXPORTED) else c.registerReceiver(null, f)
        }
        val bm = safe { c.getSystemService(BatteryManager::class.java) }
        val level = bat?.let { i ->
            val l = i.getIntExtra(BatteryManager.EXTRA_LEVEL, -1)
            val s = i.getIntExtra(BatteryManager.EXTRA_SCALE, -1)
            if (l >= 0 && s > 0) l * 100 / s else null
        } ?: safe { bm?.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY) }?.takeIf { it in 0..100 }
        val status = bat?.getIntExtra(BatteryManager.EXTRA_STATUS, -1) ?: -1
        val plugged = when (bat?.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0) ?: 0) {
            BatteryManager.BATTERY_PLUGGED_USB -> "USB"
            BatteryManager.BATTERY_PLUGGED_AC -> "Charger"
            BatteryManager.BATTERY_PLUGGED_WIRELESS -> "Wireless"
            8 -> "Dock"   // BATTERY_PLUGGED_DOCK, Android 14
            else -> null
        }
        val temp = bat?.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, Int.MIN_VALUE)?.takeIf { it != Int.MIN_VALUE }?.let { it / 10f }
        val chargeTime = safe { bm?.computeChargeTimeRemaining() }?.takeIf { it > 0 }

        val alarm = safe { c.getSystemService(AlarmManager::class.java)?.nextAlarmClock?.triggerTime }

        val network = safe {
            val cm = c.getSystemService(ConnectivityManager::class.java)
            val caps = cm?.activeNetwork?.let { cm.getNetworkCapabilities(it) }
            when {
                caps == null -> "Offline"
                caps.hasTransport(NetworkCapabilities.TRANSPORT_VPN) -> "VPN"
                caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) -> "Wi-Fi"
                caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) -> "Mobile data"
                caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET) -> "Ethernet"
                else -> "Online"
            }
        }
        val audio = safe { c.getSystemService(AudioManager::class.java) }
        val ringer = safe {
            when (audio?.ringerMode) {
                AudioManager.RINGER_MODE_NORMAL -> "Ring"
                AudioManager.RINGER_MODE_VIBRATE -> "Vibrate"
                AudioManager.RINGER_MODE_SILENT -> "Silent"
                else -> null
            }
        }
        val volume = safe {
            val max = audio!!.getStreamMaxVolume(AudioManager.STREAM_MUSIC)
            if (max > 0) audio.getStreamVolume(AudioManager.STREAM_MUSIC) * 100 / max else null
        }
        val dnd = safe {
            val f = c.getSystemService(NotificationManager::class.java)?.currentInterruptionFilter
            f != null && f != NotificationManager.INTERRUPTION_FILTER_ALL && f != NotificationManager.INTERRUPTION_FILTER_UNKNOWN
        }
        val name = safe { Settings.Global.getString(c.contentResolver, Settings.Global.DEVICE_NAME) }?.takeIf { it.isNotBlank() }
        val stat = safe { StatFs(Environment.getDataDirectory().path) }
        val mem = safe { ActivityManager.MemoryInfo().also { c.getSystemService(ActivityManager::class.java)!!.getMemoryInfo(it) } }
        return DeviceSnapshot(
            battery = level,
            charging = status == BatteryManager.BATTERY_STATUS_CHARGING || (plugged != null && status == BatteryManager.BATTERY_STATUS_FULL),
            full = status == BatteryManager.BATTERY_STATUS_FULL,
            plugged = plugged,
            batteryTempC = temp,
            chargeTimeMs = chargeTime,
            nextAlarm = alarm,
            network = network,
            ringer = ringer,
            dnd = dnd,
            volume = volume,
            deviceName = name ?: Build.MODEL,
            model = Build.MODEL,
            android = Build.VERSION.RELEASE,
            uptimeMs = SystemClock.elapsedRealtime(),
            storageFree = stat?.availableBytes,
            storageTotal = stat?.totalBytes,
            memoryFree = mem?.availMem,
            memoryTotal = mem?.totalMem,
        )
    }
}
