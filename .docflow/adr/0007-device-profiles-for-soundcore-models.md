---
adr: 0007
title: Device profiles for soundcore earbuds, verified and unverified
status: Implemented
date: 2026-12-02
owner: Michele Di Girolamo
supersedes:
superseded-by:
depends-on: [0002]
tags: [protocol, devices, safety]
---

# ADR 0007 — Device profiles for soundcore earbuds, verified and unverified

## Context

OpenBuds was built and field-tested on one model, the Liberty Buds 2
(D1206). Other soundcore earbuds share the RFCOMM transport, the packet
framing and most command ids, but differ in the state packet (a
type-length-value list on the D1206, fixed per-model layouts on older
models), the battery scale, the sound modes body and the noise-cancelling
controls. OpenSCQ30 documents about 25 earbud models from public reverse
engineering; none of them has been tested by this project.

Sending a set command shaped for one model to another model is the main
risk: the earbuds could apply a wrong setting. Reading is safe: the state
request (`01 01`) is a read every model answers.

The per-model facts and their sources are in
`docs/protocol/soundcore-models.md`.

## Capability statement

Both apps identify the connected earbuds and map them to a **device
profile**: model code, product names, support status, state layout,
battery scale, sound modes layout and the listening modes and
noise-cancelling levels the model offers.

- **Verified** profiles (tested on real hardware by the project; today only
  the D1206) read and write as the write policy allows.
- **Unverified** profiles (from public sources) are read-only by default:
  battery and listening mode are shown, controls are disabled. A per-model
  setting, "Enable untested controls for this model", with a warning,
  enables the sound modes write for that model only.
- **Unknown** soundcore earbuds get a generic read-only profile that never
  writes, whatever the settings say.

Detection order: the model number in the vendor control-service UUID
(the last 20 bits, `…2e7d1206` on the D1206), then the Bluetooth name
against the profiles' product names, then the model number at the start of
the serial number in the state packet. Anything else from soundcore is
unknown.

Writes on every model only change the listening mode (byte 0 of the sound
modes body) and the noise-cancelling level (high nibble of byte 1) of a
body the earbuds themselves sent, keeping every other byte. No other set
command, and never any firmware update, is sent.

## User stories / scenarios

- As an owner of another soundcore model, I want to see battery and the
  listening mode, so that the app is useful even before my model is tested.
- As an owner willing to test, I want to turn on controls for my model only,
  knowing they are untested, so that I can help verify it.
- As the maintainer, I want an unknown model never to receive a write, so
  that a wrong guess cannot change its settings.

## Acceptance criteria

1. The UUID `0cf12d31-fac3-4553-bd80-d6832e7d1206` resolves to the D1206
   profile, which is marked verified; `…2e7a3951` resolves to A3951.
2. A Bluetooth name containing a profile's product name resolves to that
   profile; the longest matching name wins ("Liberty 4 NC" over "Liberty 4").
3. A soundcore device matching no profile resolves to the unknown profile.
4. The write policy refuses every set command for the unknown profile, and
   for an unverified profile unless untested controls are enabled for that
   model code; the state request is always allowed.
5. For fixed-layout models the battery is read from the dual battery block
   at body offset 2 with the profile's scale; for the D1206 from the TLV
   entries, unchanged.
6. The sound modes push (`06 01`) is decoded with the profile's body length
   and level range; a set body is built only from a body the earbuds sent.
7. Both apps have the per-model "Enable untested controls for this model"
   setting, off by default, shown only for unverified models, with a
   warning that the controls are untested and used at the user's risk.
8. Shared test vectors cover detection and per-profile parsing and building;
   both platforms run them.
9. The README states that only the Liberty Buds 2 is tested, that other
   models rely on public reverse engineering, that writes on them are at
   the user's risk, that no firmware is ever flashed, and that the project
   is not affiliated with Anker; it lists the models and their status.

## Out of scope

- Headphones and speakers (single battery, different controls).
- Reading the listening mode from fixed-layout state packets: offsets vary
  per model and per firmware; until a probe log confirms one, those models
  show the mode from the `06 01` push only.
- Equalizer, button mapping, multipoint and every other setting.

## Open questions

- Which unverified models answer `01 01` with a TLV list like the D1206
  (likely the newer D-series)? A probe log answers it per model.

## References

- adr/0002-native-protocol-per-platform.md
- docs/protocol/soundcore-models.md
- OpenSCQ30, `lib/src/devices/soundcore/` (GPL-3.0-or-later)

## Revision History

| Date | Revision | Author | Change |
|------|----------|--------|--------|
| 2026-12-02 | r1 | claude (worker) | Initial draft. |
| 2026-12-08 | r2 | claude (worker) | Accepted by the owner. |
| 2027-01-01 | r3 | claude (DevOps) | Implemented: the owner signed off the exit criteria of the work item. |

## Approvals

| Role | Name | Date | Signature |
|------|------|------|-----------|
| Owner | Michele Di Girolamo | 2026-12-08 | Accepted (relayed by the coordinator) |
