package com.alexis.btfar.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.unit.dp
import com.alexis.btfar.EventLog
import com.alexis.btfar.MonitorState
import com.alexis.btfar.Settings
import kotlinx.coroutines.delay
import kotlin.math.roundToInt

private enum class Step { INTRO, MEASURE_NEAR, BETWEEN, MEASURE_FAR, RESULT, NO_SIGNAL }

private const val MEASURE_SECONDS = 10

/*
 * Two 10 s measurements, headset next to the phone then at the spot where FAR should trigger,
 * and a proposed FAR threshold just above the far measurement (so FAR fires there). It warns
 * when both places are too close in signal for the NEAR hysteresis to work.
 */
@Composable
fun CalibrationDialog(onDismiss: () -> Unit) {
    var step by remember { mutableStateOf(Step.INTRO) }
    var remaining by remember { mutableIntStateOf(MEASURE_SECONDS) }
    var nearAvg by remember { mutableStateOf<Int?>(null) }
    var farAvg by remember { mutableStateOf<Int?>(null) }
    val scanning = MonitorState.snapshot.value.mode == MonitorState.Mode.SCANNING

    LaunchedEffect(step) {
        if (step != Step.MEASURE_NEAR && step != Step.MEASURE_FAR) return@LaunchedEffect
        remaining = MEASURE_SECONDS
        repeat(MEASURE_SECONDS) { delay(1_000); remaining-- }
        val values = MonitorState.snapshot.value.points.takeLast(MEASURE_SECONDS).mapNotNull { it.raw }
        if (values.isEmpty()) {
            step = Step.NO_SIGNAL
            return@LaunchedEffect
        }
        val avg = values.average().roundToInt()
        if (step == Step.MEASURE_NEAR) { nearAvg = avg; step = Step.BETWEEN } else { farAvg = avg; step = Step.RESULT }
    }

    val hysteresis = Settings.hysteresisDb.value
    val proposed = farAvg?.let { (it + 2).coerceIn(Settings.MIN_THRESHOLD_DBM, Settings.MAX_THRESHOLD_DBM) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Calibrage") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                when (step) {
                    Step.INTRO -> {
                        Text("Deux mesures de 10 secondes : casque à côté du téléphone, puis casque à l'endroit où FAR doit se déclencher (par exemple la pièce d'à côté).")
                        if (!scanning) Text("Active d'abord la surveillance, avec le casque connecté.", color = FarColor)
                    }
                    Step.MEASURE_NEAR -> Text("Casque à côté du téléphone… $remaining s")
                    Step.BETWEEN -> Text("Proche : $nearAvg dBm. Place maintenant le casque (ou le téléphone) à l'endroit où FAR doit se déclencher, puis lance la mesure.")
                    Step.MEASURE_FAR -> Text("Mesure à distance… $remaining s")
                    Step.NO_SIGNAL -> Text("Aucun signal reçu pendant la mesure. Vérifie que la surveillance tourne et que le casque est allumé.", color = FarColor)
                    Step.RESULT -> {
                        val near = nearAvg!!
                        Text("Proche : $near dBm · Loin : $farAvg dBm")
                        Text("Seuil FAR proposé : $proposed dBm (NEAR au-dessus de ${proposed!! + hysteresis} dBm)", style = MaterialTheme.typography.titleSmall)
                        if (near <= proposed + hysteresis + 2) {
                            Text("Les deux mesures sont trop proches : NEAR risque de ne jamais se déclencher. Éloigne-toi davantage pour la seconde mesure ou réduis l'écart NEAR dans les réglages avancés.", color = FarColor)
                        }
                    }
                }
            }
        },
        confirmButton = {
            when (step) {
                Step.INTRO -> Button(onClick = { step = Step.MEASURE_NEAR }, enabled = scanning) { Text("Mesurer « proche »") }
                Step.BETWEEN -> Button(onClick = { step = Step.MEASURE_FAR }) { Text("Mesurer « loin »") }
                Step.RESULT -> Button(onClick = {
                    Settings.setThreshold(proposed!!)
                    nearAvg?.let { Settings.setTxPower1m(it) }
                    EventLog.add("Calibrage : seuil FAR $proposed dBm")
                    onDismiss()
                }) { Text("Appliquer") }
                Step.NO_SIGNAL -> Button(onClick = { step = Step.INTRO }) { Text("Recommencer") }
                else -> {}
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Annuler") } },
    )
}
