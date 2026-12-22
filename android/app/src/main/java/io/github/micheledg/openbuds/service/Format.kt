// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.micheledg.openbuds.service

import android.content.Context
import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import io.github.micheledg.openbuds.R
import io.github.micheledg.openbuds.model.BatteryReading
import io.github.micheledg.openbuds.model.ControlView
import io.github.micheledg.openbuds.model.DevicePresence
import io.github.micheledg.openbuds.protocol.Battery
import io.github.micheledg.openbuds.protocol.DeviceProfile
import io.github.micheledg.openbuds.protocol.SupportStatus
import io.github.micheledg.openbuds.protocol.ListeningMode

/** Labels and icons shared by the app, tile, widgets and notifications. */
object Format {
    /**
     * The model's own name, without the brand, so it stays on one line in titles
     * (see adr/0009-android-pixel-style-experience.md); a generic name when the model is not known.
     */
    fun deviceName(context: Context, profile: DeviceProfile?): String =
        if (profile == null || profile.support == SupportStatus.Unknown) {
            context.getString(R.string.device_name)
        } else {
            profile.displayName
        }

    fun battery(b: Battery?): String = b?.let { "${it.percent}%" } ?: "–"

    fun reading(context: Context, r: BatteryReading): String = when {
        r.percent != null -> "${r.percent}%"
        r.inCase -> context.getString(R.string.in_case)
        else -> "–"
    }

    /** Spoken form: "Left earbud, 80 percent, charging". */
    fun readingDescription(context: Context, @StringRes part: Int, r: BatteryReading): String {
        val name = context.getString(part)
        val level = when {
            r.percent != null -> context.getString(R.string.a11y_percent, r.percent)
            r.inCase -> context.getString(R.string.in_case)
            else -> context.getString(R.string.a11y_unknown)
        }
        val charging = if (r.isCharging) ", " + context.getString(R.string.charging) else ""
        return "$name, $level$charging"
    }

    /** The modes to offer: the model's, or all three when it is not known. */
    fun modesOf(profile: DeviceProfile?): List<ListeningMode> =
        profile?.listeningModes?.takeIf { it.isNotEmpty() } ?: ListeningMode.entries

    @StringRes
    fun modeLabel(mode: ListeningMode): Int = when (mode) {
        ListeningMode.NoiseCanceling -> R.string.mode_noise_canceling
        ListeningMode.Transparency -> R.string.mode_transparency
        ListeningMode.Normal -> R.string.mode_off
    }

    /** Fits a third of a phone's width. */
    @StringRes
    fun modeShortLabel(mode: ListeningMode): Int = when (mode) {
        ListeningMode.NoiseCanceling -> R.string.mode_short_noise_canceling
        ListeningMode.Transparency -> R.string.mode_transparency
        ListeningMode.Normal -> R.string.mode_off
    }

    /** At most 6 characters, so the status bar chip shows it whole. */
    @StringRes
    fun modeChip(mode: ListeningMode): Int = when (mode) {
        ListeningMode.NoiseCanceling -> R.string.chip_noise_canceling
        ListeningMode.Transparency -> R.string.chip_transparency
        ListeningMode.Normal -> R.string.chip_off
    }

    @DrawableRes
    fun modeIcon(mode: ListeningMode): Int = when (mode) {
        ListeningMode.NoiseCanceling -> R.drawable.ic_mode_nc
        ListeningMode.Transparency -> R.drawable.ic_mode_transparency
        ListeningMode.Normal -> R.drawable.ic_mode_normal
    }

    /** The state icon, matching the macOS menu bar: disconnected, in case, left, right, both. */
    @DrawableRes
    fun presenceIcon(presence: DevicePresence): Int = when (presence) {
        DevicePresence.Disconnected, DevicePresence.Connecting -> R.drawable.ic_state_disconnected
        // The same earbuds as full control, in outline.
        DevicePresence.AudioOnly -> R.drawable.ic_state_both_outline
        DevicePresence.InCase -> R.drawable.ic_state_case_open
        DevicePresence.LeftOnly -> R.drawable.ic_state_left
        DevicePresence.RightOnly -> R.drawable.ic_state_right
        DevicePresence.Both -> R.drawable.ic_state_both
    }

    @StringRes
    fun presenceLabel(presence: DevicePresence): Int = when (presence) {
        DevicePresence.Disconnected -> R.string.status_disconnected
        DevicePresence.Connecting -> R.string.status_connecting
        DevicePresence.AudioOnly -> R.string.presence_audio_only
        DevicePresence.InCase -> R.string.presence_in_case
        DevicePresence.LeftOnly -> R.string.presence_left
        DevicePresence.RightOnly -> R.string.presence_right
        DevicePresence.Both -> R.string.presence_both
    }

    /** One line for the tile subtitle and the notification: "L 80% · R 70% · Case 60%". */
    fun batteryLine(context: Context, snapshot: BudsSnapshot): String? {
        val state = snapshot.state ?: return null
        val presence = DevicePresence.of(snapshot)
        val l = reading(context, BatteryReading.bud(state.left, presence))
        val r = reading(context, BatteryReading.bud(state.right, presence))
        return context.getString(R.string.battery_summary, l, r, battery(state.case))
    }

    /** "Connected · controls on Pixel 11 Pro", or on another device when its name is unknown. */
    fun audioOnlyTitle(context: Context, snapshot: BudsSnapshot): String =
        snapshot.otherDevice?.let { context.getString(R.string.presence_audio_only_on, it) }
            ?: context.getString(R.string.presence_audio_only)

    /** The line under the device name: where the earbuds are, and where the controls are when not here. */
    fun header(context: Context, snapshot: BudsSnapshot, presence: DevicePresence): String =
        when (ControlView.of(snapshot)) {
            ControlView.Elsewhere -> audioOnlyTitle(context, snapshot)
            ControlView.GivenAway -> context.getString(
                R.string.header_controls_given,
                snapshot.otherDevice ?: context.getString(R.string.audio_only_other_device_lower),
            )
            ControlView.NotHereYet -> context.getString(R.string.header_last_known, context.getString(presenceLabel(presence)))
            ControlView.Here, ControlView.None -> context.getString(presenceLabel(presence))
        }

    fun summary(context: Context, snapshot: BudsSnapshot): String = when (snapshot.status) {
        LinkStatus.Connected -> if (snapshot.handedOff) {
            val where = context.getString(
                R.string.summary_controls_given,
                snapshot.otherDevice ?: context.getString(R.string.audio_only_other_device_lower),
            )
            batteryLine(context, snapshot)?.let { "$where · $it" } ?: where
        } else {
            batteryLine(context, snapshot) ?: context.getString(R.string.status_reading)
        }
        LinkStatus.Connecting -> context.getString(R.string.status_connecting)
        LinkStatus.Disconnected -> context.getString(R.string.status_disconnected)
        LinkStatus.AudioOnly -> {
            val where = snapshot.otherDevice?.let { context.getString(R.string.summary_controls_on, it) }
                ?: context.getString(R.string.summary_controls_elsewhere)
            snapshot.audioBattery?.let { context.getString(R.string.summary_controls_battery, where, it) } ?: where
        }
        LinkStatus.Failed -> snapshot.error ?: context.getString(R.string.error_connect)
    }
}
