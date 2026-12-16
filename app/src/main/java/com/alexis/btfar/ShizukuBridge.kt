package com.alexis.btfar

import android.content.ComponentName
import android.content.Context
import android.os.IBinder
import android.content.ServiceConnection
import android.content.pm.PackageManager
import android.os.Handler
import android.os.Looper
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import rikka.shizuku.Shizuku

/** App-side client: binds the shell-privileged [HeadsetControlService] through Shizuku. */
object ShizukuBridge {
    enum class Status { NOT_INSTALLED, NOT_RUNNING, NO_PERMISSION, READY }
    enum class Op { DISCONNECT, CONNECT }

    private const val PERMISSION_REQUEST = 4242
    private const val SHIZUKU_PACKAGE = "moe.shizuku.privileged.api"

    private val main = Handler(Looper.getMainLooper())
    private var control: IHeadsetControl? = null
    private var binding = false
    /** Commands received while binding: several devices can leave or return at the same time. */
    private val pending = mutableListOf<(IHeadsetControl) -> Unit>()

    private val _changes = MutableStateFlow(0)
    /** Increments when Shizuku starts, stops or answers a permission request, to re-read [status]. */
    val changes: StateFlow<Int> = _changes

    init {
        Shizuku.addBinderReceivedListenerSticky { _changes.update { it + 1 } }
        Shizuku.addBinderDeadListener { _changes.update { it + 1 } }
        Shizuku.addRequestPermissionResultListener { _, _ -> _changes.update { it + 1 } }
    }

    private val connection = object : ServiceConnection {
        override fun onServiceConnected(name: ComponentName, service: IBinder) {
            val c = IHeadsetControl.Stub.asInterface(service)
            control = c
            binding = false
            pending.forEach { it(c) }
            pending.clear()
        }

        override fun onServiceDisconnected(name: ComponentName) {
            control = null
            binding = false
        }
    }

    fun status(context: Context): Status {
        val running = try { Shizuku.pingBinder() } catch (_: Throwable) { false }
        if (!running) {
            val installed = try {
                context.packageManager.getPackageInfo(SHIZUKU_PACKAGE, 0); true
            } catch (_: PackageManager.NameNotFoundException) { false }
            return if (installed) Status.NOT_RUNNING else Status.NOT_INSTALLED
        }
        return if (Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED) Status.READY else Status.NO_PERMISSION
    }

    fun requestPermission() {
        try { Shizuku.requestPermission(PERMISSION_REQUEST) } catch (_: Throwable) {}
    }

    /** Runs [op] on the headset [mac]; [onResult] is called on the main thread. */
    fun run(context: Context, op: Op, mac: String, onResult: (String) -> Unit) {
        if (status(context) != Status.READY) {
            onResult("Shizuku indisponible")
            return
        }
        val c = control
        if (c != null && c.asBinder().pingBinder()) {
            exec(c, op, mac, onResult)
            return
        }
        pending += { exec(it, op, mac, onResult) }
        if (!binding) {
            binding = true
            val args = Shizuku.UserServiceArgs(ComponentName(context.packageName, HeadsetControlService::class.java.name))
                .processNameSuffix("headset")
                .daemon(false)
                .version(3)
            try {
                Shizuku.bindUserService(args, connection)
            } catch (e: Throwable) {
                binding = false
                pending.clear()
                onResult("liaison Shizuku impossible : ${e.message}")
            }
        }
    }

    private fun exec(c: IHeadsetControl, op: Op, mac: String, onResult: (String) -> Unit) {
        // Binder call into another process: keep it off the main thread
        Thread {
            val r = try {
                if (op == Op.DISCONNECT) c.disconnect(mac) else c.connect(mac)
            } catch (t: Throwable) {
                "erreur : ${t.message}"
            }
            main.post { onResult(r) }
        }.start()
    }
}
