// SPDX-License-Identifier: GPL-3.0-or-later
// What a click on the menu bar item does. Kept apart from AppKit so the click
// sequences can be tested. See adr/0004-macos-menu-bar-app.md (criteria 7, 8).

import Foundation

/// A left click toggles the panel. The only click that is ignored is the one
/// that has just closed the panel from outside: the outside-click monitor or
/// the loss of focus can see the click on the item before the item's action
/// runs, and that click means "close", not "close and reopen". Every other way
/// of closing (the item, Esc, a menu row, the right-click menu) clears it, so
/// the next left click always opens the panel.
public struct StatusItemClicks: Equatable {
    public enum Action: Equatable { case open, close, ignore }

    /// How long after an outside close a click on the item is taken as that same click.
    public static let sameClickWindow: TimeInterval = 0.3
    private var closedFromOutsideAt: Date?

    public init() {}

    public mutating func leftClick(panelVisible: Bool, at now: Date) -> Action {
        defer { closedFromOutsideAt = nil }
        if panelVisible { return .close }
        if let closed = closedFromOutsideAt, now.timeIntervalSince(closed) < Self.sameClickWindow { return .ignore }
        return .open
    }

    /// The panel closed because of a click elsewhere or the loss of focus.
    public mutating func closedFromOutside(at now: Date) { closedFromOutsideAt = now }

    /// The panel closed any other way, or the right-click menu opened or closed.
    public mutating func reset() { closedFromOutsideAt = nil }
}
