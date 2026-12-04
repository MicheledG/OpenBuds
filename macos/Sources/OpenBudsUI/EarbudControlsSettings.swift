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
                        SettingsLabel("Tap Sound", symbol: "hand.tap.fill", color: .pink,
                                      detail: "Play a sound when you tap a bud.")
                    }
                }
                if s.lowBatteryTone != nil {
                    Toggle(isOn: controls.binding(s.lowBatteryTone) { .tone(.lowBattery, on: $0) }) {
                        SettingsLabel("Low Battery Alert", symbol: "battery.25percent", color: .red,
                                      detail: "Play an alert when the buds run low.")
                    }
                }
                if s.wearingTone != nil {
                    Toggle(isOn: controls.binding(s.wearingTone) { .tone(.wearing, on: $0) }) {
                        SettingsLabel("In-Ear Sound", symbol: "ear.fill", color: .teal,
                                      detail: "Play a sound when you put a bud in your ear.")
                    }
                }
                if s.gameMode != nil {
                    Toggle(isOn: controls.binding(s.gameMode) { .featureSwitch(.game, on: $0) }) {
                        SettingsLabel("Game Mode", symbol: "gamecontroller.fill", color: .purple,
                                      detail: "Lower audio delay. The earbuds may reconnect for a moment when you change this.")
                    }
                }
                if s.autoPowerOffEnabled != nil {
                    Picker(selection: autoPowerOff) {
                        ForEach(SettingsWrite.autoPowerOffMinutes, id: \.self) { Text("After \($0) Minutes").tag($0) }
                        Text("Never").tag(0)
                    } label: {
                        SettingsLabel("Auto Power Off", symbol: "powersleep", color: .gray,
                                      detail: "Turn the buds off after they have been idle and disconnected for a while.")
                    }
                }
            } header: {
                Text("Earbud Settings")
            }
            .disabled(!controls.canChange)

            if let position = s.equalizerPosition {
                Section {
                    if controls.canSetEqualizer {
                        Picker(selection: equalizer(position)) {
                            ForEach(Equalizer.presets) { Text($0.title).tag($0.id) }
                            Text("Custom").tag(Equalizer.customPosition)
                            if Equalizer.preset(id: position) == nil && position != Equalizer.customPosition { Text("Other").tag(position) }
                        } label: {
                            SettingsLabel("Equalizer", symbol: "slider.vertical.3", color: .indigo,
                                          detail: "The earbuds' own sound presets.")
                        }
                    } else {
                        LabeledContent {
                            Text(Equalizer.preset(id: position)?.title ?? "Custom").foregroundStyle(.secondary)
                        } label: {
                            SettingsLabel("Equalizer", symbol: "slider.vertical.3", color: .indigo,
                                          detail: "The earbuds' own sound presets.")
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
                        Text("Changing the custom curve from OpenBuds is still being tested.")
                            .font(PanelFont.secondary)
                            .foregroundStyle(.secondary)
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
                        .accessibilityValue(String(format: "%+.1f decibels", shown[i]))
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
                        Text("\(side.title) Bud")
                    }
                }
                if let level = s.touchSensitivity {
                    Section {
                        Picker("Touch Sensitivity", selection: Binding(get: { level }, set: { controls.apply(.touchSensitivity($0)) })) {
                            Text("Low").tag(UInt8(0))
                            Text("Medium").tag(UInt8(1))
                            Text("High").tag(UInt8(2))
                        }
                        .font(PanelFont.row)
                    }
                }
                Section {} footer: {
                    Text("These are the actions while you wear both buds. What a single bud does stays as set.")
                        .font(PanelFont.secondary)
                        .foregroundStyle(.secondary)
                }
                .disabled(!controls.canChange)
            } else {
                Section {
                    Text("Connect the earbuds to change their touch controls.")
                        .font(PanelFont.row)
                        .foregroundStyle(.secondary)
                }
            }
        }
        .disabled(!controls.canChange)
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

