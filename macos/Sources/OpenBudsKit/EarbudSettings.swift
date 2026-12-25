// SPDX-License-Identifier: GPL-3.0-or-later
// The earbuds' own settings beyond the listening mode, as the Liberty Buds 2
// report them in the state (docs/protocol/soundcore-d1206.md): tones (entry
// 26), feature switches (entry 27), touch controls (entries 13–20) and auto
// power off (entry 25). Read back after every write, so a change made from
// another device shows too. See adr/0012-earbud-settings-beyond-listening-mode.md.

public struct EarbudSettings: Equatable, Sendable {
    /// One gesture's actions: with both buds in, and with one bud.
    public struct TouchAction: Equatable, Sendable {
        public var bothBuds: UInt8
        public var oneBud: UInt8

        public init(bothBuds: UInt8, oneBud: UInt8) {
            self.bothBuds = bothBuds
            self.oneBud = oneBud
        }
    }

    public var tapTone: Bool?
    public var lowBatteryTone: Bool?
    public var wearingTone: Bool?
    public var gameMode: Bool?
    public var multipoint: Bool?
    /// Minutes (10, 20, 30, 60); nil with `autoPowerOffEnabled` false means never.
    public var autoPowerOffMinutes: Int?
    public var autoPowerOffEnabled: Bool?
    /// Keyed by side and gesture; missing when the state lacks the entry.
    public var touch: [TouchKey: TouchAction]
    /// 0 low, 1 medium, 2 high (entry 58).
    public var touchSensitivity: UInt8?
    /// The equalizer position (entry 11): a preset id, or `Equalizer.customPosition`.
    public var equalizerPosition: UInt16?
    /// HearID (entry 51), echoed in the equalizer write.
    public var hearID = Equalizer.HearID()
    /// The custom curve's gains (entry 52), when the earbuds hold one on the custom bands.
    public var customEqualizerGains: [Float]?

    public struct TouchKey: Hashable, Sendable {
        public var side: SettingsWrite.Side
        public var gesture: SettingsWrite.Gesture

        public init(_ side: SettingsWrite.Side, _ gesture: SettingsWrite.Gesture) {
            self.side = side
            self.gesture = gesture
        }
    }

    public init(tapTone: Bool? = nil, lowBatteryTone: Bool? = nil, wearingTone: Bool? = nil, gameMode: Bool? = nil,
                multipoint: Bool? = nil, autoPowerOffMinutes: Int? = nil, autoPowerOffEnabled: Bool? = nil,
                touch: [TouchKey: TouchAction] = [:]) {
        self.tapTone = tapTone
        self.lowBatteryTone = lowBatteryTone
        self.wearingTone = wearingTone
        self.gameMode = gameMode
        self.multipoint = multipoint
        self.autoPowerOffMinutes = autoPowerOffMinutes
        self.autoPowerOffEnabled = autoPowerOffEnabled
        self.touch = touch
    }

    /// Decodes the Liberty Buds 2 entries; nil when none of them is present.
    public init?(entries: [TLVEntry]) {
        self.init()
        var found = false
        for e in entries {
            let v = e.value
            switch e.type {
            case 26 where !v.isEmpty:
                tapTone = Self.bit(v, 0)
                lowBatteryTone = Self.bit(v, 1)
                wearingTone = Self.bit(v, 3)
                found = true
            case 27 where v.count >= 1:
                gameMode = Self.bit(v, 1)
                multipoint = Self.bit(v, 3)
                found = true
            case 25 where v.count >= 2:
                autoPowerOffEnabled = v[0] == 1
                if v[0] == 1, Int(v[1]) < SettingsWrite.autoPowerOffMinutes.count {
                    autoPowerOffMinutes = SettingsWrite.autoPowerOffMinutes[Int(v[1])]
                }
                found = true
            case 58 where v.count >= 1:
                touchSensitivity = v[0] <= 2 ? v[0] : nil
                found = true
            case 11 where v.count >= 2:
                equalizerPosition = Equalizer.position(entry11: v)
                found = true
            case 51:
                hearID = Equalizer.HearID(entry51: v)
            case 52:
                customEqualizerGains = Equalizer.customGains(entry52: v)
            case 13...20 where v.count >= 2:
                let index = Int(e.type - 13)
                let gesture: SettingsWrite.Gesture = [.single, .double, .triple, .long][index / 2]
                let side: SettingsWrite.Side = index % 2 == 0 ? .left : .right
                touch[TouchKey(side, gesture)] = TouchAction(bothBuds: v[0], oneBud: v[1])
                found = true
            default:
                break
            }
        }
        if !found { return nil }
    }

    /// Bit n of a little-endian bit field (bit 8 = byte 1, bit 0).
    static func bit(_ v: [UInt8], _ n: Int) -> Bool? {
        let i = n / 8
        guard i < v.count else { return nil }
        return (v[i] >> UInt8(n % 8)) & 1 == 1
    }
}

extension SettingsWrite {
    /// Touch actions in menu order, with their titles.
    public static var touchActionTitles: [(id: UInt8, title: String)] {
        [
            (0x06, L("Play/Pause")), (0x03, L("Next Track")), (0x02, L("Previous Track")),
            (0x00, L("Volume Up")), (0x01, L("Volume Down")), (0x04, L("Listening Mode")),
            (0x05, L("Voice Assistant")), (0x0F, L("None")),
        ]
    }

