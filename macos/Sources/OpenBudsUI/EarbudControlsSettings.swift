// SPDX-License-Identifier: GPL-3.0-or-later
// The earbuds' own settings in the Settings window: sounds, game mode and
// auto power off (Earbuds tab), touch controls (Controls tab), and the
// remembered devices with Find Earbuds (Devices tab). Every control shows
// what the earbuds last reported and changes only by a write the earbuds
// then report back. See docs/design/macos-menu.md (Settings).

import OpenBudsKit
import SwiftUI

/// What the earbud panes show and do. Device addresses stay inside the
/// entries; the panes show only names.
public struct EarbudControls {
    public var settings: EarbudSettings?
    public var devices: [MultipointState.Entry]
    /// Whether this Mac's own entry is known; without it no disconnect is offered.
    public var hostKnown: Bool
    public var finding: FindEarbuds?
    /// Connected to a verified model with settings writes enabled.
    public var canChange: Bool
    /// The equalizer preset write is enabled.
    public var canSetEqualizer: Bool
    /// The custom curve write is enabled (field-test switch until verified).
    public var canSetCustomEqualizer: Bool
    public var apply: (SettingsWrite) -> Void
    public var setDevice: (MultipointState.Entry, Bool) -> Void
    public var startFinding: (FindEarbuds) -> Void
    public var stopFinding: () -> Void
    /// The control channel is held on this Mac.
    public var controlsHere: Bool = false
    /// The user gave the controls to the other device and has not taken them back.
    public var handedOff: Bool = false
    /// The status line while another device holds the controls, nil otherwise.
    public var elsewhere: String?
    /// "Move controls here".
    public var takeControl: () -> Void = {}
    /// "Give controls to <device>".
    public var giveControl: () -> Void = {}

    public init(settings: EarbudSettings?, devices: [MultipointState.Entry] = [], hostKnown: Bool = false,
                finding: FindEarbuds? = nil, canChange: Bool, canSetEqualizer: Bool = false, canSetCustomEqualizer: Bool = false,
                apply: @escaping (SettingsWrite) -> Void = { _ in },
                setDevice: @escaping (MultipointState.Entry, Bool) -> Void = { _, _ in },
                startFinding: @escaping (FindEarbuds) -> Void = { _ in },
                stopFinding: @escaping () -> Void = {}) {
        self.settings = settings
        self.devices = devices
        self.hostKnown = hostKnown
        self.finding = finding
        self.canChange = canChange
        self.canSetEqualizer = canSetEqualizer
        self.canSetCustomEqualizer = canSetCustomEqualizer
        self.apply = apply
        self.setDevice = setDevice
        self.startFinding = startFinding
        self.stopFinding = stopFinding
    }

    func binding(_ value: Bool?, _ write: @escaping (Bool) -> SettingsWrite) -> Binding<Bool> {
        Binding(get: { value ?? false }, set: { apply(write($0)) })
    }
}

/// Sounds, game mode and auto power off, for the Earbuds tab.
public struct EarbudSettingsSection: View {
    let controls: EarbudControls

    public init(controls: EarbudControls) { self.controls = controls }

