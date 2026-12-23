package com.resourcemonitor

import android.content.Context

object OverlaySettings {
    private const val PREFS = "overlay_settings"

    fun isLocked(c: Context) = prefs(c).getBoolean("locked", false)
    fun isHorizontal(c: Context) = prefs(c).getBoolean("horizontal", false)
    fun isEnabled(c: Context) = prefs(c).getBoolean("enabled", false)

    fun isCpuVisible(c: Context) = prefs(c).getBoolean("cpu_visible", true)
    fun isGpuVisible(c: Context) = prefs(c).getBoolean("gpu_visible", true)
    fun isBatteryVisible(c: Context) = prefs(c).getBoolean("battery_visible", true)
    fun isRamVisible(c: Context) = prefs(c).getBoolean("ram_visible", true)

    fun setEnabled(c: Context, enabled: Boolean) {
        prefs(c).edit().putBoolean("enabled", enabled).apply()
    }

    fun setLocked(c: Context, locked: Boolean) {
        prefs(c).edit().putBoolean("locked", locked).apply()
    }

    fun textSize(c: Context) = prefs(c).getInt("text_size", 13)
    fun opacity(c: Context) = prefs(c).getInt("opacity", 220)
    fun textColor(c: Context) = prefs(c).getInt("text_color", 0)
    fun backgroundColor(c: Context) = prefs(c).getInt("background_color", 0)

    fun save(
        c: Context,
        size: Int,
        opacity: Int,
        text: Int,
        background: Int,
        locked: Boolean,
        horizontal: Boolean,
        cpuVisible: Boolean,
        gpuVisible: Boolean,
        batteryVisible: Boolean,
        ramVisible: Boolean
    ) {
        prefs(c).edit()
            .putInt("text_size", size)
            .putInt("opacity", opacity)
            .putInt("text_color", text)
            .putInt("background_color", background)
            .putBoolean("locked", locked)
            .putBoolean("horizontal", horizontal)
            .putBoolean("cpu_visible", cpuVisible)
            .putBoolean("gpu_visible", gpuVisible)
            .putBoolean("battery_visible", batteryVisible)
            .putBoolean("ram_visible", ramVisible)
            .apply()
    }

    private fun prefs(c: Context) =
        c.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
}
