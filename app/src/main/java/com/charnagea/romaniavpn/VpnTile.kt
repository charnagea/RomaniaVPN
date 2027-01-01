package com.charnagea.romaniavpn

import android.app.PendingIntent
import android.content.Intent
import android.os.Build
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.launch

/** The button in the phone's quick settings. */
class VpnTile : TileService() {
    private val vpn get() = (application as App).vpn
    private val scope: CoroutineScope = MainScope()
    private var listening: Job? = null

    override fun onStartListening() {
        listening?.cancel()
        listening = scope.launch(Dispatchers.Main.immediate) { vpn.status.collect(::show) }
    }

    override fun onStopListening() {
        listening?.cancel()
    }

    override fun onClick() {
        if (vpn.status.value.isUp) unlockAndRun { vpn.disconnect() } else unlockAndRun { openAndConnect() }
    }

    private fun show(status: Status) {
        val tile = qsTile ?: return
        tile.state = if (status.isUp) Tile.STATE_ACTIVE else Tile.STATE_INACTIVE
        tile.subtitle = when (status) {
            is Status.On -> status.seen?.country?.let(::countryName) ?: "On"
            Status.Connecting -> "Connecting…"
            Status.NoAnswer -> "No answer"
            is Status.Failed, Status.Off -> "Off"
        }
        tile.updateTile()
    }

    /** Android 14 and later can refuse to start a VPN from the background, so turning on goes through the app. */
    private fun openAndConnect() {
        val intent = Intent(this, MainActivity::class.java)
            .setAction(MainActivity.ACTION_CONNECT)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            startActivityAndCollapse(PendingIntent.getActivity(this, 0, intent, PendingIntent.FLAG_IMMUTABLE))
        } else {
            @Suppress("DEPRECATION", "StartActivityAndCollapseDeprecated")
            startActivityAndCollapse(intent)
        }
    }
}
