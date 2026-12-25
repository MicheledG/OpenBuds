// SPDX-License-Identifier: GPL-3.0-or-later
// Updates without Homebrew or a browser, and a relaunch whenever the bundle on
// disk changes. A small built-in updater rather than Sparkle: the release
// already carries the zip and its SHA-256, and the app is signed with one
// fixed certificate, so the new bundle is checked against the running app's
// own designated requirement. No appcast, no extra signing keys, no
// dependency. See adr/0020-one-click-updates.md.

import AppKit
import CryptoKit
import Foundation
import OpenBudsKit
import Security

enum SelfUpdateError: Error, CustomStringConvertible {
    case download
    case checksum
    case unpack
    case signature
    case notWritable(String)

    /// For the alert; `description` stays in English for the log.
    var message: String {
        switch self {
        case .download: return L("The update could not be downloaded.")
        case .checksum: return L("The download did not match its checksum and was deleted.")
        case .unpack: return L("The update could not be unpacked.")
        case .signature: return L("The update is not signed like this copy of OpenBuds, so it was not installed.")
        case .notWritable(let path): return L("OpenBuds cannot replace itself in %@. Update it with Homebrew: brew upgrade --cask openbuds", path)
        }
    }

    var description: String {
        switch self {
        case .download: return "The update could not be downloaded."
        case .checksum: return "The download did not match its checksum and was deleted."
        case .unpack: return "The update could not be unpacked."
        case .signature: return "The update is not signed like this copy of OpenBuds, so it was not installed."
        case .notWritable(let path): return "OpenBuds cannot replace itself in \(path). Update it with Homebrew: brew upgrade --cask openbuds"
        }
    }
}

@MainActor
enum SelfUpdater {
    /// Downloads the release zip, checks its SHA-256 and code signature, and
    /// puts the new bundle in place of this one. The caller relaunches.
    static func install(_ update: UpdateCheck.Update) async throws {
        let destination = Bundle.main.bundleURL
        let parent = destination.deletingLastPathComponent()
        guard FileManager.default.isWritableFile(atPath: parent.path),
              FileManager.default.isWritableFile(atPath: destination.path) else {
            throw SelfUpdateError.notWritable(parent.path)
        }
        // On the same volume as the bundle, so the swap is a rename.
        let work = try FileManager.default.url(for: .itemReplacementDirectory, in: .userDomainMask,
                                               appropriateFor: destination, create: true)
        defer { try? FileManager.default.removeItem(at: work) }

        let expected: String
        let zip = work.appendingPathComponent(update.zip.lastPathComponent)
        do {
            let (sumData, _) = try await URLSession.shared.data(from: update.checksum)
            guard let sum = UpdateCheck.checksum(in: String(decoding: sumData, as: UTF8.self)) else { throw SelfUpdateError.checksum }
            expected = sum
            let (downloaded, response) = try await URLSession.shared.download(from: update.zip)
            guard (response as? HTTPURLResponse)?.statusCode == 200 else { throw SelfUpdateError.download }
            try FileManager.default.moveItem(at: downloaded, to: zip)
        } catch let error as SelfUpdateError {
            throw error
        } catch {
            throw SelfUpdateError.download
        }
        guard try sha256(of: zip) == expected else { throw SelfUpdateError.checksum }

        let unpacked = work.appendingPathComponent("unpacked", isDirectory: true)
        try FileManager.default.createDirectory(at: unpacked, withIntermediateDirectories: true)
        guard run("/usr/bin/ditto", ["-x", "-k", zip.path, unpacked.path]) == 0 else { throw SelfUpdateError.unpack }
        let app = unpacked.appendingPathComponent("OpenBuds.app")
        guard FileManager.default.fileExists(atPath: app.path) else { throw SelfUpdateError.unpack }
        guard signedLikeThisApp(app) else { throw SelfUpdateError.signature }
        // Downloads by this app carry no quarantine flag; clear one if present.
        _ = run("/usr/bin/xattr", ["-dr", "com.apple.quarantine", app.path])
        _ = try FileManager.default.replaceItemAt(destination, withItemAt: app, backupItemName: nil, options: [])
    }

