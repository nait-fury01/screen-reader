package com.fury.screenreader

import android.app.PendingIntent
import android.content.Intent
import android.os.Build
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService

class ReadScreenTileService : TileService() {
    override fun onStartListening() {
        super.onStartListening()
        refreshTileState()
    }

    override fun onClick() {
        super.onClick()
        when (
            ScreenReaderAccessibilityService.requestCopyNow(
                ScreenReaderAccessibilityService.CopyTrigger.QUICK_SETTINGS_TILE,
            )
        ) {
            ScreenReaderAccessibilityService.CopyRequestResult.COPIED,
            ScreenReaderAccessibilityService.CopyRequestResult.NO_ACCESSIBLE_TEXT,
            ScreenReaderAccessibilityService.CopyRequestResult.NO_MATCHING_STRATEGY,
            ScreenReaderAccessibilityService.CopyRequestResult.CLIPBOARD_UNAVAILABLE -> Unit

            ScreenReaderAccessibilityService.CopyRequestResult.SERVICE_UNAVAILABLE -> openSetup()
        }
    }

    private fun refreshTileState() {
        val tile = qsTile ?: return
        val enabled = AccessibilityServiceState.isEnabled(this)
        tile.state = if (enabled) Tile.STATE_ACTIVE else Tile.STATE_INACTIVE
        tile.label = getString(R.string.tile_label)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            tile.contentDescription = if (enabled) {
                "Copy visible screen text; use prioritized payment details when recognized"
            } else {
                "Enable Screen Text Copier in Accessibility settings first"
            }
        }
        tile.updateTile()
    }

    @Suppress("DEPRECATION")
    private fun openSetup() {
        val intent = Intent(this, MainActivity::class.java)
            .putExtra(MainActivity.EXTRA_SERVICE_NEEDED, true)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            val pendingIntent = PendingIntent.getActivity(
                this,
                0,
                intent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )
            startActivityAndCollapse(pendingIntent)
        } else {
            startActivityAndCollapse(intent)
        }
    }
}
