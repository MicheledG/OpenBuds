// SPDX-License-Identifier: GPL-3.0-or-later
// The Settings window's panes, laid out like System Settings: a grouped form,
// rows with a coloured rounded-square symbol, the title in 13 pt and the
// explanation under it in 11 pt (the menu panel's type scale). The window
// shows them as toolbar tabs. See docs/design/macos-menu.md (Settings).

import OpenBudsKit
import SwiftUI

/// What the panes show and change. Bindings come from the app (AppStorage and
/// the login item); everything else is read-only.
public struct SettingsValues {
    public var launchAtLogin: Binding<Bool>
    public var launchAtLoginError: String?
    public var transparencyDuringCalls: Binding<Bool>
    public var pauseMediaDuringCalls: Binding<Bool>
    public var resumeFromCase: Binding<Bool>
    /// Whether OpenBuds may press the play/pause key (Accessibility).
    public var canPressMediaKeys: Bool
    /// The permission's name in System Settings ("Device Control and Data Access" on macOS 27).
    public var permissionName: String
    public var allowMediaKeys: () -> Void
    public var checkForUpdates: () -> Void
    /// Install a newer version when OpenBuds starts or its panel opens.
    public var autoInstallUpdates: Binding<Bool> = .constant(false)
    public var deviceName: String
    public var state: BudsState?
    public var version: String

    public init(
        launchAtLogin: Binding<Bool>, launchAtLoginError: String? = nil,
        transparencyDuringCalls: Binding<Bool>, pauseMediaDuringCalls: Binding<Bool>, resumeFromCase: Binding<Bool>,
        canPressMediaKeys: Bool, permissionName: String = "Accessibility", allowMediaKeys: @escaping () -> Void = {}, checkForUpdates: @escaping () -> Void = {},
        deviceName: String, state: BudsState?, version: String
    ) {
        self.launchAtLogin = launchAtLogin
        self.launchAtLoginError = launchAtLoginError
        self.transparencyDuringCalls = transparencyDuringCalls
        self.pauseMediaDuringCalls = pauseMediaDuringCalls
        self.resumeFromCase = resumeFromCase
        self.canPressMediaKeys = canPressMediaKeys
        self.permissionName = permissionName
        self.allowMediaKeys = allowMediaKeys
        self.checkForUpdates = checkForUpdates
        self.deviceName = deviceName
        self.state = state
        self.version = version
    }

    var needsMediaKeys: Bool {
        (pauseMediaDuringCalls.wrappedValue || resumeFromCase.wrappedValue) && !canPressMediaKeys
    }
}

/// The text that explains the missing media key permission, in the panel and Settings.
public enum PermissionCopy {
    public static func detail(_ name: String) -> String {
        "Turn on OpenBuds in Privacy & Security › \(name). Without it OpenBuds cannot pause media during calls or resume playback from the case."
    }
}

public enum SettingsMetrics {
    public static let width: CGFloat = 500
}

// MARK: Panes

/// General: login item and updates.
public struct GeneralSettingsPane: View {
    let values: SettingsValues

    public init(values: SettingsValues) { self.values = values }

    public var body: some View {
        SettingsPane {
            Section {
                Toggle(isOn: values.launchAtLogin) {
                    SettingsLabel("Open at Login", symbol: "power", color: .gray,
                                  detail: "Start OpenBuds in the menu bar when you log in.")
                }
                if let error = values.launchAtLoginError {
                    Text(error).font(PanelFont.secondary).foregroundStyle(.red)
                }
            }
            Section {
                LabeledContent {
                    Button("Check for Updates…", action: values.checkForUpdates)
                } label: {
                    SettingsLabel("Version \(values.version)", symbol: "arrow.down.circle", color: .blue,
                                  detail: "OpenBuds updates itself and reopens. Homebrew works too.")
                }
                Toggle(isOn: values.autoInstallUpdates) {
                    SettingsLabel("Install Updates Automatically", symbol: "arrow.triangle.2.circlepath", color: .green,
                                  detail: "Checked when OpenBuds starts or its panel opens, at most every six hours. Never during a call.")
                }
            }
        }
    }
}

/// Earbuds: the connected model, and what OpenBuds does on its own.
public struct EarbudsSettingsPane<Extra: View>: View {
    let values: SettingsValues
    let extra: Extra

    public init(values: SettingsValues, @ViewBuilder extra: () -> Extra = { EmptyView() }) {
        self.values = values
        self.extra = extra()
    }

