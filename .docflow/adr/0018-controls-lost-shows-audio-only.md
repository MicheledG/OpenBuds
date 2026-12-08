---
adr: 0018
title: Controls lost shows audio only, and only read-back state is shown
status: Accepted
date: 2026-12-04
owner: Michele Di Girolamo
supersedes:
superseded-by:
depends-on: [0003, 0004, 0016]
tags: [android, macos, bluetooth, reliability]
---

# ADR 0018 — Controls lost shows audio only, and only read-back state is shown

## Context

Field report, 2026-12-04: the Android app showed "Connected" and accepted
mode and equalizer taps while nothing changed on the earbuds; the Mac
controlled them at the same time. The control channel can stay open while
the earbuds no longer answer it (another device may hold the controls, or
the channel dropped without closing). The macOS app also showed a written
mode before the earbuds confirmed it. A second report: with the earbuds
playing on the phone, the Android app said "Not connected" because it had
never tried to open the controls.

## Capability statement

Both apps distinguish three states: disconnected (no Bluetooth link),
audio only (the audio link is up, the controls are not), and connected (the
control channel open and answering). Every request and write must be
answered; silence for five seconds means the controls are lost. Audio only
hides live values and controls, says so, and offers Reconnect controls and
Reconnect earbuds (adr/0016-bounded-control-channel-recovery.md). The apps
only show state read back from the earbuds.

## User stories / scenarios

- As the owner, I want the app to tell me when another device has the
  controls, so that I do not tap controls that do nothing.
- As the owner, I want the battery I can still see while audio only, so
  that the state is still useful.

## Acceptance criteria

1. Any packet sent starts a five-second wait; any packet received ends it;
   a wait that runs out closes the channel and shows audio only when the
   audio link is up (Android: A2DP or hands-free proxy state; macOS: the
   device's link), disconnected otherwise. Checked only after a send: no
   polling for it.
2. A channel that closes or fails to open while the audio link is up shows
   audio only, not disconnected or failed.
3. Audio only: no battery per bud, no mode, no controls; the label reads
   "Connected for audio only"; the Android tile and the macOS menu bar icon
   use a symbol distinct from connected and disconnected.
4. Android audio only shows the one overall battery level Android reports
   over standard Bluetooth (its battery broadcast, event-driven). Per-bud
   levels from the system need a system-only permission and are not shown.
   macOS has no public API for it and shows none.
5. No automatic reopen after the controls are lost; Reconnect controls does
   it. When the Android app opens and the earbuds' audio is up but nothing
   has tried yet, it opens the controls once.
6. macOS shows a mode or level only once the earbuds report it, never the
   value just written.
7. The macOS device list is re-read every 60 s only while the Devices pane
   is open; Android never re-reads it on a timer.
8. The device list never says "Not connected" from the earbuds' `0b 01`
   flag alone (it reads `00` for a phone that is connected): the host
   running the app and the active source count as connected, other devices
   with `00` read "Remembered". Shared test vector in
   `protocol/test-vectors/settings/d1206.json`.
9. Both apps implement the wait in one pure type (`ControlLiveness`) with
   the same unit tests.

## Out of scope

- Moving the controls between devices on purpose.

## Open questions

- Do the earbuds serve only one control channel at a time? Answered yes
  on 2026-12-04; see adr/0019-control-handover-between-devices.md.
- What exactly the `0b 01` connected flag means with two hosts (same doc).

## References

- adr/0016-bounded-control-channel-recovery.md
- docs/protocol/soundcore-d1206.md

## Revision History

| Date | Revision | Author | Change |
|------|----------|--------|--------|
| 2026-12-04 | r1 | claude (worker) | Initial draft, after the Android stale-control report. |
| 2026-12-04 | r2 | claude (worker) | Open question answered: the earbuds serve one control channel at a time. Criteria 3 and 5 (audio-only wording, icon, Reconnect controls) now follow adr/0019-control-handover-between-devices.md. |
| 2026-12-08 | r3 | claude (worker) | Accepted by the owner. |

## Approvals

| Role | Name | Date | Signature |
|------|------|------|-----------|
| Owner | Michele Di Girolamo | 2026-12-08 | Accepted (relayed by the coordinator) |
