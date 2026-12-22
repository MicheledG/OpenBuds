// SPDX-License-Identifier: GPL-3.0-or-later
// The menu bar panel. Layout and references: docs/design/macos-menu.md.

import AppKit
import OpenBudsKit
import SwiftUI

public struct PanelView: View {
    let model: PanelModel
    let actions: PanelActions

    public init(model: PanelModel, actions: PanelActions) {
        self.model = model
        self.actions = actions
    }

    public var body: some View {
        VStack(alignment: .leading, spacing: 0) {
            Text(model.deviceName)
                .font(PanelFont.title)
                .padding(.horizontal, PanelMetrics.inset)
                .padding(.top, 12)
                .padding(.bottom, 6)
                .accessibilityAddTraits(.isHeader)
            deviceRow
            if model.showsRecoveryActions {
                recoveryActions
            }
            if let name = model.permissionNeeded {
                PermissionBanner(name: name, open: actions.openPermissionSettings)
            }
            if let state = model.liveState {
                PanelDivider()
                batterySection(state)
                if !model.availability.listeningModes.isEmpty {
                    PanelDivider()
                    modeSection(state)
                }
                if state.listeningMode == .noiseCanceling, let level = state.noiseCancelingLevel, let levels = model.availability.levelRange {
                    PanelDivider()
                    LevelSection(level: level, levels: levels, enabled: model.controlsLive && model.availability.canSetLevel,
                                 setLevel: actions.setLevel)
                }
                if let wearing = state.wearingDetection, model.availability.canSetWearingDetection {
                    PanelDivider()
                    WearingRow(isOn: wearing, set: actions.setWearingDetection)
                        .disabled(!model.controlsLive)
                }
            }
            if model.connection == .connected {
                PanelDivider()
                if let target = model.switchTarget {
                    MenuRow(action: actions.switchAudio) {
                        Label("Switch Audio to \(target.isEmpty ? "Other Device" : target)", systemImage: "arrow.left.arrow.right")
                    }
                }
                MenuRow(action: actions.disconnect) {
                    Text("Disconnect")
                }
            }
            PanelDivider()
            MenuRow(action: actions.openSettings) {
                Text("OpenBuds Settings…")
            }
            MenuRow(action: actions.quit) {
                HStack {
                    Text("Quit OpenBuds")
                    Spacer()
                    Text("⌘Q").foregroundStyle(.secondary)
                }
            }
            .keyboardShortcut("q")
            .padding(.bottom, 8)
        }
        .font(PanelFont.row)
        .frame(width: PanelMetrics.width)
        .modifier(PanelBackground())
        .onExitCommand(perform: actions.close)
    }

    // MARK: Device

    private var deviceRow: some View {
        HStack(spacing: 10) {
            IconCircle(symbol: model.presence.symbolName, active: model.presence.isConnected)
            VStack(alignment: .leading, spacing: 1) {
                Text(model.statusText)
                    .foregroundStyle(model.presence.isConnected || model.presence == .audioOnly ? .primary : .secondary)
                if let detail = detailText {
                    Text(detail)
                        .font(PanelFont.secondary)
                        .foregroundStyle(.secondary)
                        .fixedSize(horizontal: false, vertical: true)
                }
                // Under the text: beside it, the button squeezed it to a few words per line.
                if case .noEarbuds = model.connection {
                    Button("Bluetooth…", action: actions.openBluetoothSettings)
                        .buttonStyle(.bordered)
                        .controlSize(.small)
                        .buttonBorderShape(.capsule)
                        .padding(.top, 4)
                }
            }
            Spacer(minLength: 8)
            deviceAction
        }
        .padding(.horizontal, PanelMetrics.inset)
        .padding(.vertical, 4)
        .accessibilityElement(children: .contain)
    }

    private var detailText: String? {
        switch model.connection {
        case .connected:
            if model.handedOffTo != nil {
                return "It takes them when OpenBuds is opened or used there. Values below are the last ones read."
            }
            guard let date = model.lastUpdate else { return "Reading…" }
            let time = date.formatted(date: .omitted, time: .shortened)
            // Not held here (yet): say the values are the last ones read.
            return model.controlsHere ? "Updated \(time)" : "Last known, updated \(time)"
        case .failed(let message): return message
        case .audioOnly(let holder, let taking, let stillThere):
            if taking { return "Taking control…" }
            if stillThere {
                return "\(holder ?? "The other device") still has them. They move here once OpenBuds is closed there and its audio has stopped for a minute."
            }
            return "Audio plays here. Modes and battery are on that device for now."
        case .noEarbuds: return "Pair the earbuds in Bluetooth settings first."
        case .disconnected: return "Open the case near this Mac, or press Connect."
        case .connecting: return nil
        }
    }

