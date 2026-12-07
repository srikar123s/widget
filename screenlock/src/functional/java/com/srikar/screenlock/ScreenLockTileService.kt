package com.srikar.screenlock

import android.app.PendingIntent
import android.content.Intent
import android.os.Build
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import androidx.annotation.RequiresApi
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

/**
 * Dedicated Quick Settings Tile for 1-tap screen locking from the notification shade / Control Center.
 */
@RequiresApi(Build.VERSION_CODES.N)
class ScreenLockTileService : TileService() {

    private val tileScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    override fun onStartListening() {
        super.onStartListening()
        val tile = qsTile ?: return
        val isRunning = ScreenLockAccessibilityService.isServiceRunning()
        val isEnabled = ScreenLockAccessibilityService.isServiceEnabledInSettings(this)
        val isActiveInSystem = ScreenLockAccessibilityService.isServiceActiveInSystem(this)

        tile.state = if (isRunning || (isEnabled && isActiveInSystem)) {
            Tile.STATE_ACTIVE
        } else {
            Tile.STATE_INACTIVE
        }
        tile.label = getString(R.string.app_name)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            tile.subtitle = when {
                isRunning || (isEnabled && isActiveInSystem) -> "Tap to lock"
                isEnabled -> "Restart needed"
                else -> "Setup required"
            }
        }
        tile.updateTile()
    }

    override fun onClick() {
        super.onClick()
        if (ScreenLockAccessibilityService.isServiceRunning()) {
            if (ScreenLockAccessibilityService.lockScreen(this)) {
                return
            }
        }

        val isEnabled = ScreenLockAccessibilityService.isServiceEnabledInSettings(this)
        val isActiveInSystem = ScreenLockAccessibilityService.isServiceActiveInSystem(this)

        if (isEnabled && isActiveInSystem) {
            tileScope.launch {
                val connected = ScreenLockAccessibilityService.awaitConnection(timeoutMs = 350L)
                if (!connected || !ScreenLockAccessibilityService.lockScreen(this@ScreenLockTileService)) {
                    openSetupScreen()
                }
            }
            return
        }

        openSetupScreen()
    }

    private fun openSetupScreen() {
        val intent = Intent(this, MainActivity::class.java).apply {
            action = MainActivity.ACTION_SETTINGS
            putExtra(MainActivity.EXTRA_OPEN_SETTINGS, true)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            val pendingIntent = PendingIntent.getActivity(
                this,
                301,
                intent,
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
            )
            startActivityAndCollapse(pendingIntent)
        } else {
            @Suppress("DEPRECATION")
            startActivityAndCollapse(intent)
        }
    }

    override fun onDestroy() {
        tileScope.cancel()
        super.onDestroy()
    }
}
