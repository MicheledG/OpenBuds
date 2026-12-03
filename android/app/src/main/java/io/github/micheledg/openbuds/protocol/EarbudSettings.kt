// SPDX-License-Identifier: GPL-3.0-or-later
// The earbuds' own settings beyond the listening mode, the multipoint device list and find earbuds,
// as the Liberty Buds 2 report and accept them (docs/protocol/soundcore-d1206.md). Field-tested on
// 2026-12-03 (docs/research/probe-plan.md, step 4). Mirrors the macOS SettingsWrite, EarbudSettings
// and Multipoint; both run protocol/test-vectors/settings. See adr/0012-earbud-settings-beyond-listening-mode.md.
// Multipoint packets carry other devices' Bluetooth addresses and names: nothing here logs either.
package io.github.micheledg.openbuds.protocol

enum class BudSide(val id: Int, val title: String) { Left(0, "Left"), Right(1, "Right") }

/** The gesture id of the 04 8c write and the order of state entries 13–20. */
enum class Gesture(val id: Int, private val order: Int, val title: String) {
    Single(2, 0, "Single tap"),
    Double(0, 1, "Double tap"),
    Triple(5, 2, "Triple tap"),
    Long(1, 3, "Press and hold"),
    ;

    fun entryType(side: BudSide): Int = 13 + order * 2 + side.id

    companion object {
        fun fromId(id: Int): Gesture? = entries.firstOrNull { it.id == id }
    }
}

/** Entry 26 bits, written with 41 87 [bit, on]. */
enum class Tone(val bit: Int) { Tap(0), LowBattery(1), Wearing(3) }

/** Entry 27 bits, written with 41 88 [bit, on]; only bits that do not need re-pairing. */
enum class FeatureSwitch(val bit: Int) { Game(1), Wearing(8) }

sealed class SettingsWrite {
    data class FindEarbuds(val left: Boolean, val right: Boolean) : SettingsWrite()
    data class SetTone(val tone: Tone, val on: Boolean) : SettingsWrite()
    data class SetSwitch(val switch: FeatureSwitch, val on: Boolean) : SettingsWrite()
    data class Touch(val side: BudSide, val gesture: Gesture, val bothBuds: Int, val oneBud: Int) : SettingsWrite()

    /** null = never. */
    data class AutoPowerOff(val minutes: Int?) : SettingsWrite()
    data class TouchSensitivity(val value: Int) : SettingsWrite()

    class Disconnect(val address: ByteArray) : SettingsWrite() {
        override fun equals(other: Any?) = other is Disconnect && address.contentEquals(other.address)
        override fun hashCode() = address.contentHashCode()
        override fun toString() = "Disconnect(masked)"
    }

    class Connect(val address: ByteArray) : SettingsWrite() {
        override fun equals(other: Any?) = other is Connect && address.contentEquals(other.address)
        override fun hashCode() = address.contentHashCode()
        override fun toString() = "Connect(masked)"
    }

    fun packet(): Packet {
        fun b(vararg v: Int) = ByteArray(v.size) { v[it].toByte() }
        fun flag(x: Boolean) = if (x) 1 else 0
        val (command, body) = when (this) {
            is FindEarbuds -> FIND to b(flag(left), flag(right), 0)
            is SetTone -> TONE to b(tone.bit, flag(on))
            is SetSwitch -> SWITCH to b(switch.bit, flag(on))
            is Touch -> TOUCH to b(side.id, gesture.id, bothBuds, oneBud)
            is AutoPowerOff -> AUTO_POWER_OFF to (
                AUTO_POWER_OFF_MINUTES.indexOf(minutes ?: -1).takeIf { it >= 0 }?.let { b(1, it) } ?: b(0, 0)
                )
            is TouchSensitivity -> SENSITIVITY to b(value)
            is Disconnect -> Multipoint.DISCONNECT to address
            is Connect -> Multipoint.CONNECT to address
        }
        return Packet(Direction.Outbound, command, body)
    }

