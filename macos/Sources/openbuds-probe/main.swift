// SPDX-License-Identifier: GPL-3.0-or-later
// Probe for soundcore earbuds (docs/research/probe-plan.md). `list` and
// `watch` are read-only: they send nothing but the state request
// 08 ee 00 00 00 01 01 0a 00 02 and print what the earbuds answer or push.
// `set` is the field test of the sound modes command: without --allow-write
// it only prints the packet it would send. Serial numbers, device names and
// Bluetooth addresses are masked in the output, and so is the serial number
// in fixed-layout state packets (any long run of letters and digits) and in
// the 01 05 answer.

import AppKit
import Foundation
import IOBluetooth
import OpenBudsBluetooth
import OpenBudsKit

setvbuf(stdout, nil, _IOLBF, 0)
Responsibility.disclaimIfNeeded()

let usage = """
usage: openbuds-probe list
       openbuds-probe watch [--device N] [--seconds S] [--poll S] [--reset-link] [--dump]
       openbuds-probe query [--device N] [--reset-link]
       openbuds-probe set [--device N] [--mode nc|transparency|normal] [--level 1-5] [--allow-write]
       openbuds-probe set [--device N] --wearing on|off|<hex byte> [--allow-write] [--dump]

  list     paired earbuds that look supported, with their index, and whether
           this program may use Bluetooth
  watch    open the control channel, request the state once, then print every
           packet for S seconds (default 120). --poll S repeats the state
           request every S seconds (default: only at start and end).
           --reset-link reconnects the earbuds' link before opening the
           channel (audio drops for a few seconds).
           --dump prints every state packet in full hex and, from the
           second one on, a byte-by-byte diff against the one before it.
  query    send read-only requests that may report settings the state
           does not (wear detection on a related model, extended info) and
           print every answer in full hex, 2 s apart. Liberty Buds 2 only.
  set      read the state, build the sound modes packet with the given mode
           and noise cancelling level (unchanged when left out), print it,
           and send it only with --allow-write; then read the state back.
           Without --mode and --level it sends the current state (no change).
           --wearing instead builds the wearing detection ("Pause when
           removed") packet 01 81 with 01 (on), 00 (off) or the given byte,
           with the same dry run and --allow-write; RESULT compares the
           setting the state reports afterwards. Liberty Buds 2 only.
           --dump prints every packet body in full hex and a byte-by-byte
           diff of the state before and after the write.
"""

func option(_ name: String, _ fallback: Int) -> Int {
    let args = CommandLine.arguments
    if let i = args.firstIndex(of: name), i + 1 < args.count, let v = Int(args[i + 1]) { return v }
    return fallback
}

func displayName(_ device: IOBluetoothDevice) -> String {
    let name = device.name ?? ""
    // Default names only ("soundcore <product>"); a custom name may identify the owner.
    let isDefault = DeviceCatalog.all.flatMap(\.names).contains {
        name.caseInsensitiveCompare("soundcore \($0)") == .orderedSame || name.caseInsensitiveCompare($0) == .orderedSame
    }
    return isDefault ? name : "<custom name>"
}

func describe(_ profile: DeviceProfile) -> String {
    switch profile.support {
    case .verified: return "\(profile.modelCode) \(profile.displayName) (tested)"
    case .unverified: return "\(profile.modelCode) \(profile.displayName) (untested: read-only unless --allow-write)"
    case .unknown: return "\(profile.modelCode) (not in OpenBuds' list: read-only)"
    }
}

/// A fixed-layout state body with every serial-number-like run masked: any
/// run of 12 or more ASCII letters and digits (serial numbers are 16; the
/// firmware strings contain dots). The first four characters of a run (the
/// model number) stay, the rest become "x".
func maskedFixedState(_ body: [UInt8]) -> [UInt8] {
    func isAlnum(_ b: UInt8) -> Bool { (0x30...0x39).contains(b) || (0x41...0x5A).contains(b) || (0x61...0x7A).contains(b) }
    var out = body
    var i = 0
    while i < out.count {
        var j = i
        while j < out.count && isAlnum(out[j]) { j += 1 }
        if j - i >= 12 { for k in (i + 4)..<j { out[k] = 0x78 } }
        i = max(j, i + 1)
    }
    return out
}

func timestamp() -> String {
    let f = DateFormatter()
    f.dateFormat = "HH:mm:ss.SSS"
    return f.string(from: Date())
}

