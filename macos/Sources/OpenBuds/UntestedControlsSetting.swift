// SPDX-License-Identifier: GPL-3.0-or-later
// The per-model "Enable untested controls for this model" setting, shown
// only for models that are not verified on hardware. Kept in its own view so
// the Settings window can be restyled around it. See
// adr/0007-device-profiles-for-soundcore-models.md (criterion 7).

import OpenBudsKit
import SwiftUI

struct UntestedControlsSetting: View {
    @ObservedObject var controller: BudsController

    var body: some View {
        if let profile = controller.profile, profile.support != .verified {
            Section {
                if profile.support == .unverified {
                    Toggle("Enable untested controls for this model", isOn: Binding(
                        get: { controller.untestedControlsEnabled(for: profile) },
                        set: { controller.setUntestedControls($0, for: profile) }
                    ))
                } else {
                    LabeledContent("Controls", value: "Read-only")
                }
            } header: {
                Text("soundcore \(profile.support == .unknown ? "earbuds" : profile.displayName)")
            } footer: {
                Text(profile.support == .unverified ? Self.warning
                     : "OpenBuds does not know this model yet, so it only shows what it can read and never changes its settings.")
                    .font(.callout).foregroundStyle(.secondary).fixedSize(horizontal: false, vertical: true)
            }
        }
    }

    static let warning = """
        OpenBuds was tested only on the soundcore Liberty Buds 2. Controls for this model \
        are based on public reverse engineering and have not been tested: they may not work \
        or may change the wrong setting. Use them at your own risk. OpenBuds never updates firmware.
        """
}
