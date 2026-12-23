package com.resourcemonitor

import android.content.Context

object OverlaySettings {
    private const val PREFS = "overlay_settings"

    fun textSize(c: Context) = prefs(c).getInt("text_size", 13)
    fun opacity(c: Context) = prefs(c).getInt("opacity", 220)
    fun textColor(c: Context) = prefs(c).getInt("text_color", 0)
    fun backgroundColor(c: Context) = prefs(c).getInt("background_color", 0)

    fun save(c: Context, size: Int, opacity: Int, text: Int, background: Int) {
        prefs(c).edit()
            .putInt("text_size", size)
            .putInt("opacity", opacity)
            .putInt("text_color", text)
            .putInt("background_color", background)
            .apply()
    }

    private fun prefs(c: Context) =
        c.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
}
