package com.resourcemonitor.monitor

import java.io.File

data class ThermalReading(
    val name: String,
    val temperature: Float
)

class ThermalMonitor {

    private val thermalPath = File("/sys/class/thermal")

    fun readAll(): List<ThermalReading> {
        val zones = thermalPath.listFiles()
            ?: return emptyList()

        return zones.mapNotNull { zone ->
            try {
                val typeFile = File(zone, "type")
                val tempFile = File(zone, "temp")

                if (!typeFile.canRead() || !tempFile.canRead()) {
                    return@mapNotNull null
                }

                val name = typeFile.readText().trim()
                val raw = tempFile.readText().trim().toFloatOrNull()
                    ?: return@mapNotNull null

                val temperature = if (raw >= 1000f) {
                    raw / 1000f
                } else {
                    raw
                }

                if (temperature !in -20f..150f) {
                    return@mapNotNull null
                }

                ThermalReading(name, temperature)
            } catch (_: Exception) {
                null
            }
        }
    }

    fun maxCpuTemperature(): Float? =
        readAll()
            .filter { it.name.startsWith("cpu-") &&
                it.name.endsWith("-usr") }
            .maxOfOrNull { it.temperature }

    fun maxGpuTemperature(): Float? =
        readAll()
            .filter { it.name.startsWith("gpuss-") &&
                it.name.endsWith("-usr") }
            .maxOfOrNull { it.temperature }
}