/// Remembered devices with connect/disconnect, and Find Earbuds.
public struct DevicesSettingsPane: View {
    let controls: EarbudControls
    @State private var confirmFind: FindEarbuds?

    public init(controls: EarbudControls) { self.controls = controls }

    public var body: some View {
        SettingsPane {
            Section {
                if controls.devices.isEmpty {
                    Text(controls.canChange ? "Reading the devices…" : "Connect the earbuds to see their devices.")
                        .font(PanelFont.row)
                        .foregroundStyle(.secondary)
                }
                ForEach(controls.devices) { device in
                    LabeledContent {
                        if device.isHost {
                            if controls.controlsHere {
                                Text("Controls here").foregroundStyle(.secondary)
                            } else {
                                Button("Move controls here", action: controls.takeControl)
                                    .help("Take the earbuds' controls to this Mac. Audio keeps playing on every device.")
                            }
                        } else if device.isConnected {
                            HStack {
                                if controls.controlsHere {
                                    Button("Give controls to \(Self.name(device))", action: controls.giveControl)
                                        .help("This Mac lets go of the controls. Audio keeps playing on both devices.")
                                }
                                Button("Disconnect") { controls.setDevice(device, false) }
                                    .disabled(!controls.canChange || !controls.hostKnown)
                                    .help("Disconnect this device from the earbuds. Its audio stops.")
                            }
                        } else {
                            Button("Connect") { controls.setDevice(device, true) }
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
                Text("Devices")
            } footer: {
                VStack(alignment: .leading, spacing: 4) {
                    Text("The earbuds play from up to two connected devices at a time.")
                    Text(controlsFooter)
                }
                .font(PanelFont.secondary)
                .foregroundStyle(.secondary)
            }

            Section {
                if let finding = controls.finding {
                    LabeledContent {
                        Button("Stop", action: controls.stopFinding)
                    } label: {
                        SettingsLabel("Playing Sound", symbol: "speaker.wave.3.fill", color: .orange,
                                      detail: "\(budsTitle(finding)). Stops after a minute or when you put a bud in.")
                    }
                } else {
                    LabeledContent {
                        HStack {
                            Button("Left") { confirmFind = FindEarbuds(left: true, right: false) }
                            Button("Right") { confirmFind = FindEarbuds(left: false, right: true) }
                            Button("Both") { confirmFind = FindEarbuds(left: true, right: true) }
                        }
                    } label: {
                        SettingsLabel("Find Earbuds", symbol: "speaker.wave.3.fill", color: .orange,
                                      detail: "Play a loud sound on a bud to find it.")
                    }
                }
            }
            .disabled(!controls.canChange)
        }
        .alert("Play a loud sound?", isPresented: Binding(get: { confirmFind != nil }, set: { if !$0 { confirmFind = nil } }),
               presenting: confirmFind) { target in
            Button("Play Sound") { controls.startFinding(target) }
            Button("Cancel", role: .cancel) {}
        } message: { _ in
            Text("The sound is very loud. Take the buds out of your ears first.")
        }
    }

    static func name(_ device: MultipointState.Entry) -> String {
        device.name.isEmpty ? "Unnamed Device" : device.name
    }

    /// The limits, plainly: one device holds the controls, and the earbuds
    /// cannot pass them on by themselves.
    private var controlsFooter: String {
        let other = controls.devices.first { $0.isConnected && !$0.isHost }.map(Self.name) ?? "the other device"
        if controls.handedOff {
            return "Controls given to \(other). It takes them when OpenBuds is opened or used there. Until then nobody has them; use Move controls here to take them back."
        }
        return "Only one device has the controls at a time. Giving them away keeps audio on both devices; \(other) takes them the next time OpenBuds is opened or used there."
    }

    private func detail(_ device: MultipointState.Entry) -> String {
        if device.isPlaying { return "Connected, playing" }
        return device.isConnected ? "Connected" : "Remembered"
    }

    private func budsTitle(_ f: FindEarbuds) -> String {
        f.left && f.right ? "Both buds" : (f.left ? "Left bud" : "Right bud")
    }
}
