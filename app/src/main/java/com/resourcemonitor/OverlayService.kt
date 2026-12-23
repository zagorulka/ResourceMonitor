package com.resourcemonitor

import android.app.Service
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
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
import android.view.WindowManager
import android.util.DisplayMetrics
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import com.resourcemonitor.monitor.*
import java.io.File
import java.util.Locale
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

class OverlayService : Service() {
    companion object { const val ACTION_APPLY_SETTINGS = "com.resourcemonitor.APPLY_SETTINGS" }


    private lateinit var windowManager: WindowManager
    private lateinit var panel: LinearLayout
    private lateinit var params: WindowManager.LayoutParams
    private lateinit var readings: TextView
    private lateinit var titleView: TextView

    private val handler = Handler(Looper.getMainLooper())
    private val executor = Executors.newSingleThreadScheduledExecutor()

    private val batteryMonitor by lazy { BatteryMonitor(this) }
    private val ramMonitor by lazy { RamMonitor(this) }

    private data class Sensor(
        val file: File,
        val isCpu: Boolean
    )

    private data class MonitorData(
        val cpu: Float?,
        val gpu: Float?,
        val battery: Float?,
        val ram: RamReading
    )

    private var sensors: List<Sensor> = emptyList()
    @Volatile private var serviceDestroyed = false

    private var initialX = 0
    private var initialY = 0
    private var initialTouchX = 0f
    private var initialTouchY = 0f

    private fun clampPosition(x: Int, y: Int): Pair<Int, Int> {
        val metrics = DisplayMetrics()
        windowManager.defaultDisplay.getRealMetrics(metrics)
        val maxX = (metrics.widthPixels - panel.width).coerceAtLeast(0)
        val maxY = (metrics.heightPixels - panel.height).coerceAtLeast(0)
        return Pair(x.coerceIn(0, maxX), y.coerceIn(0, maxY))
    }

    private var pendingX = 0
    private var pendingY = 0
    private var framePending = false
    @Volatile private var isDragging = false

    override fun onCreate() {
        super.onCreate()
        startMonitorNotification()
        createOverlay()

        executor.execute {
            discoverSensors()
            readMonitorData()
            executor.scheduleWithFixedDelay(
                { readMonitorData() },
                1,
                1,
                TimeUnit.SECONDS
            )
        }

    }

    override fun onStartCommand(
        intent: Intent?,
        flags: Int,
        startId: Int
    ): Int { if (intent?.action == ACTION_APPLY_SETTINGS) handler.post { if (::panel.isInitialized) applyAppearance() }; return START_STICKY }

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

    private fun discoverSensors() {
        val zones = File("/sys/class/thermal").listFiles()
            ?: return

        sensors = zones.mapNotNull { zone ->
            if (!zone.isDirectory ||
                !Regex("thermal_zone\\d+").matches(zone.name)
            ) return@mapNotNull null

            try {
                val name = File(zone, "type").readText().trim()

                when {
                    name.startsWith("cpu-") &&
                        name.endsWith("-usr") ->
                        Sensor(File(zone, "temp"), true)

                    name.startsWith("gpuss-") &&
                        name.endsWith("-usr") ->
                        Sensor(File(zone, "temp"), false)

                    else -> null
                }
            } catch (_: Exception) {
                null
            }
        }
    }

    private fun readTemperature(file: File): Float? {
        return try {
            val raw = file.readText().trim().toFloatOrNull()
                ?: return null

            val value = if (raw >= 1000f) raw / 1000f else raw

            value.takeIf { it in -20f..150f }
        } catch (_: Exception) {
            null
        }
    }

