package com.alexis.btfar

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothManager
import android.bluetooth.le.BluetoothLeScanner
import android.bluetooth.le.ScanCallback
import android.bluetooth.le.ScanFilter
import android.bluetooth.le.ScanResult
import android.bluetooth.le.ScanSettings
import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.ServiceInfo
import android.os.IBinder
import android.os.SystemClock
import android.util.Log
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
 * Foreground service: one low-latency BLE scan filtered on the monitored addresses, feeding one
 * [ProximityEngine] per device. Everything runs on the main thread (scan callbacks and the tick
 * loop), so no locking is needed. Settings are re-read on every tick, so changes apply live.
 *
 * To save battery a device is only scanned while it is useful: not during a pause, and, with
 * "only when connected", only while it is connected to the phone, or while it left because of us
 * and its return is awaited.
 */
class BleScanService : Service() {
    /** Live measurements of one device, kept while the service runs. */
    private class Tracker(var engine: ProximityEngine) {
        var tracking = false
        var lastRssi: Int? = null
        var lastRssiAt = 0L
        /** Same instant on the clock that stops while the CPU sleeps, to explain silences. */
        var lastRssiUptime = 0L
        /** The disconnection takes a moment to show: only a reconnection seen after it counts. */
        var sawDisconnected = false
        val points = ArrayDeque<MonitorState.Point>()
        val rawLog = StringBuilder()
    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var loop: Job? = null

    private val trackers = mutableMapOf<String, Tracker>()
    private var scanner: BluetoothLeScanner? = null
    private var scanned: Set<String> = emptySet()
    private var lastStartAttempt = -10_000L
    private var problem: MonitorState.Problem? = null
    private var watcher: ConnectionWatcher? = null
    private var lastNotificationKey = ""
    private var shizukuWarningShown = false

    private val callback = object : ScanCallback() {
        override fun onScanResult(callbackType: Int, result: ScanResult) {
            val now = SystemClock.elapsedRealtime()
            val tracker = trackers[result.device.address] ?: return
            logSilence(tracker, result.rssi, now)
            logSample(tracker, result.rssi, now)
            tracker.lastRssi = result.rssi
            tracker.lastRssiAt = now
            tracker.lastRssiUptime = SystemClock.uptimeMillis()
            tracker.engine.onSample(result.rssi, now)
        }

        override fun onScanFailed(errorCode: Int) {
            problem = MonitorState.Problem.SCAN_FAILED
            // Forces a retry (rate limited) from the tick loop
            scanned = emptySet()
            scanner = null
        }
    }

    /** Debug builds only: raw signal as "ms:dBm", in batches, to tune the filter on real noise. */
    private fun logSample(t: Tracker, rssi: Int, now: Long) {
        if (applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE == 0) return
        t.rawLog.append(now).append(':').append(rssi).append(' ')
        if (t.rawLog.length < 800) return
        Log.i("PorteeRaw", t.rawLog.toString())
        t.rawLog.clear()
    }

    /** Diagnostic only: tells a sleeping phone from a device that really stopped advertising. */
    private fun logSilence(t: Tracker, rssi: Int, now: Long) {
        val silence = now - t.lastRssiAt
        if (t.lastRssi == null || silence < SILENCE_LOG_MS) return
        val asleep = silence - (SystemClock.uptimeMillis() - t.lastRssiUptime)
        Log.i("Portee", "silence ${silence / 1000.0} s (CPU asleep ${asleep / 1000.0} s), ${t.lastRssi} -> $rssi dBm")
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
            this, NOTIFICATION_ID, buildNotification("Surveillance", "Démarrage…", paused = false),
            ServiceInfo.FOREGROUND_SERVICE_TYPE_CONNECTED_DEVICE,
        )
        // This replaced whatever was shown: the next tick must write the real state again
        lastNotificationKey = ""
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
        val devices = Settings.devices.value.filter { it.enabled }
        trackers.keys.retainAll(devices.map { it.ble }.toSet())
        val adapter = adapter()
        if (watcher == null && adapter != null) watcher = ConnectionWatcher(this, adapter).also { it.start() }

        val pausedUntil = Settings.pausedUntil.value
        val paused = pausedUntil > System.currentTimeMillis()
        if (!paused && pausedUntil != 0L) Settings.setPausedUntil(0)

        val connected = devices.associate { it.ble to watcher?.isConnected(it.target) }
        val wanted = devices.filter { d ->
            val tracker = trackers.getOrPut(d.ble) { Tracker(newEngine(d, now)) }
            val awaiting = stillAwaiting(d, tracker, connected[d.ble])
            !Settings.onlyWhenConnected.value || connected[d.ble] != false || awaiting
        }

