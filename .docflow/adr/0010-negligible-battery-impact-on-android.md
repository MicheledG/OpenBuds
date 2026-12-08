---
adr: 0010
title: Negligible battery impact on Android
status: Accepted
date: 2026-12-02
owner: Michele Di Girolamo
supersedes:
superseded-by:
depends-on: [0009]
tags: [android, power]
---

# ADR 0010 — Negligible battery impact on Android

## Context

A companion app for earbuds runs for as long as the earbuds are connected,
which for the owner is most of the day. Anything it does on a timer, any
wake lock or a permanent foreground service multiplies over those hours.
The owner's hard requirement: the battery impact must be negligible. The
first redesign read the full state every 60 s while connected, because the
earbuds do not push every change (the case charging state, for one).

## Capability statement

The Android app does work only in reaction to events: the earbuds
connecting or disconnecting (companion device presence, Bluetooth ACL
broadcasts), packets the earbuds push, the user looking at a surface, and
audio-mode or recording callbacks. It holds no wake lock, sets no alarm,
schedules no periodic job and runs no foreground service while the earbuds
are disconnected. Target: under 1 % of battery per day while idle
connected.

## User stories / scenarios

- As the owner, I want OpenBuds to be absent from the battery usage list,
  so that I never have to think about it.
- As the owner, I want the battery and mode I see to be current when I look,
  even though nothing polls in the background.

## Acceptance criteria

1. No periodic state request: the full state is read when the channel
   opens, after a push the app cannot apply on its own, and when someone
   looks (screen on, app resumed, tile shown), at most once every 30 s.
2. No `AlarmManager`, no wake locks, no WorkManager or JobScheduler work
   scheduled by the app, and widgets declare `updatePeriodMillis="0"`;
   widgets and the tile update only from state changes.
3. With background presence set up, no foreground service runs at any
   time; without it, the connected-device foreground service runs only
   while the earbuds are connected and stops when they disconnect.
4. Call and microphone detection uses `AudioManager` callbacks only (no
   microphone access, no audio recording), registered only while the
   earbuds are connected and the setting is on.
5. The status notification exists only while it has something to show
   (see adr/0009-android-pixel-style-experience.md).
6. A 1-hour idle measurement with `dumpsys batterystats`, screen on and
   screen off, shows no wake lock, no alarm wakeup, no job and no
   foreground-service time for the app; CPU time is reported in
   docs/design/android-power.md.

## Out of scope

- Closing the RFCOMM channel while the screen is off: the channel shares
  the Bluetooth link that carries audio and costs nothing while idle;
  reopening it on every screen-on would cost more and would drop pushes
  the call behaviour relies on.
- The earbuds' own battery life.

## Open questions

- The measured drain with real earbuds on a Pixel (owner field check; the
  emulator cannot connect earbuds).

## References

- adr/0009-android-pixel-style-experience.md
- adr/0008-transparency-and-pause-while-the-microphone-is-in-use.md
- docs/design/android-power.md

## Revision History

| Date | Revision | Author | Change |
|------|----------|--------|--------|
| 2026-12-02 | r1 | claude (worker) | Initial draft from the owner's battery requirement. |
| 2026-12-08 | r2 | claude (worker) | Accepted by the owner. |

## Approvals

| Role | Name | Date | Signature |
|------|------|------|-----------|
| Owner | Michele Di Girolamo | 2026-12-08 | Accepted (relayed by the coordinator) |