    public var body: some View {
        if let s = controls.settings {
            Section {
                if s.tapTone != nil {
                    Toggle(isOn: controls.binding(s.tapTone) { .tone(.tap, on: $0) }) {
                        SettingsLabel(L("Tap Sound"), symbol: "hand.tap.fill", color: .pink)
                    }
                }
                if s.lowBatteryTone != nil {
                    Toggle(isOn: controls.binding(s.lowBatteryTone) { .tone(.lowBattery, on: $0) }) {
                        SettingsLabel(L("Low Battery Alert"), symbol: "battery.25percent", color: .red)
                    }
                }
                if s.wearingTone != nil {
                    Toggle(isOn: controls.binding(s.wearingTone) { .tone(.wearing, on: $0) }) {
                        SettingsLabel(L("In-Ear Sound"), symbol: "ear.fill", color: .teal)
                    }
                }
                if s.gameMode != nil {
                    Toggle(isOn: controls.binding(s.gameMode) { .featureSwitch(.game, on: $0) }) {
                        SettingsLabel(L("Game Mode"), symbol: "gamecontroller.fill", color: .purple,
                                      detail: L("The earbuds may reconnect for a moment when you change this."))
                    }
                }
                if s.autoPowerOffEnabled != nil {
                    Picker(selection: autoPowerOff) {
                        ForEach(SettingsWrite.autoPowerOffMinutes, id: \.self) { Text(L("After %d Minutes", $0)).tag($0) }
                        Text(L("Never")).tag(0)
                    } label: {
                        SettingsLabel(L("Auto Power Off"), symbol: "powersleep", color: .gray)
                    }
                }
            } header: {
                Text(L("Earbud Settings"))
            }
            .disabled(!controls.canChange)

            if let position = s.equalizerPosition {
                Section {
                    if controls.canSetEqualizer {
                        Picker(selection: equalizer(position)) {
                            ForEach(Equalizer.presets) { Text($0.title).tag($0.id) }
                            Text(L("Custom")).tag(Equalizer.customPosition)
                            if Equalizer.preset(id: position) == nil && position != Equalizer.customPosition { Text(L("Other")).tag(position) }
                        } label: {
                            SettingsLabel(L("Equalizer"), symbol: "slider.vertical.3", color: .indigo)
                        }
                    } else {
                        LabeledContent {
                            Text(Equalizer.preset(id: position)?.title ?? L("Custom")).foregroundStyle(.secondary)
                        } label: {
                            SettingsLabel(L("Equalizer"), symbol: "slider.vertical.3", color: .indigo)
                        }
                    }
                    if position == Equalizer.customPosition {
                        CustomEqualizerBands(gains: s.customEqualizerGains ?? Array(repeating: 0, count: Equalizer.customBands.count),
                                             enabled: controls.canSetCustomEqualizer) { gains in
                            controls.apply(.customEqualizer(gains: gains, hearID: s.hearID))
                        }
                    }
                } footer: {
                    if position == Equalizer.customPosition && !controls.canSetCustomEqualizer {
                        Text(L("Changing the custom curve from OpenBuds is still being tested."))
                            .settingsFooter()
                    }
                }
                .disabled(!controls.canChange)
            }
        }
    }

    private func equalizer(_ position: UInt16) -> Binding<UInt16> {
        let hearID = controls.settings?.hearID ?? Equalizer.HearID()
        let custom = controls.settings?.customEqualizerGains ?? Array(repeating: 0, count: Equalizer.customBands.count)
        return Binding(get: { position }, set: { id in
            guard id != position else { return }
            if id == Equalizer.customPosition {
                guard controls.canSetCustomEqualizer else { return }
                controls.apply(.customEqualizer(gains: custom, hearID: hearID))
            } else if Equalizer.preset(id: id) != nil {
                controls.apply(.equalizer(presetID: id, hearID: hearID))
            }
        })
    }

    private var autoPowerOff: Binding<Int> {
        let s = controls.settings
        return Binding(
            get: { s?.autoPowerOffEnabled == true ? (s?.autoPowerOffMinutes ?? 0) : 0 },
            set: { controls.apply(.autoPowerOff(minutes: $0 == 0 ? nil : $0)) }
        )
    }
}

/// The custom curve's eight bands as vertical sliders, in the manner of the
/// system's equalizers. A band is written when its slider is let go.
struct CustomEqualizerBands: View {
    let gains: [Float]
    let enabled: Bool
    let write: ([Float]) -> Void
    @State private var editing: [Float]?

    var body: some View {
        let shown = editing ?? gains
        VStack(spacing: 4) {
            HStack(alignment: .bottom, spacing: 0) {
                VStack {
                    Text("+6 dB")
                    Spacer()
                    Text("0")
                    Spacer()
                    Text("−6 dB")
                }
                .font(.caption2)
                .foregroundStyle(.secondary)
                .frame(height: 120)
                ForEach(Equalizer.customBands.indices, id: \.self) { i in
                    VStack(spacing: 4) {
                        Slider(value: band(i, shown), in: -Double(Equalizer.customRange)...Double(Equalizer.customRange), step: 0.5) { active in
                            if !active, let edited = editing {
                                editing = nil
                                write(edited)
                            }
                        }
                        .controlSize(.small)
                        .rotationEffect(.degrees(-90))
                        .frame(width: 120, height: 24)
                        .frame(width: 34, height: 120)
                        .accessibilityLabel(Self.label(Equalizer.customBands[i]))
                        .accessibilityValue(L("%@ decibels", String(format: "%+.1f", shown[i])))
                        Text(Self.label(Equalizer.customBands[i]))
                            .font(.caption2)
                            .foregroundStyle(.secondary)
                    }
                    .frame(maxWidth: .infinity)
                }
            }
        }
        .padding(.vertical, 4)
        .disabled(!enabled)
    }

