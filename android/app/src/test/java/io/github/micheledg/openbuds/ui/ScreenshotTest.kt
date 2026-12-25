// SPDX-License-Identifier: GPL-3.0-or-later
// Renders the app screen, settings, connect sheet and both widgets on the JVM,
// light and dark. `./gradlew recordRoborazziDebug` writes the PNGs to
// app/build/outputs/roborazzi; a plain test run checks that they render.
package io.github.micheledg.openbuds.ui

import android.content.Context
import android.widget.FrameLayout
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.glance.appwidget.ExperimentalGlanceRemoteViewsApi
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.compose
import androidx.activity.ComponentActivity
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.github.takahirom.roborazzi.captureRoboImage
import io.github.micheledg.openbuds.service.BudsRepository
import io.github.micheledg.openbuds.service.BudsSnapshot
import io.github.micheledg.openbuds.model.UpdateCheck
import io.github.micheledg.openbuds.settings.CheckResult
import io.github.micheledg.openbuds.settings.Settings
import io.github.micheledg.openbuds.settings.InstallPhase
import io.github.micheledg.openbuds.settings.UpdateState
import io.github.micheledg.openbuds.ui.theme.OpenBudsTheme
import io.github.micheledg.openbuds.widget.MediumBudsWidget
import io.github.micheledg.openbuds.widget.SmallBudsWidget
import kotlinx.coroutines.runBlocking
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], qualifiers = "w412dp-h915dp-xxhdpi")
class ScreenshotTest {
    private fun shoot(name: String, content: @Composable () -> Unit) {
        for (dark in listOf(false, true)) {
            RuntimeEnvironment.setQualifiers(if (dark) "+night" else "+notnight")
            captureRoboImage("build/outputs/roborazzi/${name}_${if (dark) "dark" else "light"}.png") {
                OpenBudsTheme(dark = dark, dynamic = false) {
                    Surface(color = MaterialTheme.colorScheme.surface) { content() }
                }
            }
        }
    }

    /** The same screen at the two large font sizes. */
    private fun shootLarge(name: String, content: @Composable () -> Unit) {
        for (scale in listOf(1.3f, 2f)) {
            RuntimeEnvironment.setFontScale(scale)
            shoot("${name}_font${(scale * 10).toInt()}", content)
        }
    }

    @Test fun homeConnectedLargeText() = shootLarge("app_connected") { HomeScreen(Samples.both, HomeActions()) }

    @Test fun homeDisconnectedLargeText() = shootLarge("app_disconnected") { HomeScreen(Samples.disconnected, HomeActions()) }

    @Test fun quickViewLargeText() = shootLarge("quick_view") {
        QuickViewScreen(withToggles, QuickViewActions(canChangeSettings = true), scrim = ScreenshotScrim)
    }

    @Test fun connectSheetLargeText() = shootLarge("connect_sheet") { ConnectSheetContent(Samples.both, {}, {}, {}) }

    /** A phone on its side: the sheet scrolls, so its buttons can be reached. */
    @Config(qualifiers = "w915dp-h412dp-land-xxhdpi")
    @Test fun connectSheetLandscape() = shoot("connect_sheet_landscape") { ConnectSheetContent(Samples.both, {}, {}, {}) }

    /** Both update buttons fit, one under the other. */
    @Config(qualifiers = "+it-w360dp-h3200dp-xxhdpi")
    @Test fun itSettingsUpdatesLargeText() = shootLarge("it_settings_updates") {
        SettingsScreen(
            Settings(), SystemStatus(presenceSetUp = true), SettingsActions(),
            updates = UpdateState(installed = "0.10.0", latest = installable, result = CheckResult.Available),
        )
    }

    @Config(qualifiers = "w412dp-h2400dp-xxhdpi")
    @Test fun settingsLargeText() = shootLarge("settings") {
        SettingsScreen(Settings(), SystemStatus(presenceSetUp = true), SettingsActions(), updates = UpdateState(installed = "0.13.0"))
    }

    @Test fun homeConnected() = shoot("app_connected") { HomeScreen(Samples.both, HomeActions()) }

