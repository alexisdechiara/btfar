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
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.IBinder
import android.os.SystemClock
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.text.DateFormat
import java.util.Date

/*
 * Foreground service: low-latency BLE scan filtered on the headset address, driving the
 * [ProximityEngine]. Everything runs on the main thread (scan callbacks and the tick loop), so
 * no locking is needed. Settings are re-read on every tick, so changes apply live.
 *
 * To save battery the scan only runs while it is useful: not during a pause, and, with
 * "only when connected", only while the headset is connected to the phone, or while BT Far
 * itself disconnected it and waits for NEAR to reconnect it.
 */
class BleScanService : Service() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var loop: Job? = null

    private var engine = ProximityEngine(startedAt = SystemClock.elapsedRealtime())
    private var scanner: BluetoothLeScanner? = null
    private var scanningMac: String? = null
    private var lastStartAttempt = -10_000L
    private var lastRssi: Int? = null
    private var lastRssiAt = 0L
    private var scanError: String? = null
    private var watcher: ConnectionWatcher? = null
    private val points = ArrayDeque<MonitorState.Point>()
    private var lastNotificationKey = ""
    private var shizukuWarningShown = false

    private val callback = object : ScanCallback() {
        override fun onScanResult(callbackType: Int, result: ScanResult) {
            val now = SystemClock.elapsedRealtime()
            lastRssi = result.rssi
            lastRssiAt = now
            engine.onSample(result.rssi, now)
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
        when (intent?.action) {
            ACTION_STOP -> {
                Settings.setEnabled(false)
                EventLog.add("Surveillance arrêtée depuis la notification")
                stopSelf()
                return START_NOT_STICKY
            }
            ACTION_PAUSE -> {
                Settings.setPausedUntil(System.currentTimeMillis() + PAUSE_MS)
                EventLog.add("Pause d'une heure")
            }
            ACTION_RESUME -> {
                Settings.setPausedUntil(0)
                EventLog.add("Surveillance reprise")
            }
        }
        createChannels()
        ServiceCompat.startForeground(
            this, NOTIFICATION_ID, buildNotification("Démarrage…", paused = false),
            ServiceInfo.FOREGROUND_SERVICE_TYPE_CONNECTED_DEVICE,
        )
        if (loop == null) loop = scope.launch { runLoop() }
        return START_STICKY
    }

    private fun adapter() = (getSystemService(BLUETOOTH_SERVICE) as BluetoothManager).adapter

    private suspend fun runLoop() {
        while (scope.isActive) {
            val now = SystemClock.elapsedRealtime()
            val mode = tick(now)
            delay(if (mode == MonitorState.Mode.SCANNING) 1_000 else 3_000)
        }
    }

    private fun tick(now: Long): MonitorState.Mode {
        engine.config = Settings.engineConfig()
        val mac = Settings.normalizeMac(Settings.mac.value)
        val adapter = adapter()

        if (watcher == null && adapter != null) watcher = ConnectionWatcher(this, adapter).also { it.start() }
        val connected = Settings.targetAudioMac()?.let { watcher?.isConnected(it) }
        // The headset is back (reconnected by NEAR or by hand): nothing to wait for anymore
        if (connected == true && engine.state != ProximityEngine.State.FAR && Settings.awaitingReconnect.value) {
            Settings.setAwaitingReconnect(false)
        }

        val pausedUntil = Settings.pausedUntil.value
        val paused = pausedUntil > System.currentTimeMillis()
        if (!paused && pausedUntil != 0L) Settings.setPausedUntil(0)
        val waitHeadset = Settings.onlyWhenConnected.value && connected == false && !Settings.awaitingReconnect.value

        val mode = when {
            paused -> MonitorState.Mode.PAUSED
            waitHeadset -> MonitorState.Mode.WAITING_HEADSET
            else -> if (ensureScanning(mac, adapter, now)) MonitorState.Mode.SCANNING else MonitorState.Mode.ERROR
        }
        if (mode != MonitorState.Mode.SCANNING) stopScan()

        // Without a running scan, silence means nothing: the engine only ticks while scanning
        if (mode == MonitorState.Mode.SCANNING) {
            engine.tick(now, Settings.thresholdDbm.value)?.let { Actions.fire(this, it, engine.average()) }
        }

        val fresh = now - lastRssiAt < 1_500
        points.addLast(MonitorState.Point(now, if (fresh) lastRssi else null, if (mode == MonitorState.Mode.SCANNING && !engine.isLost(now)) engine.average() else null))
        while (points.isNotEmpty() && now - points.first().time > HISTORY_MS) points.removeFirst()

        val snapshot = MonitorState.Snapshot(
            mode = mode,
            lastRssi = lastRssi,
            averageRssi = engine.average(),
            lost = engine.isLost(now),
            state = engine.state,
            error = if (mode == MonitorState.Mode.ERROR) scanError ?: "Démarrage du scan…" else null,
            headsetConnected = connected,
            points = points.toList(),
        )
        MonitorState.publish(snapshot)
        updateNotification(snapshot, pausedUntil)
        checkShizuku()
        return mode
    }

    /** Returns true when a scan is running for [mac]. */
    private fun ensureScanning(mac: String?, adapter: android.bluetooth.BluetoothAdapter?, now: Long): Boolean {
        if (mac == null) {
            scanError = "Aucun casque choisi"
            return false
        }
        if (adapter == null || !adapter.isEnabled) {
            scanError = "Bluetooth désactivé"
            return false
        }
        if (scanner != null && scanningMac == mac) return true
        // Android allows only 5 scan starts per 30 s: never retry faster than every 5 s
        if (now - lastStartAttempt < 5_000) return false
        lastStartAttempt = now

        stopScan()
        // Fresh measurements; stay FAR if BT Far disconnected the headset, so NEAR can reconnect it
        engine = ProximityEngine(
            startedAt = now,
            config = Settings.engineConfig(),
            initialState = if (Settings.awaitingReconnect.value) ProximityEngine.State.FAR else ProximityEngine.State.UNKNOWN,
        )
        lastRssi = null
        val filters = listOf(ScanFilter.Builder().setDeviceAddress(mac).build())
        val settings = ScanSettings.Builder()
            .setScanMode(ScanSettings.SCAN_MODE_LOW_LATENCY)
            .setCallbackType(ScanSettings.CALLBACK_TYPE_ALL_MATCHES)
            .build()
        return try {
            val s = adapter.bluetoothLeScanner ?: run {
                scanError = "Scanner BLE indisponible"
                return false
            }
            s.startScan(filters, settings, callback)
            scanner = s
            scanningMac = mac
            scanError = null
            true
        } catch (_: SecurityException) {
            scanError = "Permission Bluetooth manquante"
            false
        }
    }

    private fun stopScan() {
        try {
            scanner?.stopScan(callback)
        } catch (_: SecurityException) {
        } catch (_: IllegalStateException) {
        }
        scanner = null
        scanningMac = null
    }

    private fun createChannels() {
        val nm = getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(NotificationChannel(CHANNEL_ID, "Surveillance du casque", NotificationManager.IMPORTANCE_LOW))
        nm.createNotificationChannel(NotificationChannel(ALERT_CHANNEL_ID, "Alertes", NotificationManager.IMPORTANCE_DEFAULT))
    }

    private fun servicePending(action: String, code: Int) = PendingIntent.getService(
        this, code, Intent(this, BleScanService::class.java).setAction(action),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )

    private fun openAppPending() = PendingIntent.getActivity(
        this, 0, Intent(this, MainActivity::class.java),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )

    private fun buildNotification(text: String, paused: Boolean): Notification =
        NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.stat_sys_data_bluetooth)
            .setContentTitle("BT Far")
            .setContentText(text)
            .setContentIntent(openAppPending())
            .setOnlyAlertOnce(true)
            .setOngoing(true)
            .setSilent(true)
            .apply {
                if (paused) addAction(0, "Reprendre", servicePending(ACTION_RESUME, 2))
                else addAction(0, "Pause 1 h", servicePending(ACTION_PAUSE, 1))
                addAction(0, "Arrêter", servicePending(ACTION_STOP, 3))
            }
            .build()

    private fun updateNotification(s: MonitorState.Snapshot, pausedUntil: Long) {
        val text = when (s.mode) {
            MonitorState.Mode.PAUSED -> "En pause jusqu'à ${DateFormat.getTimeInstance(DateFormat.SHORT).format(Date(pausedUntil))}"
            MonitorState.Mode.WAITING_HEADSET -> "En attente de la connexion du casque"
            MonitorState.Mode.ERROR -> s.error ?: "Erreur"
            else -> if (s.lost) "Casque hors de portée · ${s.state}" else "RSSI moyen ${s.averageRssi ?: "—"} dBm · ${s.state}"
        }
        val key = "$text|${s.mode}"
        if (key == lastNotificationKey) return
        lastNotificationKey = key
        getSystemService(NotificationManager::class.java)
            .notify(NOTIFICATION_ID, buildNotification(text, s.mode == MonitorState.Mode.PAUSED))
    }

    /** Shizuku stops at every reboot: warn once instead of failing silently at the next FAR. */
    private fun checkShizuku() {
        val nm = getSystemService(NotificationManager::class.java)
        val ready = Settings.method.value != Settings.METHOD_SHIZUKU ||
            ShizukuBridge.status(this) == ShizukuBridge.Status.READY
        if (ready) {
            if (shizukuWarningShown) nm.cancel(ALERT_ID)
            shizukuWarningShown = false
            return
        }
        if (shizukuWarningShown) return
        shizukuWarningShown = true
        nm.notify(
            ALERT_ID,
            NotificationCompat.Builder(this, ALERT_CHANNEL_ID)
                .setSmallIcon(android.R.drawable.stat_sys_warning)
                .setContentTitle("Shizuku n'est pas prêt")
                .setContentText("Le casque ne pourra pas être déconnecté. Touchez pour suivre le guide.")
                .setContentIntent(openAppPending())
                .setAutoCancel(true)
                .build(),
        )
    }

    override fun onDestroy() {
        stopScan()
        watcher?.stop()
        scope.cancel()
        MonitorState.publish(MonitorState.Snapshot(mode = MonitorState.Mode.STOPPED))
        super.onDestroy()
    }

    companion object {
        const val ACTION_STOP = "com.alexis.btfar.STOP"
        const val ACTION_PAUSE = "com.alexis.btfar.PAUSE"
        const val ACTION_RESUME = "com.alexis.btfar.RESUME"
        private const val CHANNEL_ID = "btfar_monitor"
        private const val ALERT_CHANNEL_ID = "btfar_alerts"
        private const val NOTIFICATION_ID = 1
        private const val ALERT_ID = 2
        private const val PAUSE_MS = 60 * 60 * 1000L
        private const val HISTORY_MS = 60_000L

        fun start(context: Context) =
            ContextCompat.startForegroundService(context, Intent(context, BleScanService::class.java))

        fun stop(context: Context) = context.stopService(Intent(context, BleScanService::class.java))

        fun resume(context: Context) =
            context.startService(Intent(context, BleScanService::class.java).setAction(ACTION_RESUME))
    }
}
