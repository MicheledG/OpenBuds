// SPDX-License-Identifier: GPL-3.0-or-later
// The writes nobody has tried on the Liberty Buds 2 yet, each with the write
// that puts the earbuds back (docs/research/probe-plan.md, step 8). Commands
// from the vendor app's code as read by PairFree; see
// docs/protocol/soundcore-d1206.md. Only the probe's `session` sends them,
// under --allow-write. The apps offer none of this until the session's
// results are in the protocol notes.

/// What the earbuds report before a trial: the state and the last sound modes
/// body they pushed themselves. The body rebuilt from the state has made-up
/// bytes where wind noise and adaptive noise cancelling are.
public struct FieldReading: Equatable, Sendable {
    public var entries: [TLVEntry]
    public var pushedModes: SoundModes?

    public init(entries: [TLVEntry], pushedModes: SoundModes?) {
        self.entries = entries
        self.pushedModes = pushedModes
    }

    public func entry(_ type: UInt8) -> [UInt8]? { entries.first { $0.type == type }?.value }
}

public enum FieldTrial: String, CaseIterable, Sendable {
    // In the order a session runs them: the long press changes the mode, which
    // the first two need to be noise cancelling.
    case windNoise = "wind"
    case adaptive
    case volumeLimit = "volume-limit"
    case customEqualizer = "equalizer"
    case longPressModes = "long-press"

    public static let longPressCommand = Command(0x06, 0x82)
    public static let volumeLimitCommand = Command(0x20, 0x82)
    /// The limits the vendor app offers, in dB.
    public static let volumeLimits = Array(stride(from: UInt8(75), through: 100, by: 5))
    static let trialGains: [Float] = [3, 2, 0, 0, 0, 0, 1.5, 2]

    /// Offsets in the 06 01 / 06 81 body.
    static let adaptiveByte = 3
    static let windByte = 4

    public struct Plan: Equatable, Sendable {
        public let write: Packet
        /// Puts back what the earbuds reported before.
        public let restore: Packet
        public let change: String
    }

    public enum Refusal: Error, Equatable, Sendable, CustomStringConvertible {
        case notReported(String)
        case unexpected(String)
        case needsNoiseCanceling

        public var description: String {
            switch self {
            case .notReported(let what): return "\(what) not reported"
            case .unexpected(let what): return "\(what) has a value this trial does not know"
            case .needsNoiseCanceling: return "the earbuds are not in noise cancelling"
            }
        }
    }

    public var title: String {
        switch self {
        case .longPressModes: return "Modes the long press steps through"
        case .windNoise: return "Wind noise reduction"
        case .adaptive: return "Adaptive noise cancelling"
        case .volumeLimit: return "Volume limit"
        case .customEqualizer: return "Custom equalizer curve"
        }
    }

    /// What the person wearing the earbuds is asked while the write is in force.
    public var question: String {
        switch self {
        case .longPressModes: return "Long-press a bud four times. Which modes does it step through?"
        case .windNoise: return "Blow gently across a bud. Is the wind quieter than usual, or no difference?"
        case .adaptive: return "Does the noise cancelling sound different? Move near a noise if you can."
        case .volumeLimit: return "Raise the volume to the maximum for a moment. Does it stop lower than usual?"
        case .customEqualizer: return "Is there a little more bass and treble?"
        }
    }

    /// Whether the reading must hold a body the earbuds pushed.
    public var needsPushedModes: Bool { self == .windNoise || self == .adaptive }