    @Test fun homeLeftOnly() = shoot("app_left_only") { HomeScreen(Samples.leftOnlyLow, HomeActions()) }

    @Test fun homeInCase() = shoot("app_in_case") { HomeScreen(Samples.inCaseCharging, HomeActions()) }

    @Test fun homeDisconnected() = shoot("app_disconnected") { HomeScreen(Samples.disconnected, HomeActions()) }

    @Test fun homePermissionNeeded() = shoot("app_permission") { HomeScreen(Samples.disconnected, HomeActions(bluetoothAllowed = false)) }

    @Test fun homeFailed() = shoot("app_failed") { HomeScreen(Samples.failed, HomeActions()) }

    @Test fun homeAudioOnly() = shoot("app_audio_only") { HomeScreen(Samples.audioOnly, HomeActions()) }
    // Tall, so the Devices list below the fold is in the picture.
    @Config(qualifiers = "w412dp-h2400dp-xxhdpi")
    @Test fun homeHandedOff() = shoot("app_handed_off") { HomeScreen(Samples.handedOff, HomeActions(canChangeSettings = true)) }
    @Config(qualifiers = "w360dp-h2400dp-xxhdpi")
    @Test fun homeDevices() = shoot("app_devices") { HomeScreen(Samples.withDevices, HomeActions(canChangeSettings = true)) }
    @Test fun homeAudioOnlyStillThere() = shoot("app_audio_only_still_there") { HomeScreen(Samples.audioOnlyStillThere, HomeActions()) }

    private val installable = UpdateCheck.Latest(
        "0.11.0", "https://example.invalid/OpenBuds-0.11.0.apk", "https://example.invalid",
        "Update now installs inside the app.", checksumUrl = "https://example.invalid/OpenBuds-0.11.0.apk.sha256",
    )

    @Test fun homeUpdateAvailable() = shoot("app_update_available") {
        HomeScreen(Samples.both, HomeActions(), update = installable, updateState = UpdateState(installed = "0.10.0", latest = installable))
    }

    @Test fun homeUpdateDownloading() = shoot("app_update_downloading") {
        HomeScreen(
            Samples.both, HomeActions(), update = installable,
            updateState = UpdateState(installed = "0.10.0", latest = installable, install = InstallPhase.Downloading(42)),
        )
    }

    @Test fun homeUpdateWithoutChecksum() = shoot("app_update_download_only") {
        HomeScreen(
            Samples.both,
            HomeActions(),
            update = UpdateCheck.Latest("0.7.0", "https://example.invalid/OpenBuds-0.7.0.apk", "https://example.invalid", "An older release without a checksum opens the download."),
        )
    }

    // Tall, so the Updates group at the end of the list is in the picture.
    @Config(qualifiers = "w412dp-h2400dp-xxhdpi")
    @Test fun settingsUpdates() = shoot("settings_updates") {
        SettingsScreen(
            Settings(), SystemStatus(presenceSetUp = true), SettingsActions(),
            updates = UpdateState(installed = "0.10.0", latest = installable, result = CheckResult.Available, autoInstall = true),
        )
    }

    @Test fun settings() = shoot("settings") {
        SettingsScreen(Settings(), SystemStatus(presenceSetUp = true), SettingsActions(), updates = UpdateState(installed = "0.13.0"))
    }

    @Config(qualifiers = "w412dp-h3000dp-xxhdpi")
    @Test fun settingsOffers() = shoot("settings_offers") {
        SettingsScreen(
            Settings(), SystemStatus(canAddTile = true, canAddWidget = true), SettingsActions(), updates = UpdateState(installed = "0.13.0"),
        )
    }

    // A phone on its side, and a tablet.
    @Config(qualifiers = "w915dp-h412dp-land-xxhdpi")
    @Test fun wideHome() = shoot("wide_app_connected") { HomeScreen(Samples.withDevices, HomeActions(canChangeSettings = true)) }

    @Config(qualifiers = "w915dp-h412dp-land-xxhdpi")
    @Test fun wideHomeDisconnected() = shoot("wide_app_disconnected") { HomeScreen(Samples.disconnected, HomeActions()) }

