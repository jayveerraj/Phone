package com.jayveerraj.phone.recording

import android.Manifest
import android.app.PendingIntent
import android.content.ComponentName
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import com.jayveerraj.phone.R
import com.jayveerraj.phone.app
import com.jayveerraj.phone.data.RecordCalls
import com.jayveerraj.phone.ui.MainActivity
import com.jayveerraj.phone.ui.Screen

/** What tapping the Auto-record tile does. */
enum class AutoRecordTap { TURN_ON, TURN_OFF, OPEN_SETTINGS }

/** Turning on needs the microphone; without it the tile sends the user to Settings to allow it. */
fun autoRecordTap(autoRecord: Boolean, micGranted: Boolean): AutoRecordTap = when {
    autoRecord -> AutoRecordTap.TURN_OFF
    micGranted -> AutoRecordTap.TURN_ON
    else -> AutoRecordTap.OPEN_SETTINGS
}

/** Quick Settings tile that switches auto-record on and off. */
class AutoRecordTileService : TileService() {
    override fun onStartListening() {
        super.onStartListening()
        updateTile()
    }

    override fun onClick() {
        super.onClick()
        val settings = app.settings
        val micGranted = checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
        when (autoRecordTap(settings.current.autoRecord, micGranted)) {
            AutoRecordTap.TURN_ON -> settings.update { it.copy(autoRecord = true) }
            AutoRecordTap.TURN_OFF -> settings.update { it.copy(autoRecord = false) }
            AutoRecordTap.OPEN_SETTINGS -> openSettings()
        }
        updateTile()
    }

    private fun updateTile() {
        val tile = qsTile ?: return
        val state = app.settings.current
        tile.state = if (state.autoRecord) Tile.STATE_ACTIVE else Tile.STATE_INACTIVE
        tile.subtitle = getString(if (state.recordCalls == RecordCalls.ALL) R.string.record_all else R.string.tile_record_incoming)
        tile.updateTile()
    }

    private fun openSettings() {
        val intent = MainActivity.screenIntent(this, Screen.SETTINGS)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            startActivityAndCollapse(PendingIntent.getActivity(this, 0, intent, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT))
        } else {
            // Android 10-13 only; the Intent version throws from Android 14 on.
            @Suppress("DEPRECATION", "StartActivityAndCollapseDeprecated")
            startActivityAndCollapse(intent)
        }
    }

    companion object {
        /** Asks Quick Settings to redraw the tile, after the setting changed somewhere else. */
        fun refresh(context: Context) {
            runCatching { requestListeningState(context, ComponentName(context, AutoRecordTileService::class.java)) }
        }
    }
}
