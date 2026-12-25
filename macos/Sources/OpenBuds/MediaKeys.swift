// SPDX-License-Identifier: GPL-3.0-or-later
// Pauses and resumes media with the play/pause media key, the same key the
// keyboard sends, so it reaches whichever app owns Now Playing. Posting a key
// needs the Accessibility permission, which System Settings calls "Device
// Control and Data Access" from macOS 27. Without it OpenBuds cannot pause or
// resume. See docs/design/macos-menu.md and docs/design/resume-from-case.md.

import AppKit
import ApplicationServices
import Combine
import os
import OpenBudsKit

enum Log {
    static let subsystem = "io.github.micheledg.openbuds"
    /// Every step of resuming from the case; read with
    /// `log show --predicate 'subsystem == "io.github.micheledg.openbuds"' --last 10m`.
    static let resume = Logger(subsystem: subsystem, category: "resume")
    /// Taking and releasing the control channel; never carries identifiers.
    static let control = Logger(subsystem: subsystem, category: "control")
}

@MainActor
enum MediaKeys {
    static var canPost: Bool { AXIsProcessTrusted() }

    /// The permission's name in System Settings on this macOS.
    static var permissionName: String {
        isRenamed ? L("Device Control and Data Access") : L("Accessibility")
    }

    /// The same in English, for the log.
    static var permissionLogName: String {
        isRenamed ? "Device Control and Data Access" : "Accessibility"
    }

    private static var isRenamed: Bool { ProcessInfo.processInfo.operatingSystemVersion.majorVersion >= 27 }

    /// Adds OpenBuds to the list (switched off until the user turns it on) and
    /// opens the pane: the system prompt does not come back once the app is listed.
    static func openPermissionSettings() {
        let options = [kAXTrustedCheckOptionPrompt.takeUnretainedValue() as String: false] as CFDictionary
        _ = AXIsProcessTrustedWithOptions(options)
        let panes = [
            "x-apple.systempreferences:com.apple.settings.PrivacySecurity.extension?Privacy_Accessibility",
            "x-apple.systempreferences:com.apple.preference.security?Privacy_Accessibility",
        ]
        for pane in panes {
            if let url = URL(string: pane), NSWorkspace.shared.open(url) { return }
        }
    }

    static func playPause() {
        guard canPost else {
            Log.resume.error("play/pause key not sent: \(permissionLogName, privacy: .public) is off for OpenBuds")
            return
        }
        let playKey = 16 // NX_KEYTYPE_PLAY
        for down in [true, false] {
            let flags = NSEvent.ModifierFlags(rawValue: down ? 0xA00 : 0xB00)
            let data1 = (playKey << 16) | ((down ? 0xA : 0xB) << 8)
            NSEvent.otherEvent(with: .systemDefined, location: .zero, modifierFlags: flags, timestamp: 0,
                               windowNumber: 0, context: nil, subtype: 8, data1: data1, data2: -1)?
                .cgEvent?.post(tap: .cghidEventTap)
        }
    }
}

/// Whether the media key permission is on, refreshed when the panel or
/// Settings shows and when the app becomes active.
@MainActor
final class PermissionState: ObservableObject {
    static let shared = PermissionState()
    @Published private(set) var mediaKeysAllowed = MediaKeys.canPost
    private var observer: Any?

    private init() {
        observer = NotificationCenter.default.addObserver(
            forName: NSApplication.didBecomeActiveNotification, object: nil, queue: .main
        ) { _ in MainActor.assumeIsolated { PermissionState.shared.refresh() } }
    }

    func refresh() {
        let allowed = MediaKeys.canPost
        if allowed != mediaKeysAllowed { mediaKeysAllowed = allowed }
    }
}
