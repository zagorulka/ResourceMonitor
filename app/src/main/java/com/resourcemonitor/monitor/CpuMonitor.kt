package com.resourcemonitor.monitor

import java.util.concurrent.TimeUnit

class CpuMonitor {

    private var previousTotal: Long? = null
    private var previousIdle: Long = 0L

    var status: String = "Ожидание root-доступа"
        private set

    fun readUsage(): Float? {
        return try {
            val process = ProcessBuilder(
                "su", "-c", "cat /proc/stat"
            ).redirectErrorStream(true).start()

            val finished = process.waitFor(2, TimeUnit.SECONDS)

            if (!finished) {
                process.destroyForcibly()
                status = "Тайм-аут root (2 сек.)"
                return null
            }

            val output = process.inputStream
                .bufferedReader()
                .use { it.readText() }

            if (process.exitValue() != 0) {
                status = "Ошибка root: код ${process.exitValue()}"
                return null
            }

            val line = output.lineSequence()
                .firstOrNull { it.startsWith("cpu ") }
                ?: run {
                    status = "Нет данных CPU"
                    return null
                }

            val values = line.trim()
                .split(Regex("\\s+"))
                .drop(1)
                .take(8)
                .map { it.toLong() }

            if (values.size < 8) {
                status = "Некорректные данные CPU"
                return null
            }

            val total = values.sum()
            val idle = values[3] + values[4]

            val oldTotal = previousTotal
            val oldIdle = previousIdle

            previousTotal = total
            previousIdle = idle

            if (oldTotal == null) {
                status = "Первый замер получен"
                return null
            }

            val totalDelta = total - oldTotal
            val idleDelta = idle - oldIdle

            if (totalDelta <= 0 || idleDelta < 0) {
                status = "Некорректная разница счётчиков"
                return null
            }

            status = "Root: активен"

            ((totalDelta - idleDelta).toFloat() /
                totalDelta * 100f).coerceIn(0f, 100f)

        } catch (e: Exception) {
            status = "Ошибка: ${e.javaClass.simpleName}"
            null
        }
    }
}
