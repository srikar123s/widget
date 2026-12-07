package com.srikar.screenlock

import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Intent
import android.graphics.drawable.ColorDrawable
import android.os.Build
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.BatteryChargingFull
import androidx.compose.material.icons.filled.BugReport
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.Fingerprint
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.RestartAlt
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material.icons.filled.Widgets
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowCompat
import androidx.lifecycle.lifecycleScope
import com.srikar.screenlock.widget.ScreenLockWidgetProvider
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

enum class ServiceStatus {
    READY,
    HALTED_MALFUNCTIONING,
    ACTIVATION_REQUIRED
}

class MainActivity : ComponentActivity() {

    private val serviceStatusState = mutableStateOf(ServiceStatus.ACTIVATION_REQUIRED)
    private val batteryUnrestrictedState = mutableStateOf(false)
    private val diagnosticsState = mutableStateOf<List<String>>(emptyList())
    private var uiRendered = false
    private var coldStartJob: Job? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        CrashDiagnostics.init(applicationContext)
        CrashDiagnostics.logEvent(applicationContext, "MAIN_ACTIVITY_ON_CREATE (action=${intent?.action})")

        handleLaunchIntent(intent)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        CrashDiagnostics.logEvent(applicationContext, "MAIN_ACTIVITY_ON_NEW_INTENT (action=${intent.action})")

