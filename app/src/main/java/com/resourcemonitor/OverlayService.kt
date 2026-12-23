package com.resourcemonitor

import android.app.Service
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Intent
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.content.pm.ServiceInfo
import android.view.Gravity
import android.view.View
import android.view.MotionEvent
import android.view.WindowManager
import android.util.DisplayMetrics
import android.widget.LinearLayout
import android.widget.TextView
import com.resourcemonitor.monitor.*
import java.io.File
import java.util.Locale
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

class OverlayService : Service() {
    companion object {
        const val ACTION_APPLY_SETTINGS = "com.resourcemonitor.APPLY_SETTINGS"
    }

    private lateinit var windowManager: WindowManager
    private lateinit var panel: LinearLayout
    private lateinit var params: WindowManager.LayoutParams
    private lateinit var readings: TextView
    private lateinit var pinButton: TextView
    private lateinit var controls: LinearLayout
    private lateinit var controlsParams: WindowManager.LayoutParams

    private val hideControlsRunnable = Runnable {
        if (::controls.isInitialized) controls.visibility = View.GONE
    }

    private val handler = Handler(Looper.getMainLooper())
    private val executor = Executors.newSingleThreadScheduledExecutor()

    private val batteryMonitor by lazy { BatteryMonitor(this) }
    private val ramMonitor by lazy { RamMonitor(this) }

    private data class Sensor(val file: File, val isCpu: Boolean)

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

    private var pendingX = 0
    private var pendingY = 0
    private var framePending = false
    @Volatile private var isDragging = false
    private var touchMoved = false

    private fun dp(value: Int): Int =
        (value * resources.displayMetrics.density).toInt()

    private fun getScreenMetrics(): DisplayMetrics {
        return DisplayMetrics().also {
            windowManager.defaultDisplay.getRealMetrics(it)
        }
    }

    private fun clampPosition(x: Int, y: Int): Pair<Int, Int> {
        val metrics = getScreenMetrics()
        val maxX = (metrics.widthPixels - panel.width).coerceAtLeast(0)
        val maxY = (metrics.heightPixels - panel.height).coerceAtLeast(0)
        return Pair(x.coerceIn(0, maxX), y.coerceIn(0, maxY))
    }

    private fun updateControlsPosition() {
        if (!::controls.isInitialized ||
            !controls.isAttachedToWindow ||
            controls.visibility != View.VISIBLE ||
            !panel.isAttachedToWindow
        ) return

        val metrics = getScreenMetrics()

        controls.measure(
            View.MeasureSpec.makeMeasureSpec(
                metrics.widthPixels,
                View.MeasureSpec.AT_MOST
            ),
            View.MeasureSpec.makeMeasureSpec(
                metrics.heightPixels,
                View.MeasureSpec.AT_MOST
            )
        )

        val controlsWidth = controls.measuredWidth
        val controlsHeight = controls.measuredHeight
        val gap = dp(4)

        val panelTop = params.y
        val panelBottom = panelTop + panel.height

        val spaceAbove = panelTop
        val spaceBelow = metrics.heightPixels - panelBottom

        val placeBelow = when {
            spaceBelow >= controlsHeight + gap -> true
            spaceAbove >= controlsHeight + gap -> false
            else -> spaceBelow >= spaceAbove
        }

        val desiredX = params.x + (panel.width - controlsWidth) / 2
        val maxX = (metrics.widthPixels - controlsWidth).coerceAtLeast(0)

        val desiredY = if (placeBelow) {
            panelBottom + gap
        } else {
            panelTop - controlsHeight - gap
        }

        val maxY = (metrics.heightPixels - controlsHeight).coerceAtLeast(0)

        controlsParams.x = desiredX.coerceIn(0, maxX)
        controlsParams.y = desiredY.coerceIn(0, maxY)

        windowManager.updateViewLayout(controls, controlsParams)
    }

    override fun onCreate() {
        super.onCreate()
        OverlaySettings.setEnabled(this, true)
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
    ): Int {
        if (intent?.action == ACTION_APPLY_SETTINGS) {
            handler.post {
                if (::panel.isInitialized) {
                    rebuildLayout()
                }
            }
        }
        return START_STICKY
    }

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
        val zones = File("/sys/class/thermal").listFiles() ?: return

        sensors = zones.mapNotNull { zone ->
            if (!zone.isDirectory ||
                !Regex("thermal_zone\\d+").matches(zone.name)
            ) return@mapNotNull null

            try {
                val name = File(zone, "type").readText().trim()

                when {
                    name.startsWith("cpu-") && name.endsWith("-usr") ->
                        Sensor(File(zone, "temp"), true)

                    name.startsWith("gpuss-") && name.endsWith("-usr") ->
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
            val raw = file.readText().trim().toFloatOrNull() ?: return null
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
                    String.format(Locale.US, "%.1f°C", it)
                } ?: "--"

            val values = mutableListOf<String>()

            if (OverlaySettings.isCpuVisible(this)) {
                values.add("CPU: ${temp(data.cpu)}")
            }
            if (OverlaySettings.isGpuVisible(this)) {
                values.add("GPU: ${temp(data.gpu)}")
            }
            if (OverlaySettings.isBatteryVisible(this)) {
                values.add("BAT: ${temp(data.battery)}")
            }
            if (OverlaySettings.isRamVisible(this)) {
                values.add("RAM: ${data.ram.usedMb}/${data.ram.totalMb}MB")
            }

            readings.text = values.joinToString(
                if (OverlaySettings.isHorizontal(this)) "   " else "\n"
            )
            readings.visibility = if (values.isEmpty()) View.GONE else View.VISIBLE
            panel.requestLayout()
        }
    }

