// SPDX-License-Identifier: GPL-3.0-or-later
// Resume playback when the bud taken out of the ear goes into the case while
// the other bud stays out, as AirPods do. The earbuds' firmware pauses when a
// bud leaves the ear but resumes only when it goes back in the ear. Signals
// and their confidence: docs/design/resume-from-case.md.

import Foundation

/// A pure state machine fed by the controller. It arms when playback stops
/// within `pauseWindow` of a bud signal (the `01 bc` in/out-of-ear push or the
/// `01 02` case push) while both buds are out of the case, and answers "resume"
/// once when, within `resumeWindow`, one bud goes into the case and the other
/// stays out. Playback starting again (the user, or another source) disarms it.
public struct CaseResume: Equatable {
    public var pauseWindow: TimeInterval
    public var resumeWindow: TimeInterval

    private(set) var presence: DevicePresence = .disconnected
    private(set) var playing: Bool?
    private var lastSignal: Date?
    private var lastStop: Date?
    /// When playback was paused by a bud leaving the ear.
    public private(set) var armedAt: Date?

    public init(pauseWindow: TimeInterval = 3, resumeWindow: TimeInterval = 120) {
        self.pauseWindow = pauseWindow
        self.resumeWindow = resumeWindow
    }

    public var isArmed: Bool { armedAt != nil }

    /// A `01 bc` (ear) or `01 02` (case) push from the earbuds.
    public mutating func budSignal(at now: Date) {
        lastSignal = now
        if playing == false, let lastStop, abs(now.timeIntervalSince(lastStop)) <= pauseWindow {
            arm(at: lastStop)
        }
    }

    /// Whether media plays on the earbuds, sampled by the controller.
    public mutating func playback(_ isPlaying: Bool, at now: Date) {
        defer { playing = isPlaying }
        if isPlaying {
            // The user resumed, or something else plays: never resume on top of it.
            armedAt = nil
            lastStop = nil
            return
        }
        guard playing == true else { return }
        lastStop = now
        if let lastSignal, abs(now.timeIntervalSince(lastSignal)) <= pauseWindow {
            arm(at: now)
        }
    }

    /// The earbuds' presence changed. True means: resume playback now (once).
    public mutating func presence(_ next: DevicePresence, at now: Date) -> Bool {
        let previous = presence
        presence = next
        guard let armedAt else { return false }
        if now.timeIntervalSince(armedAt) > resumeWindow {
            self.armedAt = nil
            return false
        }
        switch (previous, next) {
        case (.both, .leftOnly), (.both, .rightOnly):
            self.armedAt = nil
            return true
        case (_, .both), (_, .leftOnly), (_, .rightOnly):
            return false
        default:
            // Both buds in the case, or the link dropped.
            self.armedAt = nil
            return false
        }
    }

    /// Forget everything, for example when the earbuds are no longer the audio output.
    public mutating func reset() {
        armedAt = nil
        lastStop = nil
        lastSignal = nil
        playing = nil
    }

    private mutating func arm(at time: Date) {
        guard presence == .both else { return }
        armedAt = time
    }
}
