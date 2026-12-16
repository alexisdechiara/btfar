package com.alexis.btfar

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Bundle
import android.os.PowerManager
import android.provider.Settings as AndroidSettings
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Slider
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.text.font.FontWeight
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.compose.runtime.DisposableEffect
import androidx.compose.ui.platform.LocalLifecycleOwner
import kotlin.math.roundToInt

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        Settings.init(this)
        setContent {
            val dark = isSystemInDarkTheme()
            val ctx = LocalContext.current
            MaterialTheme(colorScheme = if (dark) dynamicDarkColorScheme(ctx) else dynamicLightColorScheme(ctx)) {
                Surface(Modifier.fillMaxSize()) { Screen() }
            }
        }
    }
}

private val requiredPermissions = arrayOf(
    Manifest.permission.BLUETOOTH_SCAN,
    Manifest.permission.BLUETOOTH_CONNECT,
    Manifest.permission.POST_NOTIFICATIONS,
)

private fun Context.missingPermissions() = requiredPermissions.filter {
    ContextCompat.checkSelfPermission(this, it) != PackageManager.PERMISSION_GRANTED
}

private fun Context.batteryExempt() =
    getSystemService(PowerManager::class.java).isIgnoringBatteryOptimizations(packageName)

private fun Context.startMonitor() =
    ContextCompat.startForegroundService(this, Intent(this, BleScanService::class.java))

private fun Context.stopMonitor() =
    stopService(Intent(this, BleScanService::class.java))