    @Config(qualifiers = "w915dp-h412dp-land-xxhdpi")
    @Test fun wideSettings() = shoot("wide_settings") {
        SettingsScreen(Settings(), SystemStatus(presenceSetUp = true), SettingsActions(), updates = UpdateState(installed = "0.13.0"))
    }

    @Config(qualifiers = "w1280dp-h800dp-land-xhdpi")
    @Test fun tabletHome() = shoot("tablet_app_connected") { HomeScreen(Samples.withDevices, HomeActions(canChangeSettings = true)) }

    private val withToggles = Samples.both.copy(
        state = Samples.both.state!!.copy(wearingDetection = true, settings = io.github.micheledg.openbuds.protocol.EarbudSettings(gameMode = false)),
    )

    /** The window's dim, which a JVM render cannot show (nor the blur). */
    // The test render has no blur, so it shows the dim a phone without blur shows.
    private val ScreenshotScrim = androidx.compose.ui.graphics.Color.Black.copy(alpha = io.github.micheledg.openbuds.model.QuickViewBackdrop.DIM_WITHOUT_BLUR)

    @Test fun quickView() = shoot("quick_view") {
        QuickViewScreen(withToggles, QuickViewActions(canChangeSettings = true), scrim = ScreenshotScrim)
    }

    @Test fun quickViewLastKnown() = shoot("quick_view_last_known") {
        QuickViewScreen(withToggles.copy(controlsHere = false), QuickViewActions(canChangeSettings = true), scrim = ScreenshotScrim)
    }

    @Test fun quickViewAudioOnly() = shoot("quick_view_audio_only") { QuickViewScreen(Samples.audioOnly, QuickViewActions(), scrim = ScreenshotScrim) }

    @Test fun quickViewDisconnected() = shoot("quick_view_disconnected") { QuickViewScreen(Samples.disconnected, QuickViewActions(), scrim = ScreenshotScrim) }

    @Test fun connectSheet() = shoot("connect_sheet") { ConnectSheetContent(Samples.both, {}, {}, {}) }

    @Test fun smallWidget() = widget("widget_small", SmallBudsWidget(), DpSize(180.dp, 64.dp))

    @Test fun smallWidgetSquare() = widget("widget_small_square", SmallBudsWidget(), DpSize(120.dp, 120.dp))

    @Test fun mediumWidget() = widget("widget_medium", MediumBudsWidget(), DpSize(300.dp, 200.dp))

    @Test fun mediumWidgetDisconnected() = widget("widget_medium_disconnected", MediumBudsWidget(), DpSize(300.dp, 120.dp), BudsSnapshot())

    @OptIn(ExperimentalGlanceRemoteViewsApi::class)
    private fun widget(name: String, widget: GlanceAppWidget, size: DpSize, snapshot: BudsSnapshot = Samples.both) {
        BudsRepository.replaceForPreview(snapshot)
        for (dark in listOf(false, true)) {
            RuntimeEnvironment.setQualifiers(if (dark) "+night" else "+notnight")
            val activity = Robolectric.buildActivity(ComponentActivity::class.java).setup().get()
            val context: Context = activity
            val views = runBlocking { widget.compose(context, size = size) }
            val density = context.resources.displayMetrics.density
            val host = FrameLayout(context)
            activity.setContentView(host)
            val view = views.apply(context, host)
            host.addView(view, FrameLayout.LayoutParams((size.width.value * density).toInt(), (size.height.value * density).toInt()))
            host.measure(
                android.view.View.MeasureSpec.makeMeasureSpec((size.width.value * density).toInt(), android.view.View.MeasureSpec.EXACTLY),
                android.view.View.MeasureSpec.makeMeasureSpec((size.height.value * density).toInt(), android.view.View.MeasureSpec.EXACTLY),
            )
            host.layout(0, 0, host.measuredWidth, host.measuredHeight)
            view.captureRoboImage("build/outputs/roborazzi/${name}_${if (dark) "dark" else "light"}.png")
        }
    }

