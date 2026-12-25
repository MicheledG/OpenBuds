// SPDX-License-Identifier: GPL-3.0-or-later
// The writes of a field session: built only from what the earbuds reported,
// always with the way back, and refused by the transport outside a session.

import XCTest
@testable import OpenBudsKit

final class FieldTrialTests: XCTestCase {
    private let verified = DeviceCatalog.all.first { $0.support == .verified }!

    override func tearDown() { WritePolicy.fieldTestOverride = false }

    private func reading(longPress: UInt8 = 0x77, limit: [UInt8] = [0, 90, 0], modes: [UInt8]? = [0, 0x50, 0, 0, 0, 0xFF, 0, 0xFF],
                         equalizer: [UInt8] = [2, 0]) -> FieldReading {
        FieldReading(entries: [TLVEntry(type: 46, value: [longPress]), TLVEntry(type: 39, value: limit),
                               TLVEntry(type: 11, value: equalizer), TLVEntry(type: 51, value: [0, 1, 4, 3, 2, 1])],
                     pushedModes: modes.flatMap { SoundModes(body: $0) })
    }

    private func bodies(_ trial: FieldTrial, _ now: FieldReading) throws -> ([UInt8], [UInt8]) {
        let plan = try trial.plan(now).get()
        return (plan.write.body, plan.restore.body)
    }

    func testEachWriteChangesOneThingAndComesWithItsUndo() throws {
        var (write, restore) = try bodies(.longPressModes, reading())
        XCTAssertEqual(write, [0x73]); XCTAssertEqual(restore, [0x77])
        (write, restore) = try bodies(.longPressModes, reading(longPress: 0x63))
        XCTAssertEqual(write, [0x67]); XCTAssertEqual(restore, [0x63])
        (write, restore) = try bodies(.volumeLimit, reading())
        XCTAssertEqual(write, [1, 75]); XCTAssertEqual(restore, [0, 90])
        (write, restore) = try bodies(.volumeLimit, reading(limit: [1, 80, 0]))
        XCTAssertEqual(write, [0, 80]); XCTAssertEqual(restore, [1, 80])
        (write, restore) = try bodies(.windNoise, reading())
        XCTAssertEqual(write, [0, 0x50, 0, 0, 1, 0xFF, 0, 0xFF]); XCTAssertEqual(restore, [0, 0x50, 0, 0, 0, 0xFF, 0, 0xFF])
        (write, restore) = try bodies(.adaptive, reading(modes: [0, 0x33, 1, 1, 0, 0xFF, 0, 0xFF]))
        XCTAssertEqual(write, [0, 0x33, 1, 0, 0, 0xFF, 0, 0xFF]); XCTAssertEqual(restore, [0, 0x33, 1, 1, 0, 0xFF, 0, 0xFF])
        let equalizer = try FieldTrial.customEqualizer.plan(reading()).get()
        XCTAssertEqual(SettingsWrite(packet: equalizer.restore), .equalizer(presetID: 2, hearID: .init(state: 1, time: 0x01020304)))
    }

    func testNothingIsSentFromAnUnknownOrMissingValue() {
        XCTAssertThrowsError(try FieldTrial.longPressModes.plan(reading(longPress: 0x7F)).get())
        XCTAssertThrowsError(try FieldTrial.volumeLimit.plan(reading(limit: [0, 91, 0])).get())
        XCTAssertThrowsError(try FieldTrial.volumeLimit.plan(reading(limit: [2, 90, 0])).get())
        XCTAssertThrowsError(try FieldTrial.windNoise.plan(reading(modes: nil)).get())
        XCTAssertThrowsError(try FieldTrial.windNoise.plan(reading(modes: [0, 0x50, 0, 0, 7, 0xFF, 0, 0xFF])).get())
        XCTAssertEqual(FieldTrial.adaptive.plan(reading(modes: [2, 0x50, 0, 0, 0, 0xFF, 0, 0xFF])), .failure(.needsNoiseCanceling))
        XCTAssertThrowsError(try FieldTrial.customEqualizer.plan(reading(equalizer: [9, 9])).get())
        for trial in FieldTrial.allCases {
            XCTAssertThrowsError(try trial.plan(FieldReading(entries: [], pushedModes: nil)).get(), trial.rawValue)
        }
    }

    func testTheTransportRefusesThemOutsideASession() throws {
        for trial in [FieldTrial.longPressModes, .volumeLimit, .customEqualizer] {
            let plan = try trial.plan(reading()).get()
            XCTAssertFalse(WritePolicy.allows(plan.write, profile: verified), trial.rawValue)
        }
        WritePolicy.fieldTestOverride = true
        let unverified = DeviceCatalog.all.first { $0.support == .unverified }!
        for trial in FieldTrial.allCases {
            let plan = try trial.plan(reading()).get()
            for packet in [plan.write, plan.restore] {
                XCTAssertTrue(WritePolicy.allows(packet, profile: verified), trial.rawValue)
                XCTAssertFalse(WritePolicy.allows(packet, profile: unverified), trial.rawValue)
            }
        }
        for body: [UInt8] in [[], [0x7F], [0x71], [0x77, 0]] {
            XCTAssertFalse(WritePolicy.allows(Packet(direction: .outbound, command: FieldTrial.longPressCommand, body: body), profile: verified))
        }
        for body: [UInt8] in [[1, 60], [2, 90], [1, 255], [1]] {
            XCTAssertFalse(WritePolicy.allows(Packet(direction: .outbound, command: FieldTrial.volumeLimitCommand, body: body), profile: verified))
        }
    }

    func testReadingBackTellsWhetherTheWriteTook() throws {
        let before = reading()
        for trial in FieldTrial.allCases {
            let plan = try trial.plan(before).get()
            XCTAssertEqual(trial.shows(plan.write, in: before), false, trial.rawValue)
            XCTAssertEqual(trial.shows(plan.restore, in: before), true, trial.rawValue)
            XCTAssertNil(trial.shows(plan.write, in: FieldReading(entries: [], pushedModes: nil)), trial.rawValue)
        }
        let limited = reading(limit: [1, 75, 0])
        XCTAssertEqual(FieldTrial.volumeLimit.shows(try FieldTrial.volumeLimit.plan(before).get().write, in: limited), true)
    }
}
