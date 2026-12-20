package com.resourcemonitor.monitor

import java.io.File

class CpuMonitor {

    var status: String = "Ожидание..."
        private set

    fun readUsage(): Float? {
        return try {
            val cpuDir = File("/sys/devices/system/cpu")
            val cpuDirs = cpuDir.listFiles()
                ?.filter { it.name.matches(Regex("cpu\\d+")) }
                ?.sortedBy { it.name.removePrefix("cpu").toInt() }
                ?: emptyList()

            if (cpuDirs.isEmpty()) {
                status = "Ядра CPU не найдены"
                return null
            }

            val percentages = cpuDirs.mapNotNull { cpu ->
                try {
                    val frequency = File(cpu, "cpufreq/scaling_cur_freq")
                        .readText().trim().toFloat()

                    val maximum = File(cpu, "cpufreq/cpuinfo_max_freq")
                        .readText().trim().toFloat()

                    if (maximum > 0f) {
                        (frequency / maximum * 100f).coerceIn(0f, 100f)
                    } else {
                        null
                    }
                } catch (_: Exception) {
                    null
                }
            }

            if (percentages.isEmpty()) {
                status = "Частоты CPU недоступны"
                return null
            }

            status = "Частотная оценка: ${percentages.size} ядер"
            percentages.average().toFloat()

        } catch (e: Exception) {
            status = "Ошибка: ${e.javaClass.simpleName}"
            null
        }
    }
}
