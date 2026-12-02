// SPDX-License-Identifier: GPL-3.0-or-later
// macOS charges a command-line tool's privacy access (Bluetooth included) to
// the app that launched it. Terminal.app declares no Bluetooth usage
// description, so macOS can never ask on its behalf and silently denies the
// channel open. The probe therefore re-launches itself as its own
// "responsible" process; its embedded Info.plist carries the usage
// description, so macOS asks for openbuds-probe by name. The same technique
// is used by LLDB and Qt Creator.

import Darwin
import Foundation

enum Responsibility {
    private static let marker = "OPENBUDS_PROBE_DISCLAIMED"

    /// Re-executes the probe with responsibility disclaimed and exits with
    /// the child's status. Returns only in the child, or when the private
    /// call is unavailable (then the probe runs as before).
    static func disclaimIfNeeded() {
        if getenv(marker) != nil { return }
        typealias Disclaim = @convention(c) (UnsafeMutablePointer<posix_spawnattr_t?>, Int32) -> Int32
        guard let symbol = dlsym(UnsafeMutableRawPointer(bitPattern: -2), "responsibility_spawnattrs_setdisclaim") else { return }
        let disclaim = unsafeBitCast(symbol, to: Disclaim.self)

        var attributes: posix_spawnattr_t?
        posix_spawnattr_init(&attributes)
        defer { posix_spawnattr_destroy(&attributes) }
        guard disclaim(&attributes, 1) == 0 else { return }

        let path = Bundle.main.executablePath ?? CommandLine.arguments[0]
        setenv(marker, "1", 1)
        let argv = CommandLine.arguments.map { strdup($0) } + [nil]
        defer { argv.forEach { free($0) } }
        var pid: pid_t = 0
        let status = posix_spawn(&pid, path, nil, &attributes, argv, environ)
        guard status == 0 else {
            unsetenv(marker)
            return
        }
        // Ctrl-C reaches both processes; the parent just waits for the child.
        signal(SIGINT, SIG_IGN)
        var result: Int32 = 0
        while waitpid(pid, &result, 0) == -1 && errno == EINTR {}
        if result & 0x7F == 0 { exit((result >> 8) & 0xFF) }
        exit(128 + (result & 0x7F))
    }
}
