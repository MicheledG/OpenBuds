// SPDX-License-Identifier: GPL-3.0-or-later
// Who holds the earbuds' control channel, when this app takes it and when it
// lets it go. The earbuds serve one control channel at a time and never tell
// the holder that someone else wants it, so two rules make the controls follow
// the device in use:
//
//  - hold it only while someone uses it here (the panel is open, an action a
//    moment ago, a short job such as reading the state after a pause);
//  - while someone wants it here and another device has it, ask again quietly
//    until that device lets go. Nothing is asked when nobody wants it.
//
// The Android app has the same type. The state matrix is in
// docs/design/control-handover.md; see adr/0025-controls-follow-the-device-in-use.md.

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

    /// How long the channel stays after the last use here. Opening it again
    /// takes about a second.
    public static let linger: Double = 5
    /// How long an action waits for another device to let go: its linger, a
    /// retry and some margin.
    public static let userWindow: Double = 12
    /// The earbuds connect to both devices at once: the second reads them
    /// after the first.
    public static let linkWindow: Double = 25
    /// A call's mode change comes after a debounce of 3 to 5 seconds.
    public static let callHold: Double = 12
    public static let callWindow: Double = 20
    /// After a pause: long enough to see whether a bud left the ear.
    public static let pauseHold: Double = 10
    public static let pauseWindow: Double = 4
    /// A bud did leave the ear: how long it may take to reach the case.
    public static let removedBudHold: Double = 45
    private static let stuckFailures = 8

    public private(set) var control: Control = .released
    /// The user asked for the controls ("Take control here", a mode) and has
    /// not got them yet.
    public private(set) var userClaim = false
    private var claimedFrom: Control = .released
    /// The open under way is a quiet repeat, which the screen does not announce.
    private var quiet = false
    /// The user gave the controls to another device: only a use here takes
    /// them back.
    public private(set) var handedOff = false
    private var uiOpen = false
    /// The channel stays until then.
    private var holdUntil: Double = 0
    /// How long to hold once an open under way succeeds.
    private var holdAfterOpen = ControlSession.linger
    /// The channel is asked for again until then, with no window open.
    private var claimUntil: Double = 0
    /// Opens that failed or never answered since the last answer or new use.
    private var failures = 0
    private var retryAt: Double = 0

    public init() {}

    // MARK: Uses that take the channel

    /// The panel or the Settings window opened. `takesBack`: a new visit to
    /// the panel, which is a use that ends a hand-off.
    public mutating func uiOpened(takesBack: Bool = true) -> Effect? {
        if !uiOpen { failures = 0 }
        uiOpen = true
        if takesBack { handedOff = false }
        return claim(byUser: false)
    }

    /// The user acted: a control, "Take control here", Refresh.
    public mutating func userAction(at now: Double) -> Effect? {
        handedOff = false
        failures = 0
        want(at: now, hold: Self.linger, window: Self.userWindow)
        return claim(byUser: true)
    }

    /// The earbuds' audio link came up here: read the state once, after the
    /// other device if need be.
    public mutating func linkUp(at now: Double) -> Effect? {
        need(at: now, hold: Self.linger, window: Self.linkWindow)
    }

    /// A call starts or ends: the mode changes in a few seconds.
    public mutating func callEdge(at now: Double) -> Effect? {
        need(at: now, hold: Self.callHold, window: Self.callWindow)
    }

    /// Playback stopped here: a bud may have left the ear, on its way to the case.
    public mutating func playbackStopped(at now: Double) -> Effect? {
        need(at: now, hold: Self.pauseHold, window: Self.pauseWindow)
    }

    /// A short job without the user: takes the channel, holds it, asks for up
    /// to `window`.
    private mutating func need(at now: Double, hold: Double, window: Double) -> Effect? {
        if handedOff { return nil }
        if !wantsClaim(at: now) { failures = 0 }
        want(at: now, hold: hold, window: window)
        return claim(byUser: false)
    }

    /// Keeps a channel held here for `seconds` more, for a job that turned out longer.
    public mutating func hold(at now: Double, for seconds: Double) {
        if control == .held { holdUntil = max(holdUntil, now + seconds) }
    }

    /// "Give controls to <device>": lets the channel go now. The earbuds
    /// cannot hand it over and the apps cannot reach each other, so the other
    /// device takes it when OpenBuds is used there.
    public mutating func handOff() -> Effect? {
        let open = control == .held || control == .claiming
        letGo()
        handedOff = true
        return open ? .close : nil
    }

    public mutating func uiClosed(at now: Double) {
        guard uiOpen else { return }
        uiOpen = false
        // What the user asked for on this visit ends with it, unless it is
        // still being tried.
        if control == .elsewhere, now >= claimUntil { userClaim = false }
        holdUntil = max(holdUntil, now + Self.linger)
    }

    // MARK: Outcomes

    /// The open succeeded. An open still under way when the user gave the
    /// controls away lands here too: it lets go at once, so "given away" and
    /// "held here" never show together.
    @discardableResult
    public mutating func opened(at now: Double) -> Effect? {
        if handedOff {
            control = .released
            return .close
        }
        control = .held
        holdUntil = max(holdUntil, now + holdAfterOpen)
        holdAfterOpen = Self.linger
        claimUntil = 0
        return nil
    }

    /// The earbuds answered on the channel: it works.
    public mutating func answered() {
        failures = 0
        userClaim = false
    }

    /// The open failed while the audio link is up: another device holds it.
    public mutating func refused(at now: Double) { goneElsewhere(at: now) }

    /// The channel closed or stopped answering while held.
    public mutating func lost(at now: Double) { goneElsewhere(at: now) }

    private mutating func goneElsewhere(at now: Double) {
        control = .elsewhere
        failures += 1
        retryAt = now + Self.retryDelay(failures)
    }

    /// The audio link went down: everything starts over.
    public mutating func linkDown() {
        letGo()
        handedOff = false
    }

    /// The open cannot work here (no permission, no control service): nothing
    /// is asked again.
    public mutating func notStarted() { letGo() }

    /// Lets everything go without a hand-off: the Mac sleeps.
    public mutating func letGo() {
        control = .released
        claimedFrom = .released
        userClaim = false
        quiet = false
        holdUntil = 0
        holdAfterOpen = Self.linger
        claimUntil = 0
        failures = 0
    }

    // MARK: Time

    /// Lets the channel go once nothing here uses it, or asks for it again
    /// while someone wants it.
    public mutating func tick(at now: Double) -> Effect? {
        switch control {
        case .held:
            guard !wants(at: now) else { return nil }
            letGo()
            return .close
        case .elsewhere:
            guard wantsClaim(at: now) else {
                userClaim = false
                holdAfterOpen = Self.linger
                return nil
            }
            return now >= retryAt ? claim(byUser: userClaim, repeating: true) : nil
        case .released, .claiming:
            return nil
        }
    }

    /// When to call `tick` next, or nil when nothing changes by itself.
    public func nextTick(at now: Double) -> Double? {
        switch control {
        case .held:
            if handedOff { return now }
            return uiOpen ? nil : max(now, holdUntil)
        case .elsewhere:
            guard wantsClaim(at: now) else { return nil }
            return max(now, uiOpen ? retryAt : min(retryAt, claimUntil))
        case .released, .claiming:
            return nil
        }
    }

    /// The panel or Settings is open, or the user asked for the controls.
    public var isWatched: Bool { uiOpen || userClaim }

    /// Someone uses the channel here now.
    public func wants(at now: Double) -> Bool { !handedOff && (uiOpen || now < holdUntil) }

    /// Someone wants the channel here while it is not here.
    public func wantsClaim(at now: Double) -> Bool { !handedOff && (uiOpen || now < claimUntil) }

    /// An open is under way or will be tried again by itself.
    public func isWaiting(at now: Double) -> Bool {
        control == .claiming || (control == .elsewhere && wantsClaim(at: now))
    }

    // MARK: What the screen shows

    /// "Connected · controls on …": refused, or an open from that state still running.
    public var showsElsewhere: Bool {
        control == .elsewhere || (control == .claiming && claimedFrom == .elsewhere)
    }

    /// The user's "Take control here" is running; the quiet repeats after it
    /// do not show.
    public var takingControl: Bool { control == .claiming && userClaim && !quiet }

    /// The user asked and the earbuds refused: say how the controls move.
    /// Steady through the repeats.
    public var refusedAfterUserAsked: Bool { showsElsewhere && userClaim && !takingControl }

    /// Refused for longer than another device keeps the controls after its
    /// last use: maybe a stuck link.
    public var looksStuck: Bool { showsElsewhere && failures >= Self.stuckFailures }

    /// 1, 2, 3, then every 4 seconds; every 8 once a minute of asking has not helped.
    static func retryDelay(_ failures: Int) -> Double {
        failures > 16 ? 8 : Double(min(failures, 4))
    }

    private mutating func want(at now: Double, hold: Double, window: Double) {
        if control == .held {
            holdUntil = max(holdUntil, now + hold)
        } else {
            holdAfterOpen = max(holdAfterOpen, hold)
            claimUntil = max(claimUntil, now + window)
        }
    }

    private mutating func claim(byUser: Bool, repeating: Bool = false) -> Effect? {
        if control == .claiming, byUser {
            // The user joins an open already under way.
            userClaim = true
            quiet = false
        }
        if control == .held || control == .claiming || handedOff { return nil }
        userClaim = byUser || (userClaim && control == .elsewhere)
        claimedFrom = control
        quiet = repeating || !byUser
        control = .claiming
        return .open
    }
}
