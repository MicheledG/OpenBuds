// SPDX-License-Identifier: GPL-3.0-or-later
// "Check for Updates…": which macOS release is the newest, from the tags of
// the project's GitHub releases. The macOS app is tagged macos-vX.Y.Z; other
// tags (the Android app's) are ignored.

import Foundation

public enum UpdateCheck {
    public static let releasesPage = URL(string: "https://github.com/MicheledG/OpenBuds/releases")!
    public static let releasesAPI = URL(string: "https://api.github.com/repos/MicheledG/OpenBuds/releases?per_page=30")!
    public static let tagPrefix = "macos-v"

    /// The version in a macOS release tag ("macos-v0.2.2" → "0.2.2"), or nil.
    public static func version(fromTag tag: String) -> String? {
        guard tag.hasPrefix(tagPrefix) else { return nil }
        let version = String(tag.dropFirst(tagPrefix.count))
        return components(version) == nil ? nil : version
    }

    /// The newest macOS version among release tags, skipping drafts and prereleases.
    public static func latestVersion(in releases: [Release]) -> String? {
        releases
            .filter { !$0.draft && !$0.prerelease }
            .compactMap { version(fromTag: $0.tagName) }
            .max { isNewer($1, than: $0) }
    }

    /// Whether `candidate` is a newer version than `current`, numerically per component.
    public static func isNewer(_ candidate: String, than current: String) -> Bool {
        guard let new = components(candidate), let old = components(current) else { return false }
        for index in 0..<max(new.count, old.count) {
            let a = index < new.count ? new[index] : 0
            let b = index < old.count ? old[index] : 0
            if a != b { return a > b }
        }
        return false
    }

    private static func components(_ version: String) -> [Int]? {
        let parts = version.split(separator: ".", omittingEmptySubsequences: false).map { Int($0) }
        guard !parts.isEmpty, parts.allSatisfy({ $0 != nil }) else { return nil }
        return parts.compactMap { $0 }
    }

    /// The fields of a GitHub release that the check reads.
    public struct Release: Decodable, Equatable, Sendable {
        public let tagName: String
        public let draft: Bool
        public let prerelease: Bool

        public init(tagName: String, draft: Bool = false, prerelease: Bool = false) {
            self.tagName = tagName
            self.draft = draft
            self.prerelease = prerelease
        }

        enum CodingKeys: String, CodingKey {
            case tagName = "tag_name", draft, prerelease
        }
    }

    public static func decode(_ data: Data) throws -> [Release] {
        try JSONDecoder().decode([Release].self, from: data)
    }
}
