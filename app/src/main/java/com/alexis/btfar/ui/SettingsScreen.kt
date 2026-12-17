package com.alexis.btfar.ui

import android.annotation.SuppressLint
import android.app.StatusBarManager
import android.content.ComponentName
import android.content.Intent
import android.graphics.drawable.Icon
import android.net.Uri
import android.os.Build
import android.provider.Settings as AndroidSettings
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.alexis.btfar.BuildConfig
import com.alexis.btfar.Distance
import com.alexis.btfar.MonitorTileService
import com.alexis.btfar.R
import com.alexis.btfar.RangeUnit
import com.alexis.btfar.Settings

@SuppressLint("BatteryLife") // monitoring in the background is the very purpose of the app
@Composable
fun SettingsScreen(actions: AppActions) {
    val ctx = LocalContext.current
    rememberResumeTick() // re-reads permissions and battery state when coming back
    val onlyConnected by Settings.onlyWhenConnected.collectAsStateWithLifecycle()
    val onBoot by Settings.startOnBoot.collectAsStateWithLifecycle()
    val exponent by Settings.exponentX10.collectAsStateWithLifecycle()
    val format = rememberLevelFormat()
    val missing = ctx.missingPermissions().isNotEmpty()
    val exempt = ctx.batteryExempt()
    val appName = stringResource(R.string.app_name)

    AppScreen("Réglages") {
        if (missing || !exempt) {
            item { SectionHeader("À autoriser") }
            item {
                ItemGroup(
                    if (!missing) null else { { ActionItem(it, "Bluetooth et notifications", "Pour mesurer, et pour te montrer l'état en continu.", R.drawable.ic_bluetooth, onClick = actions.requestPermissions) } },
                    if (exempt) null else { {
                        ActionItem(it, "Fonctionner sans restriction de batterie", "Sinon Android peut arrêter la surveillance.", R.drawable.ic_battery_saver) {
                            ctx.startActivity(Intent(AndroidSettings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:${ctx.packageName}")))
                        }
                    } },
                )
            }
        }

        item { SectionHeader("Distance") }
        item {
            ItemGroup(
                {
                    InfoItem(it, "Unité", icon = R.drawable.ic_straighten, below = {
                        ConnectedChoice(listOf(RangeUnit.METERS to "Mètres", RangeUnit.DBM to "dBm"), format.unit, onSelect = Settings::setUnit)
                    })
                },
                if (format.unit != RangeUnit.METERS) null else { {
                    InfoItem(it, "Type de lieu", "Les murs affaiblissent le signal.", R.drawable.ic_home_work, below = {
                        ConnectedChoice(Distance.Place.entries.map { p -> p.exponentX10 to p.label }, exponent, onSelect = Settings::setExponentX10)
                    })
                } },
            )
        }
        item { Footnote("Le Bluetooth ne mesure pas une distance, seulement la force du signal. Les mètres sont une estimation : calibre chaque appareil pour l'affiner.") }

        item { SectionHeader("Surveillance") }
        item {
            ItemGroup(
                { SwitchItem(it, "Seulement si l'appareil est connecté", "Économise la batterie. La mesure continue après un départ, pour détecter le retour.", R.drawable.ic_battery_saver, onlyConnected) { v -> Settings.setOnlyWhenConnected(v) } },
                { SwitchItem(it, "Relancer au démarrage du téléphone", "Si la surveillance était active.", R.drawable.ic_restart_alt, onBoot) { v -> Settings.setStartOnBoot(v) } },
                { ActionItem(it, "Réactivité", "Délais et lissage de la mesure.", R.drawable.ic_tune, onClick = actions.openAdvanced) },
            )
        }

        item { SectionHeader("Raccourci") }
        item {
            ItemGroup({
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    ActionItem(it, "Ajouter aux réglages rapides", "Lance ou arrête la surveillance depuis le volet.", R.drawable.ic_dashboard_customize, trailing = R.drawable.ic_add) {
                        ctx.getSystemService(StatusBarManager::class.java).requestAddTileService(
                            ComponentName(ctx, MonitorTileService::class.java),
                            appName,
                            Icon.createWithResource(ctx, R.drawable.ic_stat_portee),
                            ctx.mainExecutor,
                        ) {}
                    }
                } else InfoItem(it, "Réglages rapides", "Ajoute la tuile Portée en modifiant ton volet.", R.drawable.ic_dashboard_customize)
            })
        }
        item { Footnote("Portée ${BuildConfig.VERSION_NAME}") }
    }
}

/** Delays and smoothing shared by all devices. */
@Composable
fun AdvancedScreen(onBack: () -> Unit) {
    val dwell by Settings.farDwellSec.collectAsStateWithLifecycle()
    val cooldown by Settings.cooldownSec.collectAsStateWithLifecycle()
    val window by Settings.windowSize.collectAsStateWithLifecycle()
    val lost by Settings.lostSec.collectAsStateWithLifecycle()
    AppScreen("Réactivité", onBack) {
        item {
            ItemGroup(
                { SliderItem(it, "Délai avant de le considérer parti", dwell, "s", 3..60) { v -> Settings.setFarDwellSec(v) } },
                { SliderItem(it, "Signal affaibli puis muet : parti après", lost, "s", 5..60) { v -> Settings.setLostSec(v) } },
                { SliderItem(it, "Temps minimum entre deux départs", cooldown, "s", 0..300, step = 10) { v -> Settings.setCooldownSec(v) } },
                { SliderItem(it, "Mesures prises en compte dans la moyenne", window, "", 1..15) { v -> Settings.setWindowSize(v) } },
            )
        }
        item { Footnote("Plus ces valeurs sont basses, plus Portée réagit vite, mais plus elle risque de se tromper au passage d'un mur ou d'une personne.") }
        item {
            ItemGroup({ ActionItem(it, "Rétablir les valeurs par défaut", icon = R.drawable.ic_restart_alt, trailing = null) { Settings.resetAdvanced() } })
        }
    }
}
