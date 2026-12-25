// SPDX-License-Identifier: GPL-3.0-or-later
// Building blocks of the menu panel, modelled on the system's menu bar
// modules (Sound, Bluetooth): 32 pt circular icons, inline battery capsules,
// grey section headers and full-width hover rows.

import AppKit
import OpenBudsKit
import SwiftUI

/// The panel's background: Liquid Glass on macOS 26 and later, the menu
/// material before. Reduce Transparency falls back to an opaque background.
struct PanelBackground: ViewModifier {
    static let cornerRadius: CGFloat = 22
    @Environment(\.accessibilityReduceTransparency) private var reduceTransparency
    @Environment(\.panelSnapshot) private var snapshot
    @Environment(\.colorScheme) private var colorScheme

    func body(content: Content) -> some View {
        let shape = RoundedRectangle(cornerRadius: Self.cornerRadius, style: .continuous)
        if snapshot {
            // Offscreen renders cannot sample a backdrop: a flat stand-in for the glass.
            content
                .background(colorScheme == .dark ? Color(white: 0.17, opacity: 0.82) : Color(white: 0.98, opacity: 0.78), in: shape)
                .overlay(shape.strokeBorder(.white.opacity(colorScheme == .dark ? 0.12 : 0.6), lineWidth: 1))
        } else if reduceTransparency {
            content.background(Color(nsColor: .windowBackgroundColor), in: shape)
        } else {
            #if compiler(>=6.2)
            if #available(macOS 26, *) {
                content.glassEffect(.regular, in: shape)
            } else {
                content.background(VisualEffectBackground(material: .menu).clipShape(shape))
            }
            #else
            content.background(VisualEffectBackground(material: .menu).clipShape(shape))
            #endif
        }
    }
}

extension EnvironmentValues {
    /// Set by the snapshot tests, which render without a window backdrop.
    @Entry public var panelSnapshot = false
}

struct VisualEffectBackground: NSViewRepresentable {
    var material: NSVisualEffectView.Material

    func makeNSView(context: Context) -> NSVisualEffectView {
        let view = NSVisualEffectView()
        view.material = material
        view.blendingMode = .behindWindow
        view.state = .active
        return view
    }

    func updateNSView(_ view: NSVisualEffectView, context: Context) {
        view.material = material
    }
}

/// A 32 pt circle with a symbol: accent fill when active, grey otherwise.
struct IconCircle: View {
    let symbol: String
    var active = false
    var size: CGFloat = 32
    @Environment(\.isEnabled) private var isEnabled

    var body: some View {
        ZStack {
            Circle().fill(active ? AnyShapeStyle(Color(nsColor: .controlAccentColor)) : AnyShapeStyle(.quaternary))
            Image(systemName: symbol)
                .font(.system(size: size * 0.44, weight: .medium))
                .foregroundStyle(active ? AnyShapeStyle(.white) : AnyShapeStyle(.primary))
        }
        .frame(width: size, height: size)
        .opacity(isEnabled ? 1 : 0.45)
        .accessibilityHidden(true)
    }
}

/// The battery glyph of the system menus: a rounded capsule filled to the
/// level, green with a bolt while charging, red at 10 % or less.
struct BatteryCapsule: View {
    let battery: Battery

    var body: some View {
        let fraction = CGFloat(min(max(battery.percent, 0), 100)) / 100
        HStack(spacing: 6) {
            Text("\(battery.percent)%")
                .monospacedDigit()
                .foregroundStyle(.secondary)
            ZStack(alignment: .leading) {
                RoundedRectangle(cornerRadius: 3.5, style: .continuous)
                    .fill(.quaternary)
                RoundedRectangle(cornerRadius: 3.5, style: .continuous)
                    .fill(fillColor)
                    .frame(width: max(4, 26 * fraction))
                if battery.isCharging {
                    Image(systemName: "bolt.fill")
                        .font(.system(size: 8, weight: .bold))
                        .foregroundStyle(.white)
                        .shadow(color: .black.opacity(0.35), radius: 0.5)
                        .frame(width: 26)
                }
            }
            .frame(width: 26, height: 12)
        }
        .accessibilityElement(children: .ignore)
        .accessibilityLabel(battery.isCharging ? L("%d percent, charging", battery.percent) : L("%d percent", battery.percent))
    }

    private var fillColor: Color {
        if battery.isCharging { return .green }
        if battery.percent <= 10 { return .red }
        return .primary.opacity(0.85)
    }
}

/// A grey section header, as "Output" in the Sound menu.
struct SectionHeader: View {
    let title: String
    var trailing: String?

    init(_ title: String, trailing: String? = nil) {
        self.title = title
        self.trailing = trailing
    }

    var body: some View {
        HStack {
            Text(title)
            Spacer()
            if let trailing { Text(trailing).monospacedDigit() }
        }
        .font(PanelFont.header)
        .foregroundStyle(.secondary)
        .padding(.horizontal, PanelMetrics.inset)
        .padding(.top, 6)
        .padding(.bottom, 2)
        .accessibilityAddTraits(.isHeader)
    }
}

/// A full-width row that highlights on hover like a menu item.
struct MenuRow<Content: View>: View {
    let action: () -> Void
    @ViewBuilder let content: Content
    @State private var hovering = false
    @Environment(\.isEnabled) private var isEnabled

    var body: some View {
        Button(action: action) {
            content
                .frame(maxWidth: .infinity, alignment: .leading)
                .padding(.horizontal, PanelMetrics.inset - 6)
                .padding(.vertical, 5)
                .contentShape(Rectangle())
                .background(
                    RoundedRectangle(cornerRadius: 8, style: .continuous)
                        .fill(hovering && isEnabled ? AnyShapeStyle(.quaternary) : AnyShapeStyle(.clear))
                )
        }
        .buttonStyle(.plain)
        .padding(.horizontal, 6)
        .onHover { hovering = $0 }
    }
}

struct PanelDivider: View {
    var body: some View {
        Divider().padding(.horizontal, PanelMetrics.inset).padding(.vertical, 4)
    }
}

/// The panel's type scale, after the system's Sound and Bluetooth menus:
/// every row title, menu row and status line uses `row`, every section
/// header `header`, and every caption, detail or hint `secondary`.
public enum PanelFont {
    public static let title = Font.system(size: 13, weight: .bold)
    public static let row = Font.system(size: 13)
    public static let header = Font.system(size: 12, weight: .semibold)
    public static let secondary = Font.system(size: 11)
}

enum PanelMetrics {
    static let width: CGFloat = 300
    static let inset: CGFloat = 14
}

/// A round listening-mode toggle with its label underneath, as the noise
/// control buttons in Control Center.
struct ModeButton: View {
    let mode: ListeningMode
    let selected: Bool
    let action: () -> Void
    @Environment(\.isEnabled) private var isEnabled

    var body: some View {
        Button(action: action) {
            VStack(spacing: 6) {
                IconCircle(symbol: mode.symbolName, active: selected, size: 40)
                Text(mode.title)
                    .font(PanelFont.secondary)
                    .multilineTextAlignment(.center)
                    .lineLimit(2)
                    .fixedSize(horizontal: false, vertical: true)
                    .foregroundStyle(isEnabled ? .primary : .secondary)
            }
            .frame(maxWidth: .infinity)
            .contentShape(Rectangle())
        }
        .buttonStyle(.plain)
        .accessibilityLabel(mode.title)
        .accessibilityAddTraits(selected ? [.isSelected] : [])
    }
}
