package com.resourcemonitor

import android.app.Activity
import android.os.Bundle
import android.widget.Button
import android.widget.LinearLayout
import android.widget.SeekBar
import android.widget.TextView
import android.widget.RadioGroup
import android.widget.RadioButton
import android.widget.Switch
import android.content.Intent

class SettingsActivity : Activity() {
    private var textSize = 13
    private var opacity = 220
    private var textColor = 0
    private var backgroundColor = 0
    private var locked = false
    private var horizontal = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        textSize = OverlaySettings.textSize(this)
        opacity = OverlaySettings.opacity(this)
        textColor = OverlaySettings.textColor(this)
        backgroundColor = OverlaySettings.backgroundColor(this)
        locked = OverlaySettings.isLocked(this)
        horizontal = OverlaySettings.isHorizontal(this)

        val layout = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(24, 24, 24, 24)
        }

        fun label(value: String) {
            layout.addView(TextView(this).apply {
                text = value
                textSize = 16f
                setPadding(0, 16, 0, 8)
            })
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
        }
        layout.addView(orientationGroup)

        label("Размер текста: $textSize")

        val sizeBar = SeekBar(this).apply {
            max = 14
            progress = textSize - 10
        }
        layout.addView(sizeBar)
        sizeBar.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(bar: SeekBar?, value: Int, user: Boolean) {
                textSize = value + 10
            }
            override fun onStartTrackingTouch(bar: SeekBar?) {}
            override fun onStopTrackingTouch(bar: SeekBar?) {}
        })

        label("Прозрачность фона")

        val opacityBar = SeekBar(this).apply {
            max = 155
            progress = opacity - 100
        }
        layout.addView(opacityBar)
        opacityBar.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(bar: SeekBar?, value: Int, user: Boolean) {
                opacity = value + 100
            }
            override fun onStartTrackingTouch(bar: SeekBar?) {}
            override fun onStopTrackingTouch(bar: SeekBar?) {}
        })

        label("Цвет текста")
        val textGroup = RadioGroup(this)
        listOf("Белый", "Зелёный", "Голубой", "Жёлтый").forEachIndexed { index, name ->
            textGroup.addView(RadioButton(this).apply {
                text = name
                id = index + 1
            })
        }
        textGroup.check(textColor + 1)
        textGroup.setOnCheckedChangeListener { _, id ->
            textColor = id - 1
        }
        layout.addView(textGroup)

        label("Цвет фона")
        val backgroundGroup = RadioGroup(this)
        listOf("Тёмно-серый", "Чёрный", "Тёмно-синий").forEachIndexed { index, name ->
            backgroundGroup.addView(RadioButton(this).apply {
                text = name
                id = index + 1
            })
        }
        backgroundGroup.check(backgroundColor + 1)
        backgroundGroup.setOnCheckedChangeListener { _, id ->
            backgroundColor = id - 1
        }
        layout.addView(backgroundGroup)

        val lockSwitch = Switch(this).apply {
            text = "Зафиксировать положение"
            isChecked = locked
            setOnCheckedChangeListener { _, checked -> locked = checked }
        }
        layout.addView(lockSwitch)

        val save = Button(this).apply {
            text = "Сохранить"
            setOnClickListener {
                OverlaySettings.save(
                    this@SettingsActivity,
                    this@SettingsActivity.textSize,
                    opacity,
                    textColor,
                    backgroundColor,
                    locked,
                    horizontal
                )
                startService(
                    Intent(this@SettingsActivity, OverlayService::class.java)
                        .setAction(OverlayService.ACTION_APPLY_SETTINGS)
                )
                finish()
            }
        }
        layout.addView(save)

        setContentView(layout)
    }
}
