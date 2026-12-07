package com.srikar.screenlock.widget

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.util.Log
import android.widget.Toast
import com.srikar.screenlock.MainActivity
import com.srikar.screenlock.ScreenLockAccessibilityService
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/**
 * Non-exported private BroadcastReceiver that handles 1x1 widget click PendingIntents.
 * Keeps ACTION_LOCK_SCREEN inaccessible to external third-party apps.
 */
class ScreenLockActionReceiver : BroadcastReceiver() {

    companion object {
        private const val TAG = "ScreenLockActionRx"
        private const val LOCK_DEBOUNCE_MS = 800L

        @Volatile
        private var lastLockTimestamp = 0L
    }

    override fun onReceive(context: Context, intent: Intent?) {
        if (intent?.action != ScreenLockWidgetProvider.ACTION_LOCK_SCREEN) return

        val now = System.currentTimeMillis()
        if (now - lastLockTimestamp < LOCK_DEBOUNCE_MS) {
            Log.d(TAG, "Ignoring rapid repeat lock tap (debounced)")
            return
        }
        lastLockTimestamp = now

        // 1. Fast path: service is already bound -> lock immediately
        if (ScreenLockAccessibilityService.isServiceRunning()) {
            if (ScreenLockAccessibilityService.lockScreen(context)) {
                return
            }
        }

        val enabledInSettings = ScreenLockAccessibilityService.isServiceEnabledInSettings(context)
        val activeInSystem = ScreenLockAccessibilityService.isServiceActiveInSystem(context)

        // 2. If disabled or halted by HyperOS, launch Setup/Recovery UI synchronously
        if (!enabledInSettings || !activeInSystem) {
            openRecoveryScreen(context, enabledInSettings)
            return
        }

        // 3. Cold start: system AccessibilityManager reports active, await binder connection briefly
        val pendingResult = goAsync()
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
        scope.launch {
            try {
                val connected = ScreenLockAccessibilityService.awaitConnection(timeoutMs = 450L)
                if (connected && ScreenLockAccessibilityService.lockScreen(context)) {
                    return@launch
                }
                Toast.makeText(
                    context,
                    "Screen Lock service unavailable. Open Screen Lock app to reset.",
                    Toast.LENGTH_SHORT
                ).show()
            } catch (t: Throwable) {
                Log.e(TAG, "Widget lock failed: ${t.message}")
            } finally {
                pendingResult.finish()
            }
        }
    }

    private fun openRecoveryScreen(context: Context, wasEnabled: Boolean) {
        try {
            val setupIntent = Intent(context, MainActivity::class.java).apply {
                action = MainActivity.ACTION_SETTINGS
                putExtra(MainActivity.EXTRA_OPEN_SETTINGS, true)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
            }
            context.startActivity(setupIntent)
        } catch (t: Throwable) {
            Toast.makeText(
                context,
                if (wasEnabled) "Accessibility halted. Open Screen Lock to restart."
                else "Enable Screen Lock in Accessibility settings.",
                Toast.LENGTH_LONG
            ).show()
        }
    }
}
