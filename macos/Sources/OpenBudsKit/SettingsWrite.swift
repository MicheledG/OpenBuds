// SPDX-License-Identifier: GPL-3.0-or-later
// The writes of the vendor-app parity field test (docs/research/probe-plan.md,
// step 4): find earbuds, multipoint disconnect/connect and reversible
// settings. Commands from the vendor app's code as read by PairFree and from
// OpenSCQ30 pull request 414 (Liberty 5 Pro); see
// docs/protocol/soundcore-d1206.md and docs/research/soundcore-app-parity.md.
// The apps and the probe's `send` build them here; the transport refuses any
// other write. Multipoint on/off, forget and LDAC are deliberately not here:
// they restart the link or need re-pairing. The equalizer presets are
// (Equalizer.swift); the custom curve is behind the field-test switch.

public enum SettingsWrite: Equatable, Sendable {
    /// Entry 26 bits, written with 41 87 <bit> <on>.
    public enum Tone: UInt8, CaseIterable, Sendable {
        case tap = 0, lowBattery = 1, wearing = 3
    }

    /// Entry 27 bits, written with 41 88 <bit> <on>. Only bits whose change
    /// does not restart the link on other models.
    public enum Switch: UInt8, CaseIterable, Sendable {
        case game = 1, wearing = 8
    }

    public enum Side: UInt8, CaseIterable, Sendable { case left = 0, right = 1 }

    /// The gesture id of the 04 8c write and the order of entries 13–20.
    public enum Gesture: CaseIterable, Sendable {
        case single, double, triple, long

        public var id: UInt8 {
            switch self { case .single: 2; case .double: 0; case .triple: 5; case .long: 1 }
        }

        public init?(id: UInt8) {
            guard let g = Gesture.allCases.first(where: { $0.id == id }) else { return nil }
            self = g
        }

        /// State entry holding this gesture for `side`.
        public func entryType(_ side: Side) -> UInt8 {
            let order: UInt8
            switch self { case .single: order = 0; case .double: order = 1; case .triple: order = 2; case .long: order = 3 }
            return 13 + order * 2 + side.rawValue
        }
    }

    /// Touch actions (entries 13–20 and the 04 8c write).
    public static let touchActions: [String: UInt8] = [
        "volume-up": 0x00, "volume-down": 0x01, "previous": 0x02, "next": 0x03,
        "ambient": 0x04, "assistant": 0x05, "play-pause": 0x06, "none": 0x0F,
    ]

    /// Auto power off minutes and their index in entry 25 and the 01 86 write.
    public static let autoPowerOffMinutes: [Int] = [10, 20, 30, 60]

    case findEarbuds(left: Bool, right: Bool)
    case tone(Tone, on: Bool)
    case featureSwitch(Switch, on: Bool)
    case touch(side: Side, gesture: Gesture, bothBuds: UInt8, oneBud: UInt8)
    /// nil = never.
    case autoPowerOff(minutes: Int?)
    /// 0 low, 1 medium, 2 high.
    case touchSensitivity(UInt8)
    case disconnect(address: [UInt8])
    case connect(address: [UInt8])
    /// A preset from `Equalizer.presets`, with the HearID part from entry 51.
    case equalizer(presetID: UInt16, hearID: Equalizer.HearID)
    /// A custom curve: one gain in dB per `Equalizer.customBands` band, in
    /// half-dB steps within `Equalizer.customRange`.
    case customEqualizer(gains: [Float], hearID: Equalizer.HearID)

    public static let findCommand = Command(0x10, 0x89)
    public static let toneCommand = Command(0x41, 0x87)
    public static let switchCommand = Command(0x41, 0x88)
    public static let touchCommand = Command(0x04, 0x8C)
    public static let autoPowerOffCommand = Command(0x01, 0x86)
    public static let sensitivityCommand = Command(0x04, 0x85)

