---
adr: 0004
title: macOS menu bar app for listening mode and battery
status: Proposed
date: 2026-12-02
owner: Michele Di Girolamo
supersedes:
superseded-by:
depends-on: [0002]
tags: [macos, ux]
---

# ADR 0004 — macOS menu bar app for listening mode and battery

## Context

On a Mac, AirPods put battery and listening mode in the menu bar and in
System Settings. The owner wants the same for the Liberty Buds 2 without a
paid Apple Developer account (`docs/research/distribution.md`).

## Capability statement

OpenBuds for macOS is a menu-bar-only SwiftUI app (no Dock icon) whose
panel hangs under its menu bar item like the system's menu bar modules
(design: `docs/design/macos-menu.md`). When the Liberty Buds 2 are connected to the Mac it opens the RFCOMM
control channel through IOBluetooth and shows battery for each bud and the
case, the listening mode with one control per mode, and the ANC level. A
Settings window holds the device choice and launch at login. App Intents
expose "set listening mode" and "battery" to Shortcuts.

## User stories / scenarios

- As the owner, I want to click a menu bar icon and see left, right and case
  battery, so that I know when to charge.
- As the owner, I want to pick noise cancelling, transparency or normal from
  the menu, so that I do not need my phone.
- As the owner, I want a Shortcuts action for the listening mode, so that I
  can bind it to a key.

## Acceptance criteria

1. The app runs on macOS 14 or later, ad-hoc signed, with no Dock icon.
2. With the buds connected, the menu shows battery left/right/case and the
   current mode within 3 s of opening.
3. Choosing a mode sends it and the menu reflects the buds' confirmation.
   Write actions stay disabled until the write command is confirmed.
4. The menu bar icon shows where the earbuds are (disconnected, in the case,
   left, right or both out) and its tooltip names the mode.
5. Launch at login uses `SMAppService.mainApp`.
6. Bluetooth permission is requested with a clear usage string.
7. The panel opens right under the menu bar item, takes the first click,
   shows the selected mode even when it is not the key window, and closes on
   a click outside, Esc, or a second click on the menu bar item.
8. Right-click or Control-click on the menu bar item opens a standard menu:
   Toggle Panel, About OpenBuds, Check for Updates…, Settings… ⌘, and
   Quit OpenBuds ⌘Q. Check for Updates compares the running version with the
   newest published macOS release and names the Homebrew upgrade command.
9. The panel uses one type scale: one size for row titles, one for section
   headers, one for secondary text; row titles do not wrap.
10. Recovery after the control channel fails follows
    adr/0016-bounded-control-channel-recovery.md: the app reconnects only the
    controls on its own, a bounded number of times, and resets the Bluetooth
    link only when the user presses "Reconnect earbuds".

## Out of scope

- WidgetKit widgets — tried as an experiment after the menu bar works.
- iPad.
- Conversation awareness.

## Open questions

- None.

## References

- adr/0002-native-protocol-per-platform.md
- docs/research/distribution.md

## Revision History

| Date | Revision | Author | Change |
|------|----------|--------|--------|
| 2026-12-02 | r1 | claude (worker) | Initial draft. |
| 2026-12-02 | r2 | claude (worker) | Panel instead of `MenuBarExtra` (it never became key and could float); icon shows presence, not mode; criterion 7. |
| 2026-12-03 | r3 | claude (worker) | 0.2.2 feedback: a second click on the item closes the panel (criterion 7); right-click menu (criterion 8); type scale (criterion 9). |
| 2026-12-04 | r4 | claude (worker) | 0.5.0 field bug: automatic link resets looped and made the earbuds connect and disconnect; bounded automatic recovery (criterion 10). |
| 2026-12-04 | r5 | claude (worker) | Criterion 10 defers to ADR 0016: no automatic link reset at all; two reconnect buttons. |

## Approvals

| Role | Name | Date | Signature |
|------|------|------|-----------|
