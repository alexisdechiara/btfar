package com.alexis.btfar

import android.content.ComponentName
import android.content.Context
import android.content.pm.PackageManager

/*
 * The names the user can give to the app. The launcher reads them from the manifest, so each one is
 * an alias of [AppActivity], and exactly one is enabled at a time.
 */
enum class AppName(val label: String, private val alias: String) {
    ORBITE("Orbite", ".MainActivity"),
    ELASTIQUE("Élastique", ".NameElastique"),
    PERIMETRE("Périmètre", ".NamePerimetre"),
    HALO("Halo", ".NameHalo");

    fun apply(context: Context) {
        // The new one first: without any enabled entry, the launcher would drop the app
        (listOf(this) + (entries - this)).forEach { name ->
            context.packageManager.setComponentEnabledSetting(
                ComponentName(context.packageName, BuildConfig.APPLICATION_ID + name.alias),
                if (name == this) PackageManager.COMPONENT_ENABLED_STATE_ENABLED else PackageManager.COMPONENT_ENABLED_STATE_DISABLED,
                PackageManager.DONT_KILL_APP,
            )
        }
    }
}
