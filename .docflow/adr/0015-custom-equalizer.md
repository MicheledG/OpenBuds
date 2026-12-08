---
adr: 0015
title: Custom equalizer curve
status: Accepted
date: 2026-12-03
owner: Michele Di Girolamo
supersedes:
superseded-by:
depends-on: [0013]
tags: [macos, android, protocol, equalizer]
---

# ADR 0015 — Custom equalizer curve

## Context

ADR 0013 ships the vendor presets. Probe plan step 5 showed how the Liberty
Buds 2 report the equalizer: entry 11 holds the position (a preset id, or
`fe fe` for a custom curve) and entry 52 the filters they applied, in the
write's own layout (count, then type, gain, Hz and Q per filter). The
vendor app writes a custom curve with the same `03 8a` command: position
`fe fe`, HearID switch off, and eight peaking filters (type 1, Q 0.7) at
100 Hz to 12.8 kHz carrying the user's gains (PairFree,
`SoundcoreNormalizedEq.kt`, from the vendor app's code). The D1206 has no
other preset than the five in its table. HearID is reported (entry 51) but
the vendor app sends its switch off in every equalizer write.

The curve lives on the earbuds (entry 52), so it is the same on every device
they connect to; the vendor app may also keep its own copy, which step 7
item 4 checks.

## Capability statement

Both apps offer a Custom equalizer with eight band sliders (100 Hz to
12.8 kHz, -6 to +6 dB in 0.5 dB steps) next to the presets, show the curve
the earbuds hold, and write it as the vendor app does. Until probe plan
step 7 reads a curve back, the sliders are shown but only the field-test
switch enables writing.

## User stories / scenarios

- I lift the bass a little and calm the 3 kHz range, on the Mac, and the
  phone shows the same curve afterwards.

## Acceptance criteria

1. The custom write is `03 8a` with position `fe fe`, HearID switch off,
   HearID state and time echoed from entry 51, and exactly eight type-1
   filters at the custom bands with Q 0.7; gains are within ±6 dB in 0.5 dB
   steps. The transport refuses any other custom body.
2. Both apps decode entry 52 and show its gains when it holds a curve on the
   custom bands.
3. `openbuds-probe send eq custom <eight gains>` builds it, sends it only
   with `--allow-write`, and RESULT checks entries 11 and 52.
4. The write is off by default until step 7 passes; the shared vectors cover
   the bytes, the gate and the refused bodies on both platforms.
5. macOS shows the sliders in the style of System Settings; Android uses
   Material 3 sliders.

## Out of scope

- HearID tests and HearID curves.
- More bands or other frequencies and Q values than the vendor app's.

## Open questions

- The gain range the earbuds accept, and whether the vendor app shows a
  curve written by OpenBuds (step 7).

## References

- docs/protocol/soundcore-d1206.md
- docs/research/probe-plan.md (steps 5 and 7)
- adr/0013-equalizer-presets-touch-sensitivity-and-in-ear-sound.md
- PairFree, `SoundcoreNormalizedEq.kt` and `data/soundcore/eq_filters.json` (GPL-3.0)

## Revision History

| Date | Revision | Author | Change |
|------|----------|--------|--------|
| 2026-12-03 | r1 | claude (worker) | Initial draft from the step 5 read-back and PairFree. |
| 2026-12-08 | r2 | claude (worker) | Accepted by the owner. |

## Approvals

| Role | Name | Date | Signature |
|------|------|------|-----------|
| Owner | Michele Di Girolamo | 2026-12-08 | Accepted (relayed by the coordinator) |
