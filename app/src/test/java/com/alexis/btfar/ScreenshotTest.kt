package com.alexis.btfar

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.colorResource
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.alexis.btfar.ui.AddDeviceContent
import com.alexis.btfar.ui.AdvancedScreen
import com.alexis.btfar.ui.AnalyseScreen
import com.alexis.btfar.ui.AppActions
import com.alexis.btfar.ui.AppTheme
import com.alexis.btfar.ui.DeviceScreen
import com.alexis.btfar.ui.DevicesScreen
import com.alexis.btfar.ui.DisplayScreen
import com.alexis.btfar.ui.Gauge
import com.alexis.btfar.ui.FoundDevice
import com.alexis.btfar.ui.HistoryScreen
import com.alexis.btfar.ui.SettingsScreen
import com.alexis.btfar.ui.requiredPermissions
import com.github.takahirom.roborazzi.captureRoboImage
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import kotlin.math.roundToInt
import kotlin.math.sin

/** Renders each screen with fake live data, to review the layout without a device. */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "fr-w411dp-h1500dp-night-xhdpi")
class ScreenshotTest {
    @get:Rule val compose = createComposeRule()

    private val headset = Device("C0:00:00:00:00:01", "LE_INZONE H9 II", "00:00:00:00:00:01", "INZONE H9 II")
    private val watch = Device("C0:00:00:00:00:02", "Pixel Watch 3", "00:00:00:00:00:02", "Pixel Watch 3", reconnectWhenNear = false)

    @Before fun fakeState() {
        val ctx = ApplicationProvider.getApplicationContext<android.app.Application>()
        shadowOf(ctx).grantPermissions(*requiredPermissions)
        Settings.init(ctx)
        EventLog.init(ctx)
        Settings.devices.value.forEach { Settings.removeDevice(it.ble) }
        Settings.addDevice(headset)
        Settings.addDevice(watch)
        Settings.setUnit(RangeUnit.METERS)
        Settings.setGaugeShape(GaugeShape.RINGS)
        GaugeShape.entries.forEach { Settings.setGaugeStyle(it, GaugeStyle.default(it)) }
        Settings.setSmoothing(Smoothing.NORMAL)
        Settings.setMethod(Settings.METHOD_SHIZUKU)
        Settings.setEnabled(true)
        publish(-66)
        EventLog.clear()
        EventLog.add("INZONE H9 II : loin (-88 dBm)")
        EventLog.add("Déconnexion de INZONE H9 II (Shizuku) : OK")
        EventLog.add("INZONE H9 II : de retour (-70 dBm)")
        EventLog.add("Reconnexion de INZONE H9 II (Shizuku) : Shizuku indisponible")
    }

    private fun publish(level: Int, mode: MonitorState.Mode = MonitorState.Mode.SCANNING, problem: MonitorState.Problem? = null) {
        val points = (0 until 60).map { i ->
            val avg = (-70 + 12 * sin(i / 9.0)).roundToInt()
            MonitorState.Point(i * 1000L, avg + (i % 5) - 2, avg)
        }
        val live = MonitorState.DeviceSnapshot(
            tracking = mode == MonitorState.Mode.SCANNING, lastRssi = level - 2, averageRssi = level,
            connected = true, points = points,
        )
        MonitorState.publish(MonitorState.Snapshot(mode, problem, mapOf(headset.ble to live, watch.ble to live)))
    }