    // Italian, the longer of the two languages, on a narrow phone and at the large font size.
    @Config(qualifiers = IT)
    @Test fun itHome() = shoot("it_app_connected") { HomeScreen(Samples.both, HomeActions()) }

    @Config(qualifiers = IT)
    @Test fun itHomeLargeText() = shootLarge("it_app_connected") { HomeScreen(Samples.both, HomeActions()) }

    @Config(qualifiers = IT_TALL)
    @Test fun itDevices() = shoot("it_app_devices") { HomeScreen(Samples.withDevices, HomeActions(canChangeSettings = true)) }

    @Config(qualifiers = IT_TALL)
    @Test fun itEarbudSettings() = shoot("it_app_earbud_settings") {
        HomeScreen(withEarbudSettings, HomeActions(canChangeSettings = true))
    }

    @Config(qualifiers = IT)
    @Test fun itAudioOnly() = shoot("it_app_audio_only") { HomeScreen(Samples.audioOnlyStillThere, HomeActions()) }

    @Config(qualifiers = IT_TALL)
    @Test fun itSettings() = shoot("it_settings") {
        SettingsScreen(Settings(), SystemStatus(presenceSetUp = false), SettingsActions(), updates = UpdateState(installed = "0.13.0"))
    }

    @Config(qualifiers = IT_TALL)
    @Test fun itSettingsLargeText() = shootLarge("it_settings") {
        SettingsScreen(Settings(), SystemStatus(presenceSetUp = false), SettingsActions(), updates = UpdateState(installed = "0.13.0"))
    }

    @Config(qualifiers = IT)
    @Test fun itQuickView() = shoot("it_quick_view") {
        QuickViewScreen(withToggles, QuickViewActions(canChangeSettings = true), scrim = ScreenshotScrim)
    }

    @Config(qualifiers = IT)
    @Test fun itQuickViewLargeText() = shootLarge("it_quick_view") {
        QuickViewScreen(withToggles, QuickViewActions(canChangeSettings = true), scrim = ScreenshotScrim)
    }

    @Config(qualifiers = IT)
    @Test fun itConnectSheet() = shoot("it_connect_sheet") { ConnectSheetContent(Samples.both, {}, {}, {}) }

    @Config(qualifiers = IT)
    @Test fun itConnectSheetLargeText() = shootLarge("it_connect_sheet") { ConnectSheetContent(Samples.both, {}, {}, {}) }

    @Config(qualifiers = IT)
    @Test fun itSmallWidget() = widget("it_widget_small", SmallBudsWidget(), DpSize(180.dp, 64.dp))

    @Config(qualifiers = IT)
    @Test fun itMediumWidget() = widget("it_widget_medium", MediumBudsWidget(), DpSize(250.dp, 200.dp))

    @Config(qualifiers = IT)
    @Test fun itMediumWidgetDisconnected() = widget("it_widget_medium_disconnected", MediumBudsWidget(), DpSize(250.dp, 120.dp), BudsSnapshot())

    private val withEarbudSettings get() = Samples.withDevices.copy(
        state = Samples.both.state!!.copy(
            wearingDetection = true,
            settings = io.github.micheledg.openbuds.protocol.EarbudSettings(
                tapTone = true, lowBatteryTone = true, wearingTone = false, gameMode = false,
                autoPowerOffEnabled = true, autoPowerOffMinutes = 30, touchSensitivity = 1, equalizerPosition = 1,
                touch = mapOf(
                    (io.github.micheledg.openbuds.protocol.BudSide.Left to io.github.micheledg.openbuds.protocol.Gesture.Double) to
                        io.github.micheledg.openbuds.protocol.TouchAction(0x04, 0x04),
                    (io.github.micheledg.openbuds.protocol.BudSide.Right to io.github.micheledg.openbuds.protocol.Gesture.Long) to
                        io.github.micheledg.openbuds.protocol.TouchAction(0x03, 0x03),
                ),
            ),
        ),
    )

    private companion object {
        const val IT = "it-rIT-w360dp-h800dp-xxhdpi"
        const val IT_TALL = "it-rIT-w360dp-h2600dp-xxhdpi"
    }
}
