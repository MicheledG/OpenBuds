# Earbud settings follow-ups — equalizer and the field-tested leftovers

Owning ADRs: [0013](../../adr/0013-equalizer-presets-touch-sensitivity-and-in-ear-sound.md), written by this item, and [0012](../../adr/0012-earbud-settings-beyond-listening-mode.md)
for the leftovers below; the equalizer needs its own ADR first, depending on
0012 and [0007](../../adr/0007-device-profiles-for-soundcore-models.md).

Research: `docs/research/soundcore-app-parity.md`,
`docs/protocol/soundcore-d1206.md`, `docs/research/probe-plan.md` step 4.

## Scope

1. **Equalizer presets.** Show the preset from state entry 11; write `03 8a`
   with the vendor filter tables (ported from PairFree, GPL-3.0, notices
   kept). Needs a probe `send eq` and one field test (a preset and back).
2. **Touch sensitivity** (`04 85`, entry 58) and the **wearing tone**
   (`41 87 03`, entry 26 bit 3) in both apps: the probe field-tested both on
   2026-12-03.
3. **Field check of the shipped controls** on the owner's Mac and Pixel:
   the device list on both, disconnecting the other device from each, that
   the Pixel's own entry is recognised by its adapter name (otherwise
   Android offers no disconnect), find earbuds repeating until Stop.

## Exit criteria

- Each item merged with CI green, or recorded as not wanted by the owner.
- The field check reported by the owner (item 3 only closes on that report).

## Status

- Done on 2026-12-03 for items 1–2: the equalizer presets show in both apps
  and the write is built, tested against shared vectors and gated behind
  the field-test switch; `openbuds-probe send eq` reads it back. Touch
  sensitivity and the in-ear sound are on in both apps (proven in step 4).
- Item 3 (the owner's field check) and the equalizer's step 5 moved to
  `plan/todo/0009-field-check-earbud-settings.md`.

---

Shipped in pull request #29 (https://github.com/MicheledG/OpenBuds/pull/29). ADR 0013 stays Proposed until the owner accepts it.