    @ViewBuilder private var deviceAction: some View {
        switch model.connection {
        case .connected where model.handedOffTo != nil:
            // Refresh would take the controls back: Move controls here says so.
            EmptyView()
        case .connected:
            Button(action: actions.refresh) {
                Image(systemName: "arrow.clockwise")
                    .font(.system(size: 12, weight: .semibold))
                    .frame(width: 24, height: 24)
                    .contentShape(Circle())
            }
            .buttonStyle(.plain)
            .foregroundStyle(.secondary)
            .disabled(model.isRefreshing)
            .help("Read the earbuds' state again")
            .accessibilityLabel("Refresh")
        case .failed, .audioOnly:
            EmptyView()
        case .disconnected:
            Button("Connect", action: actions.connect)
                .buttonStyle(.bordered)
                .controlSize(.small)
                .buttonBorderShape(.capsule)
        case .connecting:
            ProgressView().controlSize(.small)
        case .noEarbuds:
            EmptyView()
        }
    }

    /// Audio only: a calm "Take control here". After an error, or when the
    /// earbuds refused again: the whole link too, which only the user may
    /// reset because audio drops.
    private var recoveryActions: some View {
        VStack(alignment: .leading, spacing: 6) {
            switch model.connection {
            case .audioOnly(_, let taking, let stillThere):
                Button("Take control here", action: actions.takeControl)
                    .disabled(taking)
                    .help("Move the earbuds' controls to this Mac. Audio keeps playing.")
                if stillThere, model.showsTroubleshooting { troubleshooting }
            case .connected:
                Button("Move controls here", action: actions.takeControl)
                    .help("Take the earbuds' controls back to this Mac. Audio keeps playing.")
            default:
                Button("Try again", action: actions.connect)
                    .help("Connect to the earbuds' controls again.")
            }
        }
        .buttonStyle(.bordered)
        .controlSize(.small)
        .buttonBorderShape(.capsule)
        .fixedSize()
        .frame(maxWidth: .infinity, alignment: .leading)
        .padding(.horizontal, PanelMetrics.inset)
        .padding(.bottom, 4)
    }

    /// Folded away: one plain sentence and the link reset, for a stuck link only.
    private var troubleshooting: some View {
        DisclosureGroup("Troubleshooting") {
            VStack(alignment: .leading, spacing: 6) {
                Text("Resets the Bluetooth connection when the controls are stuck. Audio stops for a few seconds.")
                    .font(PanelFont.secondary)
                    .foregroundStyle(.secondary)
                    .fixedSize(horizontal: false, vertical: true)
                Button("Reconnect earbuds", action: actions.reconnectEarbuds)
            }
            .padding(.top, 4)
        }
        .font(PanelFont.secondary)
        .frame(width: PanelMetrics.width - 2 * PanelMetrics.inset, alignment: .leading)
    }

    // MARK: Battery

    private func batterySection(_ state: BudsState) -> some View {
        VStack(alignment: .leading, spacing: 2) {
            SectionHeader("Battery")
            batteryRow("Left", symbol: "earbud.left", battery: state.left, missing: "In case")
            batteryRow("Right", symbol: "earbud.right", battery: state.right, missing: "In case")
            batteryRow("Case", symbol: "earbuds.case", battery: state.caseBattery, missing: "—")
        }
    }

    private func batteryRow(_ title: String, symbol: String, battery: Battery?, missing: String) -> some View {
        HStack(spacing: 10) {
            IconCircle(symbol: symbol)
            Text(title)
            Spacer()
            if let battery {
                BatteryCapsule(battery: battery)
            } else {
                Text(missing).foregroundStyle(.secondary)
            }
        }
        .padding(.horizontal, PanelMetrics.inset)
        .padding(.vertical, 3)
        .accessibilityElement(children: .combine)
    }

    // MARK: Listening mode

    private func modeSection(_ state: BudsState) -> some View {
        VStack(alignment: .leading, spacing: 6) {
            SectionHeader("Listening Mode")
            HStack(alignment: .top, spacing: 4) {
                ForEach(ListeningMode.panelOrder.filter(model.availability.listeningModes.contains), id: \.self) { mode in
                    ModeButton(mode: mode, selected: state.listeningMode == mode) {
                        actions.setMode(mode)
                    }
                }
            }
            .padding(.horizontal, PanelMetrics.inset - 4)
            .disabled(!model.controlsLive || !model.availability.canSetMode)
            .help(model.availability.modeHint ?? "")
            if let hint = model.availability.modeHint {
                Text(hint)
                    .font(PanelFont.secondary)
                    .foregroundStyle(.secondary)
                    .fixedSize(horizontal: false, vertical: true)
                    .padding(.horizontal, PanelMetrics.inset)
            }
        }
        .padding(.bottom, 4)
    }

    // MARK: Wearing detection

}

/// "Pause When Removed", bound to the setting the earbuds report. A change
/// is read back from them, so the switch also follows a change made on
/// another device.
struct WearingRow: View {
    let isOn: Bool
    let set: (Bool) -> Void

    var body: some View {
        HStack(spacing: 10) {
            IconCircle(symbol: "ear", active: false)
            Text("Pause When Removed")
                .font(PanelFont.row)
                .lineLimit(1)
                .fixedSize()
            Spacer(minLength: 4)
            Toggle("Pause When Removed", isOn: Binding(get: { isOn }, set: set))
                .toggleStyle(.switch)
                .controlSize(.mini)
                .labelsHidden()
        }
        .padding(.horizontal, PanelMetrics.inset)
        .padding(.vertical, 3)
        .frame(width: PanelMetrics.width)
    }
}

