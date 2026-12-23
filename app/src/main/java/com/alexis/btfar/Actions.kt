package com.alexis.btfar

import android.content.Context
import android.content.Intent

/*
 * What happens when a device leaves or returns, shared by the service and the test buttons: the
 * implicit broadcast (for MacroDroid, Tasker...) then, depending on the chosen method and on the
 * rules of the device, its disconnection or reconnection through Android, Shizuku or root. Every step is
 * written to [EventLog].
 */
object Actions {
    const val ACTION_FAR = "com.alexis.btfar.FAR"
    const val ACTION_NEAR = "com.alexis.btfar.NEAR"

    /** Devices whose disconnection is being tried again: only its result is worth writing. */
    private val retrying = mutableSetOf<String>()

    /** Called when [device] is still connected although it was declared far. */
    fun retry(device: Device) {
        if (retrying.add(device.ble)) EventLog.add("${device.displayName} : toujours connecté, la déconnexion sera retentée")
    }

    /** Called when [device] is gone at last, or has been back. */
    fun stopRetrying(device: Device) {
        retrying.remove(device.ble)
    }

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
        if (!far) stopRetrying(device)
        if (simulated || device.ble !in retrying) EventLog.add("$prefix${device.displayName} : ${if (far) "loin" else "de retour"}$rssi")
        runMethod(context, device, far, simulated)
    }

    private fun setAwaiting(device: Device, value: Boolean) =
        Settings.updateDevice(device.ble) { it.copy(awaitingReturn = value) }

    private fun runMethod(context: Context, device: Device, far: Boolean, simulated: Boolean) {
        val method = Settings.method.value
        if (!Settings.appDisconnects(method)) {
            // Another app may disconnect it: keep scanning, or its return would go unnoticed
            if (!far || method == Settings.METHOD_MACRODROID || !simulated) setAwaiting(device, far)
            return
        }
        if (far && !device.disconnectWhenFar) return
        if (!far && !device.reconnectWhenNear) {
            setAwaiting(device, false)
            return
        }
        val op = if (far) LinkOp.DISCONNECT else LinkOp.CONNECT
        val report: (String) -> Unit = { result ->
            val how = when (method) {
                Settings.METHOD_COMPANION -> "Android"
                Settings.METHOD_ROOT -> "root"
                else -> "Shizuku"
            }
            val line = "${if (far) "Déconnexion" else "Reconnexion"} de ${device.displayName} ($how) : $result"
            if (device.ble in retrying) EventLog.addOrCount(line) else EventLog.add(line)
            if (result == "OK") setAwaiting(device, far && device.reconnectWhenNear)
        }
        when (method) {
            Settings.METHOD_COMPANION -> CompanionBridge.run(context, op, device.target, report)
            Settings.METHOD_ROOT -> RootBridge.run(context, op, device.target, report)
            else -> ShizukuBridge.run(context, op, device.target, report)
        }
    }
}
