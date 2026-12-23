package com.alexis.btfar.ui

import android.content.ClipData
import android.content.Context
import android.provider.Settings as AndroidSettings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.ListItemShapes
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedListItem
import androidx.compose.material3.Text
import androidx.compose.material3.toShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.ClipEntry
import androidx.compose.ui.platform.LocalClipboard
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import com.alexis.btfar.Actions
import com.alexis.btfar.CompanionBridge
import com.alexis.btfar.Device
import com.alexis.btfar.R
import com.alexis.btfar.ShizukuBridge
import kotlinx.coroutines.launch

private const val SHIZUKU_PKG = "moe.shizuku.privileged.api"
private const val MACRODROID_PKG = "com.arlosoft.macrodroid"

private fun Context.globalFlag(name: String): Boolean = try {
    AndroidSettings.Global.getInt(contentResolver, name, 0) == 1
} catch (_: SecurityException) {
    false
}

/** A numbered step; once [done], it shrinks to its title and a check mark. */
@Composable
private fun StepItem(shapes: ListItemShapes, number: Int, title: String, done: Boolean, content: @Composable () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    SegmentedListItem(
        shapes = shapes,
        verticalAlignment = if (done) Alignment.CenterVertically else Alignment.Top,
        leadingContent = {
            Box(
                Modifier.size(32.dp).background(
                    if (done) scheme.primary else scheme.secondaryContainer,
                    if (done) MaterialShapes.Cookie9Sided.toShape() else MaterialShapes.Circle.toShape(),
                ),
                contentAlignment = Alignment.Center,
            ) {
                if (done) Icon(painterResource(R.drawable.ic_check), contentDescription = "Fait", tint = scheme.onPrimary, modifier = Modifier.size(20.dp))
                else Text("$number", color = scheme.onSecondaryContainer, style = MaterialTheme.typography.titleSmallEmphasized)
            }
        },
        supportingContent = if (done) null else {
            { Column(verticalArrangement = Arrangement.spacedBy(8.dp)) { content() } }
        },
        colors = ListItemDefaults.segmentedColors(containerColor = scheme.surfaceBright),
    ) { Text(title) }
}

@Composable
private fun StepButton(text: String, onClick: () -> Unit) =
    FilledTonalButton(onClick = onClick, shapes = ButtonDefaults.shapes()) { Text(text) }

/** One system dialog per device: Android then lets the app disconnect and reconnect it. */
@Composable
fun CompanionGuide(devices: List<Device>) {
    val ctx = LocalContext.current
    var error by remember { mutableStateOf<String?>(null) }
    val dialog = rememberLauncherForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) {}
    ItemGroup(
        *devices.toItems { d, shapes ->
            ActionItem(shapes, "Autoriser ${d.displayName}", "Android demande de confirmer, une seule fois.", ctx.iconOf(d)) {
                error = null
                CompanionBridge.associate(
                    ctx, d.target,
                    onDialog = { dialog.launch(IntentSenderRequest.Builder(it).build()) },
                    onError = { error = it },
                )
            }
        },
        error?.let { text -> { shapes -> InfoItem(shapes, "L'autorisation a échoué", "$text. Allume l'appareil, vérifie qu'il est appairé, puis réessaie.", R.drawable.ic_warning) } },
    )
}

/*
 * Step-by-step Shizuku setup. Every step is checked live (re-evaluated when the user comes back
 * from a system screen), so the user always sees what is left to do.
 */
@Composable
fun ShizukuGuide() {
    val ctx = LocalContext.current
    rememberResumeTick() // recomposes on resume, so the checks below are re-read
    val status = rememberShizukuStatus()
    val installed = status != ShizukuBridge.Status.NOT_INSTALLED
    val running = status == ShizukuBridge.Status.NO_PERMISSION || status == ShizukuBridge.Status.READY
    val devOptions = running || ctx.globalFlag(AndroidSettings.Global.DEVELOPMENT_SETTINGS_ENABLED)
    val wireless = running || ctx.globalFlag("adb_wifi_enabled")

    ItemGroup(
        { StepItem(it, 1, "Installer Shizuku", installed) {
            StepButton("Installer") { ctx.openStore(SHIZUKU_PKG, "https://github.com/RikkaApps/Shizuku/releases/latest") }
        } },
        { StepItem(it, 2, "Activer les options pour les développeurs", devOptions) {
            Text("Dans « À propos du téléphone », touche 7 fois « Numéro de build ».")
            StepButton("Ouvrir « À propos »") { ctx.openSettings(AndroidSettings.ACTION_DEVICE_INFO_SETTINGS) }
        } },
        { StepItem(it, 3, "Activer le débogage sans fil", wireless) {
            Text("Dans les options pour les développeurs, une fois connecté au Wi-Fi.")
            StepButton("Ouvrir les options") { ctx.openSettings(AndroidSettings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS) }
        } },
        { StepItem(it, 4, "Démarrer Shizuku", running) {
            Text("La première fois, choisis « Appairage » dans Shizuku et saisis le code de « Débogage sans fil » dans sa notification. Ensuite, « Démarrer » suffit.")
            if (installed) StepButton("Ouvrir Shizuku") { ctx.openApp(SHIZUKU_PKG) }
        } },
        { StepItem(it, 5, "Autoriser l'app dans Shizuku", status == ShizukuBridge.Status.READY) {
            if (running) StepButton("Autoriser") { ShizukuBridge.requestPermission() }
            else Text("Disponible une fois Shizuku démarré.")
        } },
    )
}

@Composable
private fun CopyLine(value: String) {
    val clipboard = LocalClipboard.current
    val scope = rememberCoroutineScope()
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(value, fontFamily = FontFamily.Monospace, modifier = Modifier.weight(1f))
        IconButton(
            onClick = { scope.launch { clipboard.setClipEntry(ClipEntry(ClipData.newPlainText("Action", value))) } },
            shapes = IconButtonDefaults.shapes(),
        ) { Icon(painterResource(R.drawable.ic_content_copy), contentDescription = "Copier $value") }
    }
}

/** How to let MacroDroid react to the broadcasts (the app itself then disconnects nothing). */
@Composable
fun MacroDroidGuide() {
    val ctx = LocalContext.current
    rememberResumeTick()
    val installed = ctx.isInstalled(MACRODROID_PKG)
    ItemGroup(
        { StepItem(it, 1, "Installer MacroDroid", installed) {
            StepButton("Installer") { ctx.openStore(MACRODROID_PKG, "https://www.macrodroid.com") }
        } },
        { StepItem(it, 2, "Créer la macro de départ", false) {
            Text("Déclencheur « Intent reçu », avec cette action :")
            CopyLine(Actions.ACTION_FAR)
            Text("Action : Bluetooth, déconnecter ton appareil. MacroDroid peut demander son assistant ADB.")
        } },
        { StepItem(it, 3, "Créer la macro de retour", false) {
            Text("Même déclencheur, avec cette action :")
            CopyLine(Actions.ACTION_NEAR)
            Text("Action : Bluetooth, connecter ton appareil.")
        } },
        { StepItem(it, 4, "Distinguer plusieurs appareils", false) {
            Text("Chaque signal contient « name » et « address » : ajoute une contrainte dans la macro si tu surveilles plusieurs appareils.")
            if (installed) StepButton("Ouvrir MacroDroid") { ctx.openApp(MACRODROID_PKG) }
        } },
    )
}
