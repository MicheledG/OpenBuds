// SPDX-License-Identifier: GPL-3.0-or-later
// Decoded state of soundcore earbuds. The Liberty Buds 2 fields are
// documented, with how sure we are of each, in docs/protocol/soundcore-d1206.md;
// other models in docs/protocol/soundcore-models.md. Both are pinned by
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
 * The sound modes body soundcore earbuds push with 06 01 whenever the
 * listening mode changes and take back with 06 81. The layouts follow
 * OpenSCQ30's sound modes structures (GPL-3.0-or-later, Copyright Oppzippy
 * and contributors); the D1206 layout is confirmed on hardware.
 */
class SoundModes private constructor(private val body: ByteArray, val layout: SoundModesLayout) {
    val bytes: ByteArray get() = body.copyOf()

    /** Byte 0. */
    val mode: ListeningMode get() = ListeningMode.fromByte(body[0].toInt() and 0xFF)!!

    /** The levels this layout can set, null when it cannot set a level. */
    val levelRange: IntRange? get() = (layout as? SoundModesLayout.Nibble)?.levels

    /** The manual noise-cancelling level (high nibble of byte 1 on nibble layouts). Null when out of range. */
    val noiseCancelingLevel: Int? get() = levelRange?.let { range -> ((body[1].toInt() and 0xFF) shr 4).takeIf { it in range } }

    /** A body a set command may carry: a writable layout and, where the layout has levels, a level in range. */
    val isWritable: Boolean get() = when (layout) {
        is SoundModesLayout.Nibble -> layout.levels == null || noiseCancelingLevel != null
        SoundModesLayout.Classic -> true
        else -> false
    }

    private val modeAtByte2: Boolean get() = (layout as? SoundModesLayout.Nibble)?.modeAtByte2 == true

    fun withMode(mode: ListeningMode): SoundModes = SoundModes(
        body.copyOf().also {
            it[0] = mode.byte.toByte()
            if (modeAtByte2) it[2] = mode.byte.toByte()
        },
        layout,
    )

    /** Keeps the low nibble of byte 1 as the earbuds sent it. Unchanged when the layout has no levels. */
    fun withNoiseCancelingLevel(level: Int): SoundModes {
        val range = levelRange ?: return this
        return SoundModes(
            body.copyOf().also { it[1] = ((level.coerceIn(range) shl 4) or (body[1].toInt() and 0x0F)).toByte() },
            layout,
        )
    }

    /** Whether [target] differs only in the mode (byte 0, and byte 2 where repeated) and the level nibble. */
    fun differsOnlyInModeOrLevel(target: SoundModes): Boolean {
        if (target.layout != layout || target.body.size != body.size) return false
        for (i in body.indices) {
            if (body[i] == target.body[i]) continue
            val ok = when (i) {
                0 -> true
                1 -> levelRange != null && (body[1].toInt() and 0x0F) == (target.body[1].toInt() and 0x0F)
                2 -> modeAtByte2 && target.body[2] == target.body[0]
                else -> false
            }
            if (!ok) return false
        }
        return true
    }

    fun setPacket(): Packet = Packet(Direction.Outbound, Command.SetSoundModes, bytes)

    override fun equals(other: Any?): Boolean = other is SoundModes && layout == other.layout && body.contentEquals(other.body)

    override fun hashCode(): Int = body.contentHashCode()

    override fun toString(): String = "SoundModes(${Hex.encode(body)})"

