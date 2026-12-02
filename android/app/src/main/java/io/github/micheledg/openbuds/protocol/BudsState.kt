// SPDX-License-Identifier: GPL-3.0-or-later
// Decoded state of a Liberty Buds 2. Field meanings are documented, with how
// sure we are of each, in docs/protocol/soundcore-d1206.md and pinned by
// protocol/test-vectors.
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

/** Byte 0 of the sound modes (state entry 36, push 06 01). A long press cycles 0 → 1 → 2 → 0. */
enum class ListeningMode(val byte: Int) {
    NoiseCanceling(0),
    Transparency(1),
    Normal(2),
    ;

    companion object {
        fun fromByte(byte: Int): ListeningMode? = entries.firstOrNull { it.byte == byte }
    }
}

/**
 * The sound modes body the Liberty Buds 2 push with 06 01 whenever the
 * listening mode changes. Newer soundcore models write the same layout back
 * with 06 81 (OpenSCQ30's D1202 and D1402 sound modes, GPL-3.0-or-later,
 * Copyright Oppzippy and contributors); for the D1206 that write is a
 * hypothesis until a field test confirms it.
 */
class SoundModes private constructor(private val body: ByteArray) {
    val bytes: ByteArray get() = body.copyOf()

    /** Byte 0. */
    val mode: ListeningMode get() = ListeningMode.fromByte(body[0].toInt() and 0xFF)!!

    /** High nibble of byte 1, 1-5. Null when out of range. */
    val noiseCancelingLevel: Int? get() = ((body[1].toInt() and 0xFF) shr 4).takeIf { it in 1..5 }

    /** A body a set command may carry: known mode and a level of 1-5. */
    val isWritable: Boolean get() = noiseCancelingLevel != null

    fun withMode(mode: ListeningMode): SoundModes =
        SoundModes(body.copyOf().also { it[0] = mode.byte.toByte() })

    /** Keeps the low nibble of byte 1 as the earbuds sent it. */
    fun withNoiseCancelingLevel(level: Int): SoundModes = SoundModes(
        body.copyOf().also { it[1] = ((level.coerceIn(1, 5) shl 4) or (body[1].toInt() and 0x0F)).toByte() },
    )

    fun setPacket(): Packet = Packet(Direction.Outbound, Command.SetSoundModes, bytes)

    override fun equals(other: Any?): Boolean = other is SoundModes && body.contentEquals(other.body)

    override fun hashCode(): Int = body.contentHashCode()

    override fun toString(): String = "SoundModes(${Hex.encode(body)})"

    companion object {
        const val LENGTH = 8

        /** Accepts an 8-byte body whose first byte is a known listening mode. */
        fun from(body: ByteArray): SoundModes? =
            if (body.size == LENGTH && ListeningMode.fromByte(body[0].toInt() and 0xFF) != null) SoundModes(body.copyOf()) else null

        /**
         * The body seen from firmware 03.61, for when no push has arrived yet:
         * [mode, level << 4, transparency mode, 0, 0, ff, 0, ff].
         */
        fun template(mode: ListeningMode, noiseCancelingLevel: Int, transparencyMode: Int): SoundModes = SoundModes(
            byteArrayOf(
                mode.byte.toByte(), (noiseCancelingLevel.coerceIn(1, 5) shl 4).toByte(), transparencyMode.toByte(),
                0, 0, 0xFF.toByte(), 0, 0xFF.toByte(),
            ),
        )
    }
}

