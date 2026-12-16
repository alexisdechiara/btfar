package com.alexis.btfar.ui

import android.content.Context
import android.provider.Settings as AndroidSettings
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import com.alexis.btfar.Actions
import com.alexis.btfar.ShizukuBridge

private const val SHIZUKU_PKG = "moe.shizuku.privileged.api"
private const val MACRODROID_PKG = "com.arlosoft.macrodroid"

private fun Context.globalFlag(name: String): Boolean? = try {
    AndroidSettings.Global.getInt(contentResolver, name, 0) == 1
} catch (_: Exception) {
    null
}

/*
 * Step-by-step Shizuku setup. Every step is checked live (re-evaluated when the user comes back
 * from a system screen), so the user always sees what is left to do.
 */
@Composable
fun ShizukuGuide() {
    val ctx = LocalContext.current
    rememberResumeTick() // recomposes on resume, so the checks below are re-read
    val status = ShizukuBridge.status(ctx)
    val installed = status != ShizukuBridge.Status.NOT_INSTALLED
    val devOptions = ctx.globalFlag(AndroidSettings.Global.DEVELOPMENT_SETTINGS_ENABLED)
    val wireless = ctx.globalFlag("adb_wifi_enabled")
    val running = status == ShizukuBridge.Status.NO_PERMISSION || status == ShizukuBridge.Status.READY
    val ready = status == ShizukuBridge.Status.READY

    SectionCard("Configurer Shizuku") {
        Text(
            "Shizuku prête à BT Far le droit de déconnecter le casque. À faire une fois, puis seulement l'étape 4 après chaque redémarrage du téléphone.",
            style = MaterialTheme.typography.bodySmall,
        )
        StepRow(1, "Installer Shizuku", installed) {
            if (!installed) FilledTonalButton(onClick = { ctx.openStore(SHIZUKU_PKG, "https://github.com/RikkaApps/Shizuku/releases/latest") }) { Text("Installer Shizuku") }
        }
        StepRow(2, "Activer les options pour les développeurs", devOptions == true || running) {
            if (devOptions != true && !running) {
                Text("Dans « À propos du téléphone », touche 7 fois « Numéro de build ».", style = MaterialTheme.typography.bodySmall)
                OutlinedButton(onClick = { ctx.openSettings(AndroidSettings.ACTION_DEVICE_INFO_SETTINGS) }) { Text("Ouvrir « À propos du téléphone »") }
            }
        }
        StepRow(3, "Activer le débogage sans fil", wireless == true || running) {
            if (wireless != true && !running) {
                Text("Options pour les développeurs → « Débogage sans fil » → activer (en Wi-Fi).", style = MaterialTheme.typography.bodySmall)
                OutlinedButton(onClick = { ctx.openSettings(AndroidSettings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS) }) { Text("Ouvrir les options développeurs") }
            }
        }
        StepRow(4, "Démarrer Shizuku", running) {
            if (!running) {
                Text(
                    "La première fois : dans Shizuku, « Appairage » ; puis dans « Débogage sans fil », « Associer l'appareil avec un code d'association » et saisis le code dans la notification de Shizuku. Ensuite : « Démarrer » dans Shizuku.",
                    style = MaterialTheme.typography.bodySmall,
                )
                if (installed) OutlinedButton(onClick = { ctx.openApp(SHIZUKU_PKG) }) { Text("Ouvrir Shizuku") }
            }
        }
        StepRow(5, "Autoriser BT Far dans Shizuku", ready) {
            if (!ready && running) FilledTonalButton(onClick = { ShizukuBridge.requestPermission() }) { Text("Autoriser") }
        }
        if (ready) Text("Shizuku est prêt. Teste avec « Simuler FAR » plus bas.", color = NearColor)
    }
}

@Composable
private fun CopyLine(value: String) {
    val clipboard = LocalClipboardManager.current
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(value, fontFamily = FontFamily.Monospace, style = MaterialTheme.typography.bodySmall, modifier = androidx.compose.ui.Modifier.weight(1f).align(androidx.compose.ui.Alignment.CenterVertically))
        OutlinedButton(onClick = { clipboard.setText(AnnotatedString(value)) }) { Text("Copier") }
    }
}

/** How to let MacroDroid react to the FAR/NEAR broadcasts (BT Far itself then disconnects nothing). */
@Composable
fun MacroDroidGuide() {
    val ctx = LocalContext.current
    rememberResumeTick()
    val installed = ctx.isInstalled(MACRODROID_PKG)

    SectionCard("Utiliser MacroDroid") {
        Text(
            "BT Far envoie les signaux FAR et NEAR ; MacroDroid fait la déconnexion. Crée deux macros :",
            style = MaterialTheme.typography.bodySmall,
        )
        StepRow(1, "Installer MacroDroid", installed) {
            if (!installed) FilledTonalButton(onClick = { ctx.openStore(MACRODROID_PKG, "https://www.macrodroid.com") }) { Text("Installer MacroDroid") }
            else OutlinedButton(onClick = { ctx.openApp(MACRODROID_PKG) }) { Text("Ouvrir MacroDroid") }
        }
        StepRow(2, "Macro « Casque loin »", null) {
            Text("Déclencheur : « Intent reçu » (catégorie Connectivité / Divers), avec l'action :", style = MaterialTheme.typography.bodySmall)
            CopyLine(Actions.ACTION_FAR)
            Text("Action : Bluetooth → déconnecter ton casque. Sur Android récent, MacroDroid peut demander son aide ADB pour cette action.", style = MaterialTheme.typography.bodySmall)
        }
        StepRow(3, "Macro « Casque proche »", null) {
            Text("Même déclencheur avec :", style = MaterialTheme.typography.bodySmall)
            CopyLine(Actions.ACTION_NEAR)
            Text("Action : Bluetooth → connecter ton casque.", style = MaterialTheme.typography.bodySmall)
        }
        StepRow(4, "Tester", null) {
            Text("Utilise « Simuler FAR » et « Simuler NEAR » plus bas. Les extras « rssi » et « threshold » de l'intent sont lisibles dans MacroDroid.", style = MaterialTheme.typography.bodySmall)
        }
    }
}
