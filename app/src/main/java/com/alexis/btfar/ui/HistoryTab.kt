package com.alexis.btfar.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.alexis.btfar.EventLog
import java.text.DateFormat
import java.util.Date

@Composable
fun HistoryTab() {
    val events by EventLog.entries.collectAsStateWithLifecycle()
    val format = DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.MEDIUM)
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
            Text("${events.size} événement(s)", style = MaterialTheme.typography.titleMedium)
            if (events.isNotEmpty()) OutlinedButton(onClick = { EventLog.clear() }) { Text("Effacer") }
        }
        if (events.isEmpty()) Text("Rien pour l'instant. Les FAR, NEAR, déconnexions et pauses apparaîtront ici.")
        // Plain Column: the whole screen already scrolls, and the log is capped at 200 lines
        events.forEach { e ->
            Column(Modifier.padding(vertical = 6.dp)) {
                Text(format.format(Date(e.time)), style = MaterialTheme.typography.labelSmall)
                Text(e.text)
            }
            HorizontalDivider()
        }
    }
}
