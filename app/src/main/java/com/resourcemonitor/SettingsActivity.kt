package com.resourcemonitor

import android.app.Activity
import android.os.Bundle
import android.content.Intent
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.ColorDrawable
import android.content.res.ColorStateList
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.SeekBar
import android.widget.Switch
import android.widget.TextView

class SettingsActivity : Activity() {

    private var textSize = 10
    private var opacity = 220
    private var textColor = 0
    private var backgroundColor = 0
    private var locked = false
    private var horizontal = false
    private var cpuVisible = true
    private var gpuVisible = true
    private var batteryVisible = true
    private var ramVisible = true

    private val accent = Color.rgb(75, 205, 225)
    private val textMain = Color.rgb(235, 240, 245)
    private val textSecondary = Color.rgb(145, 158, 172)
    private val cardColor = Color.rgb(27, 33, 42)
    private val borderColor = Color.rgb(48, 59, 72)
    private val pageColor = Color.rgb(16, 20, 27)

    private fun dp(value: Int): Int =
        (value * resources.displayMetrics.density).toInt()

    private fun rounded(
        color: Int,
        radius: Int = 12,
        stroke: Int = 0
    ): GradientDrawable {
        return GradientDrawable().apply {
            setColor(color)
            cornerRadius = dp(radius).toFloat()
            if (stroke != 0) {
                setStroke(dp(1), stroke)
            }
        }
    }

    private fun applySettingsToOverlay() {
        OverlaySettings.save(
            this,
            textSize,
            opacity,
            textColor,
            backgroundColor,
            OverlaySettings.isLocked(this),
            horizontal,
            cpuVisible,
            gpuVisible,
            batteryVisible,
            ramVisible
        )

        if (OverlaySettings.isEnabled(this)) {
            startService(
                Intent(this, OverlayService::class.java)
                    .setAction(OverlayService.ACTION_APPLY_SETTINGS)
            )
        }
    }

