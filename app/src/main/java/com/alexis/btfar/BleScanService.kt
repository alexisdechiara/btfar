package com.alexis.btfar

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.bluetooth.BluetoothManager
import android.bluetooth.le.BluetoothLeScanner
import android.bluetooth.le.ScanCallback
import android.bluetooth.le.ScanFilter
import android.bluetooth.le.ScanResult
import android.bluetooth.le.ScanSettings
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.IBinder
import android.os.SystemClock
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/*
 * Foreground service: continuous low-latency BLE scan filtered on the headset address.
 * Everything runs on the main thread (scan callbacks and a 1 s tick loop), so the engine
 * needs no locking. The threshold and the MAC are read live from [Settings] on every tick.
 */
class BleScanService : Service() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var loop: Job? = null

    private var engine = ProximityEngine(startedAt = SystemClock.elapsedRealtime())
    private var scanner: BluetoothLeScanner? = null
    private var scanningMac: String? = null
    private var lastStartAttempt = 0L
    private var lastRssi: Int? = null
    private var scanError: String? = null
    private var lastNotificationText = ""
    private var lastAction: String? = null

    private val callback = object : ScanCallback() {
        override fun onScanResult(callbackType: Int, result: ScanResult) {
            lastRssi = result.rssi
            engine.onSample(result.rssi, SystemClock.elapsedRealtime())
        }

        override fun onScanFailed(errorCode: Int) {
            scanError = "Scan BLE refusé (code $errorCode)"
            // Forces a retry (rate limited) from the tick loop
            scanningMac = null
            scanner = null
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            stopSelf()
            return START_NOT_STICKY
        }
        createChannel()
        ServiceCompat.startForeground(
            this, NOTIFICATION_ID, buildNotification("Démarrage…"),
            ServiceInfo.FOREGROUND_SERVICE_TYPE_CONNECTED_DEVICE,
        )
        if (loop == null) loop = scope.launch { runLoop() }
        return START_STICKY
    }

    private suspend fun runLoop() {
        while (scope.isActive) {
            val now = SystemClock.elapsedRealtime()
            val mac = Settings.normalizeMac(Settings.mac.value)
            ensureScanning(mac, now)

            val action = engine.tick(now, Settings.thresholdDbm.value)
            if (action != null) {
                sendBroadcast(action)
                disconnectOrReconnect(action)
            }

            val snapshot = MonitorState.Snapshot(
                running = true,
                lastRssi = lastRssi,
                averageRssi = engine.average(),
                lost = engine.isLost(now),
                state = engine.state,
                error = scanError,
                lastAction = lastAction,
            )
            MonitorState.publish(snapshot)
            updateNotification(snapshot)
            delay(1_000)
        }
    }

    private fun ensureScanning(mac: String?, now: Long) {
        if (mac == null) {
            stopScan()
            scanningMac = null
            scanError = "Adresse MAC non enregistrée"
            return
        }
        val adapter = (getSystemService(BLUETOOTH_SERVICE) as BluetoothManager).adapter
        if (adapter == null || !adapter.isEnabled) {
            stopScan()
            scanningMac = null
            scanError = "Bluetooth désactivé"
            return
        }
        if (scanner != null && scanningMac == mac) return
        // Android allows only 5 scan starts per 30 s: never retry faster than every 5 s
        if (now - lastStartAttempt < 5_000) return
        lastStartAttempt = now

        val headsetChanged = scanningMac != mac
        stopScan()
        if (headsetChanged) {
            // Different headset: previous samples mean nothing
            engine = ProximityEngine(startedAt = now)
            lastRssi = null
        }
        val filters = listOf(ScanFilter.Builder().setDeviceAddress(mac).build())
        val settings = ScanSettings.Builder()
            .setScanMode(ScanSettings.SCAN_MODE_LOW_LATENCY)
            .setCallbackType(ScanSettings.CALLBACK_TYPE_ALL_MATCHES)
            .build()
        try {
            val s = adapter.bluetoothLeScanner
            if (s == null) {
                scanError = "Scanner BLE indisponible"
                return
            }
            s.startScan(filters, settings, callback)
            scanner = s
            scanningMac = mac
            scanError = null
        } catch (e: SecurityException) {
            scanError = "Permission Bluetooth manquante"
        }
    }

    private fun stopScan() {
        try {
            scanner?.stopScan(callback)
        } catch (_: SecurityException) {
        } catch (_: IllegalStateException) {
        }
        scanner = null
    }

    private fun disconnectOrReconnect(action: ProximityEngine.Action) {
        val method = Settings.method.value
        if (method == Settings.METHOD_OFF) return
        val target = Settings.normalizeMac(Settings.audioMac.value)
            ?: Settings.normalizeMac(Settings.mac.value) ?: return
        val far = action == ProximityEngine.Action.FAR
        val op = if (far) ShizukuBridge.Op.DISCONNECT else ShizukuBridge.Op.CONNECT
        val report = { result: String ->
            lastAction = (if (far) "Déconnexion : " else "Reconnexion : ") + result
        }
        if (method == Settings.METHOD_ROOT) RootBridge.run(this, op, target, report)
        else ShizukuBridge.run(this, op, target, report)
    }

    private fun sendBroadcast(action: ProximityEngine.Action) {
        val name = if (action == ProximityEngine.Action.FAR) ACTION_FAR else ACTION_NEAR
        // Implicit broadcast on purpose: automation apps (Tasker, MacroDroid...) receive it
        // through a dynamically registered receiver.
        sendBroadcast(
            Intent(name)
                .putExtra("rssi", engine.average())
                .putExtra("threshold", Settings.thresholdDbm.value),
        )
    }

    private fun createChannel() {
        val channel = NotificationChannel(CHANNEL_ID, "Surveillance du casque", NotificationManager.IMPORTANCE_LOW)
        getSystemService(NotificationManager::class.java).createNotificationChannel(channel)
    }

    private fun buildNotification(text: String): Notification {
        val open = PendingIntent.getActivity(
            this, 0, Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.stat_sys_data_bluetooth)
            .setContentTitle("BT Far")
            .setContentText(text)
            .setContentIntent(open)
            .setOnlyAlertOnce(true)
            .setOngoing(true)
            .setSilent(true)
            .build()
    }

    private fun updateNotification(s: MonitorState.Snapshot) {
        val text = when {
            s.error != null -> s.error
            s.lost -> "Casque hors de portée · ${s.state}"
            else -> "RSSI moyen ${s.averageRssi ?: "—"} dBm · ${s.state}"
        }
        if (text == lastNotificationText) return
        lastNotificationText = text
        getSystemService(NotificationManager::class.java).notify(NOTIFICATION_ID, buildNotification(text))
    }

    override fun onDestroy() {
        stopScan()
        scope.cancel()
        MonitorState.publish(MonitorState.Snapshot(running = false))
        super.onDestroy()
    }

    companion object {
        const val ACTION_FAR = "com.alexis.btfar.FAR"
        const val ACTION_NEAR = "com.alexis.btfar.NEAR"
        const val ACTION_STOP = "com.alexis.btfar.STOP"
        private const val CHANNEL_ID = "btfar_monitor"
        private const val NOTIFICATION_ID = 1
    }
}
