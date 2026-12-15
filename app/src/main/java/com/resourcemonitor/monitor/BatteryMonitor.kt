package com.resourcemonitor.monitor

import android.content.Context
import android.content.Intent
import android.content.IntentFilter

class BatteryMonitor(private val context: Context) {

    fun readTemperature(): Float? {
        return try {
            val intent = context.registerReceiver(
                null,
                IntentFilter(Intent.ACTION_BATTERY_CHANGED)
            ) ?: return null

            val value = intent.getIntExtra(
                "temperature", -1
            )

            if (value > 0) value / 10f else null
        } catch (_: Exception) {
            null
        }
    }
}
