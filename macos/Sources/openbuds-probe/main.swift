// SPDX-License-Identifier: GPL-3.0-or-later
// Read-only probe for the Liberty Buds 2 (docs/research/probe-plan.md).
// It sends nothing but the state request 08 ee 00 00 00 01 01 0a 00 02 and
// prints what the earbuds answer or push. Serial numbers, device names and
// Bluetooth addresses are masked in the output.

import Foundation
import IOBluetooth
import OpenBudsBluetooth
import OpenBudsKit

setvbuf(stdout, nil, _IOLBF, 0)

let usage = """
usage: openbuds-probe list
       openbuds-probe watch [--device N] [--seconds S] [--poll S]

  list     paired earbuds that look supported, with their index
  watch    open the control channel, request the state once, then print every
           packet for S seconds (default 120). --poll S repeats the state
           request every S seconds (default: only at start and end).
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

let args = CommandLine.arguments
guard args.count >= 2 else { print(usage); exit(2) }
let candidates = Earbuds.pairedCandidates()

switch args[1] {
case "list":
    if candidates.isEmpty { print("No paired earbuds found. Pair the Liberty Buds 2 with this Mac first.") }
    for (i, d) in candidates.enumerated() {
        let channel = Earbuds.controlChannelID(d).map { "yes (channel \($0))" } ?? "not in cached SDP records"
        print("[\(i)] \(displayName(d))  connected: \(d.isConnected() ? "yes" : "no")  control service: \(channel)")
    }
    exit(0)

case "watch":
    let index = option("--device", 0)
    let seconds = option("--seconds", 120)
    let poll = option("--poll", 0)
    guard index < candidates.count else { print("No earbuds at index \(index). Run: openbuds-probe list"); exit(1) }
    let device = candidates[index]
    guard device.isConnected() else { print("The earbuds are paired but not connected. Connect them in Bluetooth settings."); exit(1) }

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
            let fmt = { (b: Battery?) in b.map { "\($0.percent)%\($0.isCharging ? " charging" : "")" } ?? "?" }
            print("      reading: left \(fmt(state.left)), right \(fmt(state.right)), case \(fmt(state.caseBattery)), ANC level \(state.noiseCancelingLevel.map(String.init) ?? "?"), wearing detection \(state.wearingDetection.map { $0 ? "on" : "off" } ?? "?")")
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

    do {
        try connection.open()
    } catch {
        print("\(error)")
        exit(1)
    }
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

default:
    print(usage)
    exit(2)
}
