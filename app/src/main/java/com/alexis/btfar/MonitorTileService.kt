package com.alexis.btfar

import android.Manifest
import android.annotation.SuppressLint
import android.app.PendingIntent
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService

/** Quick Settings tile: turns monitoring on or off without opening the app. */
class MonitorTileService : TileService() {
    override fun onStartListening() {
        refresh()
    }

    @SuppressLint("StartActivityAndCollapseDeprecated")
    override fun onClick() {
        val on = !Settings.enabled.value
        if (on && checkSelfPermission(Manifest.permission.BLUETOOTH_SCAN) != PackageManager.PERMISSION_GRANTED) {
            // Permissions can only be granted from the app
            val intent = Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                startActivityAndCollapse(PendingIntent.getActivity(this, 0, intent, PendingIntent.FLAG_IMMUTABLE))
            } else {
                @Suppress("DEPRECATION")
                startActivityAndCollapse(intent)
            }
            return
        }
        Settings.setEnabled(on)
        if (on) BleScanService.start(this) else BleScanService.stop(this)
        EventLog.add(if (on) "Surveillance activée (tuile)" else "Surveillance coupée (tuile)")
        refresh()
    }

    private fun refresh() {
        val tile = qsTile ?: return
        tile.state = if (Settings.enabled.value) Tile.STATE_ACTIVE else Tile.STATE_INACTIVE
        tile.label = getString(R.string.app_name)
        tile.subtitle = if (Settings.enabled.value) "Actif" else "Coupé"
        tile.updateTile()
    }
}
