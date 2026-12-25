// SPDX-License-Identifier: GPL-3.0-or-later
// Resume playback when the bud taken out of the ear goes into the case while
// the other bud stays out, as AirPods do. The earbuds' firmware pauses when a
// bud leaves the ear but resumes only when it goes back in the ear. Signals,
// their confidence and the field check: docs/design/resume-from-case.md.
// See adr/0011-resume-playback-when-a-bud-goes-into-the-case.md.

import Foundation

/// A pure state machine fed by the controller; every step is reported through
/// `onNote` so a failed attempt can be read back from the log.
///
/// Arming: a bud signal (`01 bc` ear push or `01 02` case push) while both buds
/// are out of the case and media plays (or played up to `recentPlay` ago), or a
/// playback stop within `pairWindow` of a bud signal. The pause counts as seen
/// when playback stops after the signal: some apps keep their audio output
/// running for a while after a pause, so the stop may come late, but it must
/// come before the bud reaches the case. Resume: within `resumeWindow` of
/// arming, both buds out becomes exactly one bud out, the pause was seen and
/// nothing plays. Playback starting again after the pause, both buds in the
/// case, the link dropping or the window passing disarm it.
public struct CaseResume {
    public var recentPlay: TimeInterval
    public var pairWindow: TimeInterval
    public var resumeWindow: TimeInterval
    /// One line per rule step, for the log.
    public var onNote: ((String) -> Void)?

    public private(set) var presence: DevicePresence = .disconnected
    public private(set) var playing: Bool?
    private var lastPlayingAt: Date?
    private var lastStopAt: Date?
    private var lastSignalAt: Date?
    /// When the resume was armed.
    public private(set) var armedAt: Date?
    /// Whether playback was seen to stop since arming.
    public private(set) var pauseSeen = false

    public init(recentPlay: TimeInterval = 2, pairWindow: TimeInterval = 10, resumeWindow: TimeInterval = 120) {
        self.recentPlay = recentPlay
        self.pairWindow = pairWindow
        self.resumeWindow = resumeWindow
    }

    public var isArmed: Bool { armedAt != nil }

    /// A `01 bc` (ear) or `01 02` (case) push from the earbuds. `detail` names it in the log.
    public mutating func budSignal(at now: Date, detail: String = "") {
        lastSignalAt = now
        let label = detail.isEmpty ? "bud signal" : "bud signal \(detail)"
        if let armedAt {
            note("\(label); armed \(seconds(now, armedAt)) ago")
            return
        }
        guard presence == .both else {
            note("\(label); not armed: presence is \(presence), both buds must be out")
            return
        }
        if playing == true || lastPlayingAt.map({ now.timeIntervalSince($0) <= recentPlay }) == true {
            arm(at: now, pauseSeen: playing == false, "\(label) while media played")
        } else if let lastStopAt, now.timeIntervalSince(lastStopAt) <= pairWindow {
            arm(at: now, pauseSeen: true, "\(label) \(seconds(now, lastStopAt)) after playback stopped")
        } else {
            note("\(label); not armed: no media playing (\(playing.map { $0 ? "playing" : "stopped" } ?? "unknown"))")
        }
    }

    /// Whether media plays on the earbuds, as the controller samples it.
    public mutating func playback(_ isPlaying: Bool, at now: Date) {
        let was = playing
        playing = isPlaying
        // Samples arrive on changes only, so a stop marks the last moment of play too.
        if isPlaying || was == true { lastPlayingAt = now }
        guard was != isPlaying else { return }
        if !isPlaying { lastStopAt = now }
        if let armedAt {
            if !isPlaying, !pauseSeen {
                pauseSeen = true
                note("pause seen \(seconds(now, armedAt)) after arming")
            } else if isPlaying, pauseSeen {
                disarm("playback started again (the user, or another source)")
            }
            return
        }
        if !isPlaying, was == true, presence == .both,
           let lastSignalAt, now.timeIntervalSince(lastSignalAt) <= pairWindow {
            arm(at: now, pauseSeen: true, "playback stopped \(seconds(now, lastSignalAt)) after a bud signal")
        } else {
            note(isPlaying ? "media playing" : "media stopped")
        }
    }

    /// The earbuds' presence changed. True means: resume playback now (once).
    public mutating func presence(_ next: DevicePresence, at now: Date) -> Bool {
        let previous = presence
        presence = next
        guard previous != next else { return false }
        guard let armedAt else {
            note("presence \(previous) → \(next); not armed")
            return false
        }
        let elapsed = now.timeIntervalSince(armedAt)
        if elapsed > resumeWindow {
            disarm("presence \(previous) → \(next) after \(Int(elapsed)) s, more than \(Int(resumeWindow)) s")
            return false
        }
        switch (previous, next) {
        case (.both, .leftOnly), (.both, .rightOnly):
            let worn = next == .leftOnly ? "left" : "right"
            if !pauseSeen {
                disarm("a bud went into the case (\(worn) still out) but no pause was seen: the audio output kept running")
                return false
            }
            if playing == true {
                disarm("a bud went into the case (\(worn) still out) but media is playing again")
                return false
            }
            self.armedAt = nil
            pauseSeen = false
            note("a bud went into the case \(Int(elapsed)) s after arming, \(worn) still out: resume")
            return true
        case (_, .both), (_, .leftOnly), (_, .rightOnly):
            note("presence \(previous) → \(next); still armed")
            return false
        default:
            disarm("presence \(previous) → \(next)")
            return false
        }
    }

    /// Forget the playback history, for example when the earbuds stop being the audio output.
    public mutating func reset(_ reason: String) {
        if armedAt != nil { disarm(reason) }
        lastPlayingAt = nil
        lastStopAt = nil
        lastSignalAt = nil
        playing = nil
    }

    private mutating func arm(at time: Date, pauseSeen: Bool, _ reason: String) {
        armedAt = time
        self.pauseSeen = pauseSeen
        note("armed: \(reason)\(pauseSeen ? ", pause seen" : ", waiting for the pause")")
    }

    private mutating func disarm(_ reason: String) {
        armedAt = nil
        pauseSeen = false
        note("disarmed: \(reason)")
    }

    private func note(_ line: String) { onNote?(line) }

    private func seconds(_ a: Date, _ b: Date) -> String {
        String(format: "%.1f s", a.timeIntervalSince(b))
    }
}

extension CaseResume {
    /// Whether a bud left the ear between two states read around a pause,
    /// when its push was missed because the control channel was not open: one
    /// bud is in the case now, or the listening mode went to Off, which the
    /// earbuds do by themselves when a bud is taken out.
    public static func budLeftEar(before: BudsState, after: BudsState) -> Bool {
        guard DevicePresence(connected: true, state: before) == .both else { return false }
        switch DevicePresence(connected: true, state: after) {
        case .leftOnly, .rightOnly: return true
        case .both:
            guard let mode = before.listeningMode, mode != .normal else { return false }
            return after.listeningMode == .normal
        default: return false
        }
    }
}