    private func band(_ i: Int, _ shown: [Float]) -> Binding<Double> {
        Binding(get: { Double(shown[i]) }, set: { value in
            var next = editing ?? gains
            next[i] = Float((value * 2).rounded() / 2)
            editing = next
        })
    }

    static func label(_ hz: Float) -> String {
        hz >= 1000 ? String(format: hz.truncatingRemainder(dividingBy: 1000) == 0 ? "%.0fk" : "%.1fk", hz / 1000) : String(format: "%.0f", hz)
    }
}

/// Touch controls per bud and gesture.
public struct TouchControlsSettingsPane: View {
    let controls: EarbudControls

    public init(controls: EarbudControls) { self.controls = controls }

    public var body: some View {
        SettingsPane {
            if let s = controls.settings, !s.touch.isEmpty {
                ForEach(SettingsWrite.Side.allCases, id: \.self) { side in
                    Section {
                        ForEach(SettingsWrite.Gesture.allCases, id: \.self) { gesture in
                            if let action = s.touch[.init(side, gesture)] {
                                Picker(gesture.title, selection: binding(side, gesture, action)) {
                                    ForEach(options(including: action.bothBuds), id: \.self) {
                                        Text(SettingsWrite.touchActionTitle($0)).tag($0)
                                    }
                                }
                                .font(PanelFont.row)
                            }
                        }
                    } header: {
                        Text(side == .left ? L("Left Bud") : L("Right Bud"))
                    }
                }
                if let level = s.touchSensitivity {
                    Section {
                        Picker(L("Touch Sensitivity"), selection: Binding(get: { level }, set: { controls.apply(.touchSensitivity($0)) })) {
                            Text(L("Low")).tag(UInt8(0))
                            Text(L("Medium")).tag(UInt8(1))
                            Text(L("High")).tag(UInt8(2))
                        }
                        .font(PanelFont.row)
                    }
                }
                Section {} footer: {
                    Text(L("These are the actions while you wear both buds. What a single bud does stays as set."))
                        .settingsFooter()
                }
                .disabled(!controls.canChange)
            } else {
                Section {
                    if let elsewhere = controls.elsewhere {
                        ElsewhereRow(status: elsewhere, takeControl: controls.takeControl)
                    } else {
                        Text(L("Connect the earbuds to change their touch controls."))
                            .font(PanelFont.row)
                            .foregroundStyle(.secondary)
                    }
                }
            }
        }
        .disabled(!controls.canChange && controls.elsewhere == nil)
    }

    private func options(including current: UInt8) -> [UInt8] {
        let known = SettingsWrite.touchActionTitles.map(\.id)
        return known.contains(current) ? known : known + [current]
    }

    private func binding(_ side: SettingsWrite.Side, _ gesture: SettingsWrite.Gesture,
                         _ action: EarbudSettings.TouchAction) -> Binding<UInt8> {
        Binding(get: { action.bothBuds }, set: {
            controls.apply(.touch(side: side, gesture: gesture, bothBuds: $0, oneBud: action.oneBud))
        })
    }
}

/// Shown instead of what the earbuds report while another device holds the controls.
struct ElsewhereRow: View {
    let status: String
    let takeControl: () -> Void

    var body: some View {
        LabeledContent {
            Button(L("Move controls here"), action: takeControl)
        } label: {
            Text(status).font(PanelFont.row)
        }
    }
}

/// Remembered devices with connect/disconnect, and Find Earbuds.
public struct DevicesSettingsPane: View {
    let controls: EarbudControls
    @State private var confirmFind: FindEarbuds?

    public init(controls: EarbudControls) { self.controls = controls }

