package com.alexis.btfar

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.alexis.btfar.ui.HeadsetTab
import com.alexis.btfar.ui.HistoryTab
import com.alexis.btfar.ui.LiveTab
import com.alexis.btfar.ui.SettingsTab
import com.github.takahirom.roborazzi.captureRoboImage
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import kotlin.math.roundToInt
import kotlin.math.sin

/** Renders each tab with fake live data, to review the layout without a device. */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w411dp-h1500dp-night-xhdpi")
class ScreenshotTest {
    @get:Rule val compose = createComposeRule()

    @Before fun fakeState() {
        val ctx = ApplicationProvider.getApplicationContext<android.content.Context>()
        Settings.init(ctx)
        EventLog.init(ctx)
        Settings.setDevice("CD:01:21:E2:67:4F", "INZONE H9 II")
        Settings.setAudioDevice("AC:80:0A:12:34:56", "INZONE H9 II")
        Settings.setEnabled(true)
        val points = (0 until 60).map { i ->
            val avg = (-70 + 12 * sin(i / 9.0)).roundToInt()
            MonitorState.Point(i * 1000L, avg + (i % 5) - 2, avg)
        }
        MonitorState.publish(
            MonitorState.Snapshot(
                mode = MonitorState.Mode.SCANNING, lastRssi = -68, averageRssi = -66,
                state = ProximityEngine.State.NEAR, headsetConnected = true, points = points,
            ),
        )
        EventLog.add("FAR envoyé (-88 dBm)")
        EventLog.add("Déconnexion (Shizuku) : OK")
        EventLog.add("NEAR envoyé (-70 dBm)")
    }

    private fun shoot(name: String, content: @Composable () -> Unit) {
        compose.setContent {
            MaterialTheme(colorScheme = darkColorScheme()) {
                Surface { Column(Modifier.padding(16.dp)) { content() } }
            }
        }
        compose.onRoot().captureRoboImage("build/outputs/roborazzi/$name.png")
    }

    @Test fun live() = shoot("1-live") { LiveTab(onToggle = {}) }

    @Test fun headsetShizuku() {
        Settings.setMethod(Settings.METHOD_SHIZUKU)
        shoot("2-headset-shizuku") { HeadsetTab(requestPermissions = {}) }
    }

    @Test fun headsetMacroDroid() {
        Settings.setMethod(Settings.METHOD_MACRODROID)
        shoot("3-headset-macrodroid") { HeadsetTab(requestPermissions = {}) }
    }

    @Test fun history() = shoot("4-history") { HistoryTab() }

    @Test fun settings() = shoot("5-settings") { SettingsTab(requestPermissions = {}) }
}