    private fun readMonitorData() {
        var cpu: Float? = null
        var gpu: Float? = null

        for (sensor in sensors) {
            val value = readTemperature(sensor.file) ?: continue

            if (sensor.isCpu) {
                if (cpu == null || value > cpu) cpu = value
            } else {
                if (gpu == null || value > gpu) gpu = value
            }
        }

        val data = try {
            MonitorData(
                cpu,
                gpu,
                batteryMonitor.readTemperature(),
                ramMonitor.read()
            )
        } catch (_: Exception) {
            return
        }

        handler.post {
            if (!::readings.isInitialized || serviceDestroyed) return@post

            fun temp(value: Float?): String =
                value?.let {
                    String.format(Locale.US, "%.1f °C", it)
                } ?: "Недоступно"

            readings.text = """
                CPU:     ${temp(data.cpu)}
                GPU:     ${temp(data.gpu)}
                Battery: ${temp(data.battery)}
                RAM:     ${data.ram.usedMb} / ${data.ram.totalMb} MB
            """.trimIndent()
        }
    }

    private fun applyAppearance() {
        val size = OverlaySettings.textSize(this).toFloat()
        val opacity = OverlaySettings.opacity(this).coerceIn(100, 255)
        val textColor = when (OverlaySettings.textColor(this)) {
            1 -> Color.GREEN
            2 -> Color.CYAN
            3 -> Color.YELLOW
            else -> Color.WHITE
        }
        val backgroundColor = when (OverlaySettings.backgroundColor(this)) {
            1 -> Color.BLACK
            2 -> Color.rgb(10, 20, 55)
            else -> Color.rgb(25, 25, 30)
        }
        if (::readings.isInitialized) {
            readings.textSize = size
            readings.setTextColor(textColor)
        }
        if (::titleView.isInitialized) titleView.setTextColor(textColor)
        if (::panel.isInitialized) {
            (panel.background as? GradientDrawable)?.setColor(Color.argb(opacity, Color.red(backgroundColor), Color.green(backgroundColor), Color.blue(backgroundColor)))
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

        titleView = TextView(this).apply {
            text = "RESOURCE MONITOR"
            setTextColor(Color.WHITE)
            textSize = 13f
            typeface = Typeface.DEFAULT_BOLD
        }

        val settings = Button(this).apply {
            text = "⚙"
            setTextColor(Color.WHITE)
            setBackgroundColor(Color.TRANSPARENT)
            setOnClickListener { startActivity(Intent(this@OverlayService, SettingsActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
        }

        val close = Button(this).apply {
            text = "×"
            textSize = 18f
            setTextColor(Color.WHITE)
            setBackgroundColor(Color.TRANSPARENT)
            setOnClickListener { stopSelf() }
        }

        header.addView(titleView, LinearLayout.LayoutParams(0, -2, 1f))
        header.addView(settings, LinearLayout.LayoutParams(-2, -2))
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
                    if (OverlaySettings.isLocked(this@OverlayService)) return@setOnTouchListener true
                    isDragging = true
                    initialX = params.x
                    initialY = params.y
                    initialTouchX = event.rawX
                    initialTouchY = event.rawY
                    true
                }

                MotionEvent.ACTION_MOVE -> {
                    if (!isDragging || OverlaySettings.isLocked(this@OverlayService)) {
                        isDragging = false
                        return@setOnTouchListener true
                    }
                    val position = clampPosition(
                        initialX + (event.rawX - initialTouchX).toInt(),
                        initialY + (event.rawY - initialTouchY).toInt()
                    )
                    pendingX = position.first
                    pendingY = position.second

                    if (!framePending) {
                        framePending = true
                        panel.postOnAnimation {
                            framePending = false
                            if (panel.isAttachedToWindow && isDragging && !OverlaySettings.isLocked(this@OverlayService)) {
                                params.x = pendingX
                                params.y = pendingY
                                windowManager.updateViewLayout(panel, params)
                            }
                        }
                    }
                    true
                }

                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    isDragging = false
                    true
                }

                else -> false
            }
        }

        applyAppearance()
        windowManager.addView(panel, params)
    }

    override fun onDestroy() {
        serviceDestroyed = true
        executor.shutdownNow()
        handler.removeCallbacksAndMessages(null)

        if (::panel.isInitialized && panel.isAttachedToWindow) {
            windowManager.removeView(panel)
        }

        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null
}