    /** [fontScale] follows the phone used for the tests. */
    private fun shoot(name: String, dark: Boolean = true, fontScale: Float = 1.15f, content: @Composable () -> Unit) {
        // The status shape turns forever: the clock is driven by hand, or the test would never settle
        compose.mainClock.autoAdvance = false
        compose.setContent {
            CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, fontScale)) {
                AppTheme(dark) { content() }
            }
        }
        compose.mainClock.advanceTimeBy(2_000)
        compose.onRoot().captureRoboImage("build/outputs/roborazzi/$name.png")
    }

    private fun tab(tab: Tab, content: @Composable () -> Unit): @Composable () -> Unit = {
        Column {
            Box(Modifier.weight(1f)) { content() }
            AppNavigationBar(tab) {}
        }
    }

    @Test fun analyse() = shoot("1-analyse", content = tab(Tab.ANALYSE) { AnalyseScreen(AppActions()) })

    @Test fun analyseFarLight() {
        publish(-91)
        shoot("2-analyse-loin-clair", dark = false, content = tab(Tab.ANALYSE) { AnalyseScreen(AppActions()) })
    }

    @Test fun analyseLine() {
        Settings.setGaugeShape(GaugeShape.LINE)
        shoot("2b-analyse-ligne", content = tab(Tab.ANALYSE) { AnalyseScreen(AppActions()) })
    }

    @Test fun analyseArcs() {
        Settings.setGaugeShape(GaugeShape.ARCS)
        publish(-80)
        shoot("2d-arcs", content = tab(Tab.ANALYSE) { AnalyseScreen(AppActions()) })
    }

    @Test fun analyseDial() {
        Settings.setGaugeShape(GaugeShape.DIAL)
        publish(-80)
        shoot("2e-cadran", content = tab(Tab.ANALYSE) { AnalyseScreen(AppActions()) })
    }

    @Test fun display() = shoot("15-affichage") { DisplayScreen {} }

    @Test fun displayArcsLight() {
        Settings.setGaugeShape(GaugeShape.ARCS)
        shoot("16-affichage-arcs-clair", dark = false) { DisplayScreen {} }
    }

    /** Extreme and mixed styles, to check that nothing overlaps or vanishes. */
    @Test fun gaugeStyles() = shoot("17-styles", fontScale = 1f) {
        val base = GaugeStyle(thickness = 20, gap = 8)
        Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.surfaceBright).padding(12.dp), verticalArrangement = Arrangement.spacedBy(20.dp)) {
            listOf(
                base.copy(texture = GaugeTexture.DASHES, palette = GaugePalette.TRAFFIC, fill = GaugeFill.PROGRESS, marker = GaugeMarker.BAR),
                base.copy(texture = GaugeTexture.DOTS, palette = GaugePalette.SINGLE, marker = GaugeMarker.DOT, sweep = 240, bands = 6, spiral = true),
                base.copy(thickness = 48, gap = 32, rounded = false, markerSize = 72, sweep = 120, bands = 9),
                base.copy(thickness = 2, gap = 0, toScale = true, marker = GaugeMarker.DOT, sweep = 300, fill = GaugeFill.PROGRESS),
            ).forEach { style ->
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                    GaugeShape.entries.forEach { shape ->
                        Box(Modifier.weight(1f)) { Gauge(headset, -80, R.drawable.ic_headphones, shape, style) { Text("≈ 6 m") } }
                    }
                }
            }
        }
    }

    @Test fun analyseVeryClose() {
        publish(-47)
        shoot("2c-analyse-tout-pres", content = tab(Tab.ANALYSE) { AnalyseScreen(AppActions()) })
    }

    @Test fun analyseBluetoothOff() {
        publish(-91, MonitorState.Mode.ERROR, MonitorState.Problem.BLUETOOTH_OFF)
        shoot("3-analyse-bluetooth-coupe", content = tab(Tab.ANALYSE) { AnalyseScreen(AppActions()) })
    }

    @Test fun analyseEmpty() {
        Settings.devices.value.forEach { Settings.removeDevice(it.ble) }
        EventLog.clear()
        shoot("4-analyse-vide", content = tab(Tab.ANALYSE) { AnalyseScreen(AppActions()) })
    }

    @Test fun devicesShizuku() = shoot("5-appareils-shizuku", content = tab(Tab.DEVICES) { DevicesScreen(AppActions()) })

    @Test fun devicesMacroDroid() {
        Settings.setMethod(Settings.METHOD_MACRODROID)
        shoot("6-appareils-macrodroid", content = tab(Tab.DEVICES) { DevicesScreen(AppActions()) })
    }

    @Test fun device() = shoot("7-appareil") { DeviceScreen(headset, {}) }

    @Test fun deviceDbmLight() {
        Settings.setUnit(RangeUnit.DBM)
        shoot("8-appareil-dbm-clair", dark = false) { DeviceScreen(headset, {}) }
    }

    @Test fun deviceReturnUnlikely() {
        Settings.setUnit(RangeUnit.DBM)
        Settings.updateDevice(headset.ble) { it.withLimits(-60, -40) }
        shoot("8b-appareil-retour-improbable") { DeviceScreen(Settings.devices.value.first { it.ble == headset.ble }, {}) }
    }

    @Test fun deviceReturnSuggestion() {
        Settings.setUnit(RangeUnit.DBM)
        Settings.updateDevice(headset.ble) { it.withLimits(-60, -40).copy(bestDbm = -48) }
        shoot("8c-appareil-retour-propose") { DeviceScreen(Settings.devices.value.first { it.ble == headset.ble }, {}) }
    }

    @Test fun settings() = shoot("9-reglages", content = tab(Tab.SETTINGS) { SettingsScreen(AppActions()) })

    @Test fun settingsLargeFont() = shoot("10-reglages-texte-200", fontScale = 2f, content = tab(Tab.SETTINGS) { SettingsScreen(AppActions()) })

    @Test fun advanced() = shoot("11-reactivite") { AdvancedScreen {} }

    @Test fun advancedWithoutSmoothing() {
        Settings.setSmoothing(Smoothing.OFF)
        shoot("11b-reactivite-sans-lissage") { AdvancedScreen {} }
    }

    @Test fun history() = shoot("12-historique") { HistoryScreen {} }

    @Test fun addDevice() = shoot("13-ajout") {
        Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.surfaceContainer).padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            AddDeviceContent(
                listOf(
                    FoundDevice("C0:00:00:00:00:03", "LE_Enceinte", -61, 0, false),
                    FoundDevice("C0:00:00:00:00:04", "Clavier du voisin", -88, 0, false),
                    FoundDevice("40:00:00:00:00:05", null, -70, 0, true),
                ),
                listOf("00:00:00:00:00:03" to "Enceinte"),
            ) {}
        }
    }

    @Test fun icon() = shoot("14-icone") {
        Row(Modifier.background(MaterialTheme.colorScheme.surface).padding(24.dp), horizontalArrangement = Arrangement.spacedBy(24.dp), verticalAlignment = Alignment.CenterVertically) {
            // Launchers show the inner 72 of the 108 units
            Box(Modifier.size(96.dp).clip(CircleShape).background(colorResource(R.color.ic_launcher_background)), contentAlignment = Alignment.Center) {
                Image(painterResource(R.drawable.ic_launcher_foreground), null, Modifier.requiredSize(144.dp))
            }
            Box(Modifier.size(96.dp).clip(CircleShape).background(MaterialTheme.colorScheme.primaryContainer), contentAlignment = Alignment.Center) {
                Icon(painterResource(R.drawable.ic_launcher_monochrome), null, Modifier.requiredSize(144.dp), tint = MaterialTheme.colorScheme.onPrimaryContainer)
            }
            Icon(painterResource(R.drawable.ic_stat_app), null, Modifier.size(24.dp), tint = MaterialTheme.colorScheme.onSurface)
        }
    }
}
