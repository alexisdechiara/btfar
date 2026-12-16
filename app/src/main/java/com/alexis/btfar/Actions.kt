package com.alexis.btfar

import android.content.Context
import android.content.Intent

/*
 * What happens on FAR / NEAR, shared by the service and the test buttons: the implicit broadcast
 * (for MacroDroid, Tasker...) then, depending on the chosen method, the disconnection or
 * reconnection of the headset through Shizuku or root. Every step is written to [EventLog].
 */
object Actions {
    const val ACTION_FAR = "com.alexis.btfar.FAR"
    const val ACTION_NEAR = "com.alexis.btfar.NEAR"

    fun fire(context: Context, action: ProximityEngine.Action, averageRssi: Int?, simulated: Boolean = false) {
        val far = action == ProximityEngine.Action.FAR
        val intent = Intent(if (far) ACTION_FAR else ACTION_NEAR)
            .putExtra("threshold", Settings.thresholdDbm.value)
            .putExtra("simulated", simulated)
        averageRssi?.let { intent.putExtra("rssi", it) }
        context.sendBroadcast(intent)

        val prefix = if (simulated) "Test : " else ""
        val rssi = averageRssi?.let { " ($it dBm)" } ?: ""
        EventLog.add("$prefix${if (far) "FAR" else "NEAR"} envoyé$rssi")
        runMethod(context, far)
    }

    private fun runMethod(context: Context, far: Boolean) {
        val method = Settings.method.value
        if (method != Settings.METHOD_SHIZUKU && method != Settings.METHOD_ROOT) return
        val target = Settings.targetAudioMac() ?: run {
            EventLog.add("Aucun casque choisi : rien à déconnecter")
            return
        }
        val op = if (far) ShizukuBridge.Op.DISCONNECT else ShizukuBridge.Op.CONNECT
        val report: (String) -> Unit = { result ->
            EventLog.add((if (far) "Déconnexion" else "Reconnexion") + " (${if (method == Settings.METHOD_ROOT) "root" else "Shizuku"}) : $result")
            if (result == "OK") Settings.setAwaitingReconnect(far)
        }
        if (method == Settings.METHOD_ROOT) RootBridge.run(context, op, target, report)
        else ShizukuBridge.run(context, op, target, report)
    }
}