    companion object {
        val FIND = Command(0x10, 0x89)
        val TONE = Command(0x41, 0x87)
        val SWITCH = Command(0x41, 0x88)
        val TOUCH = Command(0x04, 0x8C)
        val AUTO_POWER_OFF = Command(0x01, 0x86)
        val SENSITIVITY = Command(0x04, 0x85)

        /** Auto power off minutes, by their index in entry 25 and the 01 86 write. */
        val AUTO_POWER_OFF_MINUTES = listOf(10, 20, 30, 60)

        /** Touch actions in menu order. */
        val TOUCH_ACTIONS: List<Pair<Int, String>> = listOf(
            0x06 to "Play/pause", 0x03 to "Next track", 0x02 to "Previous track",
            0x00 to "Volume up", 0x01 to "Volume down", 0x04 to "Listening mode",
            0x05 to "Voice assistant", 0x0F to "None",
        )

        fun touchActionTitle(id: Int): String = TOUCH_ACTIONS.firstOrNull { it.first == id }?.second ?: "Other"

        /** Commands whose empty answer is only the acknowledgement. */
        val ACKNOWLEDGED: Set<Command> = setOf(FIND, TONE, SWITCH, TOUCH, AUTO_POWER_OFF, SENSITIVITY, Multipoint.DISCONNECT, Multipoint.CONNECT)

        /** Parses a packet back into a catalogue write; null for anything else. The transport refuses the rest. */
        fun from(packet: Packet): SettingsWrite? {
            val b = packet.body.map { it.toInt() and 0xFF }
            fun flag(x: Int): Boolean? = if (x <= 1) x == 1 else null
            val actions = TOUCH_ACTIONS.map { it.first }.toSet()
            return when (packet.command) {
                FIND -> if (b.size == 3 && b[2] == 0) {
                    val l = flag(b[0]); val r = flag(b[1])
                    if (l != null && r != null) FindEarbuds(l, r) else null
                } else null
                TONE -> if (b.size == 2) {
                    val t = Tone.entries.firstOrNull { it.bit == b[0] }; val on = flag(b[1])
                    if (t != null && on != null) SetTone(t, on) else null
                } else null
                SWITCH -> if (b.size == 2) {
                    val s = FeatureSwitch.entries.firstOrNull { it.bit == b[0] }; val on = flag(b[1])
                    if (s != null && on != null) SetSwitch(s, on) else null
                } else null
                TOUCH -> if (b.size == 4) {
                    val side = BudSide.entries.firstOrNull { it.id == b[0] }; val g = Gesture.fromId(b[1])
                    if (side != null && g != null && b[2] in actions && b[3] in actions) Touch(side, g, b[2], b[3]) else null
                } else null
                AUTO_POWER_OFF -> when {
                    b == listOf(0, 0) -> AutoPowerOff(null)
                    b.size == 2 && b[0] == 1 && b[1] < AUTO_POWER_OFF_MINUTES.size -> AutoPowerOff(AUTO_POWER_OFF_MINUTES[b[1]])
                    else -> null
                }
                SENSITIVITY -> if (b.size == 1 && b[0] <= 2) TouchSensitivity(b[0]) else null
                Multipoint.DISCONNECT -> if (b.size == 6) Disconnect(packet.body.copyOf()) else null
                Multipoint.CONNECT -> if (b.size == 6) Connect(packet.body.copyOf()) else null
                else -> null
            }
        }
    }
}

/** One gesture's actions: with both buds in, and with one bud. */
data class TouchAction(val bothBuds: Int, val oneBud: Int)