    public var body: some View {
        SettingsPane {
            Section {
                if let elsewhere = controls.elsewhere {
                    ElsewhereRow(status: elsewhere, takeControl: controls.takeControl)
                } else if controls.devices.isEmpty {
                    Text(controls.canChange ? L("Reading the devices…") : L("Connect the earbuds to see their devices."))
                        .font(PanelFont.row)
                        .foregroundStyle(.secondary)
                }
                ForEach(controls.devices) { device in
                    LabeledContent {
                        if device.isHost {
                            if controls.controlsHere {
                                Text(L("Controls here")).foregroundStyle(.secondary)
                            } else {
                                Button(L("Move controls here"), action: controls.takeControl)
                                    .help(L("Take the earbuds' controls to this Mac. Audio keeps playing on every device."))
                            }
                        } else if device.isConnected {
                            HStack {
                                if controls.controlsHere {
                                    Button(L("Give controls to %@", Self.name(device)), action: controls.giveControl)
                                        .help(L("This Mac lets go of the controls. Audio keeps playing on both devices."))
                                }
                                Button(L("Disconnect")) { controls.setDevice(device, false) }
                                    .disabled(!controls.canChange || !controls.hostKnown)
                                    .help(L("Disconnect this device from the earbuds. Its audio stops."))
                            }
                        } else {
                            Button(L("Connect")) { controls.setDevice(device, true) }
                                .disabled(!controls.canChange)
                        }
                    } label: {
                        SettingsLabel(Self.name(device),
                                      symbol: device.isHost ? "laptopcomputer" : "iphone",
                                      color: device.isConnected ? .blue : .gray,
                                      detail: detail(device))
                    }
                }
            } header: {
                Text(L("Devices"))
            } footer: {
                VStack(alignment: .leading, spacing: 4) {
                    Text(L("The earbuds play from up to two connected devices at a time."))
                    Text(controlsFooter)
                }
                .settingsFooter()
            }

            Section {
                if let finding = controls.finding {
                    LabeledContent {
                        Button(L("Stop"), action: controls.stopFinding)
                    } label: {
                        SettingsLabel(L("Playing Sound"), symbol: "speaker.wave.3.fill", color: .orange,
                                      detail: L("%@. Stops after a minute or when you put a bud in.", budsTitle(finding)))
                    }
                } else {
                    LabeledContent {
                        HStack {
                            Button(L("Left")) { confirmFind = FindEarbuds(left: true, right: false) }
                            Button(L("Right")) { confirmFind = FindEarbuds(left: false, right: true) }
                            Button(L("Both")) { confirmFind = FindEarbuds(left: true, right: true) }
                        }
                    } label: {
                        SettingsLabel(L("Find Earbuds"), symbol: "speaker.wave.3.fill", color: .orange)
                    }
                }
            }
            .disabled(!controls.canChange)
        }
        .alert(L("Play a loud sound?"), isPresented: Binding(get: { confirmFind != nil }, set: { if !$0 { confirmFind = nil } }),
               presenting: confirmFind) { target in
            Button(L("Play Sound")) { controls.startFinding(target) }
            Button(L("Cancel"), role: .cancel) {}
        } message: { _ in
            Text(L("The sound is very loud. Take the buds out of your ears first."))
        }
    }

    static func name(_ device: MultipointState.Entry) -> String {
        device.name.isEmpty ? L("Unnamed Device") : device.name
    }

    /// The limits, plainly: one device holds the controls, and the earbuds
    /// cannot pass them on by themselves.
    private var controlsFooter: String {
        let other = controls.devices.first { $0.isConnected && !$0.isHost }.map(Self.name)
        if controls.handedOff {
            guard let other else {
                return L("Controls given to the other device. It takes them when OpenBuds is opened or used there. They come back when you open the OpenBuds menu on this Mac.")
            }
            return L("Controls given to %@. It takes them when OpenBuds is opened or used there. They come back when you open the OpenBuds menu on this Mac.", other)
        }
        guard let other else {
            return L("Only one device has the controls at a time. Giving them away keeps audio on both devices; the other device takes them the next time OpenBuds is opened or used there.")
        }
        return L("Only one device has the controls at a time. Giving them away keeps audio on both devices; %@ takes them the next time OpenBuds is opened or used there.", other)
    }

    private func detail(_ device: MultipointState.Entry) -> String {
        if device.isPlaying { return L("Connected, playing") }
        return device.isConnected ? L("Connected", context: "device") : L("Remembered")
    }

    private func budsTitle(_ f: FindEarbuds) -> String {
        f.left && f.right ? L("Both buds") : (f.left ? L("Left bud") : L("Right bud"))
    }
}
