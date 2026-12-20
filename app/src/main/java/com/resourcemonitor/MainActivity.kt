package com.resourcemonitor

import android.app.Activity
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.graphics.Typeface
import android.view.Gravity
import android.widget.TextView
import com.resourcemonitor.monitor.*
import java.util.Locale
import java.util.concurrent.Executors
import java.util.concurrent.ScheduledFuture
import java.util.concurrent.TimeUnit

class MainActivity : Activity() {

    private lateinit var output: TextView
    private val handler = Handler(Looper.getMainLooper())

    private val cpuExecutor = Executors.newSingleThreadScheduledExecutor()
    private var cpuFuture: ScheduledFuture<*>? = null

    private var cpuUsage: Float? = null
    private var cpuStatus = "Ожидание..."
    private var hardwareCpuTestResult = "Проверка..."

    private val batteryMonitor by lazy {
        BatteryMonitor(this)
    }

    private val thermalMonitor = ThermalMonitor()
    private val cpuMonitor = CpuMonitor()

    private val ramMonitor by lazy {
        RamMonitor(this)
    }

    private val updateTask = object : Runnable {
        override fun run() {
            updateDisplay()
            handler.postDelayed(this, 1000)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        output = TextView(this).apply {
            textSize = 17f
            typeface = Typeface.MONOSPACE
            gravity = Gravity.CENTER_VERTICAL
            setPadding(32, 32, 32, 32)
        }

        setContentView(output)

        Thread {
            val result = HardwareCpuTest(this).run()
            handler.post {
                hardwareCpuTestResult = result
                updateDisplay()
            }
        }.start()
    }

    override fun onResume() {
        super.onResume()

        handler.removeCallbacks(updateTask)
        handler.post(updateTask)

        cpuFuture?.cancel(false)
        cpuFuture = cpuExecutor.scheduleAtFixedRate({
            val usage = cpuMonitor.readUsage()
            val status = cpuMonitor.status

            handler.post {
                cpuUsage = usage
                cpuStatus = status
            }
        }, 0, 1, TimeUnit.SECONDS)
    }

    override fun onPause() {
        handler.removeCallbacks(updateTask)
        cpuFuture?.cancel(false)
        cpuFuture = null
        super.onPause()
    }

    override fun onDestroy() {
        cpuExecutor.shutdownNow()
        super.onDestroy()
    }

    private fun updateDisplay() {
        val thermal = thermalMonitor.readSnapshot()

        val cpuTemp = thermal.maxCpuTemperature
        val gpuTemp = thermal.maxGpuTemperature

        val batteryTemp = batteryMonitor.readTemperature()
        val ram = ramMonitor.read()

        fun temperature(value: Float?): String =
            value?.let {
                String.format(Locale.US, "%.1f °C", it)
            } ?: "Недоступно"

        fun percentage(value: Float?): String =
            value?.let {
                String.format(Locale.US, "%.1f %%", it)
            } ?: "Измерение..."

        output.text = """
            RESOURCE MONITOR
            Version 0.2.0
            ────────────────────
            CPU
            Temperature: ${temperature(cpuTemp)}
            Load: ${percentage(cpuUsage)}
            Status: $cpuStatus
            Hardware API: $hardwareCpuTestResult

            GPU
            Temperature: ${temperature(gpuTemp)}

            BATTERY
            Temperature: ${temperature(batteryTemp)}

            RAM
            Used: ${ram.usedMb} MB
            Available: ${ram.availableMb} MB
            Total: ${ram.totalMb} MB
            ────────────────────
            Thermal zones: ${thermal.totalZones}
            Readable sensors: ${thermal.readings.size}
            Read errors: ${thermal.readErrors}
            Invalid values: ${thermal.invalidValues}
            Skipped zones: ${thermal.skippedZones}
            Refresh: 1 second
        """.trimIndent()
    }
}
