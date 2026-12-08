---
adr: 0011
title: Resume playback when the removed bud goes into the case
status: Accepted
date: 2026-12-03
owner: Michele Di Girolamo
supersedes:
superseded-by:
depends-on: [0004, 0009]
tags: [macos, android, ux]
---

# ADR 0011 — Resume playback when the removed bud goes into the case

## Context

With "Pause when removed" on, the Liberty Buds 2 pause playback when a bud
leaves the ear and resume it only when that bud goes back in the ear. In a
field test on 2026-12-03 the owner took one bud out (playback paused), put it
in the case while still wearing the other, and playback stayed paused. AirPods
resume in that case: you keep listening on the bud you still wear. The
firmware does not, so the apps have to.

## Capability statement

When playback paused within a few seconds of a bud leaving the ear, and within
2 minutes one bud goes into the case while the other stays out, OpenBuds
resumes playback once, if it is still paused. It never resumes when playback
started again in between (the user resumed, or another source played), when
both buds went into the case, or when the link dropped. On by default, with a
switch in Settings on both apps. The signals it relies on and their confidence
are in docs/design/resume-from-case.md.

## User stories / scenarios

- As the owner listening to a podcast, I take the left bud out to talk to
  someone; the podcast pauses. I put the left bud in the case and keep the
  right one in: the podcast continues in the right bud.
- As the owner, I take a bud out and pause the podcast myself a minute later;
  putting the bud in the case does not start it again.

## Acceptance criteria

1. A bud signal (the `01 bc` in/out-of-ear push or the `01 02` case push)
   while both buds are out of the case and media plays (or played up to 2 s
   before), or a playback stop within 10 s of a bud signal, arms the resume.
2. Armed, a change from both buds out to exactly one bud out within 2 minutes
   resumes playback once, only if playback was seen to stop after arming and
   nothing is playing at that moment.
3. Playback starting again after the pause, both buds going into the case,
   the link dropping, or 2 minutes passing disarm it.
4. No resume during a call or recording handled by the microphone behaviour
   (adr/0008-transparency-and-pause-while-the-microphone-is-in-use.md).
5. macOS resumes with the play/pause media key and only while the earbuds are
   the default output; Android sends the play media key, which Android
   delivers to the media session that played last (no permission).
6. A "Resume playback" switch, on by default, in Settings on both apps. When
   the permission the resume needs is off (macOS: Accessibility, named
   "Device Control and Data Access" from macOS 27), the panel and Settings
   say so and open the right Settings pane.
7. The same state machine and tests on both platforms (`CaseResume`).
8. Every rule step and the final decision with its reason are logged
   (macOS: subsystem `io.github.micheledg.openbuds`, category `resume`;
   Android: tag `OpenBuds/resume`), without device identifiers.

## Out of scope

- Telling which bud left the ear: the `01 bc` push is not decoded per bud, so
  "that same bud" is approximated by "one bud went into the case while the
  other stayed out".
- Resuming when both buds go back in the ears: the firmware does that.

## Open questions

- How long macOS apps (Music, browsers) keep their audio output running
  after a pause; the field check in the design note measures it.

## References

- docs/design/resume-from-case.md
- adr/0008-transparency-and-pause-while-the-microphone-is-in-use.md
- docs/protocol/soundcore-d1206.md

## Revision History

| Date | Revision | Author | Change |
|------|----------|--------|--------|
| 2026-12-03 | r1 | claude (worker) | Initial draft from the owner's field finding. |
| 2026-12-03 | r2 | claude (worker) | 0.2.2 field check: the permission was off. Arm on the bud signal while playing, accept a late pause (criteria 1–2), permission notice (criterion 6), logging (criterion 8). |
| 2026-12-03 | r3 | claude (worker) | Android resumes with the play media key instead of a media session (criterion 5): notification access dropped for Play Protect. |
| 2026-12-08 | r4 | claude (worker) | Accepted by the owner. |

## Approvals

| Role | Name | Date | Signature |
|------|------|------|-----------|
| Owner | Michele Di Girolamo | 2026-12-08 | Accepted (relayed by the coordinator) |