    public var packet: Packet {
        let (command, body): (Command, [UInt8]) = {
            switch self {
            case .findEarbuds(let l, let r): return (Self.findCommand, [l ? 1 : 0, r ? 1 : 0, 0])
            case .tone(let t, let on): return (Self.toneCommand, [t.rawValue, on ? 1 : 0])
            case .featureSwitch(let s, let on): return (Self.switchCommand, [s.rawValue, on ? 1 : 0])
            case .touch(let side, let g, let both, let one): return (Self.touchCommand, [side.rawValue, g.id, both, one])
            case .autoPowerOff(let minutes):
                guard let minutes, let i = Self.autoPowerOffMinutes.firstIndex(of: minutes) else { return (Self.autoPowerOffCommand, [0, 0]) }
                return (Self.autoPowerOffCommand, [1, UInt8(i)])
            case .touchSensitivity(let v): return (Self.sensitivityCommand, [v])
            case .disconnect(let a): return (Multipoint.disconnectCommand, a)
            case .connect(let a): return (Multipoint.connectCommand, a)
            case .equalizer(let id, let hearID):
                // Only ids from the table reach here (the init below and the UI).
                let preset = Equalizer.preset(id: id) ?? Equalizer.presets[0]
                return (Equalizer.command, Equalizer.body(preset, hearID: hearID))
            case .customEqualizer(let gains, let hearID):
                return (Equalizer.command, Equalizer.customBody(gains: gains, hearID: hearID))
            }
        }()
        return Packet(direction: .outbound, command: command, body: body)
    }

    /// Parses a packet back into a catalogue write; nil for anything else.
    /// The transport uses this to refuse every packet the catalogue cannot build.
    public init?(packet: Packet) {
        let b = packet.body
        func flag(_ x: UInt8) -> Bool? { x <= 1 ? x == 1 : nil }
        switch packet.command {
        case Self.findCommand:
            guard b.count == 3, b[2] == 0, let l = flag(b[0]), let r = flag(b[1]) else { return nil }
            self = .findEarbuds(left: l, right: r)
        case Self.toneCommand:
            guard b.count == 2, let t = Tone(rawValue: b[0]), let on = flag(b[1]) else { return nil }
            self = .tone(t, on: on)
        case Self.switchCommand:
            guard b.count == 2, let s = Switch(rawValue: b[0]), let on = flag(b[1]) else { return nil }
            self = .featureSwitch(s, on: on)
        case Self.touchCommand:
            let actions = Set(Self.touchActions.values)
            guard b.count == 4, let side = Side(rawValue: b[0]), let g = Gesture(id: b[1]),
                  actions.contains(b[2]), actions.contains(b[3]) else { return nil }
            self = .touch(side: side, gesture: g, bothBuds: b[2], oneBud: b[3])
        case Self.autoPowerOffCommand:
            guard b.count == 2 else { return nil }
            if b == [0, 0] { self = .autoPowerOff(minutes: nil); return }
            guard b[0] == 1, Int(b[1]) < Self.autoPowerOffMinutes.count else { return nil }
            self = .autoPowerOff(minutes: Self.autoPowerOffMinutes[Int(b[1])])
        case Self.sensitivityCommand:
            guard b.count == 1, b[0] <= 2 else { return nil }
            self = .touchSensitivity(b[0])
        case Multipoint.disconnectCommand:
            guard b.count == 6 else { return nil }
            self = .disconnect(address: b)
        case Multipoint.connectCommand:
            guard b.count == 6 else { return nil }
            self = .connect(address: b)
        case Equalizer.command:
            // Exactly a table preset or a custom curve on the custom bands,
            // HearID switch off: nothing else is sent.
            guard b.count >= 9, b[2] == 0 else { return nil }
            let position = UInt16(b[0]) | UInt16(b[1]) << 8
            let hearID = Equalizer.HearID(state: b[3], time: UInt32(b[4]) | UInt32(b[5]) << 8 | UInt32(b[6]) << 16 | UInt32(b[7]) << 24)
            if position == Equalizer.customPosition {
                guard let filters = Equalizer.filters(countAndFilters: Array(b[8...])), filters.count == Equalizer.customBands.count else { return nil }
                let gains = filters.map(\.gainDb)
                guard Equalizer.isValidCustom(gains: gains), Equalizer.customBody(gains: gains, hearID: hearID) == b else { return nil }
                self = .customEqualizer(gains: gains, hearID: hearID)
                return
            }
            guard let preset = Equalizer.preset(id: position), Equalizer.body(preset, hearID: hearID) == b else { return nil }
            self = .equalizer(presetID: preset.id, hearID: hearID)
        default:
            return nil
        }
    }

