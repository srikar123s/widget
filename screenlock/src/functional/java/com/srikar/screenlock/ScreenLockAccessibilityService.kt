package com.srikar.screenlock

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.AccessibilityServiceInfo
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.DeadObjectException
import android.os.PowerManager
import android.provider.Settings
import android.text.TextUtils
import android.util.Log
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityManager
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Hardened, crash-proof, biometric-preserving AccessibilityService for GLOBAL_ACTION_LOCK_SCREEN.
 *
 * Key stability protections for Android 14/15 and Xiaomi POCO HyperOS:
 * - Zero exceptions can escape any lifecycle callback (prevents AccessibilityManagerService crash flags).
 * - Proper super.onUnbind() delegation preserves standard AOSP bind/unbind lifecycle.
 * - Event-driven StateFlow connection waiter wakes immediately on onServiceConnected().
 * - Distinguishes Settings.Secure toggle vs live AccessibilityManager active service list (detects mCrashedServices).
 * - Privacy-first: zero event processing, zero window content retrieval, zero gestures.
 */
class ScreenLockAccessibilityService : AccessibilityService() {

    override fun onCreate() {
        super.onCreate()
        try {
            CrashDiagnostics.init(applicationContext)
            CrashDiagnostics.logEvent(applicationContext, "SERVICE_CREATED")
        } catch (_: Throwable) {
        }
    }

    override fun onServiceConnected() {
        super.onServiceConnected()
        try {
            activeInstance = this
            connectionFlow.value = true
            CrashDiagnostics.logEvent(applicationContext, "SERVICE_CONNECTED and ready")
            Log.i(TAG, "ScreenLockAccessibilityService connected.")
        } catch (_: Throwable) {
        }
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        // No-op: strictly privacy-first. We do not inspect any screen content or events.
    }

    override fun onInterrupt() {
        try {
            CrashDiagnostics.logEvent(applicationContext, "SERVICE_INTERRUPTED")
            Log.w(TAG, "ScreenLockAccessibilityService interrupted.")
        } catch (_: Throwable) {
        }
    }

    override fun onUnbind(intent: Intent?): Boolean {
        try {
            if (activeInstance === this) {
                activeInstance = null
                connectionFlow.value = false
            }
            CrashDiagnostics.logEvent(applicationContext, "SERVICE_UNBOUND")
            Log.i(TAG, "ScreenLockAccessibilityService unbound.")
        } catch (_: Throwable) {
        }
        return super.onUnbind(intent)
    }

    override fun onDestroy() {
        try {
            if (activeInstance === this) {
                activeInstance = null
                connectionFlow.value = false
            }
            CrashDiagnostics.logEvent(applicationContext, "SERVICE_DESTROYED")
            Log.i(TAG, "ScreenLockAccessibilityService destroyed.")
        } catch (_: Throwable) {
        }
        super.onDestroy()
    }

