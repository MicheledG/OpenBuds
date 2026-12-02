// SPDX-License-Identifier: GPL-3.0-or-later
// Decoded state of a Liberty Buds 2. Field meanings marked "hypothesis" in
// docs/protocol/soundcore-d1206.md are pinned by protocol/test-vectors and
// move as the probe confirms or corrects them.
package io.github.micheledg.openbuds.protocol

class TlvEntry(val type: Int, val value: ByteArray)

object Tlv {
    /** Parses the whole body. Returns null if an entry runs past the end. */
    fun parse(body: ByteArray): List<TlvEntry>? {
        val entries = mutableListOf<TlvEntry>()
        var i = 0
        while (i < body.size) {
            if (i + 2 > body.size) return null
            val type = body[i].toInt() and 0xFF
            val length = body[i + 1].toInt() and 0xFF
            if (i + 2 + length > body.size) return null
            entries += TlvEntry(type, body.copyOfRange(i + 2, i + 2 + length))
            i += 2 + length
        }
        return entries
    }
}

data class Battery(val percent: Int, val isCharging: Boolean)

enum class ListeningMode { NoiseCanceling, Transparency, Normal }

data class BudsState(
    val left: Battery? = null,
    val right: Battery? = null,
    val case: Battery? = null,
    val leftFirmware: String? = null,
    val rightFirmware: String? = null,
    val noiseCancelingLevel: Int? = null,
    val wearingDetection: Boolean? = null,
    /** Not decoded yet: the probe has to show which entry carries it. */
    val listeningMode: ListeningMode? = null,
    val entryCount: Int = 0,
) {
    companion object {
        private const val LEFT_BATTERY = 3
        private const val RIGHT_BATTERY = 4
        private const val LEFT_FIRMWARE = 5
        private const val RIGHT_FIRMWARE = 6
        const val SERIAL_NUMBER = 7
        private const val CASE_BATTERY = 8
        private const val NOISE_CANCELING_LEVEL = 37
        private const val WEARING_DETECTION = 58

        /** Decodes a state packet body (command 01 01). Null if it is not a TLV list. */
        fun fromStateBody(body: ByteArray): BudsState? {
            val entries = Tlv.parse(body) ?: return null
            var state = BudsState(entryCount = entries.size)
            for (e in entries) {
                val v = e.value
                state = when (e.type) {
                    LEFT_BATTERY -> state.copy(left = battery(v))
                    RIGHT_BATTERY -> state.copy(right = battery(v))
                    CASE_BATTERY -> state.copy(case = battery(v))
                    LEFT_FIRMWARE -> state.copy(leftFirmware = ascii(v))
                    RIGHT_FIRMWARE -> state.copy(rightFirmware = ascii(v))
                    NOISE_CANCELING_LEVEL -> state.copy(noiseCancelingLevel = v.firstOrNull()?.toInt()?.takeIf { it in 1..5 })
                    WEARING_DETECTION -> state.copy(wearingDetection = v.firstOrNull()?.let { it.toInt() != 0 })
                    else -> state
                }
            }
            return state
        }

        /** Hypothesis: [charging flag, level 0-10]. */
        private fun battery(v: ByteArray): Battery? {
            if (v.size != 2) return null
            val level = v[1].toInt() and 0xFF
            if (level > 10) return null
            return Battery(level * 10, v[0].toInt() != 0)
        }

        private fun ascii(v: ByteArray): String? =
            if (v.all { it in 0x20..0x7E }) String(v, Charsets.US_ASCII) else null
    }
}

/**
 * Nothing is written to the earbuds until a capture of the vendor app has
 * shown the exact bytes (docs/research/probe-plan.md). Every send goes
 * through this check.
 */
object WritePolicy {
    /** Flip only together with test vectors for the confirmed write commands. */
    const val WRITES_ENABLED = false

    fun allows(packet: Packet): Boolean =
        (packet.command == Command.RequestState && packet.body.isEmpty()) || WRITES_ENABLED
}