/// Shown when pausing or resuming media is on but OpenBuds may not press the
/// play/pause key.
struct PermissionBanner: View {
    let name: String
    let open: () -> Void

    var body: some View {
        VStack(alignment: .leading, spacing: 6) {
            HStack(alignment: .top, spacing: 8) {
                Image(systemName: "exclamationmark.triangle.fill").foregroundStyle(.orange)
                VStack(alignment: .leading, spacing: 2) {
                    Text("Permission needed").font(PanelFont.row.weight(.semibold))
                    Text(PermissionCopy.detail(name))
                        .font(PanelFont.secondary)
                        .foregroundStyle(.secondary)
                        .fixedSize(horizontal: false, vertical: true)
                }
            }
            Button("Open Settings…", action: open)
                .buttonStyle(.bordered)
                .buttonBorderShape(.capsule)
                .controlSize(.small)
                .padding(.leading, 24)
        }
        .padding(10)
        .frame(maxWidth: .infinity, alignment: .leading)
        .background(Color.orange.opacity(0.12), in: RoundedRectangle(cornerRadius: 12, style: .continuous))
        .padding(.horizontal, PanelMetrics.inset - 4)
        .padding(.vertical, 4)
        .accessibilityElement(children: .combine)
    }
}

/// The noise-cancelling level as a stepped slider. It writes once, when the
/// drag ends, and ticks the trackpad at every step.
struct LevelSection: View {
    let level: Int
    let levels: ClosedRange<Int>
    let enabled: Bool
    let setLevel: (Int) -> Void
    @State private var dragging: Int?

    var body: some View {
        let shown = dragging ?? level
        VStack(alignment: .leading, spacing: 6) {
            SectionHeader("Noise Cancellation Level", trailing: "\(shown)")
            StepSlider(value: shown, range: levels, enabled: enabled) { step, ended in
                if ended {
                    dragging = nil
                    if step != level { setLevel(step) }
                } else {
                    if step != shown {
                        NSHapticFeedbackManager.defaultPerformer.perform(.levelChange, performanceTime: .now)
                    }
                    dragging = step
                }
            }
            .padding(.horizontal, PanelMetrics.inset)
            .accessibilityLabel("Noise cancellation level")
        }
        .padding(.bottom, 4)
    }
}

/// The system slider's look (accent track, white knob) drawn by hand, so it
/// keeps its colour when the panel is not the key window, with a dot per step.
struct StepSlider: View {
    let value: Int
    let range: ClosedRange<Int>
    let enabled: Bool
    /// (step, ended): called while dragging and once when the drag ends.
    let onChange: (Int, Bool) -> Void

    private let knob: CGFloat = 22
    private let track: CGFloat = 6

    var body: some View {
        GeometryReader { geo in
            let usable = geo.size.width - knob
            let steps = CGFloat(range.upperBound - range.lowerBound)
            let x = usable * CGFloat(value - range.lowerBound) / steps
            ZStack(alignment: .leading) {
                Capsule().fill(.quaternary).frame(height: track)
                Capsule()
                    .fill(enabled ? AnyShapeStyle(Color(nsColor: .controlAccentColor)) : AnyShapeStyle(.tertiary))
                    .frame(width: x + knob / 2, height: track)
                ForEach(Array(range), id: \.self) { step in
                    Circle()
                        .fill(step <= value ? AnyShapeStyle(.white.opacity(0.7)) : AnyShapeStyle(.secondary))
                        .frame(width: 3, height: 3)
                        .offset(x: usable * CGFloat(step - range.lowerBound) / steps + knob / 2 - 1.5)
                }
                Circle()
                    .fill(.white)
                    .shadow(color: .black.opacity(0.25), radius: 1.5, y: 0.5)
                    .overlay(Circle().strokeBorder(.black.opacity(0.06)))
                    .frame(width: knob, height: knob)
                    .offset(x: x)
            }
            .frame(height: knob)
            .contentShape(Rectangle())
            .gesture(DragGesture(minimumDistance: 0)
                .onChanged { onChange(step(at: $0.location.x, usable: usable), false) }
                .onEnded { onChange(step(at: $0.location.x, usable: usable), true) })
        }
        .frame(height: knob)
        .opacity(enabled ? 1 : 0.5)
        .allowsHitTesting(enabled)
        .accessibilityElement()
        .accessibilityValue("\(value) of \(range.upperBound)")
        .accessibilityAdjustableAction { direction in
            guard enabled else { return }
            switch direction {
            case .increment: if value < range.upperBound { onChange(value + 1, true) }
            case .decrement: if value > range.lowerBound { onChange(value - 1, true) }
            @unknown default: break
            }
        }
    }

    private func step(at x: CGFloat, usable: CGFloat) -> Int {
        let steps = CGFloat(range.upperBound - range.lowerBound)
        let fraction = min(max((x - knob / 2) / max(usable, 1), 0), 1)
        return range.lowerBound + Int((fraction * steps).rounded())
    }
}
