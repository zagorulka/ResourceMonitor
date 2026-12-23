package com.resourcemonitor

import android.app.Service
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.content.pm.ServiceInfo
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import com.resourcemonitor.monitor.*

class OverlayService : Service() {

    private lateinit var windowManager: WindowManager
    private lateinit var panel: LinearLayout
    private lateinit var params: WindowManager.LayoutParams

    private val handler = Handler(Looper.getMainLooper())

    private val thermalMonitor = ThermalMonitor()
    private val batteryMonitor by lazy { BatteryMonitor(this) }
    private val ramMonitor by lazy { RamMonitor(this) }

    private lateinit var readings: TextView

    private var initialX = 0
    private var initialY = 0
    private var initialTouchX = 0f
    private var initialTouchY = 0f

    private val updateTask = object : Runnable {
        override fun run() {
            updateReadings()
            handler.postDelayed(this, 1000)
        }
    }

    override fun onCreate() {
        super.onCreate()
        startMonitorNotification()
        createOverlay()
        handler.post(updateTask)
    }

    override fun onStartCommand(
        intent: Intent?,
        flags: Int,
        startId: Int
    ): Int = START_STICKY

    private fun startMonitorNotification() {
        val channelId = "resource_monitor"

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                channelId,
                "Resource Monitor",
                NotificationManager.IMPORTANCE_LOW
            )
            getSystemService(NotificationManager::class.java)
                .createNotificationChannel(channel)
        }

        val notification = Notification.Builder(this, channelId)
            .setContentTitle("Resource Monitor")
            .setContentText("Плавающий монитор работает")
            .setSmallIcon(android.R.drawable.ic_menu_info_details)
            .build()

        if (Build.VERSION.SDK_INT >= 34) {
            startForeground(
                1,
                notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE
            )
        } else {
            startForeground(1, notification)
        }
    }

    private fun createOverlay() {
        windowManager = getSystemService(WINDOW_SERVICE) as WindowManager

        panel = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(16, 10, 16, 10)
            background = GradientDrawable().apply {
                setColor(Color.argb(220, 25, 25, 30))
                cornerRadius = 16f
                setStroke(1, Color.GRAY)
            }
        }

        val header = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }

        val title = TextView(this).apply {
            text = "RESOURCE MONITOR"
            setTextColor(Color.WHITE)
            textSize = 13f
            typeface = Typeface.DEFAULT_BOLD
        }

        val close = Button(this).apply {
            text = "×"
            textSize = 18f
            setTextColor(Color.WHITE)
            setBackgroundColor(Color.TRANSPARENT)
            setOnClickListener { stopSelf() }
        }

        header.addView(title, LinearLayout.LayoutParams(0, -2, 1f))
        header.addView(close, LinearLayout.LayoutParams(-2, -2))
        panel.addView(header)

        readings = TextView(this).apply {
            textSize = 13f
            typeface = Typeface.MONOSPACE
            setTextColor(Color.WHITE)
            setPadding(0, 6, 0, 0)
        }

        panel.addView(readings)

        params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = 30
            y = 150
        }

        panel.setOnTouchListener { _, event ->
            when (event.action) {
                MotionEvent.ACTION_DOWN -> {
                    initialX = params.x
                    initialY = params.y
                    initialTouchX = event.rawX
                    initialTouchY = event.rawY
                    true
                }

                MotionEvent.ACTION_MOVE -> {
                    params.x = initialX + (event.rawX - initialTouchX).toInt()
                    params.y = initialY + (event.rawY - initialTouchY).toInt()
                    windowManager.updateViewLayout(panel, params)
                    true
                }

                else -> false
            }
        }

        windowManager.addView(panel, params)
    }

    private fun updateReadings() {
        val thermal = thermalMonitor.readSnapshot()
        val battery = batteryMonitor.readTemperature()
        val ram = ramMonitor.read()

        fun temp(value: Float?): String =
            value?.let { "%.1f °C".format(java.util.Locale.US, it) }
                ?: "Недоступно"

        readings.text = """
            CPU:     ${temp(thermal.maxCpuTemperature)}
            GPU:     ${temp(thermal.maxGpuTemperature)}
            Battery: ${temp(battery)}
            RAM:     ${ram.usedMb} / ${ram.totalMb} MB
        """.trimIndent()
    }

    override fun onDestroy() {
        handler.removeCallbacks(updateTask)

        if (::panel.isInitialized && panel.isAttachedToWindow) {
            windowManager.removeView(panel)
        }

        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null
}