    companion object {
        private const val TAG = "ScreenLockA11y"

        @Volatile
        private var activeInstance: ScreenLockAccessibilityService? = null

        private val connectionFlow = MutableStateFlow(false)

        /**
         * Returns true when this process currently holds an active bound service instance.
         */
        fun isServiceRunning(): Boolean = activeInstance != null

        /**
         * Suspends until [ScreenLockAccessibilityService] connects or [timeoutMs] expires.
         * Wakes immediately as soon as [onServiceConnected] fires.
         */
        suspend fun awaitConnection(timeoutMs: Long = 450L): Boolean {
            if (isServiceRunning()) return true
            return withTimeoutOrNull(timeoutMs) {
                connectionFlow.first { it && activeInstance != null }
            } == true
        }

        /**
         * Checks whether the service component is toggled ON in Settings.Secure.
         * Note: This remains true even if Android flagged the service as malfunctioning/crashed.
         */
        fun isServiceEnabledInSettings(context: Context): Boolean {
            return try {
                val expectedComponent = ComponentName(context, ScreenLockAccessibilityService::class.java)
                    .flattenToString()
                val shortComponent = "${context.packageName}/.${ScreenLockAccessibilityService::class.java.simpleName}"
                val enabledServices = Settings.Secure.getString(
                    context.contentResolver,
                    Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES
                ) ?: return false

                val colonSplitter = TextUtils.SimpleStringSplitter(':')
                colonSplitter.setString(enabledServices)
                while (colonSplitter.hasNext()) {
                    val component = colonSplitter.next()
                    if (component.equals(expectedComponent, ignoreCase = true) ||
                        component.equals(shortComponent, ignoreCase = true)
                    ) {
                        return true
                    }
                }
                false
            } catch (_: Throwable) {
                false
            }
        }

        /**
         * Checks AccessibilityManager's live enabled service list (excludes crashed/unbound services).
         */
        fun isServiceActiveInSystem(context: Context): Boolean {
            return try {
                val am = context.getSystemService(Context.ACCESSIBILITY_SERVICE) as? AccessibilityManager
                    ?: return false
                val expected = ComponentName(context, ScreenLockAccessibilityService::class.java)
                val enabledList = am.getEnabledAccessibilityServiceList(
                    AccessibilityServiceInfo.FEEDBACK_ALL_MASK
                )
                enabledList.any { info ->
                    val resolved = info.resolveInfo?.serviceInfo?.let {
                        ComponentName(it.packageName, it.name)
                    }
                    resolved == expected || info.id.equals(expected.flattenToString(), ignoreCase = true)
                }
            } catch (_: Throwable) {
                false
            }
        }

        /**
         * Checks whether battery optimizations are disabled ("No restrictions" / Unrestricted).
         */
        fun isIgnoringBatteryOptimizations(context: Context): Boolean {
            return try {
                val pm = context.getSystemService(Context.POWER_SERVICE) as? PowerManager
                pm?.isIgnoringBatteryOptimizations(context.packageName) == true
            } catch (_: Throwable) {
                false
            }
        }

        /**
         * Locks the screen using GLOBAL_ACTION_LOCK_SCREEN, preserving fingerprint, face, and PIN/pattern unlock.
         */
        fun lockScreen(context: Context? = null): Boolean {
            val service = activeInstance ?: run {
                CrashDiagnostics.logEvent(context, "LOCK_ATTEMPT_FAILED: activeInstance is null")
                return false
            }
            val safeContext = service.applicationContext ?: context
            return try {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                    val success = service.performGlobalAction(GLOBAL_ACTION_LOCK_SCREEN)
                    CrashDiagnostics.logEvent(
                        safeContext,
                        "GLOBAL_ACTION_LOCK_SCREEN executed (success=$success)"
                    )
                    if (!success) {
                        Log.w(TAG, "performGlobalAction(GLOBAL_ACTION_LOCK_SCREEN) returned false.")
                    }
                    success
                } else {
                    CrashDiagnostics.logEvent(safeContext, "LOCK_ATTEMPT_FAILED: SDK < API 28")
                    false
                }
            } catch (e: DeadObjectException) {
                if (activeInstance === service) {
                    activeInstance = null
                    connectionFlow.value = false
                }
                CrashDiagnostics.logEvent(safeContext, "LOCK_BINDER_DEAD: ${e.message}")
                Log.e(TAG, "Service binder dead while locking screen", e)
                false
            } catch (t: Throwable) {
                CrashDiagnostics.logEvent(
                    safeContext,
                    "LOCK_ACTION_EXCEPTION: ${t.javaClass.simpleName} - ${t.message}"
                )
                Log.e(TAG, "Error executing GLOBAL_ACTION_LOCK_SCREEN", t)
                false
            }
        }

        /**
         * Opens Android's Accessibility Settings page safely.
         */
        fun openAccessibilitySettings(context: Context) {
            try {
                val intent = Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS).apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                context.startActivity(intent)
            } catch (t: Throwable) {
                Log.e(TAG, "Unable to open accessibility settings", t)
            }
        }

        /**
         * Opens the App Info settings page (for Autostart, Battery Saver, and Restricted Settings).
         */
        fun openAppInfoSettings(context: Context) {
            try {
                val intent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                    data = Uri.fromParts("package", context.packageName, null)
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                context.startActivity(intent)
            } catch (t: Throwable) {
                Log.e(TAG, "Unable to open app info settings", t)
            }
        }

        /**
         * Opens Android's Battery Optimization list (requires zero extra permissions).
         */
        fun openBatteryOptimizationSettings(context: Context) {
            try {
                val intent = Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS).apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                context.startActivity(intent)
            } catch (_: Throwable) {
                openAppInfoSettings(context)
            }
        }
    }
}