    /// The new bundle passes the running app's designated requirement: same
    /// bundle identifier, same signing certificate.
    static func signedLikeThisApp(_ app: URL) -> Bool {
        var me: SecCode?
        guard SecCodeCopySelf([], &me) == errSecSuccess, let me else { return false }
        var mine: SecStaticCode?
        guard SecCodeCopyStaticCode(me, [], &mine) == errSecSuccess, let mine else { return false }
        var requirement: SecRequirement?
        guard SecCodeCopyDesignatedRequirement(mine, [], &requirement) == errSecSuccess, let requirement else { return false }
        var code: SecStaticCode?
        guard SecStaticCodeCreateWithPath(app as CFURL, [], &code) == errSecSuccess, let code else { return false }
        let flags = SecCSFlags(rawValue: kSecCSCheckAllArchitectures | kSecCSStrictValidate | kSecCSCheckNestedCode)
        return SecStaticCodeCheckValidity(code, flags, requirement) == errSecSuccess
    }

    private static func sha256(of file: URL) throws -> String {
        let handle = try FileHandle(forReadingFrom: file)
        defer { try? handle.close() }
        var hasher = SHA256()
        while let chunk = try handle.read(upToCount: 1 << 20), !chunk.isEmpty { hasher.update(data: chunk) }
        return hasher.finalize().map { String(format: "%02x", $0) }.joined()
    }

    @discardableResult
    private static func run(_ tool: String, _ arguments: [String]) -> Int32 {
        let process = Process()
        process.executableURL = URL(fileURLWithPath: tool)
        process.arguments = arguments
        do { try process.run() } catch { return -1 }
        process.waitUntilExit()
        return process.terminationStatus
    }

    /// Quits and opens the bundle at `path` once this process has exited.
    static func relaunch(_ path: String = Bundle.main.bundlePath) {
        let pid = ProcessInfo.processInfo.processIdentifier
        let process = Process()
        process.executableURL = URL(fileURLWithPath: "/bin/sh")
        // Launch Services may not have registered a bundle that just landed:
        // retry the open for a few seconds rather than staying closed.
        process.arguments = ["-c", """
            while /bin/kill -0 \(pid) 2>/dev/null; do /bin/sleep 0.2; done
            for attempt in 1 2 3 4 5 6 7 8 9 10; do /usr/bin/open "$0" && exit 0; /bin/sleep 1; done
            exit 1
            """, path]
        do { try process.run() } catch { return }
        NSApp.terminate(nil)
    }
}

/// Notices the bundle being replaced on disk (Homebrew, a manual copy, or the
/// in-app update): file-system events, no polling. One source watches the
/// Info.plist (a copy over the bundle writes or deletes it), one the folder
/// holding the app (Homebrew moves whole bundles, which the plist never sees).
/// After an event settles it reports the version now on disk when it differs
/// from the running one and the new bundle is complete.
@MainActor
final class BundleWatcher {
    var onNewVersion: (String) -> Void = { _ in }
    private var sources: [DispatchSourceFileSystemObject] = []
    private let bundle = Bundle.main.bundleURL
    private var plist: URL { bundle.appendingPathComponent("Contents/Info.plist") }
    private let running = Bundle.main.object(forInfoDictionaryKey: "CFBundleShortVersionString") as? String
    private var pending: DispatchWorkItem?

    func start() {
        sources.forEach { $0.cancel() }
        sources = []
        watch(bundle.deletingLastPathComponent().path, [.write, .rename, .delete])
        watch(plist.path, [.write, .delete, .rename, .attrib, .extend])
    }

    private func watch(_ path: String, _ mask: DispatchSource.FileSystemEvent) {
        let fd = open(path, O_EVTONLY)
        guard fd >= 0 else { return }  // Mid-replacement; the folder's source fires again.
        let source = DispatchSource.makeFileSystemObjectSource(fileDescriptor: fd, eventMask: mask, queue: .main)
        source.setEventHandler { [weak self] in
            MainActor.assumeIsolated { self?.changed() }
        }
        source.setCancelHandler { close(fd) }
        source.resume()
        sources.append(source)
    }

    /// Waits for the copy to settle, then re-arms on the new files and compares.
    private func changed() {
        pending?.cancel()
        let work = DispatchWorkItem { [weak self] in
            MainActor.assumeIsolated {
                guard let self else { return }
                self.start()
                self.check()
            }
        }
        pending = work
        DispatchQueue.main.asyncAfter(deadline: .now() + 2, execute: work)
    }

    private func check() {
        guard let data = try? Data(contentsOf: plist),
              let info = try? PropertyListSerialization.propertyList(from: data, format: nil) as? [String: Any],
              let version = info["CFBundleShortVersionString"] as? String, version != running,
              let executable = info["CFBundleExecutable"] as? String,
              FileManager.default.isExecutableFile(atPath: bundle.appendingPathComponent("Contents/MacOS/\(executable)").path)
        else { return }
        onNewVersion(version)
    }
}
