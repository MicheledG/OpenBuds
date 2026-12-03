// SPDX-License-Identifier: GPL-3.0-or-later
// The probe's vendor-app parity support (docs/research/probe-plan.md, step 4):
// masked multipoint printing and the guarded write catalogue. Addresses and
// names here are fake.

import XCTest
@testable import OpenBudsKit

final class ProbeParityTests: XCTestCase {
    override func tearDown() {
        WritePolicy.probeQueriesEnabled = false
    }

    private func entry(connected: Bool, address: [UInt8], name: String) -> [UInt8] {
        var name = Array(name.utf8)
        name += Array(repeating: 0, count: 32 - name.count)
        return [0x28, connected ? 1 : 0] + address + name
    }

    private let phone: [UInt8] = [0x00, 0x11, 0x22, 0x33, 0x44, 0x55]
    private let laptop: [UInt8] = [0x00, 0x11, 0x22, 0x33, 0x44, 0x66]

    func testListPageParsesEntries() {
        let body = [1, 1] + entry(connected: true, address: phone, name: "Phone") + entry(connected: false, address: laptop, name: "Laptop")
        let page = Multipoint.ListPage(body: body)
        XCTAssertEqual(page?.total, 1)
        XCTAssertEqual(page?.devices.count, 2)
        XCTAssertEqual(page?.devices[0], Multipoint.Device(isConnected: true, address: phone, name: "Phone"))
        XCTAssertEqual(page?.devices[1].isConnected, false)
    }

    func testListPageToleratesAShortLastEntry() {
        let body = [1, 1] + entry(connected: true, address: phone, name: "Phone").dropLast(5)
        XCTAssertEqual(Multipoint.ListPage(body: Array(body))?.devices.first?.name, "Phone")
    }

    func testDescribeNeverPrintsAddressesOrNames() {
        var labels = Multipoint.Labels()
        let list = Packet(direction: .inbound, command: Multipoint.listCommand,
                          body: [1, 1] + entry(connected: true, address: phone, name: "Phone") + entry(connected: false, address: laptop, name: "Laptop"))
        let text = Multipoint.describe(list, labels: &labels)
        XCTAssertEqual(text, "device list page 1 of 1: device 1: connected, name 5 bytes; device 2: not connected, name 6 bytes")
        let active = Packet(direction: .inbound, command: Multipoint.activeSourceCommand, body: [1] + laptop)
        XCTAssertEqual(Multipoint.describe(active, labels: &labels), "active source: device 2")
        let odd = Packet(direction: .inbound, command: Command(0x0B, 0x05), body: phone)
        for t in [text, Multipoint.describe(odd, labels: &labels)] {
            XCTAssertFalse(t.contains("Phone") || t.contains("Laptop") || t.contains("44") || t.contains("55"), t)
        }
        XCTAssertEqual(labels.address(ofDevice: 2), laptop)
        XCTAssertNil(labels.address(ofDevice: 3))
    }

    func testPacketsMatchTheProbePlan() {
        let cases: [(SettingsWrite, String)] = [
            (.findEarbuds(left: true, right: false), "08ee0000001089 0d00010000 9d"),
            (.findEarbuds(left: false, right: false), "08ee0000001089 0d00000000 9c"),
            (.tone(.tap, on: false), "08ee0000004187 0c000000 ca"),
            (.tone(.tap, on: true), "08ee0000004187 0c000001 cb"),
            (.featureSwitch(.wearing, on: false), "08ee0000004188 0c000800 d3"),
            (.featureSwitch(.game, on: true), "08ee0000004188 0c000101 cd"),
            (.touch(side: .left, gesture: .triple, bothBuds: 0x02, oneBud: 0x0F), "08ee000000048c 0e000005020f aa"),
            (.touch(side: .left, gesture: .triple, bothBuds: 0x03, oneBud: 0x0F), "08ee000000048c 0e000005030f ab"),
            (.autoPowerOff(minutes: 60), "08ee0000000186 0c000103 8d"),
            (.autoPowerOff(minutes: 30), "08ee0000000186 0c000102 8c"),
            (.touchSensitivity(1), "08ee0000000485 0b0001 8b"),
        ]
        for (write, hex) in cases {
            XCTAssertEqual(Hex.encode(write.packet.bytes()), hex.replacingOccurrences(of: " ", with: ""), "\(write)")
            XCTAssertEqual(SettingsWrite(packet: write.packet), write)
        }
    }