        val mode = when {
            paused -> MonitorState.Mode.PAUSED
            devices.isNotEmpty() && wanted.isEmpty() -> MonitorState.Mode.WAITING_DEVICE
            else -> if (ensureScanning(wanted, adapter, now)) MonitorState.Mode.SCANNING else MonitorState.Mode.ERROR
        }
        if (mode != MonitorState.Mode.SCANNING) stopScan()

        val snapshots = devices.associate { d ->
            val t = trackers.getValue(d.ble)
            t.tracking = d.ble in scanned
            // Without a running scan, silence means nothing: the engine only ticks while scanning
            if (t.tracking) {
                t.engine.config = Settings.engineConfig(d)
                if (stillConnectedWhileFar(d, t, connected[d.ble], now)) {
                    t.engine.rearm(now)
                    t.sawDisconnected = false
                    Settings.updateDevice(d.ble) { it.copy(awaitingReturn = false) }
                    EventLog.add("${d.displayName} : toujours connecté, la déconnexion sera retentée")
                }
                t.engine.tick(now, d.farDbm)?.let { action ->
                    t.sawDisconnected = false
                    Actions.fire(this, d, action, t.engine.level())
                }
            }
            d.ble to snapshot(t, connected[d.ble], now)
        }
        val snapshot = MonitorState.Snapshot(mode, if (mode == MonitorState.Mode.ERROR) problem else null, snapshots)
        MonitorState.publish(snapshot)
        updateNotification(snapshot, devices, pausedUntil)
        checkShizuku()
        return mode
    }

    private fun snapshot(t: Tracker, connected: Boolean?, now: Long): MonitorState.DeviceSnapshot {
        val lost = t.engine.isLost(now)
        val average = t.engine.level()
        val raw = t.lastRssi.takeIf { now - t.lastRssiAt < 1_500 }
        t.points.addLast(MonitorState.Point(now, raw, average.takeIf { t.tracking && !lost }))
        while (t.points.isNotEmpty() && now - t.points.first().time > HISTORY_MS) t.points.removeFirst()
        return MonitorState.DeviceSnapshot(
            tracking = t.tracking, lastRssi = t.lastRssi, averageRssi = average, lost = lost,
            state = t.engine.state, connected = connected, points = t.points.toList(),
        )
    }

    /** Stops waiting once the device is back for good (reconnected by us or by hand). */
    private fun stillAwaiting(d: Device, t: Tracker, connected: Boolean?): Boolean {
        if (!d.awaitingReturn) return false
        if (connected == false) t.sawDisconnected = true
        if (connected == true && t.sawDisconnected && t.engine.state != ProximityEngine.State.FAR) {
            t.sawDisconnected = false
            Settings.updateDevice(d.ble) { it.copy(awaitingReturn = false) }
            return false
        }
        return true
    }

    /*
     * FAR fires once, but the disconnection may have failed (Shizuku stopped), or the headset may
     * have reconnected by itself, or the service may have restarted with "awaiting return" left
     * from an earlier run. A device that we are supposed to disconnect and that is seen connected
     * for a while in FAR goes back to NEAR, so that FAR fires again (rate limited by the cooldown).
     */
    private fun stillConnectedWhileFar(d: Device, t: Tracker, connected: Boolean?, now: Long): Boolean {
        if (t.engine.state != ProximityEngine.State.FAR || connected != true) return false
        if (now - t.engine.stateSince < STILL_CONNECTED_MS) return false
        return when (Settings.method.value) {
            Settings.METHOD_SHIZUKU, Settings.METHOD_ROOT -> d.disconnectWhenFar
            Settings.METHOD_MACRODROID -> true
            else -> false
        }
    }

    /** Stays FAR for a device that left because of us, so that its return can be detected. */
    private fun newEngine(d: Device, now: Long) = ProximityEngine(
        startedAt = now,
        config = Settings.engineConfig(d),
        initialState = if (d.awaitingReturn) ProximityEngine.State.FAR else ProximityEngine.State.UNKNOWN,
    )