    public var body: some View {
        SettingsPane {
            if values.needsMediaKeys {
                Section {
                    LabeledContent {
                        Button("Open Settings…", action: values.allowMediaKeys)
                    } label: {
                        SettingsLabel("Permission Needed", symbol: "exclamationmark.triangle.fill", color: .orange,
                                      detail: PermissionCopy.detail(values.permissionName))
                    }
                }
            }
            Section {
                LabeledContent {
                    Text(firmware).foregroundStyle(.secondary)
                } label: {
                    SettingsLabel(values.deviceName, symbol: "earbuds", color: .indigo,
                                  detail: values.state == nil ? "Not connected" : "Connected")
                }
            }

            Section {
                Toggle(isOn: values.transparencyDuringCalls) {
                    SettingsLabel("Switch to Transparency", symbol: "person.wave.2.fill", color: .blue,
                                  detail: "Hear your own voice during calls, dictation and recordings. The previous mode comes back afterwards, unless you changed it.")
                }
                Toggle(isOn: values.pauseMediaDuringCalls) {
                    SettingsLabel("Pause Media", symbol: "pause.fill", color: .orange,
                                  detail: "Pause music or video while the microphone is in use, and resume only what OpenBuds paused.")
                }
            } header: {
                Text("When the Microphone Is in Use")
            }

            Section {
                Toggle(isOn: values.resumeFromCase) {
                    SettingsLabel("Resume Playback", symbol: "play.fill", color: .green,
                                  detail: "If taking a bud out paused playback, resume it when you put that bud in the case and keep wearing the other one.")
                }
            } header: {
                Text("When You Put a Bud in the Case")
            }

            extra
        }
    }

    private var firmware: String {
        guard let state = values.state else { return "—" }
        let left = state.leftFirmware ?? "—", right = state.rightFirmware ?? "—"
        return left == right ? "Firmware \(left)" : "Firmware \(left) / \(right)"
    }
}

/// About: name, version, licence and the non-affiliation note.
public struct AboutSettingsPane: View {
    let values: SettingsValues

    public init(values: SettingsValues) { self.values = values }

    public var body: some View {
        SettingsPane {
            Section {
                LabeledContent {
                    Text(values.version).foregroundStyle(.secondary)
                } label: {
                    SettingsLabel("OpenBuds", symbol: "info", color: .gray,
                                  detail: "Free software under the GPL-3.0-or-later.")
                }
                LabeledContent {
                    Link("GitHub", destination: URL(string: "https://github.com/MicheledG/OpenBuds")!)
                } label: {
                    SettingsLabel("Source Code and Help", symbol: "chevron.left.forwardslash.chevron.right", color: .gray)
                }
            } footer: {
                Text("OpenBuds is not affiliated with the earbuds' manufacturer.")
                    .font(PanelFont.secondary)
                    .foregroundStyle(.secondary)
            }
        }
    }
}

// MARK: Building blocks

/// A grouped form at the Settings window's width, sized to its content.
struct SettingsPane<Content: View>: View {
    @ViewBuilder let content: Content

    var body: some View {
        Form { content }
            .formStyle(.grouped)
            .scrollDisabled(true)
            .frame(width: SettingsMetrics.width)
            .fixedSize(horizontal: false, vertical: true)
    }
}

/// A row label as in System Settings: a white symbol on a coloured rounded
/// square, the title, and an optional explanation under it.
public struct SettingsLabel: View {
    let title: String
    let symbol: String
    let color: Color
    let detail: String?

    public init(_ title: String, symbol: String, color: Color, detail: String? = nil) {
        self.title = title
        self.symbol = symbol
        self.color = color
        self.detail = detail
    }

    public var body: some View {
        HStack(alignment: detail == nil ? .center : .top, spacing: 10) {
            SettingsIcon(symbol: symbol, color: color)
            VStack(alignment: .leading, spacing: 2) {
                Text(title).font(PanelFont.row)
                if let detail {
                    Text(detail)
                        .font(PanelFont.secondary)
                        .foregroundStyle(.secondary)
                        .fixedSize(horizontal: false, vertical: true)
                }
            }
        }
        .accessibilityElement(children: .combine)
    }
}

/// The 20 pt rounded square with a white symbol used by System Settings rows.
struct SettingsIcon: View {
    let symbol: String
    let color: Color

    var body: some View {
        RoundedRectangle(cornerRadius: 5, style: .continuous)
            .fill(color.gradient)
            .frame(width: 20, height: 20)
            .overlay {
                Image(systemName: symbol)
                    .font(.system(size: 11, weight: .semibold))
                    .foregroundStyle(.white)
            }
            .accessibilityHidden(true)
    }
}
