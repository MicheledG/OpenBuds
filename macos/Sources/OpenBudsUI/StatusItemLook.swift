// SPDX-License-Identifier: GPL-3.0-or-later
// How the menu bar item looks, kept apart from AppKit so it can be tested.
// Like the system's Sound and Bluetooth extras: highlighted exactly while the
// panel is open, dimmed (but always clickable) without controls.
// See adr/0004-macos-menu-bar-app.md and docs/design/macos-menu.md.

import OpenBudsKit

public struct StatusItemLook: Equatable {
    /// Opacity of the symbol in a state without controls (not connected, or
    /// another device holds them): the system's secondary look.
    public static let dimmedAlpha = 0.5

    public var highlighted: Bool
    public var alpha: Double

    public init(presence: DevicePresence, panelOpen: Bool) {
        highlighted = panelOpen
        alpha = panelOpen || presence.isConnected ? 1 : Self.dimmedAlpha
    }
}