func describe(_ entry: TLVEntry) -> String {
    if BudsState.identifyingTypes.contains(entry.type) {
        return String(format: "%3d len %2d  <masked>", entry.type, entry.value.count)
    }
    let ascii = entry.value.allSatisfy { $0 >= 0x20 && $0 < 0x7F } && entry.value.count > 1
        ? "  \"\(String(decoding: entry.value, as: UTF8.self))\"" : ""
    return String(format: "%3d len %2d  ", entry.type, entry.value.count) + Hex.encode(entry.value, separator: " ") + ascii
}

func flag(_ name: String) -> Bool { CommandLine.arguments.contains(name) }

func stringOption(_ name: String) -> String? {
    let args = CommandLine.arguments
    guard let i = args.firstIndex(of: name), i + 1 < args.count else { return nil }
    return args[i + 1]
}

func modeName(_ mode: ListeningMode?) -> String {
    switch mode {
    case .noiseCanceling: return "noise cancelling"
    case .transparency: return "transparency"
    case .normal: return "normal"
    case nil: return "?"
    }
}

func reading(_ state: BudsState) -> String {
    let fmt = { (b: Battery?) in b.map { "\($0.percent)%\($0.isCharging ? " charging" : "")" } ?? "?" }
    return "left \(fmt(state.left)), right \(fmt(state.right)), case \(fmt(state.caseBattery)), mode \(modeName(state.listeningMode)), ANC level \(state.noiseCancelingLevel.map(String.init) ?? "?")"
}

/// Describes a push the probe can decode.
func describePush(_ packet: Packet, profile: DeviceProfile) -> String? {
    switch packet.command {
    case .soundModesUpdate:
        guard let modes = SoundModes(body: packet.body, layout: profile.soundModes) else { return nil }
        return "sound modes: \(modeName(modes.mode)), ANC level \(modes.noiseCancelingLevel.map(String.init) ?? "?")"
    case .batteryUpdate where packet.body.count >= 2 && profile.support != .unknown:
        let pct = { (b: UInt8) in profile.battery.percent(b).map { "\($0)%" } ?? "unknown" }
        let caseText = profile.batteryPushHasCase && packet.body.count >= 3 ? ", case \(pct(packet.body[2]))" : ""
        return "battery: left \(pct(packet.body[0])), right \(pct(packet.body[1]))" + caseText
    case .wearUpdate where packet.body.count == 2:
        return "ear event (not decoded)"
    case .setWearingDetection where packet.body.isEmpty:
        return "acknowledged the wearing detection command"
    case .setSoundModes where packet.body.isEmpty:
        return "acknowledged the sound modes command"
    default:
        return nil
    }
}

/// --dump: a state body with what identifies the earbuds masked: the
/// values of the identifying TLV entries (serial number and the like)
/// become "x", and so does any serial-number-like run elsewhere.
func maskedStateBody(_ body: [UInt8]) -> [UInt8] {
    var out = body
    var i = 0
    while i + 1 < out.count {
        let type = out[i]
        let length = Int(out[i + 1])
        guard i + 2 + length <= out.count else { break }
        if BudsState.identifyingTypes.contains(type) {
            for k in (i + 2)..<(i + 2 + length) { out[k] = 0x78 }
        }
        i += 2 + length
    }
    return maskedFixedState(out)
}

/// --dump: the state body in full hex, masked.
func dumpBody(_ body: [UInt8], profile: DeviceProfile) -> String {
    Hex.encode(maskedStateBody(body), separator: " ")
}

/// --dump: every byte that differs between two state bodies, with its TLV
/// entry. Compares the masked bodies, so masked bytes never show.
func printDiff(_ before: [UInt8], _ after: [UInt8], profile: DeviceProfile) {
    let changes = TLV.byteDiff(maskedStateBody(before), maskedStateBody(after))
    guard !changes.isEmpty else { print("      byte diff: none (\(after.count) bytes, identical)"); return }
    print("      byte diff: \(changes.count) byte(s) differ (before \(before.count), after \(after.count) bytes)")
    for c in changes {
        let hex = { (b: UInt8?) in b.map { String(format: "%02x", $0) } ?? "--" }
        var place = "not TLV"
        if let type = c.entryType {
            switch c.part {
            case .type: place = "entry \(type) (0x\(String(format: "%02x", type))) type byte"
            case .length: place = "entry \(type) (0x\(String(format: "%02x", type))) length byte"
            case .value(let k): place = "entry \(type) (0x\(String(format: "%02x", type))) value[\(k)]"
            case nil: break
            }
        }
        print("      offset \(c.offset): \(hex(c.before)) -> \(hex(c.after))  \(place)")
    }
}