    private fun addSection(
        parent: LinearLayout,
        title: String,
        description: String? = null
    ): LinearLayout {
        val card = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(15), dp(12), dp(15), dp(14))
            background = rounded(cardColor, 14, borderColor)
        }

        val heading = TextView(this).apply {
            text = title
            textSize = 14f
            setTextColor(textMain)
            typeface = android.graphics.Typeface.DEFAULT_BOLD
        }
        card.addView(heading)

        if (description != null) {
            val info = TextView(this).apply {
                text = description
                textSize = 12f
                setTextColor(textSecondary)
                setPadding(0, dp(3), 0, dp(9))
            }
            card.addView(info)
        } else {
            card.addView(View(this), LinearLayout.LayoutParams(1, dp(9)))
        }

        parent.addView(
            card,
            LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply {
                bottomMargin = dp(10)
            }
        )

        return card
    }

    private fun addChoices(
        parent: LinearLayout,
        labels: List<String>,
        selected: Int,
        onSelected: (Int) -> Unit
    ) {
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
        }

        val items = mutableListOf<TextView>()

        fun updateSelection(index: Int) {
            items.forEachIndexed { i, item ->
                val active = i == index
                item.background = rounded(
                    if (active) Color.rgb(35, 91, 105) else Color.rgb(35, 42, 52),
                    9,
                    if (active) accent else borderColor
                )
                item.setTextColor(if (active) Color.WHITE else textSecondary)
            }
        }

        labels.forEachIndexed { index, label ->
            val item = TextView(this).apply {
                text = label
                textSize = 12f
                gravity = Gravity.CENTER
                setPadding(dp(4), dp(10), dp(4), dp(10))
                minHeight = dp(40)
                isClickable = true
                isFocusable = true
                setOnClickListener {
                    updateSelection(index)
                    onSelected(index)
                }
            }

            items.add(item)

            row.addView(
                item,
                LinearLayout.LayoutParams(
                    0,
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                    1f
                ).apply {
                    if (index > 0) leftMargin = dp(6)
                }
            )
        }

        updateSelection(selected)
        parent.addView(row)
    }

    private fun addColorChoices(
        parent: LinearLayout,
        labels: List<String>,
        colors: List<Int>,
        selected: Int,
        onSelected: (Int) -> Unit
    ) {
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
        }

        val items = mutableListOf<LinearLayout>()

        fun updateSelection(index: Int) {
            items.forEachIndexed { i, item ->
                val active = i == index
                item.background = rounded(
                    if (active) Color.rgb(35, 91, 105) else Color.rgb(35, 42, 52),
                    9,
                    if (active) accent else borderColor
                )
                item.alpha = if (active) 1f else 0.8f
            }
        }

        labels.forEachIndexed { index, label ->
            val item = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER
                setPadding(dp(3), dp(8), dp(3), dp(8))
                isClickable = true
                isFocusable = true
                setOnClickListener {
                    updateSelection(index)
                    onSelected(index)
                }
            }

            val sample = View(this).apply {
                background = rounded(colors[index], 20, Color.rgb(110, 120, 130))
            }

            item.addView(
                sample,
                LinearLayout.LayoutParams(dp(20), dp(20)).apply {
                    bottomMargin = dp(5)
                }
            )

            val caption = TextView(this).apply {
                text = label
                textSize = 10f
                setTextColor(textMain)
                gravity = Gravity.CENTER
            }
            item.addView(caption)

            items.add(item)

            row.addView(
                item,
                LinearLayout.LayoutParams(
                    0,
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                    1f
                ).apply {
                    if (index > 0) leftMargin = dp(5)
                }
            )
        }

        updateSelection(selected)
        parent.addView(row)
    }

    private fun addSwitch(
        parent: LinearLayout,
        title: String,
        description: String,
        checked: Boolean,
        onChanged: (Boolean) -> Unit
    ) {
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, dp(7), 0, dp(7))
        }

        val labels = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
        }

        labels.addView(TextView(this).apply {
            text = title
            textSize = 13f
            setTextColor(textMain)
        })

        labels.addView(TextView(this).apply {
            text = description
            textSize = 11f
            setTextColor(textSecondary)
            setPadding(0, dp(2), 0, 0)
        })

        row.addView(
            labels,
            LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        )

        val toggle = Switch(this).apply {
            isChecked = checked
            thumbTintList = ColorStateList.valueOf(accent)
            trackTintList = ColorStateList.valueOf(Color.rgb(65, 78, 91))
            setOnCheckedChangeListener { _, value ->
                onChanged(value)
            }
        }

        row.addView(toggle)
        parent.addView(row)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        textSize = 10
        opacity = OverlaySettings.opacity(this)
        textColor = OverlaySettings.textColor(this)
        backgroundColor = OverlaySettings.backgroundColor(this)
        locked = OverlaySettings.isLocked(this)
        horizontal = OverlaySettings.isHorizontal(this)
        cpuVisible = OverlaySettings.isCpuVisible(this)
        gpuVisible = OverlaySettings.isGpuVisible(this)
        batteryVisible = OverlaySettings.isBatteryVisible(this)
        ramVisible = OverlaySettings.isRamVisible(this)

        window?.setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
        window?.statusBarColor = pageColor
        window?.navigationBarColor = pageColor

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = rounded(pageColor, 18)
            setPadding(dp(16), dp(12), dp(16), dp(12))
        }

        val header = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, dp(3), 0, dp(12))
        }

        val headerLabels = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
        }

        headerLabels.addView(TextView(this).apply {
            text = "Resource Monitor"
            textSize = 19f
            setTextColor(textMain)
            typeface = android.graphics.Typeface.DEFAULT_BOLD
        })

        headerLabels.addView(TextView(this).apply {
            text = "Настройки оверлея"
            textSize = 12f
            setTextColor(textSecondary)
            setPadding(0, dp(2), 0, 0)
        })

        header.addView(
            headerLabels,
            LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        )

        val close = TextView(this).apply {
            text = "✕"
            textSize = 18f
            gravity = Gravity.CENTER
            setTextColor(textSecondary)
            background = rounded(cardColor, 10, borderColor)
            isClickable = true
            setPadding(dp(11), dp(7), dp(11), dp(7))
            setOnClickListener { finish() }
        }
        header.addView(close)
        root.addView(header)

        val scroll = ScrollView(this).apply {
            isFillViewport = false
            overScrollMode = View.OVER_SCROLL_IF_CONTENT_SCROLLS
        }

        val content = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
        }

        val orientationCard = addSection(
            content,
            "Расположение",
            "Выбери расположение показателей"
        )

        addChoices(
            orientationCard,
            listOf("Вертикальное", "Горизонтальное"),
            if (horizontal) 1 else 0
        ) {
            horizontal = it == 1
            applySettingsToOverlay()
        }

        val opacityCard = addSection(
            content,
            "Прозрачность фона",
            "Чем ниже значение, тем прозрачнее окно"
        )

        val opacityValue = TextView(this).apply {
            text = "$opacity / 255"
            textSize = 12f
            setTextColor(accent)
            gravity = Gravity.END
        }
        opacityCard.addView(opacityValue)

        val opacityBar = SeekBar(this).apply {
            max = 155
            progress = (opacity - 100).coerceIn(0, 155)
            progressTintList = ColorStateList.valueOf(accent)
            thumbTintList = ColorStateList.valueOf(accent)
        }

        opacityCard.addView(opacityBar)

        opacityBar.setOnSeekBarChangeListener(
            object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(
                    bar: SeekBar?,
                    value: Int,
                    user: Boolean
                ) {
                    opacity = value + 100
                    opacityValue.text = "$opacity / 255"
                }

                override fun onStartTrackingTouch(bar: SeekBar?) {}

                override fun onStopTrackingTouch(bar: SeekBar?) {
                    applySettingsToOverlay()
                }
            }
        )

        val textCard = addSection(
            content,
            "Цвет текста",
            "Цвет показателей и кнопки фиксации"
        )

        addColorChoices(
            textCard,
            listOf("Белый", "Зелёный", "Голубой", "Жёлтый"),
            listOf(Color.WHITE, Color.GREEN, Color.CYAN, Color.YELLOW),
            textColor.coerceIn(0, 3)
        ) {
            textColor = it
            applySettingsToOverlay()
        }

        val backgroundCard = addSection(
            content,
            "Цвет фона",
            "Фон плавающего окна"
        )

        addColorChoices(
            backgroundCard,
            listOf("Серый", "Чёрный", "Синий"),
            listOf(
                Color.rgb(25, 25, 30),
                Color.BLACK,
                Color.rgb(10, 20, 55)
            ),
            backgroundColor.coerceIn(0, 2)
        ) {
            backgroundColor = it
            applySettingsToOverlay()
        }

        val visibleCard = addSection(
            content,
            "Отображаемые показатели",
            "Выбери, что показывать в оверлее"
        )

        addSwitch(
            visibleCard,
            "Температура CPU",
            "Температура процессора",
            cpuVisible
        ) {
            cpuVisible = it
            applySettingsToOverlay()
        }

        addSwitch(
            visibleCard,
            "Температура GPU",
            "Температура графического процессора",
            gpuVisible
        ) {
            gpuVisible = it
            applySettingsToOverlay()
        }

        addSwitch(
            visibleCard,
            "Температура аккумулятора",
            "Температура батареи",
            batteryVisible
        ) {
            batteryVisible = it
            applySettingsToOverlay()
        }

        addSwitch(
            visibleCard,
            "Использование RAM",
            "Занятая и общая оперативная память",
            ramVisible
        ) {
            ramVisible = it
            applySettingsToOverlay()
        }

        val lockCard = addSection(
            content,
            "Положение окна",
            "Запретить случайное перемещение оверлея"
        )

        addSwitch(
            lockCard,
            "Зафиксировать положение",
            "Перемещение будет отключено",
            locked
        ) {
            locked = it
            OverlaySettings.setLocked(this, it)
            applySettingsToOverlay()
        }

        scroll.addView(
            content,
            ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            )
        )

        root.addView(
            scroll,
            LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                0,
                1f
            )
        )

        setContentView(root)

        val screenWidth = resources.displayMetrics.widthPixels
        val screenHeight = resources.displayMetrics.heightPixels
        val dialogWidth = minOf(dp(440), screenWidth - dp(24))
        val dialogHeight = minOf(dp(680), screenHeight - dp(32))

        window?.setLayout(dialogWidth, dialogHeight)
    }
}