    /** Returns true when a scan covering at least one of [devices] is running. */
    private fun ensureScanning(devices: List<Device>, adapter: BluetoothAdapter?, now: Long): Boolean {
        if (devices.isEmpty()) {
            problem = MonitorState.Problem.NO_DEVICE
            return false
        }
        if (adapter == null || !adapter.isEnabled) {
            problem = MonitorState.Problem.BLUETOOTH_OFF
            return false
        }
        val addresses = devices.map { it.ble }.toSet()
        if (scanner != null && scanned == addresses) return true
        // Android allows only 5 scan starts per 30 s: never restart faster than every 5 s. Until
        // then the current scan, if any, goes on for the devices it already covers.
        if (now - lastStartAttempt < 5_000) return scanner != null
        lastStartAttempt = now

        val alreadyScanned = if (scanner != null) scanned else emptySet()
        stopScan()
        // Fresh measurements for the devices that were not being scanned
        devices.filter { it.ble !in alreadyScanned }.forEach { d ->
            trackers[d.ble]?.let {
                it.engine = newEngine(d, now)
                it.lastRssi = null
            }
        }
        val filters = addresses.map { ScanFilter.Builder().setDeviceAddress(it).build() }
        val settings = ScanSettings.Builder()
            .setScanMode(ScanSettings.SCAN_MODE_LOW_LATENCY)
            .setCallbackType(ScanSettings.CALLBACK_TYPE_ALL_MATCHES)
            .build()
        return try {
            val s = adapter.bluetoothLeScanner ?: run {
                problem = MonitorState.Problem.SCAN_FAILED
                return false
            }
            s.startScan(filters, settings, callback)
            scanner = s
            scanned = addresses
            problem = null
            true
        } catch (_: SecurityException) {
            problem = MonitorState.Problem.NO_PERMISSION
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
        scanned = emptySet()
    }

    private fun createChannels() {
        val nm = getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(NotificationChannel(CHANNEL_ID, "Surveillance", NotificationManager.IMPORTANCE_LOW))
        nm.createNotificationChannel(NotificationChannel(ALERT_CHANNEL_ID, "Alertes", NotificationManager.IMPORTANCE_DEFAULT))
    }

    private fun servicePending(action: String, code: Int) = PendingIntent.getService(
        this, code, Intent(this, BleScanService::class.java).setAction(action),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )

    private fun openAppPending() = PendingIntent.getActivity(
        this, 0, Intent(this, AppActivity::class.java),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )

    private fun buildNotification(title: String, text: String, paused: Boolean): Notification =
        NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_app)
            .setContentTitle(title)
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

    private fun updateNotification(s: MonitorState.Snapshot, devices: List<Device>, pausedUntil: Long) {
        val unit = RangeUnit.entries.firstOrNull { it.name == Settings.unit.value } ?: RangeUnit.METERS
        fun level(d: Device): String {
            val snap = s.of(d)
            return when {
                !snap.tracking -> "déconnecté"
                else -> snap.level?.let { d.formatLevel(it, unit, Settings.exponentX10.value) } ?: "aucun signal"
            }
        }
        val (title, text) = when (s.mode) {
            MonitorState.Mode.PAUSED ->
                "Surveillance en pause" to "Reprise à ${DateFormat.getTimeInstance(DateFormat.SHORT).format(Date(pausedUntil))}"
            MonitorState.Mode.WAITING_DEVICE -> "En attente de connexion" to devices.joinToString { it.displayName }
            MonitorState.Mode.ERROR -> "Surveillance interrompue" to when (s.problem) {
                MonitorState.Problem.NO_DEVICE -> "Aucun appareil à surveiller"
                MonitorState.Problem.BLUETOOTH_OFF -> "Le Bluetooth est désactivé"
                MonitorState.Problem.NO_PERMISSION -> "L'autorisation Bluetooth manque"
                MonitorState.Problem.SCAN_FAILED -> "Android a refusé le scan, nouvel essai dans un instant"
                null -> "Démarrage…"
            }
            else -> if (devices.size == 1) devices[0].displayName to level(devices[0])
            else "${devices.size} appareils surveillés" to devices.joinToString(" · ") { "${it.displayName} ${level(it)}" }
        }
        val key = "$title|$text|${s.mode}"
        if (key == lastNotificationKey) return
        lastNotificationKey = key
        getSystemService(NotificationManager::class.java)
            .notify(NOTIFICATION_ID, buildNotification(title, text, s.mode == MonitorState.Mode.PAUSED))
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
                .setContentText("La déconnexion automatique ne marchera pas. Touche pour suivre le guide.")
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
        private const val SILENCE_LOG_MS = 5_000L
        /** A disconnection takes a few seconds to show: wait longer before calling it failed. */
        private const val STILL_CONNECTED_MS = 15_000L

        fun start(context: Context) =
            ContextCompat.startForegroundService(context, Intent(context, BleScanService::class.java))

        fun stop(context: Context) = context.stopService(Intent(context, BleScanService::class.java))

        fun pause(context: Context) = send(context, ACTION_PAUSE)

        fun resume(context: Context) = send(context, ACTION_RESUME)

        private fun send(context: Context, action: String) =
            context.startService(Intent(context, BleScanService::class.java).setAction(action))
    }
}
