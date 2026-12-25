// SPDX-License-Identifier: GPL-3.0-or-later
// Probe for soundcore earbuds (docs/research/probe-plan.md). `list` and
// `watch` are read-only: they send nothing but the state request
// 08 ee 00 00 00 01 01 0a 00 02 and print what the earbuds answer or push.
// `set` is the field test of the sound modes command: without --allow-write
// it only prints the packet it would send. Serial numbers, device names and
// Bluetooth addresses are masked in the output, and so is the serial number
// in fixed-layout state packets (any long run of letters and digits) and in
// the 01 05 answer. Multipoint (0b) packets are printed only as "device N"
// labels and name lengths, never an address, a name or raw bytes.
// `devices` is read-only; `send` is the guarded write of probe-plan step 4.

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
       openbuds-probe devices [--device N]
       openbuds-probe send [--device N] <write> [--allow-write] [--dump]
       openbuds-probe switch <method> [--device N] [--allow-write]
       openbuds-probe session [<trial> ...] [--device N] [--allow-write]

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
  devices  read-only: ask for the remembered devices (0b 01) and the active
           one (0b 02) and print them masked: "device 1", "device 2", …,
           connected or not, name length; says which one is this Mac.
  send     one write of the vendor-app field test (probe-plan step 4), built
           from the state, printed, and sent only with --allow-write; then
           the state (or device list) is read back and RESULT says whether
           it took. Liberty Buds 2 only. <write> is one of:
             find left|right|both|stop
             tone tap|low-battery|wearing on|off
             switch wearing|game on|off
             touch left|right single|double|triple|long <action> [--one-bud <action>]
                   actions: volume-up volume-down previous next ambient
                   assistant play-pause none; --one-bud defaults to the
                   current value
             auto-off 10|20|30|60|never
             sensitivity low|medium|high
             device disconnect|connect <N>   (N from `devices`; never this Mac)
             eq signature|vocals|bass|calm|balanced   (equalizer preset)
             eq custom <g1,…,g8>   (custom curve: gains in dB at 100, 200,
                   400, 800, 1600, 3200, 6400 and 12800 Hz, -6 to 6 in 0.5
                   steps; untested, so --allow-write also lifts the
                   field-test gate for this one write; RESULT also compares
                   the filters the earbuds report in entry 52)
  switch   field test of moving the audio to the other connected device and
           of disconnecting this Mac (probe-plan step 6). Reads the device
           list and the active source, prints the plan, runs it only with
           --allow-write, then reads both again. <method> is one of:
             reconnect      connect request to the other device, still connected
             bounce-other   disconnect the other device, connect it 3 s later
             bounce-self    the earbuds disconnect this Mac, which reconnects 3 s later
             drop-self      the earbuds disconnect this Mac, which reconnects 10 s later
             close-link     this Mac closes its own link, and reopens it 10 s later
  session  guided field test of everything OpenBuds has not tried on the
           Liberty Buds 2 yet (probe-plan step 8), about ten minutes. For
           each trial: writes, reads back, asks what you notice, puts the
           earbuds back, and prints a report at the end. Ctrl-C puts them
           back too. Without --allow-write it prints the packets only.
           <trial>: long-press wind adaptive volume-limit equalizer
           (default: all)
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

/// Labels for multipoint addresses, stable for one run.
nonisolated(unsafe) var deviceLabels = Multipoint.Labels()

/// A multipoint packet body, masked.
func describeMultipoint(_ packet: Packet) -> String {
    Multipoint.describe(packet, labels: &deviceLabels)
}

/// This Mac's Bluetooth address bytes, for telling it apart in the device list.
func hostAddress() -> [UInt8]? {
    guard let text = IOBluetoothHostController.default()?.addressAsString() else { return nil }
    let bytes = text.split(whereSeparator: { $0 == "-" || $0 == ":" }).compactMap { UInt8($0, radix: 16) }
    return bytes.count == 6 ? bytes : nil
}

func isHost(_ address: [UInt8]) -> Bool {
    guard let host = hostAddress() else { return false }
    return address == host || address == host.reversed()
}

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

