---
adr: 0016
title: Bounded control channel recovery, and a link reset only the user starts
status: Superseded
date: 2026-12-04
owner: Michele Di Girolamo
supersedes:
superseded-by: [0019]
depends-on: [0003, 0004]
tags: [macos, android, bluetooth, reliability]
---

# ADR 0016 — Bounded control channel recovery, and a link reset only the user starts

## Context

Both apps talk to the earbuds over a control channel (RFCOMM / SPP) that
rides on the same Bluetooth link as the audio. Two things can be done when
the channel does not open:

1. **Reconnect the controls**: close and reopen only the control channel.
   Audio keeps playing.
2. **Reconnect the earbuds**: close the whole Bluetooth link to the earbuds
   and connect it again. This unsticks a channel that never finishes
   opening, but audio drops for a few seconds.

macOS 0.5.0 did level 2 on its own after every channel-open timeout and
retried for ever (every 60 s after the first three attempts). When the reset
did not help, the earbuds connected and disconnected every one to two
minutes until the app was quit. macOS 0.5.1 limited that to one automatic
reset; the owner decided that a link reset must never be automatic.

## Capability statement

On its own, an app only ever reconnects the controls, a bounded number of
times with a growing wait, and then stops and shows the error. Resetting the
whole link is a separate action that only the user starts, from a button
that says that audio drops. The error state shows both actions, controls
first. The rule and the retry schedule are the same on macOS and Android.

## User stories / scenarios

- As the owner, I want the app to recover the controls by itself when that
  costs nothing, so that a short hiccup needs no click.
- As the owner, I want the app never to drop my audio on its own, so that a
  stuck control channel can never make the earbuds flap.
- As the owner, I want a clearly labelled way to reset the link when the
  controls stay stuck, so that I choose when audio drops.

## Acceptance criteria

1. After a failed open the app reopens only the control channel, at most
   three times, after 2 s, 5 s and 15 s; then it stops and shows the error.
   Later failures do not start another round; a success or a user action
   does.
2. No automatic path closes or reopens the Bluetooth link: not on a timeout,
   not on a retry, not when the earbuds connect.
3. The error state shows "Reconnect controls" first and "Reconnect earbuds
   (audio drops briefly)" second.
4. macOS: "Reconnect earbuds" closes this Mac's link to the earbuds, opens
   it again and then opens the control channel.
5. Android: an app cannot close and reopen another device's Bluetooth link
   (that needs a permission reserved for system apps), so "Reconnect earbuds"
   opens the system Bluetooth settings, and the hint says to disconnect and
   reconnect the earbuds there.
6. Android automatic reopens run only while the companion presence service
   keeps the app alive; otherwise the first failure is shown at once.
7. Both apps implement the schedule in one pure type (`ControlRecovery`)
   with the same unit tests.

## Out of scope

- Moving the audio to another device (adr/0014-switch-audio-and-disconnect-this-device.md):
  a user action that may drop the link on purpose.
- Reopening the channel when it closes after it was open: unchanged, the
  app reconnects when the earbuds connect again.

## Open questions

- None.

## References

- adr/0003-android-quick-controls.md
- adr/0004-macos-menu-bar-app.md
- .docflow/plan/done/2026-12-04-macos-link-reset-loop.md

## Revision History

| Date | Revision | Author | Change |
|------|----------|--------|--------|
| 2026-12-04 | r1 | claude (worker) | Initial draft, after the macOS 0.5.0 connect-disconnect loop. |
| 2026-12-04 | r2 | claude (worker) | Superseded by adr/0019-control-handover-between-devices.md: no automatic reopens; the user-only link reset is kept there. |

## Approvals

| Role | Name | Date | Signature |
|------|------|------|-----------|
