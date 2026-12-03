---
adr: 0012
title: Earbud settings beyond listening mode — devices, sounds, touch controls, find
status: Accepted
date: 2026-12-03
owner: Michele Di Girolamo
supersedes:
superseded-by:
depends-on: [0002, 0003, 0004, 0007]
tags: [macos, android, protocol]
---

# ADR 0012 — Earbud settings beyond listening mode

## Context

The vendor app is still needed for the settings people change most after the
listening mode: which phone or computer the earbuds play from, the prompt
sounds, game mode, auto power off, the touch controls, and finding a lost bud.
docs/research/soundcore-app-parity.md ranks them; step 4 of
docs/research/probe-plan.md field-tested each command on the owner's Liberty
Buds 2 on 2026-12-03. Two findings shape the design: the `0b 01` device list
changes order after a disconnect, and one find command plays a single beep
cycle.

## Capability statement

On a verified model, both apps show and change these settings, always showing
what the earbuds last reported and changing a setting only by a write the
earbuds then report back:

- the remembered devices, which are connected and which one plays, with
  connect and disconnect per device — never for this phone or Mac;
- tap sound, low battery alert and game mode (which may restart the link);
- auto power off (10, 20, 30, 60 minutes or never);
- the touch action per bud and gesture while both buds are worn;
- find earbuds for the left, right or both buds, behind a confirmation.

The equalizer, touch sensitivity, the wearing tone, multipoint on/off, LDAC
and forgetting a device are not part of this decision.

## User stories / scenarios

- As the owner, my earbuds are on my Mac and my Pixel; I disconnect the Pixel
  from the Mac's Settings so a video call cannot steal the audio, and connect
  it again later.
- As the owner, I silence the tap sound and set a triple tap on the left bud
  to skip forward, without opening the vendor app.
- As the owner, I lost a bud in the flat; I play the sound on the left bud
  until I find it and tap Stop.

## Acceptance criteria

1. The apps read `0b 01` (all pages) and `0b 02` on connect, on a `0b` push,
   and with the regular state read, and show each device's name and whether
   it is connected or playing.
2. Devices are identified by their address, kept in memory only; an address
   is never shown, logged or stored. A list that reorders still maps each row
   to the same device.
3. Disconnect and connect send `0b 81` / `0b 82` with the address exactly as
   received, then read the list again after a few seconds (no acknowledgement
   comes for a disconnect).
4. The host's own entry is never offered a disconnect. macOS matches the
   Mac's Bluetooth address in both byte orders; Android matches the adapter
   name. When no entry matches, no disconnect is offered at all.
5. Tap sound, low battery alert, game mode, auto power off and the touch
   controls show the values of state entries 26, 27, 25 and 13–20 and write
   with `41 87`, `41 88`, `01 86` and `04 8c`; the state is read back after
   each write. Changing a touch control keeps the one-bud action as read.
6. Find earbuds asks for confirmation first, warning that the sound is loud,
   then sends `10 89` every 2.5 s until the user taps Stop, a bud goes in an
   ear (`01 bc` push), the link closes or 60 s pass, and then sends the stop.
7. The transport refuses any write outside this catalogue and any of these
   writes to a model that is not verified.
8. Shared vectors in `protocol/test-vectors/settings/` run on both platforms:
   every write's bytes, the refused packets, the settings decode and the
   device list (with fake addresses and names).

## Out of scope

- Equalizer presets and custom EQ (need the vendor filter tables).
- Multipoint on/off, LDAC and forget: they restart the link or need
  re-pairing.
- Touch sensitivity and the wearing tone: field-tested in the probe, not yet
  in the apps.

## Open questions

- Whether Android can always tell the phone's own entry: the adapter name
  must equal the name the earbuds stored. If not, disconnect stays hidden.

## References

- docs/research/soundcore-app-parity.md
- docs/research/probe-plan.md (step 4)
- docs/protocol/soundcore-d1206.md
- adr/0007-device-profiles-for-soundcore-models.md

## Revision History

| Date | Revision | Author | Change |
|------|----------|--------|--------|
| 2026-12-03 | r1 | claude (worker) | Initial draft from the step 4 field test. |
| 2026-12-03 | r2 | claude (worker) | Accepted by the owner. |

## Approvals

| Role | Name | Date | Signature |
|------|------|------|-----------|
| Owner | Michele Di Girolamo | 2026-12-03 | Accepted (relayed by the coordinator) |