/// State entry 52: the equalizer filters the earbuds applied.
func describeFilters(_ v: [UInt8]?) -> String {
    guard let v else { return "not reported" }
    guard let filters = Equalizer.filters(countAndFilters: v) else { return "not parsed: " + Hex.encode(v, separator: " ") }
    return "\(filters.count) filter(s): " + filters.map { String(format: "type %d %+.1f dB %.0f Hz Q %.2f", $0.type, $0.gainDb, $0.hz, $0.q) }.joined(separator: "; ")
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
            print("      " + describeMultipoint(packet))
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
        if packet.command.group == 0x0B {
            print("      " + describeMultipoint(packet))
        } else if packet.command == .serialNumberAndFirmware {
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
        let text = packet.command.group == 0x0B ? describeMultipoint(packet)
            : masked ? "body masked" : (describePush(packet, profile: profile) ?? "")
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

case "devices", "send":
    let isSend = args[1] == "send"
    let allowWrite = flag("--allow-write")
    let dump = flag("--dump")
    // Positional words after `send`, without the options and their values.
    var words: [String] = []
    do {
        var i = 2
        let valued: Set<String> = ["--device", "--one-bud"]
        while i < args.count {
            if valued.contains(args[i]) { i += 2; continue }
            if !args[i].hasPrefix("--") { words.append(args[i]) }
            i += 1
        }
    }
    func usageExit(_ text: String) -> Never { print(text); print(usage); exit(2) }
    func onOff(_ w: String?) -> Bool {
        switch w { case "on": return true; case "off": return false; default: usageExit("expected on or off") }
    }
    func touchAction(_ w: String?) -> UInt8 {
        guard let w, let v = SettingsWrite.touchActions[w] else { usageExit("unknown touch action \(w ?? "")") }
        return v
    }
    // Everything except `touch` (needs the state) and `device` (needs the list) is built now.
    var planned: SettingsWrite?
    var touchSide: SettingsWrite.Side?
    var touchGesture: SettingsWrite.Gesture?
    var deviceAction: String?
    var deviceNumber = 0
    let eqNames: [String: UInt16] = ["signature": 0, "vocals": 1, "bass": 2, "calm": 3, "balanced": 4]
    var eqPreset: UInt16?
    var eqCustom: [Float]?
    if isSend {
        switch words.first {
        case "find":
            switch words.dropFirst().first {
            case "left": planned = .findEarbuds(left: true, right: false)
            case "right": planned = .findEarbuds(left: false, right: true)
            case "both": planned = .findEarbuds(left: true, right: true)
            case "stop": planned = .findEarbuds(left: false, right: false)
            default: usageExit("find takes left, right, both or stop")
            }
        case "tone":
            let tones: [String: SettingsWrite.Tone] = ["tap": .tap, "low-battery": .lowBattery, "wearing": .wearing]
            guard words.count == 3, let t = tones[words[1]] else { usageExit("tone takes tap, low-battery or wearing, then on or off") }
            planned = .tone(t, on: onOff(words[2]))
        case "switch":
            let switches: [String: SettingsWrite.Switch] = ["wearing": .wearing, "game": .game]
            guard words.count == 3, let sw = switches[words[1]] else { usageExit("switch takes wearing or game, then on or off") }
            planned = .featureSwitch(sw, on: onOff(words[2]))
        case "touch":
            let gestures: [String: SettingsWrite.Gesture] = ["single": .single, "double": .double, "triple": .triple, "long": .long]
            guard words.count == 4, let side = SettingsWrite.Side.allCases.first(where: { "\($0)" == words[1] }), let g = gestures[words[2]] else {
                usageExit("touch takes left or right, a gesture and an action")
            }
            _ = touchAction(words[3])
            touchSide = side
            touchGesture = g
        case "auto-off":
            switch words.dropFirst().first {
            case "never": planned = .autoPowerOff(minutes: nil)
            case let w?: guard let m = Int(w), SettingsWrite.autoPowerOffMinutes.contains(m) else { usageExit("auto-off takes 10, 20, 30, 60 or never") }
                planned = .autoPowerOff(minutes: m)
            case nil: usageExit("auto-off takes 10, 20, 30, 60 or never")
            }
        case "sensitivity":
            let levels: [String: UInt8] = ["low": 0, "medium": 1, "high": 2]
            guard words.count == 2, let v = levels[words[1]] else { usageExit("sensitivity takes low, medium or high") }
            planned = .touchSensitivity(v)
        case "eq":
            if words.count == 3, words[1] == "custom" {
                let gains = words[2].split(separator: ",").compactMap { Float($0) }
                guard Equalizer.isValidCustom(gains: gains) else {
                    usageExit("eq custom takes eight gains in dB, -6 to 6 in 0.5 steps, comma-separated: 3,2,0,0,0,0,1.5,2")
                }
                eqCustom = gains
            } else {
                guard words.count == 2, let id = eqNames[words[1]] else { usageExit("eq takes signature, vocals, bass, calm, balanced or custom <gains>") }
                eqPreset = id
            }
        case "device":
            guard words.count == 3, ["disconnect", "connect"].contains(words[1]), let n = Int(words[2]), n >= 1 else {
                usageExit("device takes disconnect or connect and a device number from `devices`")
            }
            deviceAction = words[1]
            deviceNumber = n
        default:
            usageExit("send needs a write")
        }
    }

    let device = connectedEarbuds()
    let connection = RFCOMMConnection(device: device)
    let profile = Earbuds.profile(for: device)
    connection.profile = profile
    print("model: \(describe(profile))")
    guard profile.support == .verified else {
        print("\(args[1]) is only built for the Liberty Buds 2; nothing sent.")
        exit(1)
    }
    var state: BudsState?
    var lastStateBody: [UInt8]?
    var acknowledged: Set<Command> = []
    var devices: [Multipoint.Device] = []
    connection.onPacket = { packet in
        if packet.command.isWrite && packet.body.isEmpty { acknowledged.insert(packet.command) }
        if packet.command == Multipoint.listCommand, let page = Multipoint.ListPage(body: packet.body) {
            if page.index <= 1 { devices = [] }
            devices += page.devices
        }
        let text: String
        if packet.command.group == 0x0B {
            text = describeMultipoint(packet)
        } else if packet.command == .serialNumberAndFirmware {
            text = "body masked"
        } else if packet.command.isWrite && packet.body.isEmpty {
            text = "acknowledged"
        } else {
            text = describePush(packet, profile: profile) ?? ""
        }
        print("\(timestamp())  <- \(packet.command)  \(packet.body.count) bytes  \(text)")
        if packet.command == .requestState {
            lastStateBody = packet.body
            if dump { print("      dump: " + dumpBody(packet.body, profile: profile)) }
        } else if dump, packet.command.group != 0x0B, packet.command != .serialNumberAndFirmware, !packet.body.isEmpty {
            print("      dump: " + Hex.encode(packet.body, separator: " "))
        }
        state = (state ?? BudsState()).applying(packet, profile: profile) ?? state
    }
    connection.onClose = {
        print("\(timestamp())  control channel closed by the earbuds")
        exit(1)
    }
    connection.onLog = { print("\(timestamp())  \($0)") }

    func sendRead(_ q: ProbeQuery, wait: TimeInterval) {
        WritePolicy.probeQueriesEnabled = true
        defer { WritePolicy.probeQueriesEnabled = false }
        do {
            try connection.send(q.packet)
            print("\(timestamp())  -> \(Hex.encode(q.packet.bytes(), separator: " "))  (\(q.label))")
        } catch {
            print("\(timestamp())  -> \(q.label): send failed: \(error)")
        }
        RunLoop.main.run(until: Date().addingTimeInterval(wait))
    }
    func readDevices() {
        devices = []
        for q in WritePolicy.multipointQueries { sendRead(q, wait: 3) }
        if devices.isEmpty {
            print("      no device list arrived (multipoint may be off, or the earbuds do not answer 0b 01)")
        }
        for d in devices where isHost(d.address) {
            print("      this Mac is \(deviceLabels.label(d.address))")
        }
    }
    func readState(_ label: String) -> BudsState? {
        state = nil
        do { try connection.send(Packet(direction: .outbound, command: .requestState)) } catch {
            print("\(timestamp())  send failed: \(error)")
            return nil
        }
        let deadline = Date().addingTimeInterval(3)
        while state == nil && Date() < deadline { RunLoop.main.run(until: Date().addingTimeInterval(0.1)) }
        if state == nil { print("\(timestamp())  \(label): no state answer within 3 s") }
        return state
    }
    func entry(_ type: UInt8) -> [UInt8]? {
        state?.entries.first { $0.type == type }?.value
    }

    openOrExit(connection, resetLink: flag("--reset-link"))

    if !isSend {
        readDevices()
        print("\(timestamp())  done. Devices are numbered in the order they appear; use the number with `send device`.")
        connection.close()
        exit(0)
    }

    // Build the write that depends on what the earbuds report.
    var maskLabel = ""
    if let side = touchSide, let g = touchGesture {
        guard readState("before") != nil, let current = entry(g.entryType(side)), current.count >= 2 else {
            print("Could not read state entry \(g.entryType(side)); nothing sent.")
            exit(1)
        }
        let one = stringOption("--one-bud").map { touchAction($0) } ?? current[1]
        planned = .touch(side: side, gesture: g, bothBuds: touchAction(words[3]), oneBud: one)
    }
    if let action = deviceAction {
        readDevices()
        guard let address = deviceLabels.address(ofDevice: deviceNumber), devices.contains(where: { $0.address == address }) else {
            print("No device \(deviceNumber) in the list; nothing sent.")
            exit(1)
        }
        if isHost(address) {
            print("Device \(deviceNumber) is this Mac: disconnecting it would cut the probe's own link. Nothing sent.")
            exit(1)
        }
        maskLabel = "device \(deviceNumber)"
        planned = action == "disconnect" ? .disconnect(address: address) : .connect(address: address)
    }
    if let id = eqPreset {
        // The write echoes HearID from entry 51.
        guard readState("before") != nil else {
            print("Could not read the state; nothing sent.")
            exit(1)
        }
        print("      entry 51 (HearID): \(entry(51).map { Hex.encode($0, separator: " ") } ?? "not reported")")
        planned = .equalizer(presetID: id, hearID: Equalizer.HearID(entry51: entry(51)))
    }
    if let gains = eqCustom {
        guard readState("before") != nil else {
            print("Could not read the state; nothing sent.")
            exit(1)
        }
        print("      entry 51 (HearID): \(entry(51).map { Hex.encode($0, separator: " ") } ?? "not reported")")
        print("      entry 52 (filters) before: \(describeFilters(entry(52)))")
        planned = .customEqualizer(gains: gains, hearID: Equalizer.HearID(entry51: entry(51)))
    }
    guard let write = planned else { exit(2) }

    // Before.
    if write.entryType != nil, state == nil { _ = readState("before") }
    let beforeBody = lastStateBody
    if let type = write.entryType {
        print("      entry \(type) before: \(entry(type).map { Hex.encode($0, separator: " ") } ?? "not reported")")
    }
    print("\(timestamp())  packet: \(write.maskedHex(label: maskLabel))")
    guard allowWrite else {
        print("Dry run: add --allow-write to send it.")
        connection.close()
        exit(0)
    }
    do {
        // The custom curve is not verified yet: --allow-write is the opt-in.
        if case .customEqualizer = write { WritePolicy.fieldTestOverride = true }
        defer { WritePolicy.fieldTestOverride = false }
        try connection.send(write.packet)
        print("\(timestamp())  -> \(write.packet.command)  sent")
    } catch {
        print("\(timestamp())  send failed: \(error)")
        exit(1)
    }
    RunLoop.main.run(until: Date().addingTimeInterval(3))
    let acked = acknowledged.contains(write.packet.command)

    // After.
    switch write {
    case .findEarbuds(let l, let r):
        let what = l || r ? "listen for the beep from \(l && r ? "both buds" : l ? "the left bud" : "the right bud")" : "the beeping should stop"
        print(acked ? "RESULT: acknowledged; \(what)." : "RESULT: no acknowledgement within 3 s; \(what) anyway and report.")
    case .disconnect, .connect:
        let wantConnected: Bool
        if case .connect = write { wantConnected = true } else { wantConnected = false }
        print("\(timestamp())  waiting 5 s for the link to settle")
        RunLoop.main.run(until: Date().addingTimeInterval(5))
        readDevices()
        let address = deviceLabels.address(ofDevice: deviceNumber)
        if let d = devices.first(where: { $0.address == address }) {
            print(d.isConnected == wantConnected
                ? "RESULT: \(maskLabel) is now \(wantConnected ? "connected" : "not connected"), as sent\(acked ? "" : " (no acknowledgement seen)")."
                : "RESULT: \(maskLabel) is still \(d.isConnected ? "connected" : "not connected"); the write did not take\(acked ? " although it was acknowledged" : "").")
        } else {
            print("RESULT: \(maskLabel) is not in the new list; \(acked ? "acknowledged" : "no acknowledgement seen"). Check the other device's Bluetooth settings.")
        }
    default:
        let type = write.entryType!
        if readState("after") != nil {
            let value = entry(type)
            print("      entry \(type) after: \(value.map { Hex.encode($0, separator: " ") } ?? "not reported")")
            if dump, let beforeBody, let afterBody = lastStateBody {
                print("      01 01 body before vs after:")
                printDiff(beforeBody, afterBody, profile: profile)
            }
            var applied = value.flatMap({ write.isApplied(entryValue: $0) })
            if case .customEqualizer(let gains, _) = write {
                print("      entry 52 (filters) after: \(describeFilters(entry(52)))")
                if applied == true { applied = Equalizer.customGains(entry52: entry(52)) == gains }
            }
            switch applied {
            case true?: print("RESULT: the state shows the write\(acked ? "" : " (no acknowledgement seen)").")
            case false?: print("RESULT: the state does not show the write\(acked ? " although it was acknowledged" : "; no acknowledgement either").")
            case nil: print("RESULT: \(acked ? "acknowledged" : "no acknowledgement"); entry \(type) does not tell.")
            }
        } else {
            print(acked ? "RESULT: acknowledged, but no state came back." : "RESULT: no acknowledgement and no state.")
        }
    }
    connection.close()
    exit(0)

case "switch":
    // Field test of moving the audio to the other connected device, and of
    // disconnecting this Mac (probe-plan step 6). Prints the plan; sends
    // only with --allow-write.
    let allowWrite = flag("--allow-write")
    guard args.count >= 3, let method = AudioSwitch.Method(rawValue: args[2]) else {
        print("switch takes one of: " + AudioSwitch.Method.allCases.map(\.rawValue).joined(separator: ", "))
        print(usage)
        exit(2)
    }
    let device = connectedEarbuds()
    let connection = RFCOMMConnection(device: device)
    let profile = Earbuds.profile(for: device)
    connection.profile = profile
    print("model: \(describe(profile))")
    guard profile.support == .verified else {
        print("switch is only built for the Liberty Buds 2; nothing sent.")
        exit(1)
    }
    var devices: [Multipoint.Device] = []
    var active: [UInt8]?
    var expectingClose = false
    connection.onPacket = { packet in
        if packet.command == Multipoint.listCommand, let page = Multipoint.ListPage(body: packet.body) {
            if page.index <= 1 { devices = [] }
            devices += page.devices
        }
        if packet.command == Multipoint.activeSourceCommand, let source = Multipoint.ActiveSource(body: packet.body) {
            active = source.isActive ? source.address : nil
        }
        guard packet.command.group == 0x0B else { return }
        print("\(timestamp())  <- \(packet.command)  \(packet.body.count) bytes  \(describeMultipoint(packet))")
    }
    connection.onClose = {
        print("\(timestamp())  control channel closed\(expectingClose ? " (expected: this Mac's link went down)" : " by the earbuds")")
        if !expectingClose { exit(1) }
    }
    connection.onLog = { print("\(timestamp())  \($0)") }

    func label(_ address: [UInt8]?) -> String {
        guard let address else { return "none" }
        return deviceLabels.label(address) + (isHost(address) ? " (this Mac)" : "")
    }
    func readDevices(_ when: String) {
        devices = []
        active = nil
        WritePolicy.probeQueriesEnabled = true
        for q in WritePolicy.multipointQueries {
            do { try connection.send(q.packet) } catch { print("\(timestamp())  -> \(q.label): send failed: \(error)") }
            RunLoop.main.run(until: Date().addingTimeInterval(3))
        }
        WritePolicy.probeQueriesEnabled = false
        let connected = devices.filter(\.isConnected).map { label($0.address) }
        print("      \(when): connected \(connected.isEmpty ? "none" : connected.joined(separator: ", ")); active source \(label(active))")
    }
    func waitForLink(up: Bool, within seconds: Double) -> Bool {
        let deadline = Date().addingTimeInterval(seconds)
        while device.isConnected() != up && Date() < deadline { RunLoop.main.run(until: Date().addingTimeInterval(0.2)) }
        return device.isConnected() == up
    }

    openOrExit(connection, resetLink: false)
    readDevices("before")
    guard let host = devices.first(where: { isHost($0.address) })?.address else {
        print("This Mac is not in the earbuds' device list; nothing sent.")
        exit(1)
    }
    let other = AudioSwitch.other(in: devices, isHost: isHost)
    if other == nil && !method.dropsHost {
        print("\(method.rawValue) needs exactly one other connected device (connect the phone too); nothing sent.")
        exit(1)
    }
    let activeBefore = active
    let steps = AudioSwitch.steps(method, host: host, other: other?.address ?? host)
    print("plan (\(method.rawValue)):")
    for step in steps {
        switch step {
        case .send(let w):
            let who: [UInt8]
            switch w { case .disconnect(let a), .connect(let a): who = a; default: who = [] }
            print("      send \(w.maskedHex(label: label(who)))")
        case .wait(let s): print("      wait \(Int(s)) s")
        case .closeHostLink: print("      this Mac closes its link to the earbuds")
        case .reopenHostLink: print("      this Mac reopens its link and the control channel")
        }
    }
    guard allowWrite else {
        print("Dry run: add --allow-write to run it. Play audio on the device that should lose it first.")
        connection.close()
        exit(0)
    }
    if method.dropsHost { expectingClose = true }
    for step in steps {
        switch step {
        case .send(let w):
            do {
                try connection.send(w.packet)
                print("\(timestamp())  -> \(w.packet.command)  sent")
            } catch {
                print("\(timestamp())  send failed: \(error)")
                exit(1)
            }
            if case .disconnect(let a) = w, isHost(a) {
                print(waitForLink(up: false, within: 8)
                    ? "\(timestamp())  this Mac's link is down"
                    : "\(timestamp())  this Mac's link is still up after 8 s")
            } else {
                RunLoop.main.run(until: Date().addingTimeInterval(1))
            }
        case .wait(let s):
            print("\(timestamp())  waiting \(Int(s)) s")
            RunLoop.main.run(until: Date().addingTimeInterval(s))
        case .closeHostLink:
            connection.close()
            let status = device.closeConnection()
            print("\(timestamp())  closing this Mac's link: \(IOReturnName.describe(status))")
            print(waitForLink(up: false, within: 8)
                ? "\(timestamp())  this Mac's link is down"
                : "\(timestamp())  this Mac's link is still up after 8 s")
        case .reopenHostLink:
            connection.close()
            if !device.isConnected() {
                let status = device.openConnection()
                print("\(timestamp())  reopening this Mac's link: \(IOReturnName.describe(status))")
                _ = waitForLink(up: true, within: 10)
            }
            RunLoop.main.run(until: Date().addingTimeInterval(1))
            expectingClose = false
            openOrExit(connection, resetLink: false)
        }
    }
    print("\(timestamp())  waiting 4 s for the earbuds to settle")
    RunLoop.main.run(until: Date().addingTimeInterval(4))
    readDevices("after")
    let target = other?.address
    if let target, active == target {
        print("RESULT: the active source moved from \(label(activeBefore)) to \(label(target)).")
    } else if active == activeBefore {
        print("RESULT: the active source stayed \(label(active)). Say whether the audio moved anyway.")
    } else {
        print("RESULT: the active source changed from \(label(activeBefore)) to \(label(active)).")
    }
    print("Report also what you heard: where the audio played afterwards, and whether the other device resumed on its own.")
    connection.close()
    exit(0)

case "session":
    // Guided field test of the writes nobody has tried yet (probe-plan step 8).
    let names = args.dropFirst(2).enumerated().filter { i, word in
        !word.hasPrefix("--") && !(i > 0 && args[i + 1] == "--device")
    }.map(\.element)
    let trials = names.isEmpty ? FieldTrial.allCases : names.compactMap(FieldTrial.init(rawValue:))
    guard names.isEmpty || trials.count == names.count else {
        print("session takes: " + FieldTrial.allCases.map(\.rawValue).joined(separator: " "))
        exit(2)
    }
    let allowWrite = flag("--allow-write")
    let device = connectedEarbuds()
    let connection = RFCOMMConnection(device: device)
    let profile = Earbuds.profile(for: device)
    connection.profile = profile
    print("model: \(describe(profile))")
    guard profile.support == .verified else {
        print("session is only built for the Liberty Buds 2; nothing sent.")
        exit(1)
    }
    var body: [UInt8]?
    var pushed: SoundModes?
    var pushedSinceWrite: SoundModes?
    var acknowledged: Set<Command> = []
    connection.onPacket = { packet in
        if packet.command.isWrite && packet.body.isEmpty { acknowledged.insert(packet.command) }
        if packet.command == .requestState { body = packet.body }
        if packet.command == .soundModesUpdate, let modes = SoundModes(body: packet.body, layout: profile.soundModes) {
            pushed = modes
            pushedSinceWrite = modes
        }
    }
    connection.onClose = {
        print("\(timestamp())  control channel closed by the earbuds. If a setting was left changed, run session again with that trial, or change it in the soundcore app.")
        exit(1)
    }
    func pump(_ seconds: TimeInterval, until done: () -> Bool = { false }) {
        let end = Date().addingTimeInterval(seconds)
        while !done() && Date() < end { RunLoop.main.run(until: Date().addingTimeInterval(0.1)) }
    }
    func readNow() -> FieldReading? {
        body = nil
        do { try connection.send(Packet(direction: .outbound, command: .requestState)) } catch { return nil }
        pump(3) { body != nil }
        return body.flatMap(TLV.parse).map { FieldReading(entries: $0, pushedModes: pushed) }
    }
    /// Whether the earbuds show `packet` after it was sent: a push from before
    /// the write proves nothing.
    func readBack(_ trial: FieldTrial, _ packet: Packet) -> Bool? {
        guard var now = readNow() else { return nil }
        now.pushedModes = pushedSinceWrite
        return trial.shows(packet, in: now)
    }
    /// Sends one write and waits for its acknowledgement and any push.
    func write(_ packet: Packet) -> Bool {
        acknowledged.remove(packet.command)
        pushedSinceWrite = nil
        WritePolicy.fieldTestOverride = true
        defer { WritePolicy.fieldTestOverride = false }
        do { try connection.send(packet) } catch {
            print("\(timestamp())  send failed: \(error)")
            return false
        }
        pump(3) { acknowledged.contains(packet.command) }
        pump(1)
        return acknowledged.contains(packet.command)
    }
    /// Asks without stopping the run loop, which carries the earbuds' packets.
    func ask(_ question: String) -> String {
        print("\n  ? \(question)\n    Type a few words and press Return: ", terminator: "")
        fflush(stdout)
        var answer: String?
        Thread.detachNewThread {
            let line = readLine() ?? ""
            DispatchQueue.main.async { answer = line }
        }
        while answer == nil { RunLoop.main.run(until: Date().addingTimeInterval(0.1)) }
        return (answer ?? "").trimmingCharacters(in: .whitespaces)
    }

    // The earbuds go back to what they were also when the session is stopped.
    var undo: Packet?
    signal(SIGINT, SIG_IGN)
    let interrupt = DispatchSource.makeSignalSource(signal: SIGINT, queue: .main)
    interrupt.setEventHandler {
        if let packet = undo {
            WritePolicy.fieldTestOverride = true
            try? connection.send(packet)
            WritePolicy.fieldTestOverride = false
            print("\nStopped; the last setting was put back.")
        } else {
            print("\nStopped; nothing was left changed.")
        }
        // Give the packet a moment to leave.
        DispatchQueue.main.asyncAfter(deadline: .now() + 1) { exit(130) }
    }
    interrupt.resume()

    openOrExit(connection, resetLink: flag("--reset-link"))
    guard let first = readNow() else { print("No state answer; nothing sent."); exit(1) }
    let modesNow = first.entry(36)?.first.flatMap(ListeningMode.init(rawValue:))
    if trials.contains(where: \.needsPushedModes) {
        // Wind noise and adaptive noise cancelling are only in the body the
        // earbuds push: a level change, which is proven, makes them push it.
        if modesNow != .noiseCanceling {
            print("Wind noise and adaptive noise cancelling need noise cancelling on: long-press a bud until it is, then run session again. They are skipped now.")
        } else if allowWrite, let level = first.entry(37)?.first.map(Int.init), (1...5).contains(level) {
            let present = SoundModes.template(mode: .noiseCanceling, noiseCancelingLevel: level, transparencyMode: first.entry(38)?.first ?? 0)
            undo = present.setPacket()
            _ = write(present.with(noiseCancelingLevel: level == 5 ? 4 : level + 1).setPacket())
            _ = write(pushed.map { $0.with(noiseCancelingLevel: level).setPacket() } ?? present.setPacket())
            undo = nil
            if pushed == nil { print("The earbuds pushed no sound modes; wind noise and adaptive noise cancelling are skipped.") }
        } else {
            print("Wind noise and adaptive noise cancelling start from what the earbuds push after a level change; that needs --allow-write.")
        }
    }

    var report: [String] = []
    var leftChanged: [String] = []
    for trial in trials {
        print("\n=== \(trial.title)")
        guard let before = readNow() else {
            report.append("| \(trial.title) | no state answer | | | |")
            continue
        }
        let plan: FieldTrial.Plan
        switch trial.plan(before) {
        case .success(let p): plan = p
        case .failure(let why):
            print("  skipped: \(why)")
            report.append("| \(trial.title) | skipped: \(why) | | | |")
            continue
        }
        print("  \(plan.change)")
        print("  write   \(Hex.encode(plan.write.bytes(), separator: " "))")
        print("  restore \(Hex.encode(plan.restore.bytes(), separator: " "))")
        guard allowWrite else { continue }
        let bodyBefore = body
        undo = plan.restore
        let acked = write(plan.write)
        let took = readBack(trial, plan.write)
        func word(_ shows: Bool?) -> String { shows.map { $0 ? "yes" : "no" } ?? "not reported" }
        print("  acknowledged: \(acked ? "yes" : "no"); read back: \(word(took))")
        if let bodyBefore, let body { printDiff(bodyBefore, body, profile: profile) }
        let answer = ask(trial.question).replacingOccurrences(of: "|", with: "/")
        let restoredAck = write(plan.restore)
        let restored = readBack(trial, plan.restore)
        undo = nil
        print("  put back: \(word(restored))\(restoredAck ? "" : " (not acknowledged)")")
        if restored == false { leftChanged.append(trial.title) }
        report.append("| \(trial.title) | \(acked ? "yes" : "no") | \(word(took)) | \(answer.isEmpty ? "-" : answer) | \(word(restored)) |")
    }
    guard allowWrite else {
        print("\nDry run: nothing sent but the state request. Add --allow-write to run it.")
        connection.close()
        exit(0)
    }
    // The long press trial leaves the earbuds in whichever mode it stopped at.
    if let mode = modesNow, let now = pushed, now.mode != mode { _ = write(now.with(mode: mode).setPacket()) }
    let firmware = first.entry(5).map { String(decoding: $0.filter { $0 >= 0x20 && $0 < 0x7F }, as: UTF8.self) } ?? "?"
    print("\n----- report, from here -----")
    print("Firmware \(firmware)\n")
    print("| Trial | Acknowledged | Read back | What was noticed | Put back |")
    print("|---|---|---|---|---|")
    report.forEach { print($0) }
    print("----- to here -----")
    if !leftChanged.isEmpty { print("Not put back: \(leftChanged.joined(separator: ", ")). Change it in the soundcore app.") }
    connection.close()
    exit(0)

default:
    print(usage)
    exit(2)
}
