// SPDX-License-Identifier: GPL-3.0-or-later
// Detects a call on the earbuds without reading audio: some process records
// from an input while the earbuds are the default output or input. Limits are
// in docs/design/macos-menu.md (Calls).

import AppKit
import CoreAudio
import Foundation

@MainActor
final class CallMonitor {
    /// The earbuds' Bluetooth address ("aa-bb-cc-dd-ee-ff"), nil when not connected.
    var budsAddress: () -> String? = { nil }
    /// Reported once the change has lasted for the debounce time.
    var onCallChange: (Bool) -> Void = { _ in }
    /// Whether to sample media playback on every tick (for resuming from the case).
    var wantsMediaSamples: () -> Bool = { false }
    /// Each tick while wanted: whether media plays while the earbuds are the
    /// default output; nil when they are not, or it cannot be told.
    var onMediaSample: (Bool?) -> Void = { _ in }

    /// A call must last this long before switching, and be over this long
    /// before restoring, so short audio-route blips do not flip the mode.
    private let startDelay: TimeInterval = 3
    private let endDelay: TimeInterval = 5

    private var timer: Timer?
    private var observed = false
    private var observedSince = Date()
    private var reported = false

    func start() {
        timer?.invalidate()
        timer = Timer.scheduledTimer(withTimeInterval: 1, repeats: true) { [weak self] _ in
            MainActor.assumeIsolated { self?.tick() }
        }
    }

    func stop() {
        timer?.invalidate()
        timer = nil
        if reported {
            reported = false
            onCallChange(false)
        }
    }

    private func tick() {
        if wantsMediaSamples() { onMediaSample(mediaOnBuds()) }
        let now = Date()
        let active = isCallActive()
        if active != observed {
            observed = active
            observedSince = now
        }
        let delay = observed ? startDelay : endDelay
        if observed != reported, now.timeIntervalSince(observedSince) >= delay {
            reported = observed
            onCallChange(reported)
        }
    }

    /// Whether media plays with the earbuds as the default output.
    private func mediaOnBuds() -> Bool? {
        guard let address = budsAddress().map(Self.normalized), !address.isEmpty,
              let output = Self.defaultDevice(kAudioHardwarePropertyDefaultOutputDevice),
              let uid = Self.uid(of: output), Self.normalized(uid).contains(address) else { return nil }
        return Self.mediaIsPlaying()
    }

    private func isCallActive() -> Bool {
        guard let address = budsAddress().map(Self.normalized), !address.isEmpty else { return false }
        let budsInUse = [kAudioHardwarePropertyDefaultOutputDevice, kAudioHardwarePropertyDefaultInputDevice]
            .compactMap { Self.defaultDevice($0) }
            .compactMap { Self.uid(of: $0) }
            .contains { Self.normalized($0).contains(address) }
        guard budsInUse else { return false }
        return Self.someProcessRecords()
    }

    // MARK: CoreAudio

    static func normalized(_ text: String) -> String {
        text.lowercased().replacingOccurrences(of: ":", with: "-")
    }

    private static func defaultDevice(_ selector: AudioObjectPropertySelector) -> AudioObjectID? {
        var address = AudioObjectPropertyAddress(mSelector: selector, mScope: kAudioObjectPropertyScopeGlobal, mElement: kAudioObjectPropertyElementMain)
        var device = AudioObjectID(kAudioObjectUnknown)
        var size = UInt32(MemoryLayout<AudioObjectID>.size)
        let status = AudioObjectGetPropertyData(AudioObjectID(kAudioObjectSystemObject), &address, 0, nil, &size, &device)
        return status == noErr && device != kAudioObjectUnknown ? device : nil
    }

    private static func uid(of device: AudioObjectID) -> String? {
        var address = AudioObjectPropertyAddress(mSelector: kAudioDevicePropertyDeviceUID, mScope: kAudioObjectPropertyScopeGlobal, mElement: kAudioObjectPropertyElementMain)
        var uid: Unmanaged<CFString>?
        var size = UInt32(MemoryLayout<Unmanaged<CFString>?>.size)
        let status = AudioObjectGetPropertyData(device, &address, 0, nil, &size, &uid)
        guard status == noErr, let uid else { return nil }
        return uid.takeRetainedValue() as String
    }

