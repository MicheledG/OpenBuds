// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.micheledg.openbuds.protocol

/**
 * Moving the audio to the other connected device, and disconnecting this one. The earbuds have no
 * command that makes a device the active source: the vendor app's code (as read by PairFree),
 * OpenSCQ30 and Gadgetbridge know only 0b 81 to 0b 85. A switch is therefore a sequence of those
 * writes; which one works on the Liberty Buds 2 is what probe plan step 6 finds out. Mirrors
 * AudioSwitch.swift. See adr/0014-switch-audio-and-disconnect-this-device.md.
 */
object AudioSwitch {
    enum class Method(val probeName: String) {
        /** 0b 82 to the other device while it is still connected. */
        Reconnect("reconnect"),

        /** 0b 81 then 0b 82 to the other device. */
        BounceOther("bounce-other"),

        /** 0b 81 to this host; the host then reopens its own link. */
        BounceSelf("bounce-self"),

        /** 0b 81 to this host, which stays off until it reconnects. */
        DropSelf("drop-self"),

        /** The host closes its own link (macOS only; Android has no public API for it). */
        CloseLink("close-link"),
    }

    sealed class Step {
        data class Send(val write: SettingsWrite) : Step()
        data class Wait(val millis: Long) : Step()
        data object CloseHostLink : Step()
        data object ReopenHostLink : Step()
    }

    /** The method the apps use; null until probe plan step 6 proves one. */
    val APP_METHOD: Method? = null

    /** The method tried under the field-test switch before step 6 settles it. */
    val FIELD_TEST_METHOD = Method.BounceOther

    val effectiveMethod: Method? get() = APP_METHOD ?: FIELD_TEST_METHOD.takeIf { WritePolicy.fieldTestOverride }

    const val BOUNCE_GAP_MS = 3_000L
    const val PROBE_OFF_TIME_MS = 10_000L

    fun steps(method: Method, host: ByteArray, other: ByteArray): List<Step> = when (method) {
        Method.Reconnect -> listOf(Step.Send(SettingsWrite.Connect(other)))
        Method.BounceOther -> listOf(Step.Send(SettingsWrite.Disconnect(other)), Step.Wait(BOUNCE_GAP_MS), Step.Send(SettingsWrite.Connect(other)))
        Method.BounceSelf -> listOf(Step.Send(SettingsWrite.Disconnect(host)), Step.Wait(BOUNCE_GAP_MS), Step.ReopenHostLink)
        Method.DropSelf -> listOf(Step.Send(SettingsWrite.Disconnect(host)), Step.Wait(PROBE_OFF_TIME_MS), Step.ReopenHostLink)
        Method.CloseLink -> listOf(Step.CloseHostLink, Step.Wait(PROBE_OFF_TIME_MS), Step.ReopenHostLink)
    }

    /**
     * The device the audio can move to: the one other connected device, while it is not already
     * playing. Null when this host's entry is unknown or not exactly one other device is connected.
     */
    fun target(state: MultipointState): MultipointState.Entry? {
        if (!state.hostKnown) return null
        val others = state.devices.filter { it.isConnected && !it.isHost }
        return others.singleOrNull()?.takeIf { !it.isPlaying }
    }
}