data class BudsState(
    val left: Battery? = null,
    val right: Battery? = null,
    val case: Battery? = null,
    val leftFirmware: String? = null,
    val rightFirmware: String? = null,
    val listeningMode: ListeningMode? = null,
    val noiseCancelingLevel: Int? = null,
    val wearingDetection: Boolean? = null,
    /** What a set command starts from: the last 06 01 push, or a body rebuilt from the state entries. */
    val soundModes: SoundModes? = null,
    val entryCount: Int = 0,
) {
    /** Applies a packet the earbuds sent. Returns the new state, or null when nothing shown changes. */
    fun applying(packet: Packet): BudsState? = when (packet.command) {
        Command.RequestState -> fromStateBody(packet.body)?.let { next ->
            // Keep the bytes of the last push that are not in the state entries.
            val pushed = soundModes
            val mode = next.listeningMode
            val level = next.noiseCancelingLevel
            if (pushed != null && mode != null && level != null) {
                next.copy(soundModes = pushed.withMode(mode).withNoiseCancelingLevel(level))
            } else {
                next
            }
        }
        Command.SoundModesUpdate -> SoundModes.from(packet.body)?.let { modes ->
            copy(soundModes = modes, listeningMode = modes.mode, noiseCancelingLevel = modes.noiseCancelingLevel ?: noiseCancelingLevel)
        }
        Command.BatteryUpdate -> if (packet.body.size == 3) {
            // [left, right, case], each 0-10 like the state entries; ff while a bud sits in the case.
            fun level(byte: Byte, old: Battery?): Battery? =
                (byte.toInt() and 0xFF).takeIf { it <= 10 }?.let { Battery(it * 10, old?.isCharging ?: false) }
            copy(left = level(packet.body[0], left), right = level(packet.body[1], right), case = level(packet.body[2], case))
        } else {
            null
        }
        else -> null
    }

    companion object {
        private const val LEFT_BATTERY = 3
        private const val RIGHT_BATTERY = 4
        private const val LEFT_FIRMWARE = 5
        private const val RIGHT_FIRMWARE = 6
        const val SERIAL_NUMBER = 7
        private const val CASE_BATTERY = 8
        private const val SOUND_MODE = 36
        private const val NOISE_CANCELING_LEVEL = 37
        private const val TRANSPARENCY_MODE = 38
        private const val WEARING_DETECTION = 58

        /** Pushes whose layout is not decoded; the app reads the full state when one arrives. */
        val refreshTriggers: Set<Command> = setOf(Command.TwsUpdate, Command.ChargingUpdate)

        /** Decodes a state packet body (command 01 01). Null if it is not a TLV list. */
        fun fromStateBody(body: ByteArray): BudsState? {
            val entries = Tlv.parse(body) ?: return null
            var state = BudsState(entryCount = entries.size)
            var transparencyMode = 0
            for (e in entries) {
                val v = e.value
                val first = v.firstOrNull()?.toInt()?.and(0xFF)
                state = when (e.type) {
                    LEFT_BATTERY -> state.copy(left = battery(v))
                    RIGHT_BATTERY -> state.copy(right = battery(v))
                    CASE_BATTERY -> state.copy(case = battery(v))
                    LEFT_FIRMWARE -> state.copy(leftFirmware = ascii(v))
                    RIGHT_FIRMWARE -> state.copy(rightFirmware = ascii(v))
                    SOUND_MODE -> state.copy(listeningMode = first?.let(ListeningMode::fromByte))
                    NOISE_CANCELING_LEVEL -> state.copy(noiseCancelingLevel = first?.takeIf { it in 1..5 })
                    TRANSPARENCY_MODE -> state.also { transparencyMode = first ?: 0 }
                    WEARING_DETECTION -> state.copy(wearingDetection = first?.let { it != 0 })
                    else -> state
                }
            }
            val mode = state.listeningMode
            val level = state.noiseCancelingLevel
            return if (mode != null && level != null) {
                state.copy(soundModes = SoundModes.template(mode, level, transparencyMode))
            } else {
                state
            }
        }

        /** [charging flag (hypothesis), level 0-10 (confirmed: 08 = 80 %)]. */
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
 * Every send goes through this check. The state request is always allowed.
 * The only write is the sound modes command (06 81) with a well-formed body.
 * Each kind of change is enabled by default only after a field test on a
 * real device has proven it (docs/research/probe-plan.md).
 */
object WritePolicy {
    /** Noise-cancelling level in noise cancelling mode: proven by the field test of 2026-12-02. */
    const val LEVEL_WRITES_ENABLED_BY_DEFAULT = true

    /** Listening-mode switches: proven by the field test of 2026-12-02. */
    const val MODE_WRITES_ENABLED_BY_DEFAULT = true

    /** Set only for a field test. Never set by default. */
    @Volatile var fieldTestOverride = false

    val levelWritesEnabled: Boolean get() = LEVEL_WRITES_ENABLED_BY_DEFAULT || fieldTestOverride
    val modeWritesEnabled: Boolean get() = MODE_WRITES_ENABLED_BY_DEFAULT || fieldTestOverride

    /** The transport check: the state request, or a well-formed sound modes body while any write is enabled. */
    fun allows(packet: Packet): Boolean {
        if (packet.command == Command.RequestState && packet.body.isEmpty()) return true
        if (!(levelWritesEnabled || modeWritesEnabled) || packet.command != Command.SetSoundModes) return false
        return SoundModes.from(packet.body)?.isWritable == true
    }

    /** Whether the apps may send [target] while the earbuds report [current]. */
    fun allowsChange(current: SoundModes, target: SoundModes): Boolean {
        if (!target.isWritable || target == current) return false
        if (target.mode != current.mode) return modeWritesEnabled
        val level = target.noiseCancelingLevel
        if (level != null && current.mode == ListeningMode.NoiseCanceling && current.withNoiseCancelingLevel(level) == target) {
            return levelWritesEnabled
        }
        // Any other change within one mode has not been field-tested.
        return fieldTestOverride
    }

    fun canSetMode(state: BudsState?): Boolean = modeWritesEnabled && state?.soundModes != null

    /** The earbuds only apply the level in noise cancelling mode. */
    fun canSetLevel(state: BudsState?): Boolean = levelWritesEnabled && state?.soundModes?.mode == ListeningMode.NoiseCanceling
}