/// Waits for the Bluetooth permission, prompting once if macOS has not asked yet.
func ensureBluetoothAccess() {
    if BluetoothAccess.current == .notDetermined {
        print("Asking macOS for Bluetooth access; answer the prompt (Allow).")
        BluetoothAccess.requestIfNeeded()
        let deadline = Date().addingTimeInterval(60)
        while BluetoothAccess.current == .notDetermined && Date() < deadline {
            RunLoop.main.run(until: Date().addingTimeInterval(0.2))
        }
    }
    switch BluetoothAccess.current {
    case .allowed:
        return
    case .notDetermined:
        print("Bluetooth access: no answer to the prompt. Run again and choose Allow.")
    case .denied, .restricted:
        print("Bluetooth access: denied for openbuds-probe. Turn it on in System Settings > Privacy & Security > Bluetooth, then run again.")
    }
    exit(1)
}

let menuBarAppRunning = NSRunningApplication.runningApplications(withBundleIdentifier: "io.github.micheledg.openbuds").contains { !$0.isTerminated }

/// Picks the connected earbuds at --device, or exits with a message.
func connectedEarbuds() -> IOBluetoothDevice {
    let index = option("--device", 0)
    ensureBluetoothAccess()
    if menuBarAppRunning {
        print("The OpenBuds menu bar app is running and holds the control channel. Quit it (menu > Quit), then run again.")
        exit(1)
    }
    let candidates = Earbuds.pairedCandidates()
    guard index < candidates.count else { print("No earbuds at index \(index). Run: openbuds-probe list"); exit(1) }
    let device = candidates[index]
    guard device.isConnected() else { print("The earbuds are paired but not connected. Connect them in Bluetooth settings."); exit(1) }
    return device
}

/// Opens the channel, pumping the main run loop until it completes; exits on failure.
func openOrExit(_ connection: RFCOMMConnection, resetLink: Bool) {
    func attempt(_ resetLink: Bool) -> Result<Void, ConnectionError> {
        var result: Result<Void, ConnectionError>?
        connection.open(resetLink: resetLink) { result = $0 }
        while result == nil { RunLoop.main.run(until: Date().addingTimeInterval(0.1)) }
        return result!
    }
    var outcome = attempt(resetLink)
    // One quick retry covers a channel the earbuds were still releasing.
    if case .failure(let error) = outcome, case .openFailed = error {
        print("\(timestamp())  \(error) Retrying in 2 s.")
        RunLoop.main.run(until: Date().addingTimeInterval(2))
        outcome = attempt(false)
    }
    if case .failure(let error) = outcome {
        print("\(error)")
        if case .timedOut(.channelOpen) = error, !resetLink {
            print("  - Run again with --reset-link to reconnect the earbuds' link once.")
        }
        error.hints.forEach { print("  - \($0)") }
        exit(1)
    }
}

let args = CommandLine.arguments
guard args.count >= 2 else { print(usage); exit(2) }

