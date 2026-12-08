---
adr: 0008
title: Transparency and media pause while the microphone is in use
status: Accepted
date: 2026-12-02
owner: Michele Di Girolamo
supersedes:
superseded-by:
depends-on: [0004]
tags: [macos, android, ux]
---

# ADR 0008 — Transparency and media pause while the microphone is in use

## Context

On a call with noise cancelling on, you do not hear your own voice and tend
to talk loudly. AirPods handle this with Conversation Awareness and
Adaptive Audio; the Liberty Buds 2 have nothing comparable. The owner wants
the earbuds to switch to transparency for calls (phone or VoIP: Meet, Zoom,
Slack, FaceTime, WhatsApp) and other microphone use (dictation, voice memos),
pause whatever music was playing, and put everything back afterwards. The
apps can already write the listening mode (field test of 2026-12-02).

## Capability statement

While the microphone is in use and the earbuds are the device's audio
output or input, OpenBuds switches the earbuds to transparency and pauses
other media; when the microphone is released it restores the previous mode,
unless the mode was changed meanwhile, and resumes only media it paused
itself. Both behaviours are on by default and each has a switch in
Settings. Detection never reads audio and needs no microphone permission.

## User stories / scenarios

- As the owner on a Meet call with noise cancelling on, I want the earbuds in
  transparency for the call and back to noise cancelling after it, so that I
  hear my own voice without touching anything.
- As the owner dictating while music plays, I want the music paused and
  resumed afterwards, so that it does not run under my dictation.
- As the owner who picks a mode during a call, I want that choice kept after
  the call.

## Acceptance criteria

1. With the earbuds as output or input and a process recording for 3 s, the
   app sends transparency once (not when already in transparency).
2. When no process has recorded for 5 s, the app restores the mode it saw
   before, only if the earbuds are still in transparency and the user did not
   pick a mode in the app meanwhile.
3. Media is paused only when another process plays audio without recording;
   it is resumed only if OpenBuds paused it and it is still stopped.
4. Each behaviour has a Settings switch, on by default.
5. On macOS, detection uses CoreAudio's process list (14.2+) and needs no
   microphone permission; pausing media needs the Accessibility permission
   and is skipped without it.
   Detection is event-driven: CoreAudio property listeners on the default
   devices, the process list and each process's input and output; no timer
   runs while nothing changes, only the one-shot 3 s / 5 s debounce. (Field
   check 2026-12-04: the former once-a-second scan cost OpenBuds about 1.5 %
   CPU and coreaudiod about 2 % more during a call.)
6. Unit tests cover the switch / restore / user-change rules.
7. On Android, detection uses `AudioManager` callbacks only: the audio mode
   (`MODE_IN_CALL`, `MODE_IN_COMMUNICATION`) and the recording callback
   (user-facing sources, not silenced, hotword excluded); no phone or
   microphone permission. Media is paused with transient audio focus and
   resumed, only if OpenBuds paused it, by releasing that focus. No
   notification access: Play Protect blocks a sideloaded app that declares a
   notification listener.

## Out of scope

- Pausing when an earbud leaves the ear: the earbuds do this themselves.
- Reading audio or transcribing anything.

## Open questions

- None.

## References

- adr/0004-macos-menu-bar-app.md
- docs/design/macos-menu.md (Calls and the microphone: limits)
- adr/0009-android-pixel-style-experience.md
- docs/design/android.md (Transparency during calls)

## Revision History

| Date | Revision | Author | Change |
|------|----------|--------|--------|
| 2026-12-02 | r1 | claude (worker) | Initial draft from the owner's request. |
| 2026-12-02 | r2 | claude (worker) | Android implementation: criterion 7, Android moved out of Out of scope. |
| 2026-12-03 | r3 | claude (worker) | Android pauses with audio focus only; notification access dropped because Play Protect blocks sideloaded apps that declare a notification listener (criterion 7). |
| 2026-12-04 | r4 | claude (worker) | macOS detection event-driven (criterion 5) after a CPU check during calls. |
| 2026-12-08 | r5 | claude (worker) | Accepted by the owner. |

## Approvals

| Role | Name | Date | Signature |
|------|------|------|-----------|
| Owner | Michele Di Girolamo | 2026-12-08 | Accepted (relayed by the coordinator) |
