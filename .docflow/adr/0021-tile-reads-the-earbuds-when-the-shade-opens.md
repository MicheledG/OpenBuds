---
adr: 0021
title: The Quick Settings tile reads the earbuds when the shade opens
status: Accepted
date: 2026-12-08
owner: Michele Di Girolamo
supersedes:
superseded-by:
depends-on: [0003, 0010, 0019]
tags: [android, ux, power]
---

# ADR 0021 — The Quick Settings tile reads the earbuds when the shade opens

## Context

Field feedback on Android 0.11.0 (2026-12-08): the tile does not follow the
earbuds. A mode changed with a long press on a bud, or a battery that
dropped, stays stale on the tile.

The cause is how the app holds the control channel. Since the control
hand-over (adr/0019-control-handover-between-devices.md) the phone holds
the channel only while something here uses it (app screen, a user action a
moment ago, a call, playback), and the earbuds push changes only over that
channel. When the shade opened, the tile asked for a state read only if the
channel was already open, so with the channel let go it showed the value
read minutes earlier. A cold process showed nothing until something else
connected.

A second thing looked like a cause and is not: the app called
`TileService.requestListeningState` on every state change, which does
nothing for a tile that does not declare the `ACTIVE_TILE` meta-data. That
lost nothing, because a normal tile is rendered again from the shared
state every time the shade opens.

An active tile was considered and rejected. The platform documents that it
is bound on its own only to deliver a click, and SystemUI does not call
`onStartListening` for it when the shade opens: it hears the app's update
requests and nothing else. It would update while the shade is closed,
which nobody sees, and could not know that someone is looking, which is
the moment the earbuds must be read.

Battery stays the first constraint (adr/0010-negligible-battery-impact-on-android.md):
no polling, no timers while nobody looks.

## Capability statement

The tile stays a normal tile and keeps no value of its own. Each time the
shade opens, which is when the system starts the tile listening, the tile
counts as a visible screen of the app: it asks for the controls when the
audio link is up (once, no retries, never after the user gave them away;
while another device holds them the earbuds refuse and nothing changes),
the state is read from the earbuds, every change is rendered
while the shade stays open, and the controls are let go 15 s after the
shade closes. The tile shows only state read from the earbuds, never a value
the app set.

## User stories / scenarios

- As the owner, I change the mode with a long press on a bud, pull the
  shade down, and the tile shows the new mode within a moment.
- As the owner, I pull the shade down after a while and the tile's battery
  is the earbuds' battery now, not the one from the last time the app read it.

## Acceptance criteria

1. The tile service does not declare the active-tile meta-data, and the app
   does not call `requestListeningState`.
2. Each `onStartListening` holds the controls like a visible app screen: it
   opens the control channel when it is not here and the audio link is up,
   reads the state (or reads it again when it is older than the refresh
   interval and the channel is here), and renders every change until
   `onStopListening`.
3. `onStopListening` (or the service being destroyed) ends the hold; the
   channel goes 15 s later unless something else uses it (a call, playback
   and its minute after). The controls are not taken back after the user
   gave them away.
4. A claim that a closed shade turns into a background service start that
   Android refuses ends at once, keeping what it knows about calls and
   playback; it never blocks later claims.
5. A tap renders the state as it is; a new mode shows once the earbuds
   report it.
6. The connect sheet slides up only when the earbuds' audio link has just
   come up, never for a later reopen of the controls such as a look at the
   shade, and not while the shade or another screen of the app is open.
7. No background work is added: nothing runs while the shade is closed.

## Out of scope

- Updating the tile while the shade is closed.
- macOS: opening the menu bar panel already takes the controls and reads
  the state.

## Open questions

- Without the companion association and without the foreground service,
  the process that holds the channel after the shade closes is not kept
  running, and Android may freeze it before the 15 s release. This was
  already so for the app screen; the owner's phone has the association.
  The field check confirms the release on the Pixel.

## References

- adr/0003-android-quick-controls.md
- adr/0010-negligible-battery-impact-on-android.md
- adr/0019-control-handover-between-devices.md
- Android `TileService` reference: `requestListeningState`, `META_DATA_ACTIVE_TILE`

## Revision History

| Date | Revision | Author | Change |
|------|----------|--------|--------|
| 2026-12-08 | r1 | claude (worker) | Initial draft from the owner's field feedback on Android 0.11.0. |
| 2026-12-08 | r2 | claude (worker) | Accepted by the owner. |

## Approvals

| Role | Name | Date | Signature |
|------|------|------|-----------|
| Owner | Michele Di Girolamo | 2026-12-08 | Accepted (relayed by the coordinator) |
