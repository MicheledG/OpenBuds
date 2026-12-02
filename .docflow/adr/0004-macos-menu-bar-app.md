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

OpenBuds for macOS is a menu-bar-only SwiftUI app (`MenuBarExtra`, no Dock
icon). When the Liberty Buds 2 are connected to the Mac it opens the RFCOMM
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
4. The menu bar icon changes with the mode.
5. Launch at login uses `SMAppService.mainApp`.
6. Bluetooth permission is requested with a clear usage string.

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

## Approvals

| Role | Name | Date | Signature |
|------|------|------|-----------|
