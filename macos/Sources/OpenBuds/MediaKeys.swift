// SPDX-License-Identifier: GPL-3.0-or-later
// Pauses and resumes media with the play/pause media key, the same key the
// keyboard sends, so it reaches whichever app owns Now Playing. Posting a key
// needs the Accessibility permission; without it OpenBuds does not pause.
// See docs/design/macos-menu.md (Calls and the microphone).

import AppKit
import ApplicationServices

@MainActor
enum MediaKeys {
    static var canPost: Bool { AXIsProcessTrusted() }

    /// Opens the system prompt that leads to Privacy & Security > Accessibility.
    static func requestPermission() {
        let options = [kAXTrustedCheckOptionPrompt.takeUnretainedValue() as String: true] as CFDictionary
        _ = AXIsProcessTrustedWithOptions(options)
    }

    static func playPause() {
        guard canPost else { return }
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
