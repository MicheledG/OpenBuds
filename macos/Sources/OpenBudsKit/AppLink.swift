// SPDX-License-Identifier: GPL-3.0-or-later
// The openbuds:// links that Shortcuts, Raycast or a script open to use the
// earbuds without the menu. They only do what the menu's own controls do.

import Foundation

public enum AppLink: Equatable, Sendable {
    case mode(ListeningMode)
    case nextMode
    case level(Int)
    case connect
    case panel

    /// `openbuds://noise-cancelling`, `openbuds://noise-cancelling/3`,
    /// `openbuds://transparency`, `openbuds://off`, `openbuds://next-mode`,
    /// `openbuds://connect`, `openbuds://panel`; nil for anything else.
    public init?(_ url: URL) {
        guard url.scheme?.lowercased() == "openbuds", let name = url.host?.lowercased() else { return nil }
        let rest = url.pathComponents.filter { $0 != "/" }
        if name == "noise-cancelling" || name == "noise-canceling", rest.count == 1, let level = Int(rest[0]), (1...5).contains(level) {
            self = .level(level)
            return
        }
        guard rest.isEmpty else { return nil }
        switch name {
        case "noise-cancelling", "noise-canceling": self = .mode(.noiseCanceling)
        case "transparency": self = .mode(.transparency)
        case "off": self = .mode(.normal)
        case "next-mode": self = .nextMode
        case "connect": self = .connect
        case "panel": self = .panel
        default: return nil
        }
    }
}

extension ListeningMode {
    /// The mode after this one among those the model has, in the order the
    /// Android tile steps through them.
    public func next(in modes: [ListeningMode]) -> ListeningMode {
        let order = Self.allCases.filter { modes.isEmpty || modes.contains($0) }
        guard let i = order.firstIndex(of: self) else { return order.first ?? self }
        return order[(i + 1) % order.count]
    }
}
