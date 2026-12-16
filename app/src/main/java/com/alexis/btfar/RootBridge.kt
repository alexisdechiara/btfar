package com.alexis.btfar

import android.content.Context
import android.os.Handler
import android.os.Looper
import java.util.concurrent.TimeUnit

/** Runs the headset command as root through `su`; works only on a rooted device. */
object RootBridge {
    private val main = Handler(Looper.getMainLooper())

    fun run(context: Context, op: ShizukuBridge.Op, mac: String, onResult: (String) -> Unit) {
        val apk = context.applicationInfo.sourceDir
        val method = if (op == ShizukuBridge.Op.DISCONNECT) "disconnect" else "connect"
        // mac is validated by Settings.normalizeMac, apk is the system-assigned path: safe to inline
        val cmd = "CLASSPATH=$apk app_process /system/bin com.alexis.btfar.RootMain $method $mac"
        Thread {
            val result = try {
                val p = ProcessBuilder("su", "-c", cmd).redirectErrorStream(true).start()
                if (!p.waitFor(15, TimeUnit.SECONDS)) {
                    p.destroyForcibly()
                    "délai dépassé (autorisation root refusée ?)"
                } else {
                    p.inputStream.bufferedReader().readText().trim().lineSequence().lastOrNull().orEmpty()
                        .ifEmpty { "aucune réponse (code ${p.exitValue()})" }
                }
            } catch (e: java.io.IOException) {
                "root indisponible : ${e.message}"
            }
            main.post { onResult(result) }
        }.start()
    }
}
