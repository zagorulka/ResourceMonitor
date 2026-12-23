package com.resourcemonitor

import android.app.Activity
import android.os.Bundle
import android.content.Intent
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.SeekBar
import android.widget.TextView
import android.widget.RadioGroup
import android.widget.RadioButton
import android.widget.Switch
import android.view.ViewGroup

class SettingsActivity : Activity() {
    private var textSize = 13
    private var opacity = 220
    private var textColor = 0
    private var backgroundColor = 0
    private var locked = false
    private var horizontal = false
    private var cpuVisible = true
    private var gpuVisible = true
    private var batteryVisible = true
    private var ramVisible = true

    private fun dp(value: Int): Int =
        (value * resources.displayMetrics.density).toInt()

    private fun applySettingsToOverlay() {
        OverlaySettings.save(
            this,
            textSize,
            opacity,
            textColor,
            backgroundColor,
            locked,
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

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        textSize = OverlaySettings.textSize(this)
        opacity = OverlaySettings.opacity(this)
        textColor = OverlaySettings.textColor(this)
        backgroundColor = OverlaySettings.backgroundColor(this)
        locked = OverlaySettings.isLocked(this)
        horizontal = OverlaySettings.isHorizontal(this)
        cpuVisible = OverlaySettings.isCpuVisible(this)
        gpuVisible = OverlaySettings.isGpuVisible(this)
        batteryVisible = OverlaySettings.isBatteryVisible(this)
        ramVisible = OverlaySettings.isRamVisible(this)

        val content = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(12), dp(20), dp(16))
        }

        fun label(value: String): TextView {
            val view = TextView(this).apply {
                text = value
                textSize = 15f
                setPadding(0, dp(12), 0, dp(6))
            }
            content.addView(view)
            return view
        }

        label("Расположение оверлея")

        val orientationGroup = RadioGroup(this)

        orientationGroup.addView(RadioButton(this).apply {
            text = "Вертикальное"
            id = 1
        })

        orientationGroup.addView(RadioButton(this).apply {
            text = "Горизонтальное"
            id = 2
        })

        orientationGroup.check(if (horizontal) 2 else 1)

        orientationGroup.setOnCheckedChangeListener { _, id ->
            horizontal = id == 2
            applySettingsToOverlay()
        }

        content.addView(orientationGroup)

        val sizeLabel = label("Размер текста: $textSize")

        val sizeBar = SeekBar(this).apply {
            max = 14
            progress = textSize - 10
        }

        content.addView(sizeBar)

        sizeBar.setOnSeekBarChangeListener(
            object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(
                    bar: SeekBar?,
                    value: Int,
                    user: Boolean
                ) {
                    textSize = value + 10
                    sizeLabel.text = "Размер текста: $textSize"
                }

                override fun onStartTrackingTouch(bar: SeekBar?) {}

                override fun onStopTrackingTouch(bar: SeekBar?) {
                    applySettingsToOverlay()
                }
            }
        )

        label("Прозрачность фона")

        val opacityBar = SeekBar(this).apply {
            max = 155
            progress = opacity - 100
        }

        content.addView(opacityBar)

        opacityBar.setOnSeekBarChangeListener(
            object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(
                    bar: SeekBar?,
                    value: Int,
                    user: Boolean
                ) {
                    opacity = value + 100
                }

                override fun onStartTrackingTouch(bar: SeekBar?) {}

                override fun onStopTrackingTouch(bar: SeekBar?) {
                    applySettingsToOverlay()
                }
            }
        )

        label("Цвет текста")

        val textGroup = RadioGroup(this)

        listOf("Белый", "Зелёный", "Голубой", "Жёлтый")
            .forEachIndexed { index, name ->
                textGroup.addView(RadioButton(this).apply {
                    text = name
                    id = index + 1
                })
            }

        textGroup.check(textColor + 1)

        textGroup.setOnCheckedChangeListener { _, id ->
            textColor = id - 1
            applySettingsToOverlay()
        }

        content.addView(textGroup)

        label("Цвет фона")

        val backgroundGroup = RadioGroup(this)

        listOf("Тёмно-серый", "Чёрный", "Тёмно-синий")
            .forEachIndexed { index, name ->
                backgroundGroup.addView(RadioButton(this).apply {
                    text = name
                    id = index + 1
                })
            }

        backgroundGroup.check(backgroundColor + 1)

        backgroundGroup.setOnCheckedChangeListener { _, id ->
            backgroundColor = id - 1
            applySettingsToOverlay()
        }

        content.addView(backgroundGroup)

        label("Отображаемые показатели")

        val cpuSwitch = Switch(this).apply {
            text = "Температура CPU"
            isChecked = cpuVisible
            setOnCheckedChangeListener { _, checked ->
                cpuVisible = checked
                applySettingsToOverlay()
            }
        }
        content.addView(cpuSwitch)

        val gpuSwitch = Switch(this).apply {
            text = "Температура GPU"
            isChecked = gpuVisible
            setOnCheckedChangeListener { _, checked ->
                gpuVisible = checked
                applySettingsToOverlay()
            }
        }
        content.addView(gpuSwitch)

        val batterySwitch = Switch(this).apply {
            text = "Температура аккумулятора"
            isChecked = batteryVisible
            setOnCheckedChangeListener { _, checked ->
                batteryVisible = checked
                applySettingsToOverlay()
            }
        }
        content.addView(batterySwitch)

        val ramSwitch = Switch(this).apply {
            text = "Использование RAM"
            isChecked = ramVisible
            setOnCheckedChangeListener { _, checked ->
                ramVisible = checked
                applySettingsToOverlay()
            }
        }
        content.addView(ramSwitch)

        val lockSwitch = Switch(this).apply {
            text = "Зафиксировать положение"
            isChecked = locked
            setOnCheckedChangeListener { _, checked ->
                locked = checked
                applySettingsToOverlay()
            }
        }
        content.addView(lockSwitch)

        val closeButton = Button(this).apply {
            text = "Закрыть"
            setOnClickListener {
                finish()
            }
        }

        content.addView(closeButton)

        val scrollView = ScrollView(this).apply {
            isFillViewport = true
            addView(
                content,
                ViewGroup.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
                )
            )
        }

        setContentView(scrollView)

        val screenWidth = resources.displayMetrics.widthPixels
        val screenHeight = resources.displayMetrics.heightPixels
        val dialogWidth = minOf(dp(420), screenWidth - dp(32))
        val dialogHeight = minOf(dp(600), screenHeight - dp(48))

        window?.setLayout(dialogWidth, dialogHeight)
    }
}
