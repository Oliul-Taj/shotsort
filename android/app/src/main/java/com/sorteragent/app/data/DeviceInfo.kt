package com.sorteragent.app.data

import android.app.ActivityManager
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager
import android.os.Build
import android.os.Environment
import android.os.StatFs
import android.os.SystemClock

/** Read-only device facts for the System tab. Nothing leaves the phone. */
object DeviceInfo {
    data class Meter(val label: String, val used: Long, val total: Long, val detail: String) {
        val fraction get() = if (total <= 0) 0f else (used.toFloat() / total).coerceIn(0f, 1f)
    }
    data class Battery(val percent: Int, val tempC: Float?, val health: String, val status: String, val voltageMv: Int, val tech: String)

    fun human(b: Long): String {
        val gb = 1024.0 * 1024 * 1024
        return if (b >= gb) "%.1f GB".format(b / gb) else "%.0f MB".format(b / (1024.0 * 1024))
    }

    fun architecture(): List<Pair<String, String>> = listOf(
        "Device" to "${Build.MANUFACTURER.replaceFirstChar { it.uppercase() }} ${Build.MODEL}",
        "Android" to "${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})",
        "Security patch" to (if (Build.VERSION.SDK_INT >= 23) Build.VERSION.SECURITY_PATCH else "n/a"),
        "CPU ABIs" to Build.SUPPORTED_ABIS.joinToString(", "),
        "Primary ABI" to (Build.SUPPORTED_ABIS.firstOrNull() ?: "unknown") + if (Build.SUPPORTED_64_BIT_ABIS.isNotEmpty()) "  (64-bit)" else "  (32-bit)",
        "CPU cores" to Runtime.getRuntime().availableProcessors().toString(),
        "SoC / board" to (if (Build.VERSION.SDK_INT >= 31) "${Build.SOC_MANUFACTURER} ${Build.SOC_MODEL}".trim() else Build.HARDWARE).ifBlank { Build.HARDWARE },
        "Kernel" to (System.getProperty("os.version") ?: "unknown"),
        "Uptime" to uptime(),
    )

    private fun uptime(): String { val m = SystemClock.elapsedRealtime() / 60000; return "${m / 1440}d ${(m / 60) % 24}h ${m % 60}m" }

    fun ram(ctx: Context): Meter {
        val am = ctx.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
        val mi = ActivityManager.MemoryInfo().also { am.getMemoryInfo(it) }
        val used = mi.totalMem - mi.availMem
        return Meter("RAM", used, mi.totalMem, "${human(used)} used of ${human(mi.totalMem)} · ${human(mi.availMem)} free" + if (mi.lowMemory) " · LOW" else "")
    }

    fun storage(): Meter {
        val s = StatFs(Environment.getDataDirectory().path)
        val total = s.totalBytes; val free = s.availableBytes; val used = total - free
        return Meter("Internal storage", used, total, "${human(used)} used of ${human(total)} · ${human(free)} free")
    }

    fun battery(ctx: Context): Battery? {
        val i: Intent = ctx.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED)) ?: return null
        val level = i.getIntExtra(BatteryManager.EXTRA_LEVEL, -1); val scale = i.getIntExtra(BatteryManager.EXTRA_SCALE, 100)
        val pct = if (level >= 0 && scale > 0) level * 100 / scale else -1
        val t = i.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, Int.MIN_VALUE)
        val health = when (i.getIntExtra(BatteryManager.EXTRA_HEALTH, 0)) {
            BatteryManager.BATTERY_HEALTH_GOOD -> "Good"; BatteryManager.BATTERY_HEALTH_OVERHEAT -> "Overheat"
            BatteryManager.BATTERY_HEALTH_DEAD -> "Dead"; BatteryManager.BATTERY_HEALTH_OVER_VOLTAGE -> "Over voltage"
            BatteryManager.BATTERY_HEALTH_COLD -> "Cold"; BatteryManager.BATTERY_HEALTH_UNSPECIFIED_FAILURE -> "Failure"; else -> "Unknown" }
        val status = when (i.getIntExtra(BatteryManager.EXTRA_STATUS, 0)) {
            BatteryManager.BATTERY_STATUS_CHARGING -> "Charging"; BatteryManager.BATTERY_STATUS_FULL -> "Full"
            BatteryManager.BATTERY_STATUS_DISCHARGING, BatteryManager.BATTERY_STATUS_NOT_CHARGING -> "On battery"; else -> "Unknown" }
        return Battery(pct, if (t == Int.MIN_VALUE) null else t / 10f, health, status,
            i.getIntExtra(BatteryManager.EXTRA_VOLTAGE, 0), i.getStringExtra(BatteryManager.EXTRA_TECHNOLOGY) ?: "")
    }
}
