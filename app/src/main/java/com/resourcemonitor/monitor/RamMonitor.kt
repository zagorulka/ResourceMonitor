package com.resourcemonitor.monitor

import android.app.ActivityManager
import android.content.Context

data class RamReading(
    val totalMb: Long,
    val availableMb: Long,
    val usedMb: Long
)

class RamMonitor(context: Context) {

    private val activityManager =
        context.getSystemService(Context.ACTIVITY_SERVICE)
                as ActivityManager

    fun read(): RamReading {
        val info = ActivityManager.MemoryInfo()
        activityManager.getMemoryInfo(info)

        val total = info.totalMem / (1024 * 1024)
        val available = info.availMem / (1024 * 1024)

        return RamReading(
            totalMb = total,
            availableMb = available,
            usedMb = total - available
        )
    }
}
