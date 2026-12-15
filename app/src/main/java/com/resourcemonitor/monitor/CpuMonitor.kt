package com.resourcemonitor.monitor

import java.io.File

class CpuMonitor {

    private var previousTotal: Long? = null
    private var previousIdle: Long = 0L

    var status: String = "Ожидание первого замера"
        private set

    fun readUsage(): Float? {
        return try {
            val line = File("/proc/stat")
                .bufferedReader()
                .use { it.readLine() }
                ?: run {
                    status = "Нет данных /proc/stat"
                    return null
                }

            val parts = line.trim().split(Regex("\\s+"))

            if (parts.size < 9 || parts[0] != "cpu") {
                status = "Неизвестный формат /proc/stat"
                return null
            }

            val values = parts.drop(1)
                .take(8)
                .map { it.toLong() }

            val total = values.sum()
            val idle = values[3] + values[4]

            val oldTotal = previousTotal

            previousTotal = total
            previousIdle = idle

            if (oldTotal == null) {
                status = "Первый замер получен"
                return null
            }

            val totalDelta = total - oldTotal
            val idleDelta = idle - previousIdle

            if (totalDelta <= 0) {
                status = "Нет изменения счётчиков CPU"
                return null
            }

            status = "Работает"

            ((totalDelta - idleDelta).toFloat() /
                totalDelta * 100f).coerceIn(0f, 100f)

        } catch (e: Exception) {
            status = "Ошибка: ${e.javaClass.simpleName}"
            null
        }
    }
}
