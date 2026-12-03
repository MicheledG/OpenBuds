// SPDX-License-Identifier: GPL-3.0-or-later
// Device profiles for soundcore earbuds: what each model sends and which
// controls it offers. Only the Liberty Buds 2 (D1206) is verified on
// hardware; every other profile comes from public reverse engineering,
// mainly OpenSCQ30 (https://github.com/Oppzippy/OpenSCQ30, GPL-3.0-or-later,
// Copyright Oppzippy and contributors). Mirrors DeviceProfile.swift; see
// adr/0007-device-profiles-for-soundcore-models.md and
// docs/protocol/soundcore-models.md.
package io.github.micheledg.openbuds.protocol

/** How sure the project is that a profile matches the earbuds. */
enum class SupportStatus(val id: String) {
    /** Tested on real hardware by the project. */
    Verified("verified"),

    /** From public sources, never tested here. Read-only unless the user enables untested controls for the model. */
    Unverified("unverified"),

    /** A soundcore device that matches no profile. Never written to. */
    Unknown("unknown"),
}

/** Where the state packet (01 01) keeps the fields OpenBuds reads. */
sealed class StateLayout {
    /** Type-length-value list (D1206). */
    data object Tlv : StateLayout()

    /** Fixed per-model layout; only the dual battery block at body offset 2 is read. */
    data class Fixed(val chargingFlags: Boolean) : StateLayout()

    /** Unknown model: accepted only when it parses as a TLV list with both earbud battery entries. */
    data object TlvIfPlausible : StateLayout()
}

/** Raw battery level to percent: (raw + offset) * 100 / max. */
data class BatteryScale(val max: Int, val offset: Int = 0) {
    /** Null for a value out of range (ff while a bud sits in the case). */
    fun percent(raw: Int): Int? {
        val level = raw + offset
        if (max <= 0 || raw > max - offset || level < 0) return null
        return level * 100 / max
    }

    companion object {
        val ZeroToFive = BatteryScale(5)
        val ZeroToTen = BatteryScale(10)

        /** Raw 0-9 meaning 10-100 %. */
        val OneToTen = BatteryScale(10, 1)
    }
}

/** The sound modes body the earbuds push with 06 01 and take with 06 81. */
sealed class SoundModesLayout {
    abstract val length: Int?

    /**
     * [mode, manual level << 4 | adaptive level, transparency, noise cancelling mode, wind noise, model-specific…].
     * [levels] null when the level range is not known; [modeAtByte2] when the model repeats the mode in byte 2.
     */
    data class Nibble(override val length: Int, val levels: IntRange?, val modeAtByte2: Boolean = false) : SoundModesLayout()

    /** [mode, noise cancelling mode, transparency mode, custom level]. */
    data object Classic : SoundModesLayout() {
        override val length: Int = 4
    }

    /** Only byte 0 (the mode) is understood; never written. */
    data object ModeOnly : SoundModesLayout() {
        override val length: Int? = null
    }

    /** The model has no listening modes. */
    data object None : SoundModesLayout() {
        override val length: Int? = null
    }

    companion object {
        val D1206 = Nibble(8, 1..5)
    }
}

data class DeviceProfile(
    /** Model number as printed by the vendor, e.g. "D1206". */
    val modelCode: String,
    /** Product names, the first one shown in the apps. */
    val names: List<String>,
    val support: SupportStatus,
    val stateLayout: StateLayout,
    val battery: BatteryScale,
    /** The 01 03 push carries the case level as a third byte. */
    val batteryPushHasCase: Boolean = false,
    val soundModes: SoundModesLayout,
    private val modes: List<ListeningMode> = ListeningMode.entries,
) {
    /** The listening modes the model offers. */
    val listeningModes: List<ListeningMode> get() = if (soundModes == SoundModesLayout.None) emptyList() else modes
    val displayName: String get() = names.firstOrNull() ?: modelCode
    val hasListeningModes: Boolean get() = listeningModes.isNotEmpty()

    companion object {
        /** The profile verified on hardware. */
        val LibertyBuds2 = DeviceProfile(
            modelCode = "D1206", names = listOf("Liberty Buds 2"), support = SupportStatus.Verified,
            stateLayout = StateLayout.Tlv, battery = BatteryScale.ZeroToTen, batteryPushHasCase = true,
            soundModes = SoundModesLayout.D1206,
        )

        /** A soundcore device that matches no profile; [modelCode] is what the control service UUID says, if anything. */
        fun unknown(modelCode: String? = null) = DeviceProfile(
            modelCode = modelCode ?: "unknown", names = listOf("soundcore earbuds"), support = SupportStatus.Unknown,
            stateLayout = StateLayout.TlvIfPlausible, battery = BatteryScale.ZeroToTen, soundModes = SoundModesLayout.ModeOnly,
        )
    }
}

object DeviceCatalog {
    private val FixedWithFlags = StateLayout.Fixed(chargingFlags = true)

