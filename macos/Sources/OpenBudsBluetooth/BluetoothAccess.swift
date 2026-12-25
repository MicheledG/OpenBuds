// SPDX-License-Identifier: GPL-3.0-or-later
// Bluetooth privacy permission. Without it IOBluetooth still lists paired
// devices but fails to open the control channel with a generic error, so
// check it first and say so plainly.

import CoreBluetooth
import Foundation
import OpenBudsKit

public enum BluetoothAccess {
    public enum State: Equatable {
        case allowed
        case notDetermined
        case denied
        case restricted
    }

    public static var current: State {
        switch CBManager.authorization {
        case .allowedAlways: return .allowed
        case .denied: return .denied
        case .restricted: return .restricted
        case .notDetermined: return .notDetermined
        @unknown default: return .notDetermined
        }
    }

    private static var promptManager: CBCentralManager?

    /// Asks macOS to show the Bluetooth permission prompt. The answer
    /// arrives later; poll `current`. Needs the main run loop running.
    public static func requestIfNeeded() {
        guard current == .notDetermined, promptManager == nil else { return }
        promptManager = CBCentralManager(delegate: nil, queue: nil, options: [CBCentralManagerOptionShowPowerAlertKey: false])
    }

    public static var deniedMessage: String {
        L("Bluetooth access is turned off for this app. Turn it on in System Settings > Privacy & Security > Bluetooth, then try again.")
    }
}