    private fun applyAppearance() {
        val size = 10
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

        readings.setTextColor(textColor)
        readings.setSingleLine(OverlaySettings.isHorizontal(this))
        readings.setHorizontallyScrolling(false)
        readings.maxWidth = Int.MAX_VALUE
        readings.setAutoSizeTextTypeWithDefaults(TextView.AUTO_SIZE_TEXT_TYPE_NONE)
        readings.textSize = size.toFloat()

        pinButton.setTextColor(textColor)

        (panel.background as? GradientDrawable)?.setColor(
            Color.argb(
                opacity,
                Color.red(backgroundColor),
                Color.green(backgroundColor),
                Color.blue(backgroundColor)
            )
        )
    }

    private fun createAction(
        symbol: String,
        action: () -> Unit
    ): TextView {
        return TextView(this).apply {
            text = symbol
            textSize = 17f
            gravity = Gravity.CENTER
            setTextColor(Color.WHITE)
            setPadding(0, 0, 0, 0)
            isClickable = true
            isFocusable = false
            setOnClickListener { action() }

            layoutParams = LinearLayout.LayoutParams(dp(24), dp(24))
        }
    }

    private fun showControls() {
        handler.removeCallbacks(hideControlsRunnable)
        controls.visibility = View.VISIBLE
        updateControlsPosition()
        handler.postDelayed(hideControlsRunnable, 3500)
    }

    private fun createOverlay() {
        windowManager = getSystemService(WINDOW_SERVICE) as WindowManager

        panel = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(7), dp(4), dp(7), dp(4))
            minimumWidth = dp(86)
            minimumHeight = dp(32)
            background = GradientDrawable().apply {
                setColor(Color.argb(220, 25, 25, 30))
                cornerRadius = dp(9).toFloat()
                setStroke(dp(1), Color.GRAY)
            }
        }

        readings = TextView(this).apply {
            textSize = 13f
            setTextColor(Color.WHITE)
            typeface = android.graphics.Typeface.MONOSPACE
            setPadding(dp(3), dp(3), dp(3), dp(3))
            gravity = Gravity.CENTER_VERTICAL
        }

        pinButton = createAction("📌") {
            val newLocked = !OverlaySettings.isLocked(this)
            OverlaySettings.setLocked(this, newLocked)
            pinButton.alpha = if (newLocked) 1f else 0.55f
        }

        params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = dp(30)
            y = dp(150)
        }

        controlsParams = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
        }

        panel.setOnTouchListener { _, event ->
            when (event.action) {
                MotionEvent.ACTION_DOWN -> {
                    initialX = params.x
                    initialY = params.y
                    initialTouchX = event.rawX
                    initialTouchY = event.rawY
                    touchMoved = false
                    isDragging = !OverlaySettings.isLocked(this)
                    true
                }

                MotionEvent.ACTION_MOVE -> {
                    if (OverlaySettings.isLocked(this)) {
                        return@setOnTouchListener true
                    }

                    val dx = event.rawX - initialTouchX
                    val dy = event.rawY - initialTouchY

                    if (!touchMoved &&
                        (kotlin.math.abs(dx) > dp(6) || kotlin.math.abs(dy) > dp(6))
                    ) {
                        touchMoved = true
                    }

                    if (touchMoved) {
                        val position = clampPosition(
                            initialX + dx.toInt(),
                            initialY + dy.toInt()
                        )

                        pendingX = position.first
                        pendingY = position.second

                        if (!framePending) {
                            framePending = true
                            panel.postOnAnimation {
                                framePending = false
                                if (panel.isAttachedToWindow &&
                                    isDragging &&
                                    !OverlaySettings.isLocked(this)
                                ) {
                                    params.x = pendingX
                                    params.y = pendingY
                                    windowManager.updateViewLayout(panel, params)
                                    updateControlsPosition()
                                }
                            }
                        }
                    }
                    true
                }

                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    isDragging = false
                    if (event.action == MotionEvent.ACTION_UP && !touchMoved) {
                        showControls()
                    }
                    true
                }

                else -> false
            }
        }

        rebuildLayout()
        windowManager.addView(panel, params)
        windowManager.addView(controls, controlsParams)
    }

    private fun rebuildLayout() {
        val wasAttached = panel.isAttachedToWindow

        if (::controls.isInitialized && controls.isAttachedToWindow) {
            windowManager.removeView(controls)
        }

        panel.removeAllViews()

        controls = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            visibility = View.GONE
        }

        pinButton.alpha = if (OverlaySettings.isLocked(this)) 1f else 0.55f

        (pinButton.parent as? android.view.ViewGroup)?.removeView(pinButton)
        controls.addView(pinButton)

        controls.addView(createAction("⚙") {
            startActivity(
                Intent(this, SettingsActivity::class.java)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            )
        })

        controls.addView(createAction("×") {
            stopSelf()
        })

        panel.addView(readings)
        applyAppearance()
        panel.requestLayout()

        if (wasAttached) {
            val position = clampPosition(params.x, params.y)
            params.x = position.first
            params.y = position.second
            windowManager.updateViewLayout(panel, params)
            windowManager.addView(controls, controlsParams)
        }
    }

    override fun onDestroy() {
        OverlaySettings.setEnabled(this, false)
        serviceDestroyed = true
        executor.shutdownNow()
        handler.removeCallbacksAndMessages(null)

        if (::controls.isInitialized && controls.isAttachedToWindow) {
            windowManager.removeView(controls)
        }

        if (::panel.isInitialized && panel.isAttachedToWindow) {
            windowManager.removeView(panel)
        }

        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null
}