    /// The state entry this write should change, if any.
    public var entryType: UInt8? {
        switch self {
        case .tone: return 26
        case .featureSwitch: return 27
        case .touch(let side, let g, _, _): return g.entryType(side)
        case .autoPowerOff: return 25
        case .touchSensitivity: return 58
        case .equalizer, .customEqualizer: return 11
        case .findEarbuds, .disconnect, .connect: return nil
        }
    }

    /// Whether the entry value shows the write applied; nil when this write
    /// has no state entry or the entry is too short to tell.
    public func isApplied(entryValue v: [UInt8]) -> Bool? {
        switch self {
        case .tone(let t, let on):
            guard let byte = v.first else { return nil }
            return (byte >> t.rawValue) & 1 == (on ? 1 : 0)
        case .featureSwitch(let s, let on):
            let i = Int(s.rawValue / 8)
            guard i < v.count else { return nil }
            return (v[i] >> (s.rawValue % 8)) & 1 == (on ? 1 : 0)
        case .touch(_, _, let both, let one):
            guard v.count >= 2 else { return nil }
            return v[0] == both && v[1] == one
        case .autoPowerOff:
            guard v.count >= 2 else { return nil }
            let body = packet.body
            return body[0] == 0 ? v[0] == 0 : Array(v.prefix(2)) == body
        case .touchSensitivity(let x):
            guard let byte = v.first else { return nil }
            return byte == x
        case .equalizer(let id, _):
            return Equalizer.position(entry11: v).map { $0 == id }
        case .customEqualizer:
            return Equalizer.position(entry11: v).map { $0 == Equalizer.customPosition }
        case .findEarbuds, .disconnect, .connect:
            return nil
        }
    }

    /// The packet as text for the log, with a multipoint address masked.
    public func maskedHex(label: String) -> String {
        switch self {
        case .disconnect, .connect:
            let header = Hex.encode(Array(packet.bytes().prefix(9)), separator: " ")
            return "\(header) <\(label) address, masked> <checksum>"
        default:
            return Hex.encode(packet.bytes(), separator: " ")
        }
    }
}

extension WritePolicy {
    /// Field test of 2026-12-03 on the Liberty Buds 2 (probe plan step 4):
    /// the tones, the wearing and game switches, a touch control, auto power
    /// off, touch sensitivity and a multipoint disconnect and reconnect were
    /// each applied and read back; find earbuds beeped on the chosen bud
    /// (one cycle per write). The apps ask for a confirmation before it.
    public static let settingsWritesEnabledByDefault = true

    public static var settingsWritesEnabled: Bool { settingsWritesEnabledByDefault || fieldTestOverride }

    /// The transport check for a settings write: one the catalogue can
    /// build, to a verified model.
    public static func allowsSettingsWrite(_ packet: Packet, profile: DeviceProfile) -> Bool {
        guard settingsWritesEnabled, profile.support == .verified, let write = SettingsWrite(packet: packet) else { return false }
        if case .equalizer = write { return equalizerWritesEnabled }
        if case .customEqualizer = write { return customEqualizerWritesEnabled }
        return true
    }

    /// The multipoint reads (0b 01 device list, 0b 02 active device), for a verified model.
    public static func allowsMultipointRead(_ packet: Packet, profile: DeviceProfile) -> Bool {
        profile.support == .verified && packet.body.isEmpty
            && (packet.command == Multipoint.listCommand || packet.command == Multipoint.activeSourceCommand)
    }
}