    /// The write and its undo, built only from what the earbuds reported.
    public func plan(_ now: FieldReading) -> Result<Plan, Refusal> {
        switch self {
        case .longPressModes:
            guard let v = now.entry(46)?.first else { return .failure(.notReported("entry 46")) }
            // Both buds in: the low nibble. The other nibble stays as it is.
            let both = v & 0x0F, single = v & 0xF0
            let target: UInt8 = both == 0x3 ? 0x7 : 0x3
            guard Self.isLongPress(v), Self.isLongPress(single | target) else { return .failure(.unexpected("entry 46")) }
            return .success(Plan(write: Self.packet(Self.longPressCommand, [single | target]),
                                 restore: Self.packet(Self.longPressCommand, [v]),
                                 change: target == 0x3 ? "with both buds: noise cancelling and transparency only" : "with both buds: all three modes"))
        case .windNoise:
            return modesPlan(now, byte: Self.windByte, name: "wind noise reduction")
        case .adaptive:
            return modesPlan(now, byte: Self.adaptiveByte, name: "adaptive noise cancelling")
        case .volumeLimit:
            guard let v = now.entry(39), v.count >= 2 else { return .failure(.notReported("entry 39")) }
            guard v[0] <= 1, Self.volumeLimits.contains(v[1]) else { return .failure(.unexpected("entry 39")) }
            // The lowest limit is the easiest to hear, and can only make them quieter.
            let target: [UInt8] = v[0] == 0 ? [1, Self.volumeLimits[0]] : [0, v[1]]
            return .success(Plan(write: Self.packet(Self.volumeLimitCommand, target),
                                 restore: Self.packet(Self.volumeLimitCommand, [v[0], v[1]]),
                                 change: target[0] == 1 ? "limit on at \(target[1]) dB" : "limit off"))
        case .customEqualizer:
            let hearID = Equalizer.HearID(entry51: now.entry(51))
            guard let position = Equalizer.position(entry11: now.entry(11)) else { return .failure(.notReported("entry 11")) }
            let back: SettingsWrite
            if Equalizer.preset(id: position) != nil {
                back = .equalizer(presetID: position, hearID: hearID)
            } else if position == Equalizer.customPosition, let gains = Equalizer.customGains(entry52: now.entry(52)), Equalizer.isValidCustom(gains: gains) {
                back = .customEqualizer(gains: gains, hearID: hearID)
            } else {
                return .failure(.unexpected("the present equalizer"))
            }
            return .success(Plan(write: SettingsWrite.customEqualizer(gains: Self.trialGains, hearID: hearID).packet,
                                 restore: back.packet, change: "a curve with more bass and treble"))
        }
    }

    private func modesPlan(_ now: FieldReading, byte: Int, name: String) -> Result<Plan, Refusal> {
        guard let modes = now.pushedModes, modes.layout == .d1206 else { return .failure(.notReported("a sound modes push")) }
        guard modes.mode == .noiseCanceling else { return .failure(.needsNoiseCanceling) }
        guard modes.bytes[byte] <= 1, modes.isWritable else { return .failure(.unexpected("byte \(byte) of the sound modes")) }
        var body = modes.bytes
        body[byte] ^= 1
        return .success(Plan(write: Self.packet(.setSoundModes, body), restore: modes.setPacket(),
                             change: "\(name) \(body[byte] == 1 ? "on" : "off")"))
    }

    /// Whether `packet`, one of a plan's two, shows in `now`; nil when the
    /// earbuds do not report the value it sets.
    public func shows(_ packet: Packet, in now: FieldReading) -> Bool? {
        switch self {
        case .longPressModes: return now.entry(46)?.first.map { $0 == packet.body.first }
        case .windNoise, .adaptive: return now.pushedModes.map { $0.bytes == packet.body }
        case .volumeLimit: return now.entry(39).flatMap { $0.count >= 2 ? Array($0.prefix(2)) == packet.body : nil }
        case .customEqualizer:
            guard let position = Equalizer.position(entry11: now.entry(11)), let write = SettingsWrite(packet: packet) else { return nil }
            guard case .customEqualizer(let gains, _) = write else { return write.isApplied(entryValue: now.entry(11) ?? []) }
            return position == Equalizer.customPosition && Equalizer.customGains(entry52: now.entry(52)) == gains
        }
    }

    private static func packet(_ command: Command, _ body: [UInt8]) -> Packet {
        Packet(direction: .outbound, command: command, body: body)
    }

    /// Noise cancelling 1, transparency 2, normal 4: at least two for both
    /// buds; one bud may have any set.
    static func isLongPress(_ v: UInt8) -> Bool {
        v & 0x88 == 0 && (v & 0x0F).nonzeroBitCount >= 2
    }
}

extension WritePolicy {
    /// The two commands only a field session may send: well-formed, to a
    /// verified model, while the field-test switch is on.
    public static func allowsFieldTrial(_ packet: Packet, profile: DeviceProfile) -> Bool {
        guard fieldTestOverride, profile.support == .verified else { return false }
        switch packet.command {
        case FieldTrial.longPressCommand:
            return packet.body.count == 1 && FieldTrial.isLongPress(packet.body[0])
        case FieldTrial.volumeLimitCommand:
            return packet.body.count == 2 && packet.body[0] <= 1 && FieldTrial.volumeLimits.contains(packet.body[1])
        default:
            return false
        }
    }
}
