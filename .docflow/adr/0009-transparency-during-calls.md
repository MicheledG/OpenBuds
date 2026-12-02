---
adr: 0009
title: Transparency during calls on Android
status: Proposed
date: 2026-12-02
owner: Michele Di Girolamo
supersedes:
superseded-by:
depends-on: [0008]
tags: [android, ux]
---

# ADR 0009 — Transparency during calls on Android

## Context

With noise cancelling on, the owner cannot hear their own voice on calls.
Phone calls and VoIP apps (Meet, Zoom, Slack, FaceTime links, WhatsApp) all
put the phone's audio in a call mode, which `AudioManager` reports through
`addOnModeChangedListener` (API 31+) without any phone permission. Mode
writes are enabled since the 2026-12-02 field test.

## Capability statement

While the earbuds are connected and the setting is on (default), OpenBuds
switches them to transparency when a call starts and restores the previous
mode when it ends, unless the user changed the mode during the call. Both
edges are debounced so short audio-mode blips do nothing.

## User stories / scenarios

- As the owner, when I join a Meet call with noise cancelling on, I want to
  hear myself; when I hang up I want noise cancelling back.
- As the owner, if I switch to normal during a call, I want it to stay normal
  after the call.

## Acceptance criteria

1. `MODE_IN_CALL` or `MODE_IN_COMMUNICATION` held for 3 s switches the earbuds
   to transparency; shorter blips do nothing.
2. The call ending, held for 3 s, restores the mode from before the call.
3. A mode the user picks during the call (or between the call ending and the
   restore) is kept; a stale report from before the switch is not taken for
   a user choice.
4. Already in transparency: nothing is written, nothing restored.
5. Disconnecting forgets the call; turning the setting off stops listening.
6. The state machine is a pure class with unit tests for criteria 1–5.

## Out of scope

- Telephony state (`READ_PHONE_STATE`) and per-app rules.
- Changing the noise-cancelling level during calls.

## Open questions

- Whether the earbuds' firmware already changes mode on calls by itself
  (field check: start a call with noise cancelling on and watch the mode
  before the 3 s debounce).

## References

- adr/0008-android-pixel-style-experience.md
- docs/design/android.md

## Revision History

| Date | Revision | Author | Change |
|------|----------|--------|--------|
| 2026-12-02 | r1 | claude (worker) | Initial draft. |

## Approvals

| Role | Name | Date | Signature |
|------|------|------|-----------|
