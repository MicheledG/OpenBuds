// SPDX-License-Identifier: GPL-3.0-or-later
// The per-model "Enable untested controls for this model" setting, shown
// only for models that are not verified on hardware. Kept in its own view so
// the Settings window can be restyled around it. See
// adr/0007-device-profiles-for-soundcore-models.md (criterion 7).

import OpenBudsKit
import OpenBudsUI
import SwiftUI

struct UntestedControlsSetting: View {
    @ObservedObject var controller: BudsController

    var body: some View {
        if let profile = controller.profile, profile.support != .verified {
            Section {
                if profile.support == .unverified {
                    Toggle(isOn: Binding(
                        get: { controller.untestedControlsEnabled(for: profile) },
                        set: { controller.setUntestedControls($0, for: profile) }
                    )) {
                        SettingsLabel(L("Enable Untested Controls"), symbol: "exclamationmark.triangle.fill", color: .yellow,
                                      detail: L("For this model only."))
                    }
                } else {
                    LabeledContent {
                        Text(L("Read-only")).foregroundStyle(.secondary)
                    } label: {
                        SettingsLabel(L("Controls"), symbol: "lock.fill", color: .gray)
                    }
                }
            } header: {
                Text(profile.support == .unknown ? L("soundcore earbuds") : "soundcore \(profile.displayName)")
            } footer: {
                Text(profile.support == .unverified ? Self.warning
                     : L("OpenBuds does not know this model yet, so it only shows what it can read and never changes its settings."))
                    .font(PanelFont.secondary).foregroundStyle(.secondary).fixedSize(horizontal: false, vertical: true)
            }
        }
    }

    static var warning: String {
        L("OpenBuds was tested only on the soundcore Liberty Buds 2. Controls for this model are based on public reverse engineering and have not been tested: they may not work or may change the wrong setting. Use them at your own risk. OpenBuds never updates firmware.")
    }
}