data class EarbudSettings(
    val tapTone: Boolean? = null,
    val lowBatteryTone: Boolean? = null,
    val wearingTone: Boolean? = null,
    val gameMode: Boolean? = null,
    val multipoint: Boolean? = null,
    val autoPowerOffEnabled: Boolean? = null,
    /** 10, 20, 30 or 60; null with [autoPowerOffEnabled] false means never. */
    val autoPowerOffMinutes: Int? = null,
    val touch: Map<Pair<BudSide, Gesture>, TouchAction> = emptyMap(),
) {
    companion object {
        private fun bit(v: ByteArray, n: Int): Boolean? {
            val i = n / 8
            return if (i < v.size) ((v[i].toInt() and 0xFF) shr (n % 8)) and 1 == 1 else null
        }

        /** Decodes the Liberty Buds 2 entries; null when none of them is present. */
        fun from(entries: List<TlvEntry>): EarbudSettings? {
            var s = EarbudSettings()
            var found = false
            val touch = mutableMapOf<Pair<BudSide, Gesture>, TouchAction>()
            for (e in entries) {
                val v = e.value
                when {
                    e.type == 26 && v.isNotEmpty() -> {
                        s = s.copy(tapTone = bit(v, 0), lowBatteryTone = bit(v, 1), wearingTone = bit(v, 3)); found = true
                    }
                    e.type == 27 && v.isNotEmpty() -> {
                        s = s.copy(gameMode = bit(v, 1), multipoint = bit(v, 3)); found = true
                    }
                    e.type == 25 && v.size >= 2 -> {
                        val on = v[0].toInt() == 1
                        val i = v[1].toInt() and 0xFF
                        s = s.copy(
                            autoPowerOffEnabled = on,
                            autoPowerOffMinutes = if (on) SettingsWrite.AUTO_POWER_OFF_MINUTES.getOrNull(i) else null,
                        )
                        found = true
                    }
                    e.type in 13..20 && v.size >= 2 -> {
                        val index = e.type - 13
                        val gesture = listOf(Gesture.Single, Gesture.Double, Gesture.Triple, Gesture.Long)[index / 2]
                        val side = if (index % 2 == 0) BudSide.Left else BudSide.Right
                        touch[side to gesture] = TouchAction(v[0].toInt() and 0xFF, v[1].toInt() and 0xFF)
                        found = true
                    }
                }
            }
            return if (found) s.copy(touch = touch) else null
        }
    }
}

/** Multipoint ("dual connection") packets of the 0b group. */
object Multipoint {
    val LIST = Command(0x0B, 0x01)
    val ACTIVE_SOURCE = Command(0x0B, 0x02)
    val DISCONNECT = Command(0x0B, 0x81)
    val CONNECT = Command(0x0B, 0x82)

    class Device(val isConnected: Boolean, val address: ByteArray, val name: String)

    /** One 0b 01 answer: count, index (from 1), entries of [40, connected, 6 address bytes, name zero-padded]. */
    class ListPage(val total: Int, val index: Int, val devices: List<Device>) {
        companion object {
            fun parse(body: ByteArray): ListPage? {
                if (body.size < 2) return null
                val devices = mutableListOf<Device>()
                var i = 2
                while (i < body.size) {
                    val length = body[i].toInt() and 0xFF
                    if (length < 8 || i + 8 > body.size) return null
                    val address = body.copyOfRange(i + 2, i + 8)
                    // Clamped: real devices send a last entry a few bytes short.
                    val raw = body.copyOfRange(i + 8, minOf(i + length, body.size))
                    val end = raw.indexOfFirst { it.toInt() == 0 }.let { if (it < 0) raw.size else it }
                    devices += Device(body[i + 1].toInt() != 0, address, String(raw, 0, end, Charsets.UTF_8))
                    i += length
                }
                return ListPage(body[0].toInt() and 0xFF, body[1].toInt() and 0xFF, devices)
            }
        }
    }
}

/**
 * The remembered devices and which one plays. Devices are identified by address, kept in memory
 * only: the list's order changes after a disconnect (field test of 2026-12-03).
 */
