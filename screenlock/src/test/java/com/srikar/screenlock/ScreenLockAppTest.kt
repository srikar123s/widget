package com.srikar.screenlock

import org.junit.Assert.*
import org.junit.Test
import java.io.File

class ScreenLockAppTest {

    private fun resolveModuleFile(relativePath: String): File {
        val direct = File(relativePath)
        val prefixed = File("screenlock/$relativePath")
        return if (direct.exists()) direct else prefixed
    }

    @Test
    fun testSettingsConstants() {
        assertEquals("com.srikar.screenlock.ACTION_SETTINGS", MainActivity.ACTION_SETTINGS)
        assertEquals("com.srikar.screenlock.ACTION_PIN_WIDGET", MainActivity.ACTION_PIN_WIDGET)
        assertEquals("com.srikar.screenlock.EXTRA_OPEN_SETTINGS", MainActivity.EXTRA_OPEN_SETTINGS)
    }

    @Test
    fun testFunctionalAccessibilityConfigXmlExistsAndIsPrivacySafe() {
        val targetFile = resolveModuleFile("src/functional/res/xml/accessibility_service_config.xml")

        assertTrue("accessibility_service_config.xml must exist in functional source set", targetFile.exists())
        val content = targetFile.readText()
        assertTrue("Accessibility config must have accessibility-service root tag", content.contains("<accessibility-service"))
        assertTrue("Accessibility config must not retrieve window content for privacy", content.contains("android:canRetrieveWindowContent=\"false\""))
        assertTrue("Accessibility config must not perform gestures", content.contains("android:canPerformGestures=\"false\""))
        assertTrue("Accessibility config must declare valid event types", content.contains("android:accessibilityEventTypes=\"typeWindowStateChanged\""))
        assertTrue("Accessibility config must filter packageNames for minimal IPC wakeups", content.contains("android:packageNames=\"com.srikar.screenlock\""))
        assertTrue("Accessibility config must declare notificationTimeout", content.contains("android:notificationTimeout=\"1000\""))
        assertTrue("Accessibility config must point settingsActivity to non-locking SettingsActivity", content.contains("android:settingsActivity=\"com.srikar.screenlock.SettingsActivity\""))
    }

    @Test
    fun testShortcutsXmlTargetsValidActivities() {
        val targetFile = resolveModuleFile("src/main/res/xml/shortcuts.xml")

        assertTrue("shortcuts.xml must exist for POCO/HyperOS quick settings", targetFile.exists())
        val content = targetFile.readText()
        assertTrue("shortcuts.xml must target MainActivity", content.contains("com.srikar.screenlock.MainActivity"))
        assertTrue("shortcuts.xml must declare ACTION_SETTINGS", content.contains("com.srikar.screenlock.ACTION_SETTINGS"))
        assertTrue("shortcuts.xml must declare widget pin shortcut", content.contains("screen_lock_widget"))
        assertTrue("shortcuts.xml widget pin shortcut must launch an Activity via ACTION_PIN_WIDGET", content.contains("com.srikar.screenlock.ACTION_PIN_WIDGET"))
        assertFalse("shortcuts.xml must NOT target BroadcastReceiver ScreenLockWidgetProvider", content.contains("ScreenLockWidgetProvider"))
    }

    @Test
    fun testMainAndroidManifestDeclarations() {
        val targetFile = resolveModuleFile("src/main/AndroidManifest.xml")

        assertTrue("AndroidManifest.xml must exist", targetFile.exists())
        val content = targetFile.readText()

        // Primary launcher
        assertTrue(
            "Manifest must declare MAIN and LAUNCHER for MainActivity",
            content.contains("android.intent.action.MAIN") && content.contains("android.intent.category.LAUNCHER")
        )
        assertTrue("Manifest must handle ACTION_PIN_WIDGET on MainActivity", content.contains("com.srikar.screenlock.ACTION_PIN_WIDGET"))

        // Security guarantees: No Device Admin & No Internet
        assertFalse("Manifest must NOT declare DeviceAdminReceiver", content.contains("ScreenLockAdminReceiver"))
        assertFalse("Manifest must NOT request BIND_DEVICE_ADMIN", content.contains("android.permission.BIND_DEVICE_ADMIN"))
        assertFalse("Manifest must NOT request INTERNET permission", content.contains("android.permission.INTERNET"))
    }

    @Test
    fun testFunctionalManifestDeclaresServicesAndPrivateActionReceiver() {
        val targetFile = resolveModuleFile("src/functional/AndroidManifest.xml")

        assertTrue("functional/AndroidManifest.xml must exist", targetFile.exists())
        val content = targetFile.readText()

        assertTrue("Functional manifest must declare ScreenLockAccessibilityService", content.contains(".ScreenLockAccessibilityService"))
        assertTrue("Service must require BIND_ACCESSIBILITY_SERVICE permission", content.contains("android.permission.BIND_ACCESSIBILITY_SERVICE"))
        assertTrue("Functional manifest must use translucent theme on MainActivity", content.contains("Theme.ScreenLockTransparent"))
        assertTrue("Functional manifest must declare SettingsActivity", content.contains(".SettingsActivity"))
        assertTrue("Functional manifest must declare ScreenLockWidgetProvider", content.contains(".widget.ScreenLockWidgetProvider"))
        assertTrue("Widget provider must handle APPWIDGET_UPDATE", content.contains("android.appwidget.action.APPWIDGET_UPDATE"))
        assertFalse("Exported ScreenLockWidgetProvider must NOT expose ACTION_LOCK_SCREEN", content.contains("com.srikar.screenlock.ACTION_LOCK_SCREEN"))
        assertTrue("Functional manifest must declare ScreenLockActionReceiver", content.contains(".widget.ScreenLockActionReceiver"))
        assertTrue("ScreenLockActionReceiver must be non-exported (android:exported=\"false\")", content.contains("android:exported=\"false\""))
    }

