package com.alexis.btfar

import android.Manifest
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.filled.LocationOn
import androidx.compose.material.icons.filled.Settings as SettingsIcon
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.alexis.btfar.ui.HeadsetTab
import com.alexis.btfar.ui.HistoryTab
import com.alexis.btfar.ui.LiveTab
import com.alexis.btfar.ui.SettingsTab
import com.alexis.btfar.ui.hasPermission
import com.alexis.btfar.ui.missingPermissions
import com.alexis.btfar.ui.requiredPermissions

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        setContent {
            val ctx = LocalContext.current
            val dark = isSystemInDarkTheme()
            MaterialTheme(colorScheme = if (dark) dynamicDarkColorScheme(ctx) else dynamicLightColorScheme(ctx)) {
                Screen()
            }
        }
    }
}

private enum class Tab(val label: String, val icon: ImageVector) {
    LIVE("En direct", Icons.Filled.LocationOn),
    HEADSET("Casque", Icons.Filled.Build),
    HISTORY("Historique", Icons.AutoMirrored.Filled.List),
    SETTINGS("Réglages", Icons.Filled.SettingsIcon),
}

@Composable
private fun Screen() {
    val ctx = LocalContext.current
    var tab by rememberSaveable { mutableIntStateOf(0) }

    val permissionLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        // BLUETOOTH_SCAN is what the scan needs; notifications are optional for it
        if (Settings.enabled.value) {
            if (ctx.hasPermission(Manifest.permission.BLUETOOTH_SCAN)) BleScanService.start(ctx) else Settings.setEnabled(false)
        }
    }
    val requestPermissions = { permissionLauncher.launch(requiredPermissions) }

    val onToggle: (Boolean) -> Unit = { on ->
        Settings.setEnabled(on)
        EventLog.add(if (on) "Surveillance activée" else "Surveillance coupée")
        when {
            !on -> BleScanService.stop(ctx)
            ctx.missingPermissions().isNotEmpty() -> requestPermissions()
            else -> BleScanService.start(ctx)
        }
    }

    // Restores the service if the process was killed while the switch was on
    LaunchedEffect(Unit) {
        if (Settings.enabled.value && ctx.hasPermission(Manifest.permission.BLUETOOTH_SCAN)) BleScanService.start(ctx)
    }

    Scaffold(
        bottomBar = {
            NavigationBar {
                Tab.entries.forEachIndexed { i, t ->
                    NavigationBarItem(
                        selected = tab == i,
                        onClick = { tab = i },
                        icon = { Icon(t.icon, contentDescription = null) },
                        label = { Text(t.label) },
                    )
                }
            }
        },
    ) { padding ->
        Column(
            Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState()).padding(16.dp),
        ) {
            when (Tab.entries[tab]) {
                Tab.LIVE -> LiveTab(onToggle)
                Tab.HEADSET -> HeadsetTab(requestPermissions)
                Tab.HISTORY -> HistoryTab()
                Tab.SETTINGS -> SettingsTab(requestPermissions)
            }
        }
    }
}
