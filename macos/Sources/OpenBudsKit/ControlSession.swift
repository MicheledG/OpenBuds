// SPDX-License-Identifier: GPL-3.0-or-later
// Who holds the earbuds' control channel, and when this app takes it or lets
// it go. The earbuds serve one control channel at a time: while another
// device holds it, an open from here is refused. So the app holds the channel
// only while someone uses it here (its window or panel is open, a user action
// a moment ago, a call, audio playing) and then lets it go, so the other
// device can take it. It takes the channel only on a trigger (the window
// opens, a user action, the earbuds connect), once per trigger: never in a
// loop. The Android app has the same type. The full state matrix is in
// docs/design/control-handover.md; see adr/0019-control-handover-between-devices.md.

public struct ControlSession: Equatable, Sendable {
    public enum Control: Equatable, Sendable {
        /// Not held here; free as far as this app knows.
        case released
        /// An open is under way.
        case claiming
        /// The channel is open here.
        case held
        /// The earbuds refused it or it dropped: another device has it.
        case elsewhere
    }

    public enum Effect: Equatable, Sendable {
        case open
        case close
    }

    /// How long the channel stays after the last use here: the window
    /// closing, a user action, the earbuds connecting, a call ending.
    public static let linger: Double = 15
    /// After audio stops here: long enough to put a removed bud in the case,
    /// which resumes playback.
    public static let playbackLinger: Double = 60

    public private(set) var control: Control = .released
    /// The current or last open came from the user ("Take control here").
    public private(set) var userClaim = false
    /// Where the last open started from, to keep the screen steady while it runs.
    private var claimedFrom: Control = .released
    /// The user gave the controls to another device: nothing but a user
    /// action here takes them back.
    public private(set) var handedOff = false
    private var uiOpen = false
    private var inCall = false
    private var playing = false
    private var lingerUntil: Double = 0
    private var playbackUntil: Double = 0

    public init() {}

    // MARK: Triggers that take the channel

    /// The app's window or panel opened.
    public mutating func uiOpened(at now: Double) -> Effect? {
        uiOpen = true
        return claim(byUser: false)
    }

    /// The user acted: a control, a tile, a notification button, "Take control here".
    public mutating func userAction(at now: Double) -> Effect? {
        handedOff = false
        touch(now)
        return claim(byUser: true)
    }

    /// The earbuds' audio link came up here.
    public mutating func linkUp(at now: Double) -> Effect? {
        touch(now)
        return claim(byUser: false)
    }

    /// "Give controls to <device>": lets the channel go now so the other
    /// device can take it on its next use. The earbuds cannot hand it over
    /// and the apps cannot reach each other, so the other device takes it
    /// when OpenBuds is opened or used there.
    public mutating func handOff(at now: Double) -> Effect? {
        handedOff = true
        lingerUntil = 0
        playbackUntil = 0
        userClaim = false
        switch control {
        case .held:
            control = .released
            return .close
        case .claiming:
            control = .released
            return .close
        case .released, .elsewhere:
            return nil
        }
    }

    // MARK: What keeps it

    public mutating func uiClosed(at now: Double) {
        guard uiOpen else { return }
        uiOpen = false
        touch(now)
    }

    public mutating func callChanged(active: Bool, at now: Double) {
        if inCall, !active { touch(now) }
        inCall = active
    }

    public mutating func playbackChanged(playing nowPlaying: Bool, at now: Double) {
        if playing, !nowPlaying { playbackUntil = max(playbackUntil, now + Self.playbackLinger) }
        playing = nowPlaying
    }

    // MARK: Outcomes

    /// The open succeeded. An open still under way when the user gave the
    /// controls away lands here too: it lets go at once, so "given away" and
    /// "held here" never show together.
    @discardableResult
    public mutating func opened() -> Effect? {
        if handedOff {
            control = .released
            return .close
        }
        control = .held
        return nil
    }

    /// The open failed while the audio link is up: another device holds it.
    public mutating func refused() {
        control = .elsewhere
    }

    /// The channel closed or stopped answering while held: no reopen.
    public mutating func lost() {
        control = .elsewhere
        userClaim = false
    }

    /// The audio link went down: everything starts over.
    public mutating func linkDown() {
        control = .released
        userClaim = false
        claimedFrom = .released
        handedOff = false
        inCall = false
        playing = false
        lingerUntil = 0
        playbackUntil = 0
    }

    /// Lets the channel go once nothing here uses it.
    public mutating func tick(at now: Double) -> Effect? {
        guard control == .held, !wants(at: now) else { return nil }
        control = .released
        userClaim = false
        return .close
    }

    /// When to call `tick` next, or nil while a steady reason holds or nothing is held.
    public func nextTick(at now: Double) -> Double? {
        guard control == .held else { return nil }
        if handedOff { return now }
        guard !uiOpen, !inCall, !playing else { return nil }
        return max(now, lingerUntil, playbackUntil)
    }

    public func wants(at now: Double) -> Bool {
        if handedOff { return false }
        return uiOpen || inCall || playing || now < lingerUntil || now < playbackUntil
    }

    // MARK: What the screen shows

    /// "Connected · controls on …": refused, or an open from that state still running.
    public var showsElsewhere: Bool {
        control == .elsewhere || (control == .claiming && claimedFrom == .elsewhere)
    }

    /// The user's "Take control here" is running.
    public var takingControl: Bool { control == .claiming && userClaim }

    /// The user asked and the earbuds still refused: explain how control moves.
    public var refusedAfterUserAsked: Bool { control == .elsewhere && userClaim }

    private mutating func touch(_ now: Double) {
        lingerUntil = max(lingerUntil, now + Self.linger)
    }

    private mutating func claim(byUser: Bool) -> Effect? {
        if control == .held || control == .claiming { return nil }
        if handedOff, !byUser { return nil }
        claimedFrom = control
        userClaim = byUser
        control = .claiming
        return .open
    }
}
