package com.alexis.btfar.ui

import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.ListItemShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.res.painterResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.alexis.btfar.EventLog
import com.alexis.btfar.R
import java.text.DateFormat
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.util.Date

/** The log only stores text, so the kind of event is read from its wording. */
private fun iconOf(text: String): Int = when {
    "Déconnexion" in text || "Reconnexion" in text -> when {
        !text.endsWith("OK") -> R.drawable.ic_warning
        "Déconnexion" in text -> R.drawable.ic_link_off
        else -> R.drawable.ic_link
    }
    "loin" in text || "FAR" in text -> R.drawable.ic_directions_walk
    "de retour" in text || "NEAR" in text -> R.drawable.ic_near_me
    "Pause" in text -> R.drawable.ic_pause_filled
    "arrêtée" in text || "coupée" in text -> R.drawable.ic_stop_filled
    "activée" in text || "reprise" in text -> R.drawable.ic_play_arrow_filled
    "alibrage" in text -> R.drawable.ic_straighten
    else -> R.drawable.ic_info
}

@Composable
fun EventItem(shapes: ListItemShapes, event: EventLog.Entry) =
    InfoItem(shapes, event.text, DateFormat.getTimeInstance(DateFormat.MEDIUM).format(Date(event.time)), iconOf(event.text))

private fun dayOf(time: Long): LocalDate = Instant.ofEpochMilli(time).atZone(ZoneId.systemDefault()).toLocalDate()

private fun dayLabel(day: LocalDate): String = when (day) {
    LocalDate.now() -> "Aujourd'hui"
    LocalDate.now().minusDays(1) -> "Hier"
    else -> day.format(DateTimeFormatter.ofLocalizedDate(FormatStyle.FULL)).replaceFirstChar { it.uppercase() }
}

@Composable
fun HistoryScreen(onBack: () -> Unit) {
    val events by EventLog.entries.collectAsStateWithLifecycle()
    var confirming by remember { mutableStateOf(false) }

    if (confirming) AlertDialog(
        onDismissRequest = { confirming = false },
        icon = { Icon(painterResource(R.drawable.ic_delete), contentDescription = null) },
        title = { Text("Effacer l'historique ?") },
        text = { Text("Les événements enregistrés seront supprimés. Tes appareils et tes réglages ne changent pas.") },
        confirmButton = {
            TextButton(onClick = { EventLog.clear(); confirming = false }) { Text("Effacer", color = MaterialTheme.colorScheme.error) }
        },
        dismissButton = { TextButton(onClick = { confirming = false }) { Text("Annuler") } },
    )

    AppScreen(
        "Historique", onBack,
        actions = {
            if (events.isNotEmpty()) IconButton(onClick = { confirming = true }, shapes = IconButtonDefaults.shapes()) {
                Icon(painterResource(R.drawable.ic_delete), contentDescription = "Effacer l'historique")
            }
        },
    ) {
        if (events.isEmpty()) item { Footnote("Rien pour l'instant. Les départs, les retours et les déconnexions apparaîtront ici.") }
        events.groupBy { dayOf(it.time) }.forEach { (day, list) ->
            item { SectionHeader(dayLabel(day)) }
            item { ItemGroup(*list.toItems { e, shapes -> EventItem(shapes, e) }) }
        }
    }
}