    private fun unverified(
        code: String,
        names: List<String>,
        soundModes: SoundModesLayout,
        layout: StateLayout = FixedWithFlags,
        battery: BatteryScale = BatteryScale.ZeroToFive,
        modes: List<ListeningMode> = ListeningMode.entries,
    ) = DeviceProfile(code, names, SupportStatus.Unverified, layout, battery, false, soundModes, modes)

    private fun nibble(length: Int, levels: IntRange?, modeAtByte2: Boolean = false) =
        SoundModesLayout.Nibble(length, levels, modeAtByte2)

    private val Classic = SoundModesLayout.Classic
    private val None = SoundModesLayout.None
    private val NoFlags = StateLayout.Fixed(chargingFlags = false)

    /** Every earbud model OpenBuds knows. Headphones and speakers are left out. */
    val all: List<DeviceProfile> = listOf(
        DeviceProfile.LibertyBuds2,
        unverified("A3909", listOf("Liberty 2 Pro"), None),
        unverified("A3926", listOf("Life Dot 2S"), Classic),
        unverified("A3930", listOf("Liberty 2 Pro+"), Classic, modes = listOf(ListeningMode.Transparency, ListeningMode.Normal)),
        unverified("A3931", listOf("Life Dot 2 NC"), Classic),
        unverified("A3933", listOf("Life Note 3"), Classic),
        unverified("A3935", listOf("Life A2 NC"), Classic),
        unverified("A3936", listOf("Space A40"), nibble(6, 1..3)),
        unverified("A3939", listOf("Life P3"), Classic),
        unverified("A3944", listOf("Life P2 Mini"), None),
        unverified("A3945", listOf("Life Note 3S"), None),
        unverified("A3947", listOf("Liberty 4 NC"), nibble(7, 1..5)),
        unverified("A3948", listOf("A20i"), None),
        unverified("A3949", listOf("P20i", "P25i", "R50i"), None),
        unverified("A3951", listOf("Liberty Air 2 Pro"), Classic),
        unverified("A3952", listOf("Liberty 3 Pro"), nibble(6, 1..3)),
        unverified("A3953", listOf("Liberty 4"), nibble(6, null)),
        unverified("A3954", listOf("Liberty 4 Pro"), SoundModesLayout.ModeOnly, battery = BatteryScale(100)),
        unverified("A3955", listOf("P40i"), nibble(7, 1..5)),
        unverified("A3957", listOf("Liberty 5"), nibble(7, 1..5), battery = BatteryScale.OneToTen),
        unverified("A3959", listOf("P30i", "R50i NC"), nibble(7, 1..5, modeAtByte2 = true), battery = BatteryScale.ZeroToTen),
        unverified("A3968", listOf("Sport X20"), nibble(6, 1..3)),
        unverified("A3388", listOf("AeroClip"), None, layout = NoFlags, battery = BatteryScale.OneToTen),
        unverified("D1101", listOf("C50i"), None, layout = NoFlags, battery = BatteryScale.OneToTen),
        unverified("D1202", listOf("P31i", "R60i NC"), nibble(8, 1..5), battery = BatteryScale.OneToTen),
    )

    fun profile(modelCode: String): DeviceProfile? = all.firstOrNull { it.modelCode.equals(modelCode, ignoreCase = true) }

    /** The first 27 hex digits of the vendor control service UUID. */
    const val VENDOR_UUID_PREFIX = "0cf12d31fac34553bd80d6832e7"

    /** The model code in the last 20 bits of the vendor control service UUID (…2e7d1206 → "D1206"). */
    fun modelCode(serviceUuid: String): String? {
        val hex = serviceUuid.lowercase().replace("-", "")
        if (hex.length != 32 || !hex.startsWith(VENDOR_UUID_PREFIX)) return null
        return hex.takeLast(5).uppercase()
    }

    /** The profile whose product name the Bluetooth name contains; the longest matching name wins. */
    fun profileForName(name: String): DeviceProfile? {
        val words = normalized(name)
        var best: DeviceProfile? = null
        var bestLength = 0
        for (profile in all) {
            for (candidate in profile.names) {
                val n = normalized(candidate)
                if (n.size > bestLength && containsWords(words, n)) {
                    best = profile
                    bestLength = n.size
                }
            }
        }
        return best
    }

    /** The profile whose model number the serial number starts with, when exactly one does. */
    fun profileForSerial(serial: String): DeviceProfile? {
        val digits = serial.take(4)
        if (digits.length != 4 || !digits.all { it in '0'..'9' }) return null
        return all.filter { it.modelCode.endsWith(digits) }.singleOrNull()
    }

    /** Detection order: control service UUID, Bluetooth name, serial number; else the unknown profile. */
    fun detect(serviceUuid: String? = null, bluetoothName: String? = null, serialNumber: String? = null): DeviceProfile {
        val uuidCode = serviceUuid?.let(::modelCode)
        uuidCode?.let(::profile)?.let { return it }
        bluetoothName?.let(::profileForName)?.let { return it }
        serialNumber?.let(::profileForSerial)?.let { return it }
        return DeviceProfile.unknown(uuidCode)
    }