    companion object {
        /** The D1206 body length. */
        const val LENGTH = 8

        /** A D1206 body: 8 bytes whose first byte is a known listening mode. */
        fun from(body: ByteArray): SoundModes? = from(body, SoundModesLayout.D1206)

        /** Accepts a body of the layout's length (any length for mode-only) whose first byte is a known listening mode. */
        fun from(body: ByteArray, layout: SoundModesLayout): SoundModes? {
            if (layout == SoundModesLayout.None || body.isEmpty()) return null
            if (ListeningMode.fromByte(body[0].toInt() and 0xFF) == null) return null
            val length = layout.length
            if (length != null && body.size != length) return null
            return SoundModes(body.copyOf(), layout)
        }

        /**
         * The body seen from firmware 03.61, for when no push has arrived yet:
         * [mode, level << 4, transparency mode, 0, 0, ff, 0, ff]. D1206 only.
         */
        fun template(mode: ListeningMode, noiseCancelingLevel: Int, transparencyMode: Int): SoundModes = SoundModes(
            byteArrayOf(
                mode.byte.toByte(), (noiseCancelingLevel.coerceIn(1, 5) shl 4).toByte(), transparencyMode.toByte(),
                0, 0, 0xFF.toByte(), 0, 0xFF.toByte(),
            ),
            SoundModesLayout.D1206,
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
    /**
     * "Pause when removed" as the earbuds report it: state entry 27 (0x1b) byte 1 on the
     * Liberty Buds 2, 01 on and 00 off, or the answer to 41 08 08 when the state lacks
     * entry 27. Null when not reported, and always null for other models.
     */
    val wearingDetection: Boolean? = null,
    /** What a set command starts from: the last 06 01 push, or a body rebuilt from the state entries. */
    val soundModes: SoundModes? = null,
    val entryCount: Int = 0,
    /** Tones, switches, touch controls and auto power off (entries 13–20, 25–27); verified models only. */
    val settings: EarbudSettings? = null,
) {
    /** Applies a packet the earbuds sent. Returns the new state, or null when nothing shown changes. */
    fun applying(packet: Packet): BudsState? = applying(packet, DeviceProfile.LibertyBuds2)

    /** Applies a packet the earbuds sent, decoded with the model's profile. */
    fun applying(packet: Packet, profile: DeviceProfile): BudsState? = when (packet.command) {
        Command.RequestState -> fromStateBody(packet.body, profile)?.let { next ->
            val pushed = soundModes
            val mode = next.listeningMode
            val level = next.noiseCancelingLevel
            when {
                // The fixed layouts are read for the battery only: keep what the pushes said.
                profile.stateLayout is StateLayout.Fixed ->
                    next.copy(listeningMode = listeningMode, noiseCancelingLevel = noiseCancelingLevel, soundModes = soundModes)
                // Keep the bytes of the last push that are not in the state entries.
                pushed != null && mode != null && level != null ->
                    next.copy(soundModes = pushed.withMode(mode).withNoiseCancelingLevel(level))
                else -> next
            }.let {
                when {
                    profile.support != SupportStatus.Verified -> it.copy(wearingDetection = null, settings = null)
                    // No entry 27: keep what the 41 08 08 answer said.
                    it.wearingDetection == null -> it.copy(wearingDetection = wearingDetection)
                    else -> it
                }
            }
        }
        // [08, flag]: the answer to 41 08 08.
        Command.WearingDetectionQuery -> {
            val body = packet.body
            val flag = if (body.size == 2 && body[0].toInt() == 0x08) flag(body[1].toInt() and 0xFF) else null
            if (profile.support == SupportStatus.Verified && flag != null) copy(wearingDetection = flag) else null
        }
        Command.SoundModesUpdate -> if (profile.hasListeningModes) {
            SoundModes.from(packet.body, profile.soundModes)?.let { modes ->
                copy(soundModes = modes, listeningMode = modes.mode, noiseCancelingLevel = modes.noiseCancelingLevel ?: noiseCancelingLevel)
            }
        } else {
            null
        }
        Command.BatteryUpdate -> {
            // [left, right] and, on the D1206, [case]; ff while a bud sits in the case.
            // The unknown profile's scale is a guess: ignored.
            val body = packet.body
            val sizeOk = if (profile.batteryPushHasCase) body.size == 3 else body.size >= 2
            if (profile.support != SupportStatus.Unknown && sizeOk) {
                fun level(byte: Byte, old: Battery?): Battery? =
                    profile.battery.percent(byte.toInt() and 0xFF)?.let { Battery(it, old?.isCharging ?: false) }
                copy(
                    left = level(body[0], left),
                    right = level(body[1], right),
                    case = if (profile.batteryPushHasCase) level(body[2], case) else case,
                )
            } else {
                null
            }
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
        /** Byte 1 is wearing detection; the other bytes are not decoded. */
        private const val WEARING_DETECTION = 27

        /** Pushes whose layout is not decoded; the app reads the full state when one arrives. */
        val refreshTriggers: Set<Command> = setOf(Command.TwsUpdate, Command.ChargingUpdate)

        /** Decodes a state packet body (command 01 01). Null if it is not a TLV list. */
        fun fromStateBody(body: ByteArray): BudsState? {
            val entries = Tlv.parse(body) ?: return null
            var state = BudsState(entryCount = entries.size, settings = EarbudSettings.from(entries))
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
                    WEARING_DETECTION -> if (v.size >= 2) state.copy(wearingDetection = flag(v[1].toInt() and 0xFF)) else state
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

        /**
         * Decodes a state packet body (01 01) with a model's profile. Fixed-layout models give only the
         * battery; the listening mode comes from the 06 01 push. Null when the body does not match.
         */
        fun fromStateBody(body: ByteArray, profile: DeviceProfile): BudsState? = when (val layout = profile.stateLayout) {
            StateLayout.Tlv -> fromStateBody(body)
            StateLayout.TlvIfPlausible -> {
                val entries = Tlv.parse(body)
                val plausible = entries != null &&
                    entries.any { it.type == LEFT_BATTERY && it.value.size == 2 } &&
                    entries.any { it.type == RIGHT_BATTERY && it.value.size == 2 }
                // The sound modes layout of an unknown model is not known: no template to write from.
                // Nor what its entry 27 means.
                if (plausible) fromStateBody(body)?.copy(soundModes = null, wearingDetection = null) else null
            }
            is StateLayout.Fixed -> {
                // [tws status (2), left level, right level, left charging, right charging].
                if (body.size < (if (layout.chargingFlags) 6 else 4)) {
                    null
                } else {
                    fun battery(level: Int, charging: Int?): Battery? =
                        profile.battery.percent(level)?.let { Battery(it, (charging ?: 0) != 0) }
                    fun u(i: Int) = body[i].toInt() and 0xFF
                    BudsState(
                        left = battery(u(2), if (layout.chargingFlags) u(4) else null),
                        right = battery(u(3), if (layout.chargingFlags) u(5) else null),
                    )
                }
            }
        }

        /**
         * The four digits a serial number starts with, which are the model number on every capture seen
         * ("1206…" on the D1206). Only these digits leave this function, never the serial number. Reads TLV
         * entry 7, or the 16 bytes at offset 16 of the common fixed layouts.
         */
        fun modelDigits(body: ByteArray): String? {
            val serial = Tlv.parse(body)?.firstOrNull { it.type == SERIAL_NUMBER }?.value
                ?: if (body.size >= 32) body.copyOfRange(16, 32) else null
            if (serial == null || serial.size < 4) return null
            val hexChars = serial.all { it in 0x30..0x39 || it in 0x41..0x46 || it in 0x61..0x66 }
            val digits = serial.copyOfRange(0, 4)
            if (!hexChars || !digits.all { it in 0x30..0x39 }) return null
            return String(digits, Charsets.US_ASCII)
        }

        /** 01 → true, 00 → false, anything else unknown. */
        private fun flag(byte: Int): Boolean? = when (byte) {
            0 -> false
            1 -> true
            else -> null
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

    /**
     * The model the service is connected to, set on connect; the tile, widget and app screen ask
     * [canSetMode] and [canSetLevel] for it. See adr/0007-device-profiles-for-soundcore-models.md.
     */
    @Volatile var connectedProfile: DeviceProfile = DeviceProfile.LibertyBuds2

    fun canSetMode(state: BudsState?): Boolean = canSetMode(state?.soundModes, connectedProfile)

    /** The earbuds only apply the level in noise cancelling mode. */
    fun canSetLevel(state: BudsState?): Boolean = canSetLevel(state?.soundModes, connectedProfile)

    /**
     * Wearing detection ("Pause when removed"). Field test of 2026-12-02 on the Liberty Buds 2:
     * 01 81 00 stopped the pause on removal, 01 81 01 restored it, both acknowledged.
     */
    const val WEARING_WRITES_ENABLED_BY_DEFAULT = true

    val wearingWritesEnabled: Boolean get() = WEARING_WRITES_ENABLED_BY_DEFAULT || fieldTestOverride

    /** The capability a "Pause when removed" toggle binds to, for the connected model. */
    fun canSetWearingDetection(state: BudsState?): Boolean = canSetWearingDetection(state, connectedProfile)
}
