// SPDX-License-Identifier: GPL-3.0-or-later
// Sample states for previews, screenshot tests and the debug build's demo mode.
// Values are invented; nothing here comes from a real device.
package io.github.micheledg.openbuds.ui

import io.github.micheledg.openbuds.protocol.MultipointState
import android.content.res.Configuration
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.ui.tooling.preview.Preview
import io.github.micheledg.openbuds.protocol.Battery
import io.github.micheledg.openbuds.protocol.BudsState
import io.github.micheledg.openbuds.protocol.DeviceProfile
import io.github.micheledg.openbuds.protocol.ListeningMode
import io.github.micheledg.openbuds.protocol.SoundModes
import io.github.micheledg.openbuds.service.BudsSnapshot
import io.github.micheledg.openbuds.service.LinkStatus
import io.github.micheledg.openbuds.settings.Settings
import io.github.micheledg.openbuds.ui.theme.OpenBudsTheme

object Samples {
    private fun state(left: Battery?, right: Battery?, case: Battery?, mode: ListeningMode, level: Int = 3) = BudsState(
        left = left,
        right = right,
        case = case,
        listeningMode = mode,
        noiseCancelingLevel = level,
        soundModes = SoundModes.template(mode, level, 0),
    )

    private val model = DeviceProfile.LibertyBuds2

    val both = BudsSnapshot(
        LinkStatus.Connected,
        state(Battery(80, false), Battery(70, false), Battery(60, false), ListeningMode.NoiseCanceling),
        profile = model,
        controlsHere = true,
    )
    val leftOnlyLow = BudsSnapshot(
        LinkStatus.Connected,
        state(Battery(20, false), null, Battery(90, false), ListeningMode.Transparency),
        profile = model,
        controlsHere = true,
    )
    val inCaseCharging = BudsSnapshot(
        LinkStatus.Connected,
        state(null, null, Battery(40, true), ListeningMode.Normal),
        profile = model,
        controlsHere = true,
    )
    val disconnected = BudsSnapshot(LinkStatus.Disconnected)
    val failed = BudsSnapshot(LinkStatus.Failed, error = "Could not connect to the earbuds.")
    val audioOnly = BudsSnapshot(
        LinkStatus.AudioOnly,
        audioBattery = 70,
        otherDevice = "MacBook Pro",
    )

    val audioOnlyStillThere = audioOnly.copy(stillElsewhere = true)

    // Fake names and addresses; long on purpose, to catch clipped text.
    private val devices = MultipointState(
        listOf(
            MultipointState.Entry(byteArrayOf(1, 2, 3, 4, 5, 6), "Someone's Very Long Laptop Name Pro Max", isConnected = true, isPlaying = false, isHost = false),
            MultipointState.Entry(byteArrayOf(6, 5, 4, 3, 2, 1), "Pixel", isConnected = true, isPlaying = true, isHost = true),
            MultipointState.Entry(byteArrayOf(9, 9, 9, 9, 9, 9), "Speaker", isConnected = false, isPlaying = false, isHost = false),
        ),
    )

    val handedOff = both.copy(handedOff = true, controlsHere = false, otherDevice = "Someone's Very Long Laptop Name Pro Max", devices = devices)

    /** The controls here, with the Devices list showing Give controls to a long name. */
    val withDevices = both.copy(devices = devices, otherDevice = "Someone's Very Long Laptop Name Pro Max")

    val all = mapOf(
        "both" to both, "left_low" to leftOnlyLow, "in_case_charging" to inCaseCharging, "disconnected" to disconnected,
        "audio_only" to audioOnly, "handed_off" to handedOff, "devices" to withDevices,
    )
}

@Composable
private fun PreviewFrame(content: @Composable () -> Unit) {
    OpenBudsTheme(dynamic = false) { Surface(color = MaterialTheme.colorScheme.surface) { content() } }
}

@Preview(name = "Home, light", heightDp = 900)
@Preview(name = "Home, dark", heightDp = 900, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
fun HomePreview() = PreviewFrame { HomeScreen(Samples.both, HomeActions()) }

@Preview(name = "Home, disconnected", heightDp = 700)
@Composable
fun HomeDisconnectedPreview() = PreviewFrame { HomeScreen(Samples.disconnected, HomeActions()) }

@Preview(name = "Home, could not connect", heightDp = 800)
@Composable
fun HomeFailedPreview() = PreviewFrame { HomeScreen(Samples.failed, HomeActions()) }

@Preview(name = "Settings", heightDp = 1200)
@Composable
fun SettingsPreview() = PreviewFrame { SettingsScreen(Settings(), SystemStatus(presenceSetUp = true), SettingsActions()) }

@Preview(name = "Connect sheet")
@Composable
fun ConnectSheetPreview() = PreviewFrame { ConnectSheetContent(Samples.both, {}, {}, {}) }