    private static func objects(_ selector: AudioObjectPropertySelector, of object: AudioObjectID) -> [AudioObjectID] {
        var address = AudioObjectPropertyAddress(mSelector: selector, mScope: kAudioObjectPropertyScopeGlobal, mElement: kAudioObjectPropertyElementMain)
        var size: UInt32 = 0
        guard AudioObjectGetPropertyDataSize(object, &address, 0, nil, &size) == noErr, size > 0 else { return [] }
        var ids = [AudioObjectID](repeating: 0, count: Int(size) / MemoryLayout<AudioObjectID>.size)
        guard AudioObjectGetPropertyData(object, &address, 0, nil, &size, &ids) == noErr else { return [] }
        return ids
    }

    private static func flag(_ selector: AudioObjectPropertySelector, of object: AudioObjectID) -> Bool {
        var address = AudioObjectPropertyAddress(mSelector: selector, mScope: kAudioObjectPropertyScopeGlobal, mElement: kAudioObjectPropertyElementMain)
        var value: UInt32 = 0
        var size = UInt32(MemoryLayout<UInt32>.size)
        return AudioObjectGetPropertyData(object, &address, 0, nil, &size, &value) == noErr && value != 0
    }

    /// Whether a process other than OpenBuds plays audio without recording:
    /// media, as opposed to the call itself. Nil before macOS 14.2, where the
    /// audio processes cannot be listed.
    static func mediaIsPlaying() -> Bool? {
        guard #available(macOS 14.2, *) else { return nil }
        let me = ProcessInfo.processInfo.processIdentifier
        return objects(kAudioHardwarePropertyProcessObjectList, of: AudioObjectID(kAudioObjectSystemObject)).contains { process in
            flag(kAudioProcessPropertyIsRunningOutput, of: process)
                && !flag(kAudioProcessPropertyIsRunningInput, of: process)
                && pid(of: process) != me
        }
    }

    /// The apps playing audio without recording, for the log ("com.apple.Music").
    static func mediaApps() -> [String] {
        guard #available(macOS 14.2, *) else { return [] }
        let me = ProcessInfo.processInfo.processIdentifier
        return objects(kAudioHardwarePropertyProcessObjectList, of: AudioObjectID(kAudioObjectSystemObject)).compactMap { process in
            guard flag(kAudioProcessPropertyIsRunningOutput, of: process), !flag(kAudioProcessPropertyIsRunningInput, of: process) else { return nil }
            let pid = pid(of: process)
            guard pid != me else { return nil }
            return NSRunningApplication(processIdentifier: pid)?.bundleIdentifier ?? "pid \(pid)"
        }
    }

    @available(macOS 14.2, *)
    private static func pid(of process: AudioObjectID) -> pid_t {
        var address = AudioObjectPropertyAddress(mSelector: kAudioProcessPropertyPID, mScope: kAudioObjectPropertyScopeGlobal, mElement: kAudioObjectPropertyElementMain)
        var value: pid_t = 0
        var size = UInt32(MemoryLayout<pid_t>.size)
        return AudioObjectGetPropertyData(process, &address, 0, nil, &size, &value) == noErr ? value : 0
    }

    /// Whether any process is recording. macOS 14.2+ lists the audio
    /// processes; before that, any input device running counts.
    private static func someProcessRecords() -> Bool {
        if #available(macOS 14.2, *) {
            return objects(kAudioHardwarePropertyProcessObjectList, of: AudioObjectID(kAudioObjectSystemObject))
                .contains { flag(kAudioProcessPropertyIsRunningInput, of: $0) }
        }
        guard let input = defaultDevice(kAudioHardwarePropertyDefaultInputDevice) else { return false }
        return flag(kAudioDevicePropertyDeviceIsRunningSomewhere, of: input)
    }
}
