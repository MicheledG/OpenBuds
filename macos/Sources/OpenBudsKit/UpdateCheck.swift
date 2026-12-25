// SPDX-License-Identifier: GPL-3.0-or-later
// "Check for Updates…": which macOS release is the newest, from the tags of
// the project's GitHub releases. The macOS app is tagged macos-vX.Y.Z; other
// tags (the Android app's) are ignored.

import Foundation

public enum UpdateCheck {
    public static let releasesPage = URL(string: "https://github.com/MicheledG/OpenBuds/releases")!
    public static let releasesAPI = URL(string: "https://api.github.com/repos/MicheledG/OpenBuds/releases?per_page=100")!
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
        public let assets: [Asset]

        public init(tagName: String, draft: Bool = false, prerelease: Bool = false, assets: [Asset] = []) {
            self.tagName = tagName
            self.draft = draft
            self.prerelease = prerelease
            self.assets = assets
        }

        enum CodingKeys: String, CodingKey {
            case tagName = "tag_name", draft, prerelease, assets
        }

        public init(from decoder: Decoder) throws {
            let c = try decoder.container(keyedBy: CodingKeys.self)
            tagName = try c.decode(String.self, forKey: .tagName)
            draft = try c.decodeIfPresent(Bool.self, forKey: .draft) ?? false
            prerelease = try c.decodeIfPresent(Bool.self, forKey: .prerelease) ?? false
            assets = try c.decodeIfPresent([Asset].self, forKey: .assets) ?? []
        }
    }

    public struct Asset: Decodable, Equatable, Sendable {
        public let name: String
        public let url: URL

        public init(name: String, url: URL) {
            self.name = name
            self.url = url
        }

        enum CodingKeys: String, CodingKey {
            case name, url = "browser_download_url"
        }
    }

    /// A newer release the app can install itself: the zip and its checksum.
    public struct Update: Equatable, Sendable {
        public let version: String
        public let zip: URL
        public let checksum: URL
    }

    /// The newest macOS release with "OpenBuds-macOS-<version>.zip" and its
    /// ".sha256" attached over HTTPS, or nil.
    public static func latestUpdate(in releases: [Release]) -> Update? {
        guard let version = latestVersion(in: releases),
              let release = releases.first(where: { $0.tagName == tagPrefix + version }) else { return nil }
        let name = "OpenBuds-macOS-\(version).zip"
        guard let zip = release.assets.first(where: { $0.name == name })?.url,
              let sum = release.assets.first(where: { $0.name == name + ".sha256" })?.url,
              zip.scheme == "https", sum.scheme == "https" else { return nil }
        return Update(version: version, zip: zip, checksum: sum)
    }

    /// The SHA-256 in a `shasum -a 256` line, lower case, or nil.
    public static func checksum(in text: String) -> String? {
        guard let token = text.split(whereSeparator: { $0.isWhitespace }).first?.lowercased(),
              token.count == 64, token.allSatisfy({ $0.isHexDigit }) else { return nil }
        return token
    }

    /// The automatic check (with "Install updates automatically" on) runs at
    /// most this often, and only when the app starts or its panel opens.
    public static let minimumInterval: TimeInterval = 6 * 60 * 60

    public static func isDue(now: Date, lastCheck: Date?) -> Bool {
        guard let lastCheck else { return true }
        return now.timeIntervalSince(lastCheck) >= minimumInterval || now < lastCheck
    }

    public static func decode(_ data: Data) throws -> [Release] {
        try JSONDecoder().decode([Release].self, from: data)
    }
}
