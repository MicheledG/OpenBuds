---
adr: 0013
title: Equalizer presets, touch sensitivity and in-ear sound
status: Accepted
date: 2026-12-03
owner: Michele Di Girolamo
supersedes:
superseded-by:
depends-on: [0007, 0012]
tags: [macos, android, protocol]
---

# ADR 0013 — Equalizer presets, touch sensitivity and in-ear sound

## Context

ADR 0012 left three settings out: the equalizer, touch sensitivity and the
in-ear sound. Step 4 of docs/research/probe-plan.md proved the touch
sensitivity and in-ear sound writes on the owner's Liberty Buds 2. The
equalizer write (`03 8a`) is known only from the vendor app's code and preset
table, through PairFree; nobody has sent it to a D1206 yet.

## Capability statement

On a verified model, both apps show and change the touch sensitivity (low,
medium, high) and the in-ear sound, and show the equalizer preset the earbuds
report. Choosing a preset is offered only once the write is proven on
hardware; until then only the field-test switch enables it. Custom curves are
not written.

## User stories / scenarios

- As the owner, I pick Powerful Bass for the train and Soundcore Signature
  again at home, from the menu bar app or the phone.
- As the owner, I lower the touch sensitivity because adjusting the buds
  triggers taps.

## Acceptance criteria

1. Both apps decode state entry 11 (equalizer position), 51 (HearID) and 58
   (touch sensitivity), and entry 26 bit 3 (in-ear sound).
2. Touch sensitivity writes `04 85` with 0–2; the in-ear sound writes
   `41 87 03 01/00`; both are read back from the state.
3. The equalizer write is `03 8a` with a preset from the vendor table for the
   D1206, the HearID switch off, HearID state and time echoed from entry 51,
   and the preset's filters; the transport refuses any other `03 8a` body.
4. The equalizer write is off by default and allowed only with the
   field-test switch until probe plan step 5 passes; meanwhile the apps show
   the current preset read-only.
5. `openbuds-probe send eq <preset>` sends it with `--allow-write` and reads
   entry 11 back.
6. Shared vectors in `protocol/test-vectors/settings/` cover the bytes, the
   gate and the refused bodies on both platforms.

## Out of scope

- Custom equalizer curves and HearID.
- Other models' equalizers.

## Open questions

- Whether the D1206 applies the vendor table's filters as PairFree read them
  (probe plan step 5).

## References

- docs/protocol/soundcore-d1206.md
- docs/research/probe-plan.md (steps 4 and 5)
- adr/0012-earbud-settings-beyond-listening-mode.md
- PairFree, `data/soundcore/eq_filters.json` and `SoundcoreNormalizedEq.kt` (GPL-3.0)

## Revision History

| Date | Revision | Author | Change |
|------|----------|--------|--------|
| 2026-12-03 | r1 | claude (worker) | Initial draft for plan 0008. |
| 2026-12-03 | r2 | claude (worker) | Accepted by the owner; probe plan step 5 passed, so criterion 4's gate is lifted and the presets are on by default. |

## Approvals

| Role | Name | Date | Signature |
|------|------|------|-----------|
| Owner | Michele Di Girolamo | 2026-12-03 | Accepted (relayed by the coordinator) |
