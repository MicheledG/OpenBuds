// SPDX-License-Identifier: GPL-3.0-or-later
// Probe for the Liberty Buds 2 (docs/research/probe-plan.md). `list` and
// `watch` are read-only: they send nothing but the state request
// 08 ee 00 00 00 01 01 0a 00 02 and print what the earbuds answer or push.
// `set` is the field test of the sound modes command: without --allow-write
// it only prints the packet it would send. Serial numbers, device names and
// Bluetooth addresses are masked in the output.

import AppKit
import Foundation
import IOBluetooth
import OpenBudsBluetooth
import OpenBudsKit

setvbuf(stdout, nil, _IOLBF, 0)
Responsibility.disclaimIfNeeded()

let usage = """
usage: openbuds-probe list
       openbuds-probe watch [--device N] [--seconds S] [--poll S] [--reset-link]
       openbuds-probe set [--device N] [--mode nc|transparency|normal] [--level 1-5] [--allow-write]

  list     paired earbuds that look supported, with their index, and whether
           this program may use Bluetooth
  watch    open the control channel, request the state once, then print every
           packet for S seconds (default 120). --poll S repeats the state
           request every S seconds (default: only at start and end).
           --reset-link reconnects the earbuds' link before opening the
           channel (audio drops for a few seconds).
  set      read the state, build the sound modes packet with the given mode
           and noise cancelling level (unchanged when left out), print it,
           and send it only with --allow-write; then read the state back.
           Without --mode and --level it sends the current state (no change).
"""

func option(_ name: String, _ fallback: Int) -> Int {
    let args = CommandLine.arguments
    if let i = args.firstIndex(of: name), i + 1 < args.count, let v = Int(args[i + 1]) { return v }
    return fallback
}

func displayName(_ device: IOBluetoothDevice) -> String {
    let name = device.name ?? ""
    // Default names only; a custom name may identify the owner.
    return name.lowercased().contains("liberty buds 2") ? name : "<custom name>"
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
    let ear = state.inEar.map { $0 ? "yes" : "no" } ?? "?"
    return "left \(fmt(state.left)), right \(fmt(state.right)), case \(fmt(state.caseBattery)), mode \(modeName(state.listeningMode)), ANC level \(state.noiseCancelingLevel.map(String.init) ?? "?"), in ear \(ear), wearing detection \(state.wearingDetection.map { $0 ? "on" : "off" } ?? "?")"
}

/// Describes a push the probe can decode.
func describePush(_ packet: Packet) -> String? {
    switch packet.command {
    case .soundModesUpdate:
        guard let modes = SoundModes(body: packet.body) else { return nil }
        return "sound modes: \(modeName(modes.mode)), ANC level \(modes.noiseCancelingLevel.map(String.init) ?? "?")"
    case .batteryUpdate where packet.body.count == 3:
        let pct = { (b: UInt8) in b <= 10 ? "\(Int(b) * 10)%" : "unknown" }
        return "battery: left \(pct(packet.body[0])), right \(pct(packet.body[1])), case \(pct(packet.body[2]))"
    case .wearUpdate where packet.body.count == 2:
        return "wear: earbud \(packet.body[1] != 0 ? "in the ear" : "out of the ear")"
    case .setSoundModes where packet.body.isEmpty:
        return "acknowledged the sound modes command"
    default:
        return nil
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
    if candidates.isEmpty { print("No paired earbuds found. Pair the Liberty Buds 2 with this Mac first.") }
    for (i, d) in candidates.enumerated() {
        let channel = Earbuds.controlChannelID(d).map { "yes (channel \($0))" } ?? "not in cached SDP records"
        print("[\(i)] \(displayName(d))  connected: \(d.isConnected() ? "yes" : "no")  control service: \(channel)")
    }
    exit(0)

case "watch":
    let seconds = option("--seconds", 120)
    let poll = option("--poll", 0)
    let device = connectedEarbuds()

    let connection = RFCOMMConnection(device: device)
    var previous: [UInt8: [UInt8]] = [:]
    var stateCount = 0

    connection.onPacket = { packet in
        print("\(timestamp())  <- \(packet.command)  \(packet.body.count) bytes")
        if packet.command.group == 0x0B {
            print("      body masked (multipoint packets carry other devices' addresses)")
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
        } else if let text = describePush(packet) {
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
    var state: BudsState?
    connection.onPacket = { packet in
        let text = packet.command.group == 0x0B ? "body masked" : (describePush(packet) ?? "")
        print("\(timestamp())  <- \(packet.command)  \(packet.body.count) bytes  \(text)")
        if let current = state {
            state = current.applying(packet) ?? current
        } else if packet.command == .requestState {
            state = BudsState(stateBody: packet.body)
        }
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
    guard let before = readState("before"), let current = before.soundModes else {
        print("Could not read the sound modes from the state; nothing sent.")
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
    do {
        try connection.send(packet)
        print("\(timestamp())  -> 06 81  sent")
    } catch {
        print("\(timestamp())  send failed: \(error)")
        exit(1)
    }
    WritePolicy.fieldTestOverride = false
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
