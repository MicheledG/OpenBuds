// SPDX-License-Identifier: GPL-3.0-or-later
// User-visible text. The English text is the key; translations live in
// Resources/<language>.lproj/Localizable.strings, which the build script
// copies into the app bundle. Without an entry (tests, the probe, `swift
// run`) the English text comes back. See adr/0027-italian-on-the-mac.md.

import Foundation

public enum Localization {
    /// Replaces the app bundle's table: tests render another language with it.
    /// Set it only from a single test at a time, and set it back to nil.
    nonisolated(unsafe) public static var table: [String: String]?

    static func lookUp(_ key: String, fallback: String) -> String {
        if let table { return table[key] ?? fallback }
        return Bundle.main.localizedString(forKey: key, value: fallback, table: nil)
    }

    /// Fills `%@`, `%d` and their positional forms (`%1$@`); `%%` is a percent
    /// sign. Written out because `String(format:)` does not take a Swift
    /// String on every platform.
    static func fill(_ format: String, _ arguments: [any CustomStringConvertible]) -> String {
        var result = ""
        var rest = Substring(format)
        var next = 0
        while let percent = rest.firstIndex(of: "%") {
            result += rest[..<percent]
            rest = rest[rest.index(after: percent)...]
            if rest.first == "%" {
                result += "%"
                rest = rest.dropFirst()
                continue
            }
            let digits = rest.prefix { $0.isNumber }
            var tail = rest.dropFirst(digits.count)
            var position: Int?
            if let number = Int(digits), tail.first == "$" {
                position = number - 1
                tail = tail.dropFirst()
            } else {
                tail = rest
            }
            guard tail.first == "@" || tail.first == "d" else {
                result += "%"
                continue
            }
            let index = position ?? next
            if position == nil { next += 1 }
            if arguments.indices.contains(index) { result += arguments[index].description }
            rest = tail.dropFirst()
        }
        return result + rest
    }
}

/// The text in the app's language.
public func L(_ key: String) -> String {
    Localization.lookUp(key, fallback: key)
}

/// The same, for an English text that another language words differently by
/// place: the table's key is "text [context]".
public func L(_ key: String, context: String) -> String {
    Localization.lookUp("\(key) [\(context)]", fallback: key)
}

/// A text with placeholders.
public func L(_ key: String, _ arguments: any CustomStringConvertible...) -> String {
    Localization.fill(L(key), arguments)
}