        handleLaunchIntent(intent)
    }

    override fun onResume() {
        super.onResume()
        refreshStatus()
    }

    override fun onDestroy() {
        coldStartJob?.cancel()
        super.onDestroy()
    }

    private fun handleLaunchIntent(launchIntent: Intent?) {
        coldStartJob?.cancel()
        refreshStatus()

        val action = launchIntent?.action
        val isPinWidget = action == ACTION_PIN_WIDGET
        val isExplicitSettings = action == ACTION_SETTINGS ||
                launchIntent?.getBooleanExtra(EXTRA_OPEN_SETTINGS, false) == true

        if (isPinWidget) {
            renderSetupUi()
            requestPinLockWidget()
            return
        }

        if (isExplicitSettings) {
            renderSetupUi()
            return
        }

        // Priority 1: Accessibility service is already bound and live -> lock immediately without UI flash
        if (ScreenLockAccessibilityService.isServiceRunning()) {
            if (ScreenLockAccessibilityService.lockScreen(this)) {
                finishSilently()
                return
            }
        }

        // Priority 2: Service is active in system AccessibilityManager, wait briefly for binder handshake
        val enabledInSettings = ScreenLockAccessibilityService.isServiceEnabledInSettings(this)
        val activeInSystem = ScreenLockAccessibilityService.isServiceActiveInSystem(this)

        if (enabledInSettings && activeInSystem) {
            coldStartJob = lifecycleScope.launch {
                CrashDiagnostics.logEvent(applicationContext, "COLD_START_AWAITING_SERVICE_BINDING...")
                val connected = ScreenLockAccessibilityService.awaitConnection(timeoutMs = 450L)
                if (connected && ScreenLockAccessibilityService.lockScreen(this@MainActivity)) {
                    finishSilently()
                    return@launch
                }
                CrashDiagnostics.logEvent(
                    applicationContext,
                    "COLD_START_TIMEOUT: displaying setup/recovery UI"
                )
                renderSetupUi()
            }
            return
        }

        // Service is either disabled or halted/malfunctioning in system_server: show UI immediately
        if (enabledInSettings && !activeInSystem) {
            CrashDiagnostics.logEvent(
                applicationContext,
                "SERVICE_HALTED_IN_SYSTEM: Settings enabled but AccessibilityManager not bound"
            )
        }
        renderSetupUi()
    }

    private fun finishSilently() {
        // Use finish() without force-removing the task so HyperOS does not treat
        // lock as task removal and users can preserve their Recents padlock lock.
        finish()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            overrideActivityTransition(OVERRIDE_TRANSITION_CLOSE, 0, 0)
        } else {
            @Suppress("DEPRECATION")
            overridePendingTransition(0, 0)
        }
    }

    private fun refreshStatus() {
        val isRunning = ScreenLockAccessibilityService.isServiceRunning()
        val isEnabledInSettings = ScreenLockAccessibilityService.isServiceEnabledInSettings(this)
        val isActiveInSystem = ScreenLockAccessibilityService.isServiceActiveInSystem(this)

        serviceStatusState.value = when {
            isRunning -> ServiceStatus.READY
            isEnabledInSettings || isActiveInSystem -> ServiceStatus.HALTED_MALFUNCTIONING
            else -> ServiceStatus.ACTIVATION_REQUIRED
        }

        batteryUnrestrictedState.value = ScreenLockAccessibilityService.isIgnoringBatteryOptimizations(this)
        diagnosticsState.value = CrashDiagnostics.getRecentEvents()
    }

    private fun requestPinLockWidget() {
        try {
            val appWidgetManager = AppWidgetManager.getInstance(this)
            if (appWidgetManager != null && appWidgetManager.isRequestPinAppWidgetSupported) {
                val provider = ComponentName(this, ScreenLockWidgetProvider::class.java)
                val requested = appWidgetManager.requestPinAppWidget(provider, null, null)
                if (!requested) {
                    Toast.makeText(
                        this,
                        "Long-press Home screen > Widgets > Screen Lock to place the 1×1 widget.",
                        Toast.LENGTH_LONG
                    ).show()
                }
            } else {
                Toast.makeText(
                    this,
                    "Pinning unsupported by launcher. Add manually via Home screen > Widgets > Screen Lock.",
                    Toast.LENGTH_LONG
                ).show()
            }
        } catch (t: Throwable) {
            Toast.makeText(
                this,
                "Add via Home screen > Widgets > Screen Lock.",
                Toast.LENGTH_LONG
            ).show()
        }
    }

    private fun renderSetupUi() {
        refreshStatus()
        if (uiRendered) {
            return
        }
        uiRendered = true

        try {
            window.setBackgroundDrawable(ColorDrawable(0xFF121216.toInt()))
            @Suppress("DEPRECATION")
            window.statusBarColor = 0xFF1E1E24.toInt()
            @Suppress("DEPRECATION")
            window.navigationBarColor = 0xFF121216.toInt()
            WindowCompat.getInsetsController(window, window.decorView)?.apply {
                isAppearanceLightStatusBars = false
                isAppearanceLightNavigationBars = false
            }
        } catch (_: Throwable) {
        }

        setContent {
            MaterialTheme(
                colorScheme = darkColorScheme(
                    primary = Color(0xFF90CAF9),
                    onPrimary = Color(0xFF003258),
                    surface = Color(0xFF1E1E24),
                    background = Color(0xFF121216),
                    error = Color(0xFFCF6679)
                )
            ) {
                Surface(
                    modifier = Modifier.fillMaxSize(),
                    color = MaterialTheme.colorScheme.background
                ) {
                    ScreenLockSetupScreen(
                        status = serviceStatusState.value,
                        isBatteryUnrestricted = batteryUnrestrictedState.value,
                        recentEvents = diagnosticsState.value,
                        onEnableA11yClick = {
                            ScreenLockAccessibilityService.openAccessibilitySettings(this)
                        },
                        onRestartA11yClick = {
                            ScreenLockAccessibilityService.openAccessibilitySettings(this)
                        },
                        onOpenAppInfoClick = {
                            ScreenLockAccessibilityService.openAppInfoSettings(this)
                        },
                        onOpenBatterySettingsClick = {
                            ScreenLockAccessibilityService.openBatteryOptimizationSettings(this)
                        },
                        onPinWidgetClick = {
                            requestPinLockWidget()
                        },
                        onTestLockClick = {
                            val success = ScreenLockAccessibilityService.lockScreen(this)
                            refreshStatus()
                            if (!success) {
                                Toast.makeText(
                                    this,
                                    "Accessibility service not active. Toggle it OFF and ON in Accessibility settings.",
                                    Toast.LENGTH_LONG
                                ).show()
                            }
                        },
                        onRefreshDiagnostics = {
                            refreshStatus()
                        },
                        onClearDiagnostics = {
                            CrashDiagnostics.clearLogs(this)
                            refreshStatus()
                        }
                    )
                }
            }
        }
    }

    companion object {
        const val ACTION_SETTINGS = "com.srikar.screenlock.ACTION_SETTINGS"
        const val ACTION_PIN_WIDGET = "com.srikar.screenlock.ACTION_PIN_WIDGET"
        const val EXTRA_OPEN_SETTINGS = "com.srikar.screenlock.EXTRA_OPEN_SETTINGS"
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ScreenLockSetupScreen(
    status: ServiceStatus,
    isBatteryUnrestricted: Boolean,
    recentEvents: List<String>,
    onEnableA11yClick: () -> Unit,
    onRestartA11yClick: () -> Unit,
    onOpenAppInfoClick: () -> Unit,
    onOpenBatterySettingsClick: () -> Unit,
    onPinWidgetClick: () -> Unit,
    onTestLockClick: () -> Unit,
    onRefreshDiagnostics: () -> Unit,
    onClearDiagnostics: () -> Unit
) {
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Screen Lock") },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.surface
                )
            )
        }
    ) { paddingValues ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(paddingValues)
                .verticalScroll(rememberScrollState())
                .padding(20.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Box(
                modifier = Modifier
                    .size(72.dp)
                    .background(Color(0xFF242630), CircleShape),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Default.Lock,
                    contentDescription = null,
                    tint = Color(0xFF808080),
                    modifier = Modifier.size(42.dp)
                )
            }

            Spacer(modifier = Modifier.height(10.dp))

            Text(
                text = "Screen Lock",
                fontSize = 22.sp,
                fontWeight = FontWeight.Bold,
                color = Color.White
            )

            Text(
                text = "Fingerprint, Face & PIN/Pattern Compatible Lock",
                fontSize = 12.sp,
                color = Color(0xFFAAAAAA),
                textAlign = TextAlign.Center
            )

            Spacer(modifier = Modifier.height(18.dp))

            // Dynamic Status Card
            when (status) {
                ServiceStatus.READY -> {
                    Card(
                        modifier = Modifier.fillMaxWidth(),
                        colors = CardDefaults.cardColors(containerColor = Color(0xFF143324)),
                        shape = RoundedCornerShape(16.dp)
                    ) {
                        Row(
                            modifier = Modifier.padding(16.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = Icons.Default.CheckCircle,
                                contentDescription = null,
                                tint = Color(0xFF4CAF50),
                                modifier = Modifier.size(32.dp)
                            )
                            Spacer(modifier = Modifier.width(14.dp))
                            Column {
                                Text(
                                    text = "Status: Ready & Active",
                                    fontWeight = FontWeight.Bold,
                                    color = Color.White,
                                    fontSize = 15.sp
                                )
                                Spacer(modifier = Modifier.height(4.dp))
                                Text(
                                    text = "Service is bound. Tapping the dock icon locks instantly with fingerprint, face unlock, and normal PIN/pattern preserved.",
                                    color = Color(0xFFCCCCCC),
                                    fontSize = 12.sp,
                                    lineHeight = 16.sp
                                )
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(14.dp))

                    Button(
                        onClick = onTestLockClick,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp),
                        shape = RoundedCornerShape(12.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF2E7D32))
                    ) {
                        Icon(Icons.Default.Lock, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Test Screen Lock Now", fontSize = 15.sp, fontWeight = FontWeight.Bold)
                    }
                }

                ServiceStatus.HALTED_MALFUNCTIONING -> {
                    Card(
                        modifier = Modifier.fillMaxWidth(),
                        colors = CardDefaults.cardColors(containerColor = Color(0xFF381A1A)),
                        shape = RoundedCornerShape(16.dp)
                    ) {
                        Column(modifier = Modifier.padding(16.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(
                                    imageVector = Icons.Default.ErrorOutline,
                                    contentDescription = null,
                                    tint = Color(0xFFFF5252),
                                    modifier = Modifier.size(30.dp)
                                )
                                Spacer(modifier = Modifier.width(12.dp))
                                Text(
                                    text = "Service Halted by HyperOS",
                                    fontWeight = FontWeight.Bold,
                                    color = Color.White,
                                    fontSize = 16.sp
                                )
                            }
                            Spacer(modifier = Modifier.height(8.dp))
                            Text(
                                text = "Android/HyperOS terminated the background service and flagged it as \"malfunctioning\" (mCrashedServices).\n\n" +
                                        "Because Android blocks automatic rebinding once flagged, you must cycle the switch OFF then back ON in Accessibility settings.",
                                color = Color(0xFFFFCDD2),
                                fontSize = 12.sp,
                                lineHeight = 17.sp
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(14.dp))

                    Button(
                        onClick = onRestartA11yClick,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(50.dp),
                        shape = RoundedCornerShape(12.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFD32F2F))
                    ) {
                        Icon(Icons.Default.RestartAlt, contentDescription = null, modifier = Modifier.size(20.dp))
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Restart Service in Accessibility", fontSize = 15.sp, fontWeight = FontWeight.Bold)
                    }

                    Spacer(modifier = Modifier.height(12.dp))

                    Card(
                        modifier = Modifier.fillMaxWidth(),
                        colors = CardDefaults.cardColors(containerColor = Color(0xFF231E20)),
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Column(modifier = Modifier.padding(14.dp)) {
                            Text(
                                text = "Quick Reset Guide:",
                                fontWeight = FontWeight.Bold,
                                color = Color(0xFFFFB74D),
                                fontSize = 13.sp
                            )
                            Spacer(modifier = Modifier.height(6.dp))
                            Text(
                                text = "1. Tap 'Restart Service in Accessibility' above.\n" +
                                        "2. Open Downloaded Apps > Screen Lock and toggle OFF.\n" +
                                        "3. Wait 2 seconds, toggle ON (accept HyperOS countdown).\n" +
                                        "4. If greyed out/restricted: Open App Info > tap ⋮ (top-right) > 'Allow restricted settings'.",
                                fontSize = 12.sp,
                                color = Color(0xFFE0E0E0),
                                lineHeight = 18.sp
                            )
                        }
                    }
                }

                ServiceStatus.ACTIVATION_REQUIRED -> {
                    Card(
                        modifier = Modifier.fillMaxWidth(),
                        colors = CardDefaults.cardColors(containerColor = Color(0xFF332214)),
                        shape = RoundedCornerShape(16.dp)
                    ) {
                        Row(
                            modifier = Modifier.padding(16.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = Icons.Default.Warning,
                                contentDescription = null,
                                tint = Color(0xFFFFB74D),
                                modifier = Modifier.size(32.dp)
                            )
                            Spacer(modifier = Modifier.width(14.dp))
                            Column {
                                Text(
                                    text = "Status: Activation Required",
                                    fontWeight = FontWeight.Bold,
                                    color = Color.White,
                                    fontSize = 15.sp
                                )
                                Spacer(modifier = Modifier.height(4.dp))
                                Text(
                                    text = "Enable Screen Lock in Accessibility settings so it can lock the screen using the system power action (retains face & fingerprint).",
                                    color = Color(0xFFCCCCCC),
                                    fontSize = 12.sp,
                                    lineHeight = 16.sp
                                )
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(14.dp))

                    Button(
                        onClick = onEnableA11yClick,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp),
                        shape = RoundedCornerShape(12.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF1976D2))
                    ) {
                        Icon(Icons.Default.Fingerprint, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Enable Accessibility Service", fontSize = 15.sp, fontWeight = FontWeight.Bold)
                    }

                    Spacer(modifier = Modifier.height(10.dp))

                    OutlinedButton(
                        onClick = onOpenAppInfoClick,
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(12.dp),
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = Color(0xFF90CAF9))
                    ) {
                        Icon(Icons.Default.Settings, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Restricted Setting? Allow in App Info (⋮)", fontSize = 13.sp)
                    }
                }
            }

            Spacer(modifier = Modifier.height(18.dp))

            // HyperOS Stability & Battery Optimization Card
            Card(
                modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(containerColor = Color(0xFF1E222D)),
                shape = RoundedCornerShape(14.dp)
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                imageVector = Icons.Default.Security,
                                contentDescription = null,
                                tint = Color(0xFF64B5F6),
                                modifier = Modifier.size(20.dp)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = "HyperOS Stability Protection",
                                fontWeight = FontWeight.Bold,
                                color = Color.White,
                                fontSize = 14.sp
                            )
                        }
                        Surface(
                            shape = RoundedCornerShape(6.dp),
                            color = if (isBatteryUnrestricted) Color(0xFF1B5E20) else Color(0xFF4E342E)
                        ) {
                            Text(
                                text = if (isBatteryUnrestricted) "Unrestricted" else "Battery Restricted",
                                color = if (isBatteryUnrestricted) Color(0xFFA5D6A7) else Color(0xFFFFCC80),
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(8.dp))

                    Text(
                        text = "Prevent HyperOS from killing Screen Lock during sleep:\n" +
                                "1. Battery Saver: Set to 'No restrictions' / 'Unrestricted'.\n" +
                                "2. Autostart: Toggle 'Autostart' ON in App Info.\n" +
                                "3. Lock in Recents: Open Recents, press and hold Screen Lock, and tap the Padlock icon.",
                        fontSize = 12.sp,
                        color = Color(0xFFCFD8DC),
                        lineHeight = 17.sp
                    )

                    Spacer(modifier = Modifier.height(10.dp))

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedButton(
                            onClick = onOpenBatterySettingsClick,
                            modifier = Modifier.weight(1f),
                            shape = RoundedCornerShape(8.dp)
                        ) {
                            Icon(
                                Icons.Default.BatteryChargingFull,
                                contentDescription = null,
                                modifier = Modifier.size(14.dp)
                            )
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("Battery Saver", fontSize = 11.sp)
                        }

                        OutlinedButton(
                            onClick = onOpenAppInfoClick,
                            modifier = Modifier.weight(1f),
                            shape = RoundedCornerShape(8.dp)
                        ) {
                            Icon(
                                Icons.Default.Settings,
                                contentDescription = null,
                                modifier = Modifier.size(14.dp)
                            )
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("App Info", fontSize = 11.sp)
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(18.dp))

            // Quick Access Methods Card
            Card(
                modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(containerColor = Color(0xFF1E242B)),
                shape = RoundedCornerShape(14.dp)
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Text(
                        text = "3 Ways to Lock + Face/Fingerprint Unlock",
                        fontWeight = FontWeight.Bold,
                        color = Color.White,
                        fontSize = 14.sp
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    Text(
                        text = "• Launcher Dock: Drag Screen Lock to the bottom dock for zero-flash 1-tap lock.\n" +
                                "• 1×1 Transparent Widget: Pin to home screen below (no icon background).\n" +
                                "• Control Center Tile: Edit quick settings and drag 'Screen Lock' tile.\n\n" +
                                "Note: Uses Android's official GLOBAL_ACTION_LOCK_SCREEN — Face Unlock, Fingerprint, and PIN/Pattern all stay enabled.",
                        fontSize = 12.sp,
                        color = Color(0xFFB0BEC5),
                        lineHeight = 17.sp
                    )
                    Spacer(modifier = Modifier.height(10.dp))
                    OutlinedButton(
                        onClick = onPinWidgetClick,
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(8.dp)
                    ) {
                        Icon(
                            Icons.Default.Widgets,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Pin 1×1 Widget to Home Screen", fontSize = 12.sp)
                    }
                }
            }

            Spacer(modifier = Modifier.height(18.dp))

            // Diagnostic Logs Card
            Card(
                modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(containerColor = Color(0xFF181A20)),
                shape = RoundedCornerShape(14.dp)
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            imageVector = Icons.Default.BugReport,
                            contentDescription = null,
                            tint = Color(0xFFFFB74D),
                            modifier = Modifier.size(20.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = "Service Lifecycle Diagnostics",
                            fontWeight = FontWeight.Bold,
                            color = Color.White,
                            fontSize = 14.sp
                        )
                        Spacer(modifier = Modifier.weight(1f))
                        IconButton(onClick = onRefreshDiagnostics, modifier = Modifier.size(24.dp)) {
                            Icon(Icons.Default.Refresh, contentDescription = "Refresh", tint = Color.Gray, modifier = Modifier.size(18.dp))
                        }
                    }
                    Spacer(modifier = Modifier.height(8.dp))
                    if (recentEvents.isEmpty()) {
                        Text(
                            text = "No diagnostic events recorded yet.",
                            fontSize = 11.sp,
                            color = Color.Gray
                        )
                    } else {
                        recentEvents.takeLast(6).forEach { event ->
                            Text(
                                text = event,
                                fontSize = 10.sp,
                                fontFamily = FontFamily.Monospace,
                                color = Color(0xFFB0BEC5),
                                lineHeight = 14.sp
                            )
                            Spacer(modifier = Modifier.height(3.dp))
                        }
                    }
                    Spacer(modifier = Modifier.height(8.dp))
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                        TextButton(onClick = onClearDiagnostics) {
                            Text("Clear Logs", fontSize = 11.sp, color = Color(0xFF90CAF9))
                        }
                    }
                }
            }
        }
    }
}
