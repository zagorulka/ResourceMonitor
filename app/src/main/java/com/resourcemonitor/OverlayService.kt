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
import android.widget.FrameLayout
import android.widget.TextView
import android.widget.ImageView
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
    private lateinit var container: FrameLayout
    private lateinit var panel: LinearLayout
    private lateinit var readings: TextView
    private lateinit var pinButton: ImageView
    private lateinit var controls: LinearLayout
    private lateinit var params: WindowManager.LayoutParams

    private val handler = Handler(Looper.getMainLooper())
    private val executor = Executors.newSingleThreadScheduledExecutor()

    private val hideControlsRunnable = Runnable {
        if (::controls.isInitialized && controls.visibility == View.VISIBLE) {
            controls.visibility = View.GONE
            updateContainerLayout()
        }
    }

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

    @Volatile
    private var serviceDestroyed = false

    private var panelX = 0
    private var panelY = 0

    private var initialX = 0
    private var initialY = 0
    private var initialTouchX = 0f
    private var initialTouchY = 0f

    private var pendingX = 0
    private var pendingY = 0
    private var framePending = false

    @Volatile
    private var isDragging = false

    private var touchMoved = false

    private var controlsAbove = false
    private var panelLeft = 0
    private var panelTop = 0

    private fun dp(value: Int): Int =
        (value * resources.displayMetrics.density).toInt()

    private fun getScreenMetrics(): DisplayMetrics {
        return DisplayMetrics().also {
            windowManager.defaultDisplay.getRealMetrics(it)
        }
    }

    private fun clampPanelPosition(x: Int, y: Int): Pair<Int, Int> {
        val metrics = getScreenMetrics()

        val maxX = (metrics.widthPixels - panel.width).coerceAtLeast(0)
        val maxY = (metrics.heightPixels - panel.height).coerceAtLeast(0)

        return Pair(
            x.coerceIn(0, maxX),
            y.coerceIn(0, maxY)
        )
    }

    private fun updateContainerLayout() {
        if (!::container.isInitialized || !container.isAttachedToWindow) return

        container.measure(
            View.MeasureSpec.makeMeasureSpec(
                getScreenMetrics().widthPixels,
                View.MeasureSpec.AT_MOST
            ),
            View.MeasureSpec.makeMeasureSpec(
                getScreenMetrics().heightPixels,
                View.MeasureSpec.AT_MOST
            )
        )

        val metrics = getScreenMetrics()
        val gap = dp(5)

        val panelWidth = panel.measuredWidth
        val panelHeight = panel.measuredHeight

        val controlsVisible = controls.visibility == View.VISIBLE

        val controlsWidth = if (controlsVisible) {
            controls.measuredWidth
        } else {
            0
        }

        val controlsHeight = if (controlsVisible) {
            controls.measuredHeight
        } else {
            0
        }

        val containerWidth = maxOf(panelWidth, controlsWidth)
        val containerHeight = panelHeight +
            if (controlsVisible) controlsHeight + gap else 0

        if (controlsVisible) {
            val spaceAbove = panelY
            val spaceBelow = metrics.heightPixels - panelY - panelHeight

            controlsAbove = when {
                spaceBelow >= controlsHeight + gap -> false
                spaceAbove >= controlsHeight + gap -> true
                spaceAbove > spaceBelow -> true
                else -> false
            }
        }

        panelLeft = (containerWidth - panelWidth) / 2
        panelTop = if (controlsVisible && controlsAbove) {
            controlsHeight + gap
        } else {
            0
        }

        val controlsLeft = (containerWidth - controlsWidth) / 2
        val controlsTop = if (controlsAbove) {
            0
        } else {
            panelHeight + gap
        }

        (panel.layoutParams as FrameLayout.LayoutParams).apply {
            width = FrameLayout.LayoutParams.WRAP_CONTENT
            height = FrameLayout.LayoutParams.WRAP_CONTENT
            gravity = Gravity.TOP or Gravity.START
            leftMargin = panelLeft
            topMargin = panelTop
        }

        if (controlsVisible) {
            (controls.layoutParams as FrameLayout.LayoutParams).apply {
                width = FrameLayout.LayoutParams.WRAP_CONTENT
                height = FrameLayout.LayoutParams.WRAP_CONTENT
                gravity = Gravity.TOP or Gravity.START
                leftMargin = controlsLeft
                topMargin = controlsTop
            }
        }

        container.layoutParams = container.layoutParams.apply {
            width = containerWidth
            height = containerHeight
        }

        val rootX = panelX - panelLeft
        val rootY = panelY - panelTop

        params.x = rootX.coerceIn(
            0,
            (metrics.widthPixels - containerWidth).coerceAtLeast(0)
        )

        params.y = rootY.coerceIn(
            0,
            (metrics.heightPixels - containerHeight).coerceAtLeast(0)
        )

        container.requestLayout()
        windowManager.updateViewLayout(container, params)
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
                if (::container.isInitialized) {
                    rebuildLayout()
                }
            }
        }

        return START_STICKY
    }

    private fun createLargeNotificationIcon(): android.graphics.Bitmap? {
        val drawable = getDrawable(R.mipmap.ic_launcher) ?: return null
        val bitmap = android.graphics.Bitmap.createBitmap(128, 128, android.graphics.Bitmap.Config.ARGB_8888)
        drawable.setBounds(0, 0, 128, 128)
        drawable.draw(android.graphics.Canvas(bitmap))
        return bitmap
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
            .setSmallIcon(R.drawable.ic_notification)
            .setLargeIcon(createLargeNotificationIcon())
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
                values.add("RAM: ${String.format(Locale.US, "%.1fGB", data.ram.availableMb / 1024f)}")
            }

            readings.text = values.joinToString(
                if (OverlaySettings.isHorizontal(this)) "   " else "\n"
            )

            readings.visibility =
                if (values.isEmpty()) View.GONE else View.VISIBLE

            panel.requestLayout()
            updateContainerLayout()
        }
    }

    private fun applyAppearance() {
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
        readings.setAutoSizeTextTypeWithDefaults(
            TextView.AUTO_SIZE_TEXT_TYPE_NONE
        )
        readings.textSize = 10f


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

            background = GradientDrawable().apply {
                setColor(Color.argb(190, 35, 35, 40))
                cornerRadius = dp(6).toFloat()
                setStroke(dp(1), Color.argb(150, 210, 210, 210))
            }
            layoutParams = LinearLayout.LayoutParams(
                dp(24),
                dp(24)
            )
        }
    }

    private fun updateLockIcon() {
        val isLocked = OverlaySettings.isLocked(this)
        pinButton.setImageResource(
            if (isLocked) android.R.drawable.ic_lock_lock
            else android.R.drawable.ic_lock_idle_lock
        )
        pinButton.imageTintList = android.content.res.ColorStateList.valueOf(Color.WHITE)
        pinButton.alpha = if (isLocked) 1f else 0.65f
    }

    private fun createLockAction(): ImageView {
        return ImageView(this).apply {
            scaleType = ImageView.ScaleType.CENTER_INSIDE
            setPadding(dp(5), dp(5), dp(5), dp(5))
            background = GradientDrawable().apply {
                setColor(Color.argb(190, 35, 35, 40))
                cornerRadius = dp(6).toFloat()
                setStroke(dp(1), Color.argb(150, 210, 210, 210))
            }
            layoutParams = LinearLayout.LayoutParams(dp(24), dp(24))
            isClickable = true
            setImageResource(if (OverlaySettings.isLocked(this@OverlayService)) android.R.drawable.ic_lock_lock else android.R.drawable.ic_lock_idle_lock)
            imageTintList = android.content.res.ColorStateList.valueOf(Color.WHITE)
            alpha = if (OverlaySettings.isLocked(this@OverlayService)) 1f else 0.65f
            setOnClickListener {
                OverlaySettings.setLocked(this@OverlayService, !OverlaySettings.isLocked(this@OverlayService))
                updateLockIcon()
            }
        }
    }

    private fun showControls() {
        handler.removeCallbacks(hideControlsRunnable)

        controls.visibility = View.VISIBLE
        updateContainerLayout()

        handler.postDelayed(hideControlsRunnable, 3500)
    }

    private fun createOverlay() {
        windowManager = getSystemService(WINDOW_SERVICE) as WindowManager

        container = FrameLayout(this)

        panel = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(7), dp(4), dp(7), dp(4))
            minimumWidth = dp(86)

            background = GradientDrawable().apply {
                setColor(Color.argb(220, 25, 25, 30))
                cornerRadius = dp(9).toFloat()
                setStroke(dp(1), Color.GRAY)
            }
        }

        readings = TextView(this).apply {
            textSize = 10f
            setTextColor(Color.WHITE)
            typeface = android.graphics.Typeface.MONOSPACE
            setPadding(dp(3), dp(3), dp(3), dp(3))
            gravity = Gravity.CENTER_VERTICAL
        }

        pinButton = createLockAction()

        controls = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            visibility = View.GONE
        }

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

        container.addView(
            panel,
            FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.WRAP_CONTENT,
                FrameLayout.LayoutParams.WRAP_CONTENT
            )
        )

        container.addView(
            controls,
            FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.WRAP_CONTENT,
                FrameLayout.LayoutParams.WRAP_CONTENT
            )
        )

        panel.addView(readings)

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

        panel.setOnTouchListener { _, event ->
            when (event.action) {
                MotionEvent.ACTION_DOWN -> {
                    initialX = panelX
                    initialY = panelY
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
                        (kotlin.math.abs(dx) > dp(6) ||
                         kotlin.math.abs(dy) > dp(6))
                    ) {
                        touchMoved = true
                    }

                    if (touchMoved) {
                        pendingX = initialX + dx.toInt()
                        pendingY = initialY + dy.toInt()

                        if (!framePending) {
                            framePending = true

                            panel.postOnAnimation {
                                framePending = false

                                if (container.isAttachedToWindow &&
                                    isDragging &&
                                    !OverlaySettings.isLocked(this)
                                ) {
                                    val position = clampPanelPosition(
                                        pendingX,
                                        pendingY
                                    )

                                    panelX = position.first
                                    panelY = position.second

                                    updateContainerLayout()
                                }
                            }
                        }
                    }

                    true
                }

                MotionEvent.ACTION_UP,
                MotionEvent.ACTION_CANCEL -> {
                    isDragging = false

                    if (event.action == MotionEvent.ACTION_UP &&
                        !touchMoved
                    ) {
                        showControls()
                    }

                    true
                }

                else -> false
            }
        }

        applyAppearance()

        container.measure(
            View.MeasureSpec.makeMeasureSpec(
                getScreenMetrics().widthPixels,
                View.MeasureSpec.AT_MOST
            ),
            View.MeasureSpec.makeMeasureSpec(
                getScreenMetrics().heightPixels,
                View.MeasureSpec.AT_MOST
            )
        )

        panelX = dp(30)
        panelY = dp(150)

        updateContainerLayout()
        windowManager.addView(container, params)
    }

    private fun rebuildLayout() {
        panel.removeAllViews()
        panel.addView(readings)

        updateLockIcon()

        applyAppearance()

        panel.requestLayout()
        updateContainerLayout()
    }

    override fun onDestroy() {
        OverlaySettings.setEnabled(this, false)
        serviceDestroyed = true

        executor.shutdownNow()
        handler.removeCallbacksAndMessages(null)

        if (::container.isInitialized && container.isAttachedToWindow) {
            windowManager.removeView(container)
        }

        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null
}
