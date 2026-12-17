package com.alexis.btfar

import android.Manifest
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.os.SystemClock
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ShortNavigationBar
import androidx.compose.material3.ShortNavigationBarItem
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.alexis.btfar.ui.AddDeviceSheet
import com.alexis.btfar.ui.AdvancedScreen
import com.alexis.btfar.ui.AnalyseScreen
import com.alexis.btfar.ui.AppActions
import com.alexis.btfar.ui.AppTheme
import com.alexis.btfar.ui.DeviceScreen
import com.alexis.btfar.ui.DevicesScreen
import com.alexis.btfar.ui.DisplayScreen
import com.alexis.btfar.ui.HistoryScreen
import com.alexis.btfar.ui.OneLineText
import com.alexis.btfar.ui.SettingsScreen
import com.alexis.btfar.ui.hasBluetoothPermissions
import com.alexis.btfar.ui.hasPermission
import com.alexis.btfar.ui.matchPairedDevices
import com.alexis.btfar.ui.missingPermissions
import com.alexis.btfar.ui.requiredPermissions

class AppActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        setContent { AppTheme { AppContent() } }
    }
}

enum class Tab(val label: String, val icon: Int, val selectedIcon: Int) {
    ANALYSE("Distance", R.drawable.ic_sensors, R.drawable.ic_sensors_filled),
    DEVICES("Appareils", R.drawable.ic_headphones, R.drawable.ic_headphones_filled),
    SETTINGS("Réglages", R.drawable.ic_settings, R.drawable.ic_settings_filled),
}

// Screens opened above a tab; the one of a device is identified by its BLE address
private const val HISTORY = "history"
private const val ADVANCED = "advanced"
private const val DISPLAY = "display"

/** A permission dialog cannot be answered faster: Android refused to show it at all. */
private const val NO_DIALOG_MS = 400

@Composable
fun AppNavigationBar(current: Tab, onSelect: (Tab) -> Unit) {
    ShortNavigationBar {
        Tab.entries.forEach { t ->
            ShortNavigationBarItem(
                selected = t == current,
                onClick = { onSelect(t) },
                icon = { Icon(painterResource(if (t == current) t.selectedIcon else t.icon), contentDescription = null) },
                label = { OneLineText(t.label, LocalTextStyle.current) },
            )
        }
    }
}

@Composable
private fun AppContent() {
    val ctx = LocalContext.current
    var tab by rememberSaveable { mutableStateOf(Tab.ANALYSE) }
    var detail by rememberSaveable { mutableStateOf("") }
    var adding by remember { mutableStateOf(false) }
    var askedAt by remember { mutableLongStateOf(0L) }
    val devices by Settings.devices.collectAsStateWithLifecycle()

    val permissionLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        // After two refusals Android no longer shows the dialog: only its settings can help
        if (!ctx.hasBluetoothPermissions() && SystemClock.elapsedRealtime() - askedAt < NO_DIALOG_MS) {
            ctx.startActivity(Intent(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${ctx.packageName}")))
        }
        if (Settings.enabled.value) {
            if (ctx.hasBluetoothPermissions()) BleScanService.start(ctx) else Settings.setEnabled(false)
        }
    }
    val requestPermissions = {
        askedAt = SystemClock.elapsedRealtime()
        permissionLauncher.launch(requiredPermissions)
    }
    val actions = AppActions(
        requestPermissions = requestPermissions,
        setMonitoring = { on ->
            Settings.setEnabled(on)
            EventLog.add(if (on) "Surveillance activée" else "Surveillance arrêtée")
            when {
                !on -> BleScanService.stop(ctx)
                ctx.missingPermissions().isNotEmpty() -> requestPermissions()
                else -> BleScanService.start(ctx)
            }
        },
        addDevice = { if (ctx.hasBluetoothPermissions()) adding = true else requestPermissions() },
        openDevice = { detail = it },
        openHistory = { detail = HISTORY },
        openAdvanced = { detail = ADVANCED },
        openDisplay = { detail = DISPLAY },
    )

    // Restores the service if the process was killed while monitoring was on
    LaunchedEffect(Unit) {
        ctx.matchPairedDevices()
        if (Settings.enabled.value && ctx.hasPermission(Manifest.permission.BLUETOOTH_SCAN)) BleScanService.start(ctx)
    }

    if (adding) AddDeviceSheet(onDismiss = { adding = false }) { device ->
        adding = false
        Settings.addDevice(device)
        EventLog.add("${device.displayName} ajouté")
        tab = Tab.DEVICES
        detail = device.ble
    }

    BackHandler(enabled = detail.isEmpty() && tab != Tab.ANALYSE) { tab = Tab.ANALYSE }
    BackHandler(enabled = detail.isNotEmpty()) { detail = "" }

    val saved = rememberSaveableStateHolder()
    val motion = MaterialTheme.motionScheme
    Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.surfaceContainer)) {
        AnimatedContent(
            targetState = detail.ifEmpty { tab.name },
            modifier = Modifier.weight(1f),
            transitionSpec = {
                val tabs = Tab.entries.map { it.name }
                val appear = fadeIn(motion.defaultEffectsSpec())
                val vanish = fadeOut(motion.fastEffectsSpec())
                when {
                    initialState in tabs && targetState !in tabs ->
                        (slideInHorizontally(motion.defaultSpatialSpec()) { it / 4 } + appear) togetherWith vanish
                    initialState !in tabs && targetState in tabs ->
                        appear togetherWith (slideOutHorizontally(motion.defaultSpatialSpec()) { it / 4 } + vanish)
                    else -> appear togetherWith vanish
                }
            },
            label = "screen",
        ) { screen ->
            saved.SaveableStateProvider(screen) {
                val back = { detail = "" }
                when (screen) {
                    Tab.ANALYSE.name -> AnalyseScreen(actions)
                    Tab.DEVICES.name -> DevicesScreen(actions)
                    Tab.SETTINGS.name -> SettingsScreen(actions)
                    HISTORY -> HistoryScreen(back)
                    ADVANCED -> AdvancedScreen(back)
                    DISPLAY -> DisplayScreen(back)
                    else -> devices.firstOrNull { it.ble == screen }?.let { DeviceScreen(it, back) }
                }
            }
        }
        AnimatedVisibility(detail.isEmpty(), enter = expandVertically(motion.defaultSpatialSpec()), exit = shrinkVertically(motion.defaultSpatialSpec())) {
            AppNavigationBar(tab) { tab = it }
        }
    }
}
