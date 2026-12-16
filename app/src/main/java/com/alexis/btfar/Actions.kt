package com.alexis.btfar

import android.content.Context
import android.content.Intent

/*
 * What happens when a device leaves or returns, shared by the service and the test buttons: the
 * implicit broadcast (for MacroDroid, Tasker...) then, depending on the chosen method and on the
 * rules of the device, its disconnection or reconnection through Shizuku or root. Every step is
 * written to [EventLog].
 */
object Actions {
    const val ACTION_FAR = "com.alexis.btfar.FAR"
    const val ACTION_NEAR = "com.alexis.btfar.NEAR"

    fun fire(context: Context, device: Device, action: ProximityEngine.Action, averageRssi: Int?, simulated: Boolean = false) {
        val far = action == ProximityEngine.Action.FAR
        val intent = Intent(if (far) ACTION_FAR else ACTION_NEAR)
            .putExtra("threshold", device.farDbm)
            .putExtra("simulated", simulated)
            .putExtra("name", device.displayName)
            .putExtra("address", device.target)
        averageRssi?.let { intent.putExtra("rssi", it) }
        context.sendBroadcast(intent)

        val prefix = if (simulated) "Test · " else ""
        val rssi = averageRssi?.let { " ($it dBm)" } ?: ""
        EventLog.add("$prefix${device.displayName} : ${if (far) "loin" else "de retour"}$rssi")
        runMethod(context, device, far, simulated)
    }

    private fun setAwaiting(device: Device, value: Boolean) =
        Settings.updateDevice(device.ble) { it.copy(awaitingReturn = value) }

    private fun runMethod(context: Context, device: Device, far: Boolean, simulated: Boolean) {
        val method = Settings.method.value
        val privileged = method == Settings.METHOD_SHIZUKU || method == Settings.METHOD_ROOT
        if (!privileged) {
            // Another app may disconnect it: keep scanning, or its return would go unnoticed
            if (!far || method == Settings.METHOD_MACRODROID || !simulated) setAwaiting(device, far)
            return
        }
        if (far && !device.disconnectWhenFar) return
        if (!far && !device.reconnectWhenNear) {
            setAwaiting(device, false)
            return
        }
        val op = if (far) ShizukuBridge.Op.DISCONNECT else ShizukuBridge.Op.CONNECT
        val report: (String) -> Unit = { result ->
            val how = if (method == Settings.METHOD_ROOT) "root" else "Shizuku"
            EventLog.add("${if (far) "Déconnexion" else "Reconnexion"} de ${device.displayName} ($how) : $result")
            if (result == "OK") setAwaiting(device, far && device.reconnectWhenNear)
        }
        if (method == Settings.METHOD_ROOT) RootBridge.run(context, op, device.target, report)
        else ShizukuBridge.run(context, op, device.target, report)
    }
}
