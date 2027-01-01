---
adr: 0003
title: Android quick controls — Quick Settings tile, widget and notification
status: Implemented
date: 2026-12-02
owner: Michele Di Girolamo
supersedes:
superseded-by:
depends-on: [0002]
tags: [android, ux]
---

# ADR 0003 — Android quick controls — Quick Settings tile, widget and notification

## Context

The owner wants a Pixel-Buds-like experience on a Pixel phone: listening
mode and battery reachable without opening an app. The Liberty Buds 2 are
controlled over RFCOMM (`docs/protocol/soundcore-d1206.md`); the connection
must exist only while the buds are connected to the phone.

## Capability statement

When the Liberty Buds 2 connect to the phone, OpenBuds opens the control
channel in a connected-device foreground service, keeps the earbud state
(listening mode, ANC level, battery left/right/case, wearing detection) and
offers it through a Quick Settings tile, a home-screen widget, and the
service's notification. A small app screen shows the same state and the
pairing choice.

## User stories / scenarios

- As the owner, I want to tap a Quick Settings tile to cycle noise
  cancelling → transparency → normal, so that I switch mode in one tap.
- As the owner, I want a home-screen widget with left, right and case
  battery and mode buttons, so that I see and change state at a glance.
- As the owner, I want the notification to show battery and mode actions
  while the buds are connected, so that controls are on the lock screen.

## Acceptance criteria

1. The service starts when the selected buds connect (ACL/A2DP broadcast)
   and stops when they disconnect; no Bluetooth work runs otherwise. With
   background presence set up no service is needed
   (adr/0009-android-pixel-style-experience.md), and the control channel is
   held only while it is used here
   (adr/0025-controls-follow-the-device-in-use.md).
2. The tile shows the current mode and, on tap, sends the next mode; its
   state follows changes made on the buds.
3. The widget shows left, right and case battery and the current mode, with
   one button per mode, and updates within 5 s of a change.
4. The notification, when the policy of
   adr/0009-android-pixel-style-experience.md posts one, shows battery and
   mode actions.
5. Write actions stay disabled in builds until the write command is
   confirmed by a capture (`docs/research/probe-plan.md`).
6. Minimum SDK 31; permissions: BLUETOOTH_CONNECT, POST_NOTIFICATIONS,
   FOREGROUND_SERVICE_CONNECTED_DEVICE.

## Out of scope

- Conversation awareness (app-side voice detection) — a later ADR.
- Equalizer and touch-control settings.

## Open questions

- Poll interval if the buds push no live updates (probe step 1).

## References

- adr/0002-native-protocol-per-platform.md
- docs/research/feature-support.md

## Revision History

| Date | Revision | Author | Change |
|------|----------|--------|--------|
| 2026-12-02 | r1 | claude (worker) | Initial draft. |
| 2026-12-08 | r2 | claude (worker) | Criterion 2 is met by reading the earbuds each time the shade opens (adr/0021-tile-reads-the-earbuds-when-the-shade-opens.md); the long press opens a quick view (adr/0022-tile-long-press-opens-a-quick-view.md). |
| 2026-12-08 | r3 | claude (worker) | Accepted by the owner. |
| 2027-01-01 | r4 | claude (DevOps) | Criteria 1 and 4 say what later accepted decisions changed: no service with background presence, the channel held only while used, a notification only when the policy asks for one. Implemented: the owner signed off the exit criteria of the work item. |

## Approvals

| Role | Name | Date | Signature |
|------|------|------|-----------|
| Owner | Michele Di Girolamo | 2026-12-08 | Accepted (relayed by the coordinator) |
