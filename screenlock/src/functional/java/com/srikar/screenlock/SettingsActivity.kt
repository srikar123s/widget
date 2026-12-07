package com.srikar.screenlock

import android.app.Activity
import android.content.Intent
import android.os.Build
import android.os.Bundle

/**
 * Dedicated non-locking entry point used by Android's Accessibility Settings gear button
 * (`android:settingsActivity`) so opening settings from system Accessibility never locks the screen.
 */
class SettingsActivity : Activity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val targetAction = if (intent?.action == MainActivity.ACTION_PIN_WIDGET) {
            MainActivity.ACTION_PIN_WIDGET
        } else {
            MainActivity.ACTION_SETTINGS
        }

        val settingsIntent = Intent(this, MainActivity::class.java).apply {
            action = targetAction
            putExtra(MainActivity.EXTRA_OPEN_SETTINGS, true)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        }
        startActivity(settingsIntent)

        finish()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            overrideActivityTransition(OVERRIDE_TRANSITION_CLOSE, 0, 0)
        } else {
            @Suppress("DEPRECATION")
            overridePendingTransition(0, 0)
        }
    }
}
