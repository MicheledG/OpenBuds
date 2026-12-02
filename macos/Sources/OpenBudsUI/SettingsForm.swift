// SPDX-License-Identifier: GPL-3.0-or-later
// The Settings window, laid out like a System Settings pane (grouped form).

import OpenBudsKit
import SwiftUI

public struct SettingsForm<Extra: View>: View {
    @Binding var launchAtLogin: Bool
    @Binding var transparencyDuringCalls: Bool
    @Binding var pauseMediaDuringCalls: Bool
    let canPauseMedia: Bool
    let allowPausingMedia: () -> Void
    let launchAtLoginError: String?
    let deviceName: String
    let state: BudsState?
    let version: String
    let extra: Extra

    public init(
        launchAtLogin: Binding<Bool>,
        transparencyDuringCalls: Binding<Bool>,
        pauseMediaDuringCalls: Binding<Bool>,
        canPauseMedia: Bool,
        allowPausingMedia: @escaping () -> Void = {},
        launchAtLoginError: String?,
        deviceName: String,
        state: BudsState?,
        version: String,
        @ViewBuilder extra: () -> Extra = { EmptyView() }
    ) {
        self.extra = extra()
        _launchAtLogin = launchAtLogin
        _transparencyDuringCalls = transparencyDuringCalls
        _pauseMediaDuringCalls = pauseMediaDuringCalls
        self.canPauseMedia = canPauseMedia
        self.allowPausingMedia = allowPausingMedia
        self.launchAtLoginError = launchAtLoginError
        self.deviceName = deviceName
        self.state = state
        self.version = version
    }

    public var body: some View {
        Form {
            Section {
                Toggle("Open at login", isOn: $launchAtLogin)
                if let launchAtLoginError {
                    Text(launchAtLoginError).font(.callout).foregroundStyle(.red)
                }
            } header: {
                Text("General")
            }

            Section {
                Toggle("Switch to Transparency", isOn: $transparencyDuringCalls)
                Toggle("Pause media", isOn: $pauseMediaDuringCalls)
                if pauseMediaDuringCalls && !canPauseMedia {
                    LabeledContent {
                        Button("Allow…", action: allowPausingMedia)
                    } label: {
                        Text("Pausing media needs the Accessibility permission, to press the play/pause key.")
                            .font(.callout)
                            .foregroundStyle(.secondary)
                    }
                }
            } header: {
                Text("When the microphone is in use")
            } footer: {
                Text("During a call, dictation or a recording on the earbuds, OpenBuds switches to Transparency so you hear your own voice and pauses music or video. Afterwards it restores the previous mode, unless you changed it, and resumes only what it paused.")
                    .font(.callout)
                    .foregroundStyle(.secondary)
            }

            Section {
                LabeledContent("Model", value: deviceName)
                LabeledContent("Firmware (left)", value: state?.leftFirmware ?? "—")
                LabeledContent("Firmware (right)", value: state?.rightFirmware ?? "—")
            } header: {
                Text("Earbuds")
            }

            extra

            Section {
                LabeledContent("Version", value: version)
                Link("Source code and help", destination: URL(string: "https://github.com/MicheledG/OpenBuds")!)
            } header: {
                Text("About")
            } footer: {
                Text("OpenBuds is free software (GPL-3.0-or-later), not affiliated with the earbuds' manufacturer.")
                    .font(.callout)
                    .foregroundStyle(.secondary)
            }
        }
        .formStyle(.grouped)
        .frame(width: 460)
        .fixedSize(horizontal: false, vertical: true)
    }
}