class MultipointState private constructor(
    val devices: List<Entry>,
    private val activeAddress: ByteArray?,
    private val pending: List<Multipoint.Device>,
) {
    constructor() : this(emptyList(), null, emptyList())

    class Entry(val address: ByteArray, val name: String, val isConnected: Boolean, val isPlaying: Boolean, val isHost: Boolean) {
        /** A stable key for lists; derived from the address, never shown. */
        val key: Int get() = address.contentHashCode()

        override fun equals(other: Any?) = other is Entry && address.contentEquals(other.address) && name == other.name &&
            isConnected == other.isConnected && isPlaying == other.isPlaying && isHost == other.isHost

        override fun hashCode() = address.contentHashCode()
    }

    /** Whether this phone's own entry can be told apart. Without it no disconnect is offered. */
    val hostKnown: Boolean get() = devices.any { it.isHost }

    /** Applies a 0b 01 page or a 0b 02 body; null when the packet is not one of them. */
    fun applying(packet: Packet, isHost: (ByteArray, String) -> Boolean): MultipointState? = when (packet.command) {
        Multipoint.LIST -> Multipoint.ListPage.parse(packet.body)?.let { page ->
            val collected = (if (page.index <= 1) emptyList() else pending) + page.devices
            if (page.index < page.total) {
                MultipointState(devices, activeAddress, collected)
            } else {
                MultipointState(
                    collected.map {
                        Entry(it.address, it.name, it.isConnected, it.isConnected && it.address.contentEquals(activeAddress), isHost(it.address, it.name))
                    },
                    activeAddress,
                    emptyList(),
                )
            }
        }
        Multipoint.ACTIVE_SOURCE -> if (packet.body.size == 7) {
            val active = if (packet.body[0].toInt() != 0) packet.body.copyOfRange(1, 7) else null
            MultipointState(
                devices.map { Entry(it.address, it.name, it.isConnected, it.isConnected && it.address.contentEquals(active), it.isHost) },
                active,
                pending,
            )
        } else {
            null
        }
        else -> null
    }

    override fun equals(other: Any?) = other is MultipointState && devices == other.devices
    override fun hashCode() = devices.hashCode()
}

/** Compares a host address ("AA:BB:…") with the earbuds' bytes, in both byte orders. */
fun multipointAddressMatches(bytes: ByteArray, host: String): Boolean {
    val parts = host.split(':', '-').mapNotNull { it.toIntOrNull(16)?.toByte() }
    if (parts.size != 6 || bytes.size != 6) return false
    val p = parts.toByteArray()
    return bytes.contentEquals(p) || bytes.contentEquals(p.reversedArray())
}

/**
 * Find earbuds. One 10 89 makes a bud beep one cycle and stop (field test of 2026-12-03), so the app
 * repeats it until the user stops, a bud goes in an ear, or [MAX_DURATION_MS] passes; then it sends the stop.
 */
data class FindTarget(val left: Boolean, val right: Boolean) {
    val write: SettingsWrite get() = SettingsWrite.FindEarbuds(left, right)

    companion object {
        const val REPEAT_INTERVAL_MS = 2_500L
        const val MAX_DURATION_MS = 60_000L
        val STOP = SettingsWrite.FindEarbuds(false, false)
    }
}

/** Field test of 2026-12-03 on the Liberty Buds 2: every catalogue write applied and read back. */
const val SETTINGS_WRITES_ENABLED_BY_DEFAULT = true

val WritePolicy.settingsWritesEnabled: Boolean get() = SETTINGS_WRITES_ENABLED_BY_DEFAULT || fieldTestOverride

/** A write the catalogue can build, to a verified model. */
fun WritePolicy.allowsSettingsWrite(packet: Packet, profile: DeviceProfile): Boolean =
    settingsWritesEnabled && profile.support == SupportStatus.Verified && SettingsWrite.from(packet) != null

/** The multipoint reads (0b 01, 0b 02) with an empty body, for a verified model. */
fun WritePolicy.allowsMultipointRead(packet: Packet, profile: DeviceProfile): Boolean =
    profile.support == SupportStatus.Verified && packet.body.isEmpty() &&
        (packet.command == Multipoint.LIST || packet.command == Multipoint.ACTIVE_SOURCE)