    /** Whether a Bluetooth name looks like soundcore earbuds worth trying. */
    fun looksLikeSoundcore(name: String): Boolean =
        name.contains("soundcore", ignoreCase = true) || profileForName(name) != null

    private fun normalized(s: String): List<String> =
        s.lowercase().split(Regex("[^\\p{L}\\p{N}+]+")).filter { it.isNotEmpty() }

    private fun containsWords(haystack: List<String>, needle: List<String>): Boolean {
        if (needle.isEmpty() || haystack.size < needle.size) return false
        return (0..haystack.size - needle.size).any { haystack.subList(it, it + needle.size) == needle }
    }
}

@Volatile private var untestedControls: Set<String> = emptySet()

/** Model codes for which the user turned on "Enable untested controls for this model". Empty by default. */
var WritePolicy.untestedControlsEnabled: Set<String>
    get() = untestedControls
    set(value) {
        untestedControls = value
    }

/** Verified models always, unverified models only with untested controls enabled for them, unknown models never. */
fun WritePolicy.profileAllowsWrites(profile: DeviceProfile): Boolean = when (profile.support) {
    SupportStatus.Verified -> true
    SupportStatus.Unverified -> profile.modelCode in untestedControlsEnabled
    SupportStatus.Unknown -> false
}

/** The transport check for a given model; the state request is always allowed. */
fun WritePolicy.allows(packet: Packet, profile: DeviceProfile): Boolean {
    if (packet.command == Command.RequestState && packet.body.isEmpty()) return true
    if (packet.command == Command.SetWearingDetection) return allowsWearing(packet, profile)
    if (packet.command == Command.WearingDetectionQuery) {
        return profile.support == SupportStatus.Verified && packet.body.contentEquals(byteArrayOf(0x08))
    }
    if (allowsSettingsWrite(packet, profile) || allowsMultipointRead(packet, profile)) return true
    if (!profileAllowsWrites(profile) || packet.command != Command.SetSoundModes) return false
    val modes = SoundModes.from(packet.body, profile.soundModes) ?: return false
    if (!modes.isWritable || modes.mode !in profile.listeningModes) return false
    return if (profile.support == SupportStatus.Verified) allows(packet) else true
}

/** Whether the apps may send [target] to this model while it reports [current]. Only mode and level may change. */
fun WritePolicy.allowsChange(current: SoundModes, target: SoundModes, profile: DeviceProfile): Boolean {
    if (!profileAllowsWrites(profile) || !target.isWritable || target == current) return false
    if (target.mode !in profile.listeningModes || !current.differsOnlyInModeOrLevel(target)) return false
    if (profile.support == SupportStatus.Verified) return allowsChange(current, target)
    // The earbuds only apply a level in noise cancelling mode.
    if (target.noiseCancelingLevel != current.noiseCancelingLevel) {
        return current.mode == ListeningMode.NoiseCanceling && target.mode == current.mode
    }
    return true
}

/** Whether the mode controls may be offered for this model. */
fun WritePolicy.canSetMode(modes: SoundModes?, profile: DeviceProfile): Boolean {
    if (modes == null || !profileAllowsWrites(profile) || !modes.isWritable || profile.listeningModes.size < 2) return false
    return if (profile.support == SupportStatus.Verified) modeWritesEnabled else true
}

/** Whether the level control may be offered for this model. */
fun WritePolicy.canSetLevel(modes: SoundModes?, profile: DeviceProfile): Boolean {
    if (modes == null || !profileAllowsWrites(profile) || modes.levelRange == null || modes.mode != ListeningMode.NoiseCanceling) return false
    return if (profile.support == SupportStatus.Verified) levelWritesEnabled else true
}

/** Wearing detection set packet: 01 81 with 01 (on) or 00 (off). See docs/research/probe-plan.md, step 2c. */
fun WritePolicy.wearingDetectionPacket(enabled: Boolean): Packet = wearingDetectionPacket(if (enabled) 1 else 0)

fun WritePolicy.wearingDetectionPacket(byte: Int): Packet =
    Packet(Direction.Outbound, Command.SetWearingDetection, byteArrayOf(byte.toByte()))

/** One byte of 0-2, to a verified model, while the write is enabled. */
fun WritePolicy.allowsWearing(packet: Packet, profile: DeviceProfile): Boolean {
    if (packet.command != Command.SetWearingDetection || packet.body.size != 1 || (packet.body[0].toInt() and 0xFF) > 2) return false
    return profile.support == SupportStatus.Verified && wearingWritesEnabled
}

/** The read request for the setting, for when the state lacks entry 27. */
fun WritePolicy.wearingDetectionQueryPacket(): Packet =
    Packet(Direction.Outbound, Command.WearingDetectionQuery, byteArrayOf(0x08))

/**
 * The capability a "Pause when removed" switch binds to: a verified model, the earbuds reported
 * the setting ([BudsState.wearingDetection]), and the write is enabled.
 */
fun WritePolicy.canSetWearingDetection(state: BudsState?, profile: DeviceProfile): Boolean =
    profile.support == SupportStatus.Verified && wearingWritesEnabled && state?.wearingDetection != null
