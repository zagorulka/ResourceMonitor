package com.resourcemonitor

import android.app.PendingIntent
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import android.graphics.drawable.Icon

class OverlayTileService : TileService() {

    override fun onStartListening() {
        super.onStartListening()
        updateTile()
    }

    override fun onClick() {
        super.onClick()

        if (!Settings.canDrawOverlays(this)) {
            val intent = Intent(
                Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                Uri.parse("package:$packageName")
            ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)

            startActivityAndCollapseCompat(intent)
            return
        }

        val enabled = !OverlaySettings.isEnabled(this)
        OverlaySettings.setEnabled(this, enabled)

        if (enabled) {
            startForegroundService(Intent(this, OverlayService::class.java))
        } else {
            stopService(Intent(this, OverlayService::class.java))
        }

        updateTile()
    }

    private fun updateTile() {
        qsTile?.let {
            it.state = if (OverlaySettings.isEnabled(this)) {
                Tile.STATE_ACTIVE
            } else {
                Tile.STATE_INACTIVE
            }
            it.icon = Icon.createWithResource(this, R.drawable.ic_quick_settings)
            it.label = "Resource Monitor"
            it.updateTile()
        }
    }

    @Suppress("DEPRECATION")
    private fun startActivityAndCollapseCompat(intent: Intent) {
        if (Build.VERSION.SDK_INT >= 34) {
            val pendingIntent = PendingIntent.getActivity(
                this,
                0,
                intent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            startActivityAndCollapse(pendingIntent)
        } else {
            startActivityAndCollapse(intent)
        }
    }
}
