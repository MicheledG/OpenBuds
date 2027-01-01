---
adr: 0004
title: macOS menu bar app for listening mode and battery
status: Implemented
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
   newest published macOS release and offers the update
   (adr/0020-one-click-updates.md), naming the Homebrew command when the app
   cannot replace itself.
9. The panel uses one type scale: one size for row titles, one for section
   headers, one for secondary text; row titles do not wrap.
10. Recovery after the control channel fails follows
    adr/0025-controls-follow-the-device-in-use.md: the app asks again only
    while the controls are wanted here, and the Bluetooth link is reset only
    when the user presses "Reconnect
    earbuds", offered under Troubleshooting for a stuck link only.
11. The menu bar item behaves like the system's Sound and Bluetooth extras:
    it is highlighted exactly while the panel is open (first click: open and
    highlighted; second click, a click outside or Esc: closed and not
    highlighted), and the highlight never depends on the mouse tracking of
    the click itself: mouse clicks on the item are taken before the button's
    own tracking, so only the panel's state sets the highlight.
12. A click always opens the panel, in every state. A state without
    controls (not connected, controls on another device) draws the icon
    dimmed but never disabled, and the panel says what to do: not connected
    shows "Open the case near this Mac, or press Connect." and a Connect
    button.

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
| 2026-12-04 | r6 | claude (worker) | 0.7.0 feedback: criterion 10 follows ADR 0019; highlight tied to the panel (11); a click always opens the panel, dimmed but clickable when not connected (12). |
| 2026-12-04 | r7 | claude (worker) | 0.8.0 feedback: the button's click tracking no longer touches the highlight (11); the link reset only under Troubleshooting (10). |
| 2026-12-08 | r8 | claude (worker) | Accepted by the owner. |
| 2027-01-01 | r9 | claude (DevOps) | Criterion 8 follows ADR 0020 (one-click updates) and criterion 10 follows ADR 0025, which replaced ADR 0019. Implemented: the owner signed off the exit criteria of the work item. |

## Approvals

| Role | Name | Date | Signature |
|------|------|------|-----------|
| Owner | Michele Di Girolamo | 2026-12-08 | Accepted (relayed by the coordinator) |
