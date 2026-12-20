package com.resourcemonitor.monitor

import android.content.Context
import android.os.Build
import android.os.HardwarePropertiesManager

class HardwareCpuTest(private val context: Context) {

    fun run(): String {
        if (Build.VERSION.SDK_INT < 24) {
            return "API недоступен"
        }

        return try {
            val manager = context.getSystemService(
                Context.HARDWARE_PROPERTIES_SERVICE
            ) as HardwarePropertiesManager

            val usages = manager.cpuUsages

            if (usages.isNullOrEmpty()) {
                "Hardware API: пустой результат"
            } else {
                usages.mapIndexed { index, usage ->
                    "CPU $index: ${usage.active} / ${usage.total}"
                }.joinToString("\n")
            }
        } catch (e: SecurityException) {
            "Hardware API: SecurityException"
        } catch (e: Exception) {
            "Hardware API: ${e.javaClass.simpleName}: ${e.message}"
        }
    }
}
