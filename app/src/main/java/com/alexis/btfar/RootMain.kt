package com.alexis.btfar

import android.os.Looper

/** Entry point run as root: `CLASSPATH=<apk> app_process / com.alexis.btfar.RootMain <connect|disconnect> <MAC>`. */
object RootMain {
    @JvmStatic
    fun main(args: Array<String>) {
        if (args.size < 2) {
            println("arguments manquants")
            return
        }
        // Bluetooth proxies expect a Looper on the calling thread
        if (Looper.myLooper() == null) Looper.prepareMainLooper()
        println(HeadsetOps.call(args[1], args[0]))
        System.exit(0)
    }
}
