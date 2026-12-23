package com.alexis.btfar.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.alexis.btfar.CompanionBridge
import com.alexis.btfar.Device
import com.alexis.btfar.R
import com.alexis.btfar.Settings
import com.alexis.btfar.ShizukuBridge

/** Which devices are handled, with which limits, and how Android is made to disconnect them. */
@Composable
fun DevicesScreen(actions: AppActions) {
    val ctx = LocalContext.current
    val tick = rememberResumeTick()
    val devices by Settings.devices.collectAsStateWithLifecycle()
    val method by Settings.method.collectAsStateWithLifecycle()
    val format = rememberLevelFormat()
    LaunchedEffect(tick, devices.size) { ctx.matchPairedDevices() }
    val companion = CompanionBridge.supported(ctx)
    // Shizuku is only offered where Android cannot do without it
    val shizukuReady = !companion && rememberShizukuStatus() == ShizukuBridge.Status.READY
    val toAllow = rememberDevicesToAllow(devices)

    AppScreen("Appareils") {
        item { MethodStatus(method, shizukuReady, companionReady = companion && toAllow.isEmpty()) }

        item { SectionHeader("Surveillés") }
        item {
            ItemGroup(
                *devices.toItems { d, shapes ->
                    ActionItem(shapes, d.displayName, rules(d, format), ctx.iconOf(d)) { actions.openDevice(d.ble) }
                },
                { ActionItem(it, "Ajouter un appareil", icon = R.drawable.ic_add, trailing = null, onClick = actions.addDevice) },
            )
        }

        item { SectionHeader("Méthode de déconnexion") }
        item {
            ItemGroup(
                if (!companion) null else { { ChoiceItem(it, "Android", "Recommandé. Rien à installer ni à relancer.", method == Settings.METHOD_COMPANION) { Settings.setMethod(Settings.METHOD_COMPANION) } } },
                if (companion) null else { { ChoiceItem(it, "Shizuku", "Recommandé. L'app agit elle-même, sans root.", method == Settings.METHOD_SHIZUKU) { Settings.setMethod(Settings.METHOD_SHIZUKU) } } },
                { ChoiceItem(it, "MacroDroid", "L'app prévient, MacroDroid agit.", method == Settings.METHOD_MACRODROID) { Settings.setMethod(Settings.METHOD_MACRODROID) } },
                { ChoiceItem(it, "Root", "Pour un téléphone déjà rooté.", method == Settings.METHOD_ROOT) { Settings.setMethod(Settings.METHOD_ROOT) } },
                { ChoiceItem(it, "Aucune", "L'app mesure et note, sans rien déconnecter.", method == Settings.METHOD_OFF) { Settings.setMethod(Settings.METHOD_OFF) } },
            )
        }
        if (method == Settings.METHOD_COMPANION && companion && toAllow.isNotEmpty()) {
            item { SectionHeader("À autoriser") }
            item { CompanionGuide(toAllow) }
        }
        if (method == Settings.METHOD_SHIZUKU && !shizukuReady) {
            item { SectionHeader("Préparer Shizuku") }
            item { ShizukuGuide() }
        }
        if (method == Settings.METHOD_MACRODROID) {
            item { SectionHeader("Préparer MacroDroid") }
            item { MacroDroidGuide() }
        }
    }
}

private fun rules(d: Device, format: LevelFormat): String = if (!d.enabled) "Ignoré" else listOfNotNull(
    if (d.disconnectWhenFar) "déconnecté au-delà de ${format.of(d, d.farDbm)}" else null,
    if (d.reconnectWhenNear) "reconnecté sous ${format.of(d, d.nearDbm)}" else null,
).joinToString(", ").ifEmpty { "surveillé, sans action" }.replaceFirstChar { it.uppercase() }

@Composable
private fun MethodStatus(method: String, shizukuReady: Boolean, companionReady: Boolean) {
    // null: handled elsewhere, the app cannot tell whether it is ready
    val ready: Boolean? = when (method) {
        Settings.METHOD_COMPANION -> companionReady
        Settings.METHOD_SHIZUKU -> shizukuReady
        Settings.METHOD_OFF -> false
        else -> null
    }
    val (title, detail) = when (method) {
        Settings.METHOD_COMPANION ->
            if (companionReady) "Prêt" to "Tes appareils seront déconnectés et reconnectés automatiquement."
            else "Une autorisation manque" to "Autorise l'app plus bas, une seule fois par appareil."
        Settings.METHOD_SHIZUKU ->
            if (shizukuReady) "Prêt" to "Tes appareils seront déconnectés et reconnectés automatiquement."
            else "Shizuku n'est pas prêt" to "Suis les étapes plus bas. Après un redémarrage du téléphone, il suffit de relancer Shizuku."
        Settings.METHOD_MACRODROID -> "Confié à MacroDroid" to "L'app envoie un signal à chaque départ et à chaque retour."
        Settings.METHOD_ROOT -> "Avec les droits root" to "Accepte la demande root à la première déconnexion."
        else -> "Déconnexion automatique coupée" to "Choisis une méthode pour que l'app agisse à ta place."
    }
    val zone = when (ready) { true -> Zone.NEAR; false -> Zone.FAR; null -> Zone.MIDDLE }
    val colors = zone.colors()
    Surface(shape = MaterialTheme.shapes.extraLargeIncreased, color = colors.container, contentColor = colors.content) {
        Row(Modifier.fillMaxWidth().padding(20.dp), horizontalArrangement = Arrangement.spacedBy(16.dp), verticalAlignment = Alignment.CenterVertically) {
            ZoneShape(zone, turning = false, icon = if (ready == false) R.drawable.ic_link_off else R.drawable.ic_bolt, size = 64.dp)
            Column(Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.titleLargeEmphasized)
                Text(detail, style = MaterialTheme.typography.bodyMedium)
            }
        }
    }
}