switch args[1] {
case "list":
    print("Bluetooth access: \(BluetoothAccess.current)")
    let candidates = Earbuds.pairedCandidates()
    if candidates.isEmpty { print("No paired earbuds found. Pair your soundcore earbuds with this Mac first.") }
    for (i, d) in candidates.enumerated() {
        let channel = Earbuds.controlChannelID(d).map { "yes (channel \($0))" } ?? "not in cached SDP records"
        print("[\(i)] \(displayName(d))  connected: \(d.isConnected() ? "yes" : "no")  control service: \(channel)  model: \(describe(Earbuds.profile(for: d)))")
    }
    exit(0)

case "watch":
    let seconds = option("--seconds", 120)
    let poll = option("--poll", 0)
    let device = connectedEarbuds()

    let connection = RFCOMMConnection(device: device)
    let profile = Earbuds.profile(for: device)
    connection.profile = profile
    print("model: \(describe(profile))")
    var previous: [UInt8: [UInt8]] = [:]
    var stateCount = 0
    let dump = flag("--dump")
    var previousBody: [UInt8]?

    connection.onPacket = { packet in
        print("\(timestamp())  <- \(packet.command)  \(packet.body.count) bytes")
        if packet.command.group == 0x0B {
            print("      body masked (multipoint packets carry other devices' addresses)")
            return
        }
        if packet.command == .serialNumberAndFirmware {
            print("      body masked (carries the serial number)")
            return
        }
        if dump, packet.command == .requestState {
            print("      dump 01 01 (\(packet.body.count) bytes): " + dumpBody(packet.body, profile: profile))
            if let previousBody { printDiff(previousBody, packet.body, profile: profile) }
            previousBody = packet.body
        }
        if packet.command == .requestState, profile.stateLayout != .tlv {
            stateCount += 1
            print("      state, \(profile.stateLayout == .tlvIfPlausible ? "unknown" : "fixed") layout, serial masked:")
            print("      raw: " + Hex.encode(maskedFixedState(packet.body), separator: " "))
            if let state = BudsState(stateBody: packet.body, profile: profile) { print("      reading: " + reading(state)) }
            return
        }
        if packet.command == .requestState, let state = BudsState(stateBody: packet.body) {
            stateCount += 1
            if previous.isEmpty {
                print("      state as TLV, \(state.entries.count) entries:")
                state.entries.forEach { print("      " + describe($0)) }
            } else {
                let changed = state.entries.filter { previous[$0.type] != $0.value }
                print(changed.isEmpty ? "      state unchanged" : "      changed entries:")
                changed.forEach { print("      " + describe($0)) }
            }
            for e in state.entries { previous[e.type] = e.value }
            print("      reading: " + reading(state))
        } else if let text = describePush(packet, profile: profile) {
            print("      " + text + "  (raw: " + Hex.encode(packet.body, separator: " ") + ")")
        } else if let entries = TLV.parse(packet.body), !entries.isEmpty, !packet.body.isEmpty {
            print("      as TLV:")
            entries.forEach { print("      " + describe($0)) }
            print("      raw: " + Hex.encode(packet.body, separator: " "))
        } else {
            print("      raw: " + Hex.encode(packet.body, separator: " "))
        }
    }
    connection.onClose = {
        print("\(timestamp())  control channel closed by the earbuds")
        exit(1)
    }

    func requestState() {
        do {
            try connection.send(Packet(direction: .outbound, command: .requestState))
            print("\(timestamp())  -> 01 01  state request")
        } catch {
            print("\(timestamp())  send failed: \(error)")
        }
    }

    connection.onLog = { print("\(timestamp())  \($0)") }

    openOrExit(connection, resetLink: flag("--reset-link"))
    print("\(timestamp())  control channel open; watching for \(seconds) s. Use the earbuds now.")
    requestState()
    let end = Date().addingTimeInterval(TimeInterval(seconds))
    var nextPoll = poll > 0 ? Date().addingTimeInterval(TimeInterval(poll)) : Date.distantFuture
    while Date() < end {
        RunLoop.main.run(until: min(end, nextPoll, Date().addingTimeInterval(0.5)))
        if Date() >= nextPoll {
            requestState()
            nextPoll = Date().addingTimeInterval(TimeInterval(poll))
        }
    }
    requestState()
    RunLoop.main.run(until: Date().addingTimeInterval(2))
    print("\(timestamp())  done; \(stateCount) state packets received")
    connection.close()
    exit(0)

case "query":
    // Read-only requests that may carry the wearing detection setting
    // (probe-plan step 2d). Nothing here changes a setting.
    let device = connectedEarbuds()
    let connection = RFCOMMConnection(device: device)
    let profile = Earbuds.profile(for: device)
    connection.profile = profile
    print("model: \(describe(profile))")
    guard profile.support == .verified else {
        print("query is only built for the Liberty Buds 2; nothing sent.")
        exit(1)
    }
    connection.onPacket = { packet in
        print("\(timestamp())  <- \(packet.command)  \(packet.body.count) bytes")
        if packet.command.group == 0x0B || packet.command == .serialNumberAndFirmware {
            print("      body masked")
        } else if packet.command == .requestState {
            print("      dump 01 01: " + dumpBody(packet.body, profile: profile))
        } else if packet.command == Command(0x05, 0x01) {
            // May carry the serial number: long letter and digit runs masked.
            print("      dump (serial-like runs masked): " + Hex.encode(maskedFixedState(packet.body), separator: " "))
        } else if !packet.body.isEmpty {
            print("      dump: " + Hex.encode(packet.body, separator: " "))
        }
    }
    connection.onClose = {
        print("\(timestamp())  control channel closed by the earbuds")
        exit(1)
    }
    connection.onLog = { print("\(timestamp())  \($0)") }
    openOrExit(connection, resetLink: flag("--reset-link"))
    WritePolicy.probeQueriesEnabled = true
    let queries = [ProbeQuery(packet: Packet(direction: .outbound, command: .requestState), label: "01 01: state")]
        + WritePolicy.probeQueries
    for q in queries {
        do {
            try connection.send(q.packet)
            print("\(timestamp())  -> \(Hex.encode(q.packet.bytes(), separator: " "))  (\(q.label))")
        } catch {
            print("\(timestamp())  -> \(q.label): send failed: \(error)")
        }
        RunLoop.main.run(until: Date().addingTimeInterval(2))
    }
    WritePolicy.probeQueriesEnabled = false
    print("\(timestamp())  done. A request with no <- line after it got no answer.")
    connection.close()
    exit(0)

case "set":
    let modeArg = stringOption("--mode")
    let levelArg = option("--level", 0)
    let modeChoice: ListeningMode?
    switch modeArg {
    case nil: modeChoice = nil
    case "nc": modeChoice = .noiseCanceling
    case "transparency": modeChoice = .transparency
    case "normal": modeChoice = .normal
    default: print("--mode must be nc, transparency or normal"); exit(2)
    }
    if CommandLine.arguments.contains("--level") && !(1...5).contains(levelArg) { print("--level must be 1 to 5"); exit(2) }
    let allowWrite = flag("--allow-write")
    let device = connectedEarbuds()
    let connection = RFCOMMConnection(device: device)
    let profile = Earbuds.profile(for: device)
    connection.profile = profile
    print("model: \(describe(profile))")
    if profile.support == .unknown {
        print("This model is not known to OpenBuds; the probe never writes to it. Run watch and share the log instead.")
        exit(1)
    }
    var state: BudsState?
    var wearingAcknowledged = false
    let dump = flag("--dump")
    var lastStateBody: [UInt8]?
    connection.onPacket = { packet in
        if packet.command == .setWearingDetection && packet.body.isEmpty { wearingAcknowledged = true }
        let masked = packet.command.group == 0x0B || packet.command == .serialNumberAndFirmware
        let text = masked ? "body masked" : (describePush(packet, profile: profile) ?? "")
        print("\(timestamp())  <- \(packet.command)  \(packet.body.count) bytes  \(text)")
        if packet.command == .requestState { lastStateBody = packet.body }
        if dump, !masked, !packet.body.isEmpty {
            let raw = packet.command == .requestState ? dumpBody(packet.body, profile: profile) : Hex.encode(packet.body, separator: " ")
            print("      dump: " + raw)
        }
        state = (state ?? BudsState()).applying(packet, profile: profile) ?? state
    }
    connection.onClose = {
        print("\(timestamp())  control channel closed by the earbuds")
        exit(1)
    }
    func readState(_ label: String) -> BudsState? {
        state = nil
        do {
            try connection.send(Packet(direction: .outbound, command: .requestState))
        } catch {
            print("\(timestamp())  send failed: \(error)")
            return nil
        }
        let deadline = Date().addingTimeInterval(3)
        while state == nil && Date() < deadline { RunLoop.main.run(until: Date().addingTimeInterval(0.1)) }
        if let state {
            let modes = state.soundModes.map { Hex.encode($0.bytes, separator: " ") } ?? "?"
            print("\(timestamp())  \(label): \(reading(state))")
            print("      sound modes entries: 36 = \(entry(state, 36)), 37 = \(entry(state, 37)), 38 = \(entry(state, 38)); body \(modes)")
        } else {
            print("\(timestamp())  \(label): no state answer within 3 s")
        }
        return state
    }
    func entry(_ state: BudsState, _ type: UInt8) -> String {
        state.entries.first { $0.type == type }.map { Hex.encode($0.value, separator: " ") } ?? "-"
    }

    openOrExit(connection, resetLink: flag("--reset-link"))
    if let wearing = stringOption("--wearing") {
        let byte: UInt8
        switch wearing {
        case "on": byte = 0x01
        case "off": byte = 0x00
        default:
            guard let b = UInt8(wearing, radix: 16), b <= 2 else { print("--wearing must be on, off, 00, 01 or 02"); exit(2) }
            byte = b
        }
        guard profile.support == .verified else {
            print("The wearing detection write is only built for the Liberty Buds 2; nothing sent.")
            exit(1)
        }
        guard let before = readState("before") else { exit(1) }
        let beforeBody = lastStateBody
        var wearingAfter: Bool?
        func onOff(_ value: Bool?) -> String { value.map { $0 ? "on" : "off" } ?? "not reported" }
        print("      wearing detection before: \(onOff(before.wearingDetection)) (state entry 27, byte 1)")
        let packet = WritePolicy.wearingDetectionPacket(byte: byte)
        print("\(timestamp())  packet: \(Hex.encode(packet.bytes(), separator: " "))  (wearing detection byte \(String(format: "%02x", byte)))")
        guard allowWrite else {
            print("Dry run: add --allow-write to send it.")
            connection.close()
            exit(0)
        }
        WritePolicy.fieldTestOverride = true
        do {
            try connection.send(packet)
            print("\(timestamp())  -> 01 81  sent")
        } catch {
            print("\(timestamp())  send failed: \(error)")
            exit(1)
        }
        WritePolicy.fieldTestOverride = false
        RunLoop.main.run(until: Date().addingTimeInterval(3))
        if let after = readState("after") {
            print("      wearing detection after: \(onOff(after.wearingDetection)) (state entry 27, byte 1)")
            wearingAfter = after.wearingDetection
            if dump, let beforeBody, let afterBody = lastStateBody {
                print("      01 01 body before vs after:")
                printDiff(beforeBody, afterBody, profile: profile)
            }
        }
        let expected: Bool? = byte <= 1 ? byte == 1 : nil
        if let expected, let wearingAfter {
            print(wearingAfter == expected
                ? "RESULT: the earbuds now report \(onOff(wearingAfter)), as sent."
                : "RESULT: the earbuds still report \(onOff(wearingAfter)); the write did not take.")
        } else if wearingAcknowledged {
            print("RESULT: acknowledged, but the state does not report the setting; check it by ear.")
        } else {
            print("RESULT: no acknowledgement within 3 s; the setting is probably unchanged.")
        }
        connection.close()
        exit(0)
    }
    guard let before = readState("before"), let current = before.soundModes else {
        print("Could not read the sound modes from the state; nothing sent. On models other than the Liberty Buds 2, switch the mode once on the earbuds while this runs so they push it, or run watch first.")
        exit(1)
    }
    var target = current
    if let modeChoice { target = target.with(mode: modeChoice) }
    if levelArg != 0 {
        if target.mode != .noiseCanceling {
            print("Note: the earbuds are expected to ignore the level outside noise cancelling mode.")
        }
        target = target.with(noiseCancelingLevel: levelArg)
    }
    let packet = target.setPacket()
    let change = target == current ? "no change: the earbuds are already in this state" : "\(modeName(current.mode)) level \(current.noiseCancelingLevel ?? 0) -> \(modeName(target.mode)) level \(target.noiseCancelingLevel ?? 0)"
    print("\(timestamp())  packet: \(Hex.encode(packet.bytes(), separator: " "))  (\(change))")
    guard allowWrite else {
        print("Dry run: add --allow-write to send it.")
        connection.close()
        exit(0)
    }
    WritePolicy.fieldTestOverride = true
    // --allow-write is the explicit opt-in for an untested model too.
    if profile.support == .unverified { WritePolicy.untestedControlsEnabled = [profile.modelCode] }
    do {
        try connection.send(packet)
        print("\(timestamp())  -> 06 81  sent")
    } catch {
        print("\(timestamp())  send failed: \(error)")
        exit(1)
    }
    WritePolicy.fieldTestOverride = false
    WritePolicy.untestedControlsEnabled = []
    // Print what the earbuds answer or push for 3 s, then read the state back.
    RunLoop.main.run(until: Date().addingTimeInterval(3))
    if let after = readState("after") {
        let ok = after.listeningMode == target.mode && (target.mode != .noiseCanceling || after.noiseCancelingLevel == target.noiseCancelingLevel)
        print(ok ? "RESULT: the state matches the packet." : "RESULT: the state does not match the packet.")
    }
    connection.close()
    exit(0)

default:
    print(usage)
    exit(2)
}
