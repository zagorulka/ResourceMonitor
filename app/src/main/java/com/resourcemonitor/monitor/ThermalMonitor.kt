package com.resourcemonitor.monitor

import java.io.File

data class ThermalReading(
    val name: String,
    val temperature: Float
)

data class ThermalSnapshot(
    val readings: List<ThermalReading>,
    val maxCpuTemperature: Float?,
    val maxGpuTemperature: Float?,
    val totalZones: Int,
    val readErrors: Int,
    val invalidValues: Int,
    val skippedZones: Int
)

class ThermalMonitor {

    private val thermalPath = File("/sys/class/thermal")

    fun readSnapshot(): ThermalSnapshot {
        val zones = thermalPath.listFiles()
            ?: return ThermalSnapshot(emptyList(), null, null, 0, 0, 0, 0)

        val thermalZones = zones.filter {
            it.isDirectory && Regex("thermal_zone\\d+").matches(it.name)
        }

        val readings = mutableListOf<ThermalReading>()
        var maxCpu: Float? = null
        var maxGpu: Float? = null
        var readErrors = 0
        var invalidValues = 0
        var skippedZones = 0

        for (zone in thermalZones) {
            try {
                val typeFile = File(zone, "type")
                val tempFile = File(zone, "temp")

                if (!typeFile.canRead() || !tempFile.canRead()) {
                    readErrors++
                    skippedZones++
                    continue
                }

                val name = try {
                    typeFile.readText().trim()
                } catch (_: Exception) {
                    readErrors++
                    skippedZones++
                    continue
                }

                val raw = try {
                    tempFile.readText().trim().toFloatOrNull()
                } catch (_: Exception) {
                    readErrors++
                    skippedZones++
                    continue
                }

                if (raw == null) {
                    invalidValues++
                    skippedZones++
                    continue
                }

                val temperature = if (raw >= 1000f) {
                    raw / 1000f
                } else {
                    raw
                }

                if (temperature !in -20f..150f) {
                    invalidValues++
                    skippedZones++
                    continue
                }

                readings.add(ThermalReading(name, temperature))

                if (name.startsWith("cpu-") && name.endsWith("-usr")) {
                    if (maxCpu == null || temperature > maxCpu) {
                        maxCpu = temperature
                    }
                }

                if (name.startsWith("gpuss-") && name.endsWith("-usr")) {
                    if (maxGpu == null || temperature > maxGpu) {
                        maxGpu = temperature
                    }
                }

            } catch (_: Exception) {
                readErrors++
                skippedZones++
            }
        }

        return ThermalSnapshot(
            readings,
            maxCpu,
            maxGpu,
            thermalZones.size,
            readErrors,
            invalidValues,
            skippedZones
        )
    }

    fun readAll(): List<ThermalReading> = readSnapshot().readings

    fun maxCpuTemperature(): Float? = readSnapshot().maxCpuTemperature

    fun maxGpuTemperature(): Float? = readSnapshot().maxGpuTemperature
}