    public static func touchActionTitle(_ id: UInt8) -> String {
        touchActionTitles.first { $0.id == id }?.title ?? L("Other")
    }
}

extension SettingsWrite.Gesture {
    public var title: String {
        switch self {
        case .single: return L("Single Tap")
        case .double: return L("Double Tap")
        case .triple: return L("Triple Tap")
        case .long: return L("Press and Hold")
        }
    }
}

extension SettingsWrite.Side {
    public var title: String { self == .left ? L("Left") : L("Right") }
}

extension BudsState {
    /// The earbuds' own settings, from the last full state.
    public var settings: EarbudSettings? { EarbudSettings(entries: entries) }
}

/// The remembered devices and which one plays, as the earbuds last reported
/// them. Devices are identified by address, kept only in memory: the list's
/// order changes after a disconnect (field test of 2026-12-03), and an
/// address is never shown or logged.
public struct MultipointState: Equatable, Sendable {
    public struct Entry: Equatable, Sendable, Identifiable {
        /// The address bytes as the earbuds sent them; the identity.
        public let address: [UInt8]
        public var name: String
        public var isConnected: Bool
        public var isPlaying: Bool
        /// This computer or phone; it is never offered a disconnect.
        public var isHost: Bool

        public var id: [UInt8] { address }

        public init(address: [UInt8], name: String, isConnected: Bool, isPlaying: Bool = false, isHost: Bool = false) {
            self.address = address
            self.name = name
            self.isConnected = isConnected
            self.isPlaying = isPlaying
            self.isHost = isHost
        }
    }

    public private(set) var devices: [Entry] = []
    private var activeAddress: [UInt8]?
    private var pending: [Multipoint.Device] = []

    public init() {}

    /// Applies a 0b 01 page or a 0b 02 body. Returns true when the list
    /// shown changes. `isHost` tells this host's own entry.
    public mutating func apply(_ packet: Packet, isHost: ([UInt8], String) -> Bool) -> Bool {
        let before = devices
        switch packet.command {
        case Multipoint.listCommand:
            guard let page = Multipoint.ListPage(body: packet.body) else { return false }
            if page.index <= 1 { pending = [] }
            pending += page.devices
            guard page.index >= page.total else { return false }
            // The flag is not "link up" (a connected phone read as 00 while dual
            // connected): this host is connected by definition, the active source too.
            devices = pending.map {
                let host = isHost($0.address, $0.name)
                let playing = $0.address == activeAddress
                return Entry(address: $0.address, name: $0.name, isConnected: $0.isConnected || host || playing,
                             isPlaying: playing, isHost: host)
            }
            pending = []
        case Multipoint.activeSourceCommand:
            guard let source = Multipoint.ActiveSource(body: packet.body) else { return false }
            activeAddress = source.isActive ? source.address : nil
            for i in devices.indices {
                devices[i].isPlaying = devices[i].address == activeAddress
                if devices[i].isPlaying { devices[i].isConnected = true }
            }
        default:
            return false
        }
        return devices != before
    }

    /// Whether the user may connect or disconnect this device.
    public func canToggle(_ entry: Entry) -> Bool { !entry.isHost }

    /// Whether the host's own entry can be told apart. Without it the apps
    /// do not offer any disconnect, so they never cut their own link.
    public var hostKnown: Bool { devices.contains { $0.isHost } }
}

/// Compares a host address (as the OS formats it) with the earbuds' bytes,
/// in both byte orders: the earbuds' order is not settled.
public func multipointAddressMatches(_ bytes: [UInt8], host: String) -> Bool {
    let parts = host.split(whereSeparator: { $0 == ":" || $0 == "-" }).compactMap { UInt8($0, radix: 16) }
    guard parts.count == 6, bytes.count == 6 else { return false }
    return bytes == parts || bytes == parts.reversed()
}

/// Find earbuds. One 10 89 makes a bud play a single beep cycle and stop on
/// its own (field test of 2026-12-03), so the apps repeat it, as AirPods'
/// "Play Sound" does, until the user stops it, a bud goes in an ear, or
/// `maxDuration` passes; then they send the stop.
public struct FindEarbuds: Equatable, Sendable {
    public var left: Bool
    public var right: Bool

    public init(left: Bool, right: Bool) {
        self.left = left
        self.right = right
    }

    public static let repeatInterval: Double = 2.5
    public static let maxDuration: Double = 60

    public var write: SettingsWrite { .findEarbuds(left: left, right: right) }
    public static let stop = SettingsWrite.findEarbuds(left: false, right: false)
}

extension SettingsWrite {
    /// The settings commands whose empty answer is only the acknowledgement.
    public static let acknowledgedCommands: Set<Command> = [
        Command(0x41, 0x87), Command(0x41, 0x88), Command(0x04, 0x8C), Command(0x01, 0x86),
        Command(0x04, 0x85), Command(0x10, 0x89), Equalizer.command, Multipoint.disconnectCommand, Multipoint.connectCommand,
    ]
}
