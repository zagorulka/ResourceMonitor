package com.resourcemonitor.monitor

import java.io.File

class CpuMonitor {

    private var previousTotal = 0L
    private var previousIdle = 0L

    fun readUsage(): Float? {
        return try {
            val line = File("/proc/stat")
                .bufferedReader()
                .use { it.readLine() }
                ?: return null

            val values = line.trim()
                .split(Regex("\\s+"))
                .drop(1)
                .map { it.toLong() }

            if (values.size < 5) return null

            val total = values.sum()
            val idle = values[3] + values[4]

            if (previousTotal == 0L) {
                previousTotal = total
                previousIdle = idle
                return null
            }

            val totalDelta = total - previousTotal
            val idleDelta = idle - previousIdle

            previousTotal = total
            previousIdle = idle

            if (totalDelta <= 0) return null

            ((totalDelta - idleDelta).toFloat() /
                totalDelta * 100f).coerceIn(0f, 100f)

        } catch (_: Exception) {
            null
        }
    }
}