    @Test
    fun testMainActivityDoesNotForceRemoveTaskOnLock() {
        val mainActivityFile = resolveModuleFile("src/functional/java/com/srikar/screenlock/MainActivity.kt")
        assertTrue("functional MainActivity.kt must exist", mainActivityFile.exists())
        val content = mainActivityFile.readText()

        assertFalse("Must NOT call finishAndRemoveTask() which breaks HyperOS Recents lock & triggers process kill", content.contains("finishAndRemoveTask"))
        assertTrue("Must check live AccessibilityManager system state", content.contains("isServiceActiveInSystem"))
        assertTrue("Must call standard finishSilently()", content.contains("finishSilently"))
    }

    @Test
    fun testCrashDiagnosticsIsThreadSafe() {
        val diagFile = resolveModuleFile("src/functional/java/com/srikar/screenlock/CrashDiagnostics.kt")
        assertTrue("CrashDiagnostics.kt must exist", diagFile.exists())
        val content = diagFile.readText()

        assertTrue("Must use thread-safe DateTimeFormatter", content.contains("DateTimeFormatter"))
        assertFalse("Must NOT use thread-unsafe SimpleDateFormat", content.contains("SimpleDateFormat"))
    }

    @Test
    fun testWidgetInfoXmlContent() {
        val targetFile = resolveModuleFile("src/functional/res/xml/screen_lock_widget_info.xml")

        assertTrue("screen_lock_widget_info.xml must exist in functional source set", targetFile.exists())
        val content = targetFile.readText()
        assertTrue("Target width must be 1 cell", content.contains("targetCellWidth=\"1\""))
        assertTrue("Target height must be 1 cell", content.contains("targetCellHeight=\"1\""))
        assertTrue("Update period must be 0 for zero battery consumption", content.contains("updatePeriodMillis=\"0\""))
        assertTrue("Must point to screen lock layout", content.contains("@layout/widget_screen_lock"))
    }

    @Test
    fun testWidgetLayoutXmlContent() {
        val targetFile = resolveModuleFile("src/functional/res/layout/widget_screen_lock.xml")

        assertTrue("widget_screen_lock.xml must exist in functional source set", targetFile.exists())
        val content = targetFile.readText()
        assertTrue("Background must be fully transparent", content.contains("@android:color/transparent"))
        assertTrue("Must include screen lock icon view", content.contains("widget_screen_lock_icon"))
        assertTrue("Must reference ic_lock_grey drawable", content.contains("@drawable/ic_lock_grey"))
    }

    @Test
    fun testWidgetProviderUsesPrivateActionReceiver() {
        val providerFile = resolveModuleFile("src/functional/java/com/srikar/screenlock/widget/ScreenLockWidgetProvider.kt")
        val receiverFile = resolveModuleFile("src/functional/java/com/srikar/screenlock/widget/ScreenLockActionReceiver.kt")

        assertTrue("ScreenLockWidgetProvider.kt must exist", providerFile.exists())
        assertTrue("ScreenLockActionReceiver.kt must exist", receiverFile.exists())

        val providerContent = providerFile.readText()
        assertTrue("Must handle APPWIDGET_UPDATE", providerContent.contains("APPWIDGET_UPDATE"))
        assertTrue("Must declare ACTION_LOCK_SCREEN", providerContent.contains("ACTION_LOCK_SCREEN"))
        assertTrue("Must target ScreenLockActionReceiver in PendingIntent", providerContent.contains("ScreenLockActionReceiver::class.java"))

        val receiverContent = receiverFile.readText()
        assertTrue("Receiver must delegate to ScreenLockAccessibilityService", receiverContent.contains("ScreenLockAccessibilityService"))
    }

    @Test
    fun testTileServiceConfiguredInFunctionalManifest() {
        val targetFile = resolveModuleFile("src/functional/AndroidManifest.xml")

        assertTrue("functional/AndroidManifest.xml must exist", targetFile.exists())
        val content = targetFile.readText()

        assertTrue("Functional manifest must declare ScreenLockTileService", content.contains(".ScreenLockTileService"))
        assertTrue("TileService must require BIND_QUICK_SETTINGS_TILE permission", content.contains("android.permission.BIND_QUICK_SETTINGS_TILE"))
        assertTrue("TileService must handle QS_TILE action", content.contains("android.service.quicksettings.action.QS_TILE"))
    }
}
