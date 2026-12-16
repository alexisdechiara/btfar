package com.alexis.btfar

import kotlin.system.exitProcess

/** Runs inside a process started by Shizuku with the shell identity. */
class HeadsetControlService : IHeadsetControl.Stub() {
    override fun destroy() {
        exitProcess(0)
    }

    override fun disconnect(mac: String): String = HeadsetOps.call(mac, "disconnect")

    override fun connect(mac: String): String = HeadsetOps.call(mac, "connect")
}
