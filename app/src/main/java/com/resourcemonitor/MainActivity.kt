package com.resourcemonitor

import android.app.Activity
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.graphics.Typeface
import android.view.Gravity
import android.view.ViewGroup
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import com.resourcemonitor.monitor.*
import java.util.Locale
import java.util.concurrent.Executors

class MainActivity : Activity() {

    private lateinit var output: TextView

    private val handler = Handler(Looper.getMainLooper())
    private val monitorExecutor = Executors.newSingleThreadExecutor()

    @Volatile
    private var screenResumed = false

    private val batteryMonitor by lazy { BatteryMonitor(this) }
    private val thermalMonitor = ThermalMonitor()
    private val ramMonitor by lazy { RamMonitor(this) }

    private val updateTask = object : Runnable {
        override fun run() {
            if (!screenResumed) return

            monitorExecutor.execute {
                val text = try {
                    collectReadings()
                } catch (_: Exception) {
                    "Ошибка получения данных"
                }

                handler.post {
                    if (!screenResumed) return@post

                    output.text = text
                    handler.postDelayed(this, 1000)
                }
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val layout = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(24, 24, 24, 24)
        }

        val startButton = Button(this).apply {
            text = "Запустить плавающий монитор"
            setOnClickListener {
                if (Settings.canDrawOverlays(this@MainActivity)) {
                    val intent = Intent(
                        this@MainActivity,
                        OverlayService::class.java
                    )
                    startForegroundService(intent)
                } else {
                    val intent = Intent(
                        Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                        Uri.parse("package:$packageName")
                    )
                    startActivity(intent)
                }
            }
        }

        layout.addView(
            startButton,
            LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            )
        )

        output = TextView(this).apply {
            textSize = 16f
            typeface = Typeface.MONOSPACE
            gravity = Gravity.TOP
            setPadding(8, 24, 8, 8)
        }

        layout.addView(
            output,
            LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                0,
                1f
            )
        )

        setContentView(layout)
    }

    override fun onResume() {
        super.onResume()
        screenResumed = true
        handler.removeCallbacks(updateTask)
        handler.post(updateTask)
    }

    override fun onPause() {
        screenResumed = false
        handler.removeCallbacks(updateTask)
        super.onPause()
    }

    override fun onDestroy() {
        screenResumed = false
        handler.removeCallbacksAndMessages(null)
        monitorExecutor.shutdownNow()
        super.onDestroy()
    }

    private fun collectReadings(): String {
        val thermal = thermalMonitor.readSnapshot()
        val battery = batteryMonitor.readTemperature()
        val ram = ramMonitor.read()

        fun temp(value: Float?): String =
            value?.let {
                String.format(Locale.US, "%.1f °C", it)
            } ?: "Недоступно"

        return """
            RESOURCE MONITOR
            Version 0.2.0
            ────────────────────
            CPU
            Temperature: ${temp(thermal.maxCpuTemperature)}

            GPU
            Temperature: ${temp(thermal.maxGpuTemperature)}

            BATTERY
            Temperature: ${temp(battery)}

            RAM
            Used: ${ram.usedMb} MB
            Available: ${ram.availableMb} MB
            Total: ${ram.totalMb} MB

            Thermal zones: ${thermal.totalZones}
            Readable sensors: ${thermal.readings.size}
            Read errors: ${thermal.readErrors}
            Invalid values: ${thermal.invalidValues}
            Skipped zones: ${thermal.skippedZones}
        """.trimIndent()
    }
}
