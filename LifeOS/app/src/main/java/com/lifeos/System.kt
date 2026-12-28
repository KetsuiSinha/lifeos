package com.lifeos

import android.app.ActivityManager
import android.content.*
import android.os.*

fun deviceStats(c: Context): String {
    val m = ActivityManager.MemoryInfo().also { c.getSystemService(ActivityManager::class.java).getMemoryInfo(it) }
    val s = StatFs(Environment.getDataDirectory().path)
    val b = c.applicationContext.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
    val level = b?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1)
    val temp = (b?.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, 0) ?: 0) / 10.0
    val gb = 1e9
    val plugged = (b?.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0) ?: 0) != 0
    val ms = if (plugged && Build.VERSION.SDK_INT >= 28) c.getSystemService(BatteryManager::class.java).computeChargeTimeRemaining() else -1L
    val charge = when { !plugged -> "not charging"; (level ?: 0) >= 100 -> "full"; ms > 0 -> "${ms / 60000} min to full"; else -> "charging" }
    return "%s %d%% %s\n🧠 RAM %.1f / %.1f GB\n💾 Disk %.0f / %.0f GB\n🌡 %.1f°C\n⏱ Up %d h\n🤖 Android %s".format(
        if (plugged) "⚡" else "🔋", level, charge, (m.totalMem - m.availMem) / gb, m.totalMem / gb,
        (s.totalBytes - s.availableBytes) / gb, s.totalBytes / gb, temp, SystemClock.elapsedRealtime() / 3_600_000, Build.VERSION.RELEASE)
}