    func testOnlyTheCatalogueAndOnlyForVerifiedModels() {
        let find = SettingsWrite.findEarbuds(left: true, right: false).packet
        XCTAssertTrue(WritePolicy.allows(find, profile: .libertyBuds2))
        XCTAssertTrue(WritePolicy.allows(SettingsWrite.disconnect(address: phone).packet, profile: .libertyBuds2))
        XCTAssertTrue(WritePolicy.allows(Packet(direction: .outbound, command: Multipoint.listCommand), profile: .libertyBuds2))
        let unverified = DeviceCatalog.all.first { $0.support == .unverified }!
        XCTAssertFalse(WritePolicy.allows(find, profile: unverified), "\(unverified.support)")
        XCTAssertFalse(WritePolicy.allows(Packet(direction: .outbound, command: Multipoint.listCommand), profile: unverified))
        let refused: [Packet] = [
            Packet(direction: .outbound, command: Command(0x0B, 0x84), body: [0]),       // multipoint off
            Packet(direction: .outbound, command: Command(0x0B, 0x83), body: phone),     // forget
            Packet(direction: .outbound, command: Command(0x01, 0xFF), body: [1]),       // LDAC
            Packet(direction: .outbound, command: Command(0x41, 0x88), body: [0x03, 0]), // multipoint bit
            Packet(direction: .outbound, command: Command(0x41, 0x88), body: [0x02, 1]), // LDAC bit
            Packet(direction: .outbound, command: Command(0x41, 0x88), body: [0x00, 1]), // touch lock
            Packet(direction: .outbound, command: Command(0x04, 0x8C), body: [0, 5, 0x07, 0x0F]),
            Packet(direction: .outbound, command: Command(0x04, 0x85), body: [3]),
            Packet(direction: .outbound, command: Command(0x01, 0x86), body: [1, 4]),
            Packet(direction: .outbound, command: Command(0x10, 0x89), body: [1, 0, 1]),
            Packet(direction: .outbound, command: Command(0x0B, 0x81), body: [0, 1, 2]),
        ]
        for p in refused { XCTAssertFalse(WritePolicy.allows(p, profile: .libertyBuds2), "\(p.command) \(p.body)") }
    }

    func testStateChecks() {
        XCTAssertEqual(SettingsWrite.tone(.wearing, on: true).isApplied(entryValue: [0x0B]), true)
        XCTAssertEqual(SettingsWrite.tone(.tap, on: false).isApplied(entryValue: [0x0B]), false)
        XCTAssertEqual(SettingsWrite.tone(.tap, on: false).isApplied(entryValue: [0x0A]), true)
        // Entry 27 as read on firmware 03.61: multipoint bit 3 set, wearing bit 8 set.
        XCTAssertEqual(SettingsWrite.featureSwitch(.wearing, on: true).isApplied(entryValue: [0x08, 0x01, 0, 0, 0]), true)
        XCTAssertEqual(SettingsWrite.featureSwitch(.game, on: false).isApplied(entryValue: [0x08, 0x01, 0, 0, 0]), true)
        XCTAssertEqual(SettingsWrite.touch(side: .left, gesture: .triple, bothBuds: 2, oneBud: 0x0F).entryType, 17)
        XCTAssertEqual(SettingsWrite.touch(side: .right, gesture: .long, bothBuds: 4, oneBud: 5).entryType, 20)
        XCTAssertEqual(SettingsWrite.touch(side: .right, gesture: .single, bothBuds: 6, oneBud: 0x0F).isApplied(entryValue: [6, 0x0F]), true)
        XCTAssertEqual(SettingsWrite.autoPowerOff(minutes: 30).isApplied(entryValue: [1, 2]), true)
        XCTAssertEqual(SettingsWrite.autoPowerOff(minutes: nil).isApplied(entryValue: [0, 2]), true)
        XCTAssertEqual(SettingsWrite.touchSensitivity(2).isApplied(entryValue: [2]), true)
    }

    func testMaskedPacketTextHidesTheAddress() {
        let text = SettingsWrite.connect(address: phone).maskedHex(label: "device 2")
        XCTAssertEqual(text, "08 ee 00 00 00 0b 82 10 00 <device 2 address, masked> <checksum>")
    }

    func testReadsAreQueriesNotWrites() {
        XCTAssertEqual(WritePolicy.multipointQueries.map { Hex.encode($0.packet.bytes()) }, ["08ee0000000b010a000c", "08ee0000000b020a000d"])
        XCTAssertTrue(WritePolicy.probeQueries.allSatisfy { !$0.packet.command.isWrite })
    }
}