@Composable
private fun Screen() {
    val ctx = LocalContext.current
    val snap by MonitorState.snapshot.collectAsStateWithLifecycle()
    val savedMac by Settings.mac.collectAsStateWithLifecycle()
    val threshold by Settings.thresholdDbm.collectAsStateWithLifecycle()
    val enabled by Settings.enabled.collectAsStateWithLifecycle()
    val savedAudioMac by Settings.audioMac.collectAsStateWithLifecycle()
    val method by Settings.method.collectAsStateWithLifecycle()

    var macInput by remember { mutableStateOf(savedMac) }
    var macError by remember { mutableStateOf(false) }
    var audioMacInput by remember { mutableStateOf(savedAudioMac) }
    var audioMacError by remember { mutableStateOf(false) }
    var shizuku by remember { mutableStateOf(ShizukuBridge.status(ctx)) }
    var missing by remember { mutableStateOf(ctx.missingPermissions()) }
    var exempt by remember { mutableStateOf(ctx.batteryExempt()) }

    // Re-check permissions and battery exemption when coming back from a system dialog
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    DisposableEffect(lifecycle) {
        val obs = LifecycleEventObserver { _, e ->
            if (e == Lifecycle.Event.ON_RESUME) {
                missing = ctx.missingPermissions()
                exempt = ctx.batteryExempt()
                shizuku = ShizukuBridge.status(ctx)
            }
        }
        lifecycle.addObserver(obs)
        onDispose { lifecycle.removeObserver(obs) }
    }

    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions(),
    ) {
        missing = ctx.missingPermissions()
        // BLUETOOTH_SCAN is what really matters; notifications are optional for the scan itself
        if (Settings.enabled.value && ctx.checkSelfPermission(Manifest.permission.BLUETOOTH_SCAN) == PackageManager.PERMISSION_GRANTED) {
            ctx.startMonitor()
        } else if (Settings.enabled.value) {
            Settings.setEnabled(false)
        }
    }

    // Restores the service if the process was killed while the switch was on
    LaunchedEffect(Unit) {
        if (Settings.enabled.value && ctx.missingPermissions().isEmpty()) ctx.startMonitor()
    }

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Text("BT Far", fontSize = 28.sp, fontWeight = FontWeight.Bold)

        Card(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text("RSSI moyen (5 dernières mesures)", style = MaterialTheme.typography.labelLarge)
                Text(
                    if (snap.running && snap.averageRssi != null && !snap.lost) "${snap.averageRssi} dBm" else "— dBm",
                    fontSize = 48.sp, fontWeight = FontWeight.Bold,
                )
                Text("Dernière mesure : ${snap.lastRssi?.let { "$it dBm" } ?: "—"}")
                Text(
                    when {
                        !snap.running -> "Surveillance arrêtée"
                        snap.error != null -> snap.error!!
                        snap.lost -> "Casque introuvable (aucun signal)"
                        else -> "Casque détecté"
                    },
                )
                Text("État : ${snap.state}")
                snap.lastAction?.let { Text(it) }
            }
        }

        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
            Text("Surveillance", style = MaterialTheme.typography.titleMedium)
            Switch(
                checked = enabled,
                onCheckedChange = { on ->
                    Settings.setEnabled(on)
                    if (!on) {
                        ctx.stopMonitor()
                    } else if (ctx.missingPermissions().isNotEmpty()) {
                        permissionLauncher.launch(requiredPermissions)
                    } else {
                        ctx.startMonitor()
                    }
                },
            )
        }

        OutlinedTextField(
            value = macInput,
            onValueChange = { macInput = it; macError = false },
            label = { Text("Adresse MAC du casque") },
            placeholder = { Text("AA:BB:CC:DD:EE:FF") },
            isError = macError,
            supportingText = { if (macError) Text("Format attendu : AA:BB:CC:DD:EE:FF") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
        )
        Button(onClick = {
            val n = Settings.normalizeMac(macInput)
            if (n == null) macError = true else { Settings.setMac(n); macInput = n }
        }) { Text("Enregistrer") }

        Column {
            Text("Seuil FAR : $threshold dBm (NEAR au-dessus de ${threshold + 10} dBm)")
            Slider(
                value = threshold.toFloat(),
                onValueChange = { Settings.setThreshold(it.roundToInt()) },
                valueRange = Settings.MIN_THRESHOLD_DBM.toFloat()..Settings.MAX_THRESHOLD_DBM.toFloat(),
                steps = Settings.MAX_THRESHOLD_DBM - Settings.MIN_THRESHOLD_DBM - 1,
            )
        }

        HorizontalDivider()
        Text("Déconnexion du casque (FAR) et reconnexion (NEAR)", style = MaterialTheme.typography.titleMedium)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf(
                Settings.METHOD_OFF to "Aucune",
                Settings.METHOD_SHIZUKU to "Shizuku",
                Settings.METHOD_ROOT to "Root",
            ).forEach { (value, label) ->
                FilterChip(selected = method == value, onClick = { Settings.setMethod(value) }, label = { Text(label) })
            }
        }
        if (method == Settings.METHOD_SHIZUKU) Text(
            when (shizuku) {
                ShizukuBridge.Status.NOT_INSTALLED -> "Shizuku n'est pas installé."
                ShizukuBridge.Status.NOT_RUNNING -> "Shizuku est installé mais pas démarré (le lancer via débogage sans fil)."
                ShizukuBridge.Status.NO_PERMISSION -> "Shizuku actif : autorisation de l'app requise."
                ShizukuBridge.Status.READY -> "Shizuku prêt."
            },
            style = MaterialTheme.typography.bodySmall,
        )
        if (method == Settings.METHOD_SHIZUKU && shizuku == ShizukuBridge.Status.NOT_INSTALLED) {
            OutlinedButton(
                onClick = {
                    // Opens the Play Store app if present, else the web page; the user confirms the install
                    val store = Intent(Intent.ACTION_VIEW, Uri.parse("market://details?id=moe.shizuku.privileged.api"))
                    try {
                        ctx.startActivity(store)
                    } catch (_: android.content.ActivityNotFoundException) {
                        ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://github.com/RikkaApps/Shizuku/releases/latest")))
                    }
                },
                Modifier.fillMaxWidth(),
            ) { Text("Installer Shizuku") }
        }
        if (method == Settings.METHOD_SHIZUKU && shizuku == ShizukuBridge.Status.NOT_RUNNING) {
            OutlinedButton(
                onClick = {
                    ctx.startActivity(
                        ctx.packageManager.getLaunchIntentForPackage("moe.shizuku.privileged.api")
                            ?: Intent(AndroidSettings.ACTION_SETTINGS),
                    )
                },
                Modifier.fillMaxWidth(),
            ) { Text("Ouvrir Shizuku pour le démarrer") }
        }
        if (method == Settings.METHOD_SHIZUKU && shizuku == ShizukuBridge.Status.NO_PERMISSION) {
            OutlinedButton(onClick = { ShizukuBridge.requestPermission() }, Modifier.fillMaxWidth()) { Text("Autoriser dans Shizuku") }
        }
        OutlinedTextField(
            value = audioMacInput,
            onValueChange = { audioMacInput = it; audioMacError = false },
            label = { Text("MAC Bluetooth à déconnecter (optionnel)") },
            placeholder = { Text("Vide = même adresse que ci-dessus") },
            isError = audioMacError,
            supportingText = { if (audioMacError) Text("Format attendu : AA:BB:CC:DD:EE:FF") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
        )
        Button(onClick = {
            if (audioMacInput.isBlank()) { Settings.setAudioMac(""); return@Button }
            val n = Settings.normalizeMac(audioMacInput)
            if (n == null) audioMacError = true else { Settings.setAudioMac(n); audioMacInput = n }
        }) { Text("Enregistrer") }

        if (missing.isNotEmpty()) {
            OutlinedButton(onClick = { permissionLauncher.launch(requiredPermissions) }, Modifier.fillMaxWidth()) {
                Text("Autoriser Bluetooth et notifications")
            }
        }
        if (!exempt) {
            OutlinedButton(
                onClick = {
                    ctx.startActivity(
                        Intent(AndroidSettings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:${ctx.packageName}")),
                    )
                },
                Modifier.fillMaxWidth(),
            ) { Text("Exempter de l'optimisation batterie") }
        }
    }
}
