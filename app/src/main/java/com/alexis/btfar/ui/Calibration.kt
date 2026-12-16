package com.alexis.btfar.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.CircularWavyProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.alexis.btfar.Device
import com.alexis.btfar.EventLog
import com.alexis.btfar.MonitorState
import com.alexis.btfar.R
import com.alexis.btfar.Settings
import kotlinx.coroutines.delay
import kotlin.math.roundToInt

private enum class Step { INTRO, MEASURE_NEAR, BETWEEN, MEASURE_FAR, RESULT, NO_SIGNAL }

private const val MEASURE_SECONDS = 10

/*
 * Two 10 s measurements: at 1 m, which sets the distance scale, then where the device should be
 * considered gone, which sets the far limit just above that measurement so that it triggers there.
 * The near limit follows, halfway at most, so that the way back is always detected.
 */
@Composable
fun CalibrationSheet(device: Device, onDismiss: () -> Unit) {
    val snapshot by MonitorState.snapshot.collectAsStateWithLifecycle()
    val format = rememberLevelFormat()
    var step by remember { mutableStateOf(Step.INTRO) }
    var remaining by remember { mutableIntStateOf(MEASURE_SECONDS) }
    var oneMeter by remember { mutableIntStateOf(0) }
    var far by remember { mutableIntStateOf(0) }
    val measuring = snapshot.of(device).tracking

    LaunchedEffect(step) {
        if (step != Step.MEASURE_NEAR && step != Step.MEASURE_FAR) return@LaunchedEffect
        remaining = MEASURE_SECONDS
        repeat(MEASURE_SECONDS) { delay(1_000); remaining-- }
        // One point per second, so the last ones are exactly this measurement
        val values = MonitorState.snapshot.value.of(device).points.takeLast(MEASURE_SECONDS).mapNotNull { it.raw }
        step = when {
            values.isEmpty() -> Step.NO_SIGNAL
            step == Step.MEASURE_NEAR -> { oneMeter = values.average().roundToInt(); Step.BETWEEN }
            else -> { far = values.average().roundToInt(); Step.RESULT }
        }
    }

    AppSheet("Calibrer ${device.displayName}", onDismiss) {
        Column(
            Modifier.fillMaxWidth().padding(horizontal = 12.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            when (step) {
                Step.INTRO -> {
                    Body("Pose l'appareil à environ 1 mètre du téléphone, sans obstacle. La mesure dure $MEASURE_SECONDS secondes.")
                    if (!measuring) Body("Lance d'abord la surveillance, avec l'appareil allumé et connecté.")
                    BigButton("Mesurer à 1 mètre", R.drawable.ic_straighten, enabled = measuring) { step = Step.MEASURE_NEAR }
                }
                Step.MEASURE_NEAR, Step.MEASURE_FAR -> {
                    Box(contentAlignment = Alignment.Center) {
                        CircularWavyProgressIndicator(
                            progress = { 1f - remaining.toFloat() / MEASURE_SECONDS },
                            modifier = Modifier.size(120.dp),
                        )
                        Text("$remaining s", style = MaterialTheme.typography.headlineMediumEmphasized)
                    }
                    Body("Mesure en cours, ne bouge pas.")
                }
                Step.BETWEEN -> {
                    Body("C'est noté : $oneMeter dBm à 1 mètre. Va maintenant là où l'appareil doit se déconnecter, par exemple dans la pièce voisine.")
                    BigButton("Mesurer la limite", R.drawable.ic_directions_walk) { step = Step.MEASURE_FAR }
                }
                Step.NO_SIGNAL -> {
                    Body("Aucun signal reçu. L'appareil est peut-être éteint ou déjà hors de portée : rapproche-toi un peu.")
                    BigButton("Recommencer", R.drawable.ic_restart_alt) { step = Step.INTRO }
                }
                Step.RESULT -> {
                    val farLimit = far + 2
                    val nearLimit = minOf(farLimit + 10, (oneMeter + farLimit) / 2)
                    if (oneMeter - farLimit < 2 * Device.MIN_GAP_DB) {
                        Body("Les deux mesures se ressemblent trop ($oneMeter et $far dBm). Éloigne-toi davantage pour la seconde.")
                        BigButton("Refaire la seconde mesure", R.drawable.ic_restart_alt) { step = Step.BETWEEN }
                    } else {
                        val calibrate = { d: Device -> d.copy(txPower1m = oneMeter, calibrated = true).withLimits(farLimit, nearLimit) }
                        val result = calibrate(device)
                        Body(
                            "Déconnexion au-delà de ${format.of(result, result.farDbm)} (${format.other(result, result.farDbm)}), " +
                                "retour sous ${format.of(result, result.nearDbm)} (${format.other(result, result.nearDbm)}).",
                        )
                        BigButton("Appliquer", R.drawable.ic_check) {
                            Settings.updateDevice(device.ble, calibrate)
                            EventLog.add("Calibrage de ${device.displayName} : limite à $farLimit dBm")
                            onDismiss()
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun Body(text: String) = Text(text, style = MaterialTheme.typography.bodyLarge, textAlign = TextAlign.Center)
