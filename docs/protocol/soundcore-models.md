# soundcore earbuds — what differs between models

Which soundcore earbuds share the protocol OpenBuds speaks with the Liberty
Buds 2 (D1206, `soundcore-d1206.md`), and what differs. Everything here
except the D1206 comes from public reverse engineering, mainly OpenSCQ30
(GPL-3.0-or-later, Copyright Oppzippy and contributors), read at commit
`c395747` on 2026-12-02. **None of it has been tested by this project.**

## What every model shares

- **Transport:** RFCOMM to the vendor service
  `0cf12d31-fac3-4553-bd80-d6832e7xxxxx`. On the D1206 the last five hex
  digits are the model number (`d1206`); OpenBuds reads the model from them.
  OpenSCQ30 matches the same 20-bit mask for every model.
- **Framing:** the 5-byte direction prefix, 2-byte command, 2-byte
  little-endian length and 1-byte checksum.
- **Commands:** `01 01` state request (a read every model answers), `01 03`
  battery level push, `01 04` charging push, `01 02` TWS status push,
  `01 05` serial number and firmware, `06 01` sound modes push, `06 81`
  set sound modes.
- **Serial numbers** start with the four digits of the model number
  (`1206…` on the D1206, `3955…` in an A3955 capture, `1402…` in a D1402
  capture). OpenBuds uses that as the last detection fallback.

## State packet (`01 01`)

- **D1206:** a type-length-value list (see `soundcore-d1206.md`).
- **Every earbud model in OpenSCQ30:** a fixed layout per model that always
  starts with the TWS status (2 bytes) and the dual battery block (4 bytes):
  `left level, right level, left charging, right charging`. The rest
  (firmware, serial, equalizer, HearID, buttons, sound modes, …) moves per
  model and firmware, so OpenBuds reads only the battery block from it.
  A few budget models (A3388, D1101) send levels without charging flags.

## Battery scale

Levels are raw bytes; `percent = (raw + offset) × 100 / max`.

| Scale | Models |
|---|---|
| 0–5, offset 0 | most models (A39xx, Liberty 2/3/4 series, Life series, Space A40, Sport X20) |
| 0–10, offset 0 | D1206 (TLV entries and `01 03` push), A3959 |
| 0–9 meaning 1–10 (offset 1) | A3957, D1202, D1101, A3388 |
| 0–100 | A3954 |

The `01 03` push carries `left, right` and sometimes more bytes; on the
D1206 the third byte is the case.

## Sound modes body (`06 01` push, `06 81` set)

Two families:

**Classic, 4 bytes** — `ambient mode, noise-cancelling mode (transport 0 /
outdoor 1 / indoor 2 / custom 3), transparency mode, custom level 0–10`.
A3926, A3930 (no noise cancelling), A3931/A3935, A3933/A3939, A3951.

**Nibble, 6–8 bytes** — `ambient mode, manual level << 4 | adaptive level,
transparency mode, noise-cancelling mode (manual / adaptive), wind noise,
model-specific bytes`. D1206 (8 bytes, levels 1–5), D1202 (8, 1–5),
A3947 (7, 1–5), A3955 (7, 1–5), A3957 (7, 1–5), A3959 (7, 1–5; byte 2
repeats the ambient mode), A3936 (6, 1–3), A3952 (6, 1–3), A3968 (6, 1–3),
A3953 (6, level range unclear).

**Other:** A3954 uses a slider byte instead of a level and has an extra
"airplane" mode. Models without noise cancelling (A3909, A3944, A3945,
A3948, A3949, A3388, D1101) have no sound modes.

Ambient mode byte 0 is the same on every model: `0` noise cancelling,
`1` transparency, `2` normal.

## Not covered

Adaptive and wind-noise settings, multi-scene ANC, multipoint (`0b xx`),
equalizer and button commands differ more between models; OpenBuds does not
send any of them.

## How a model becomes verified

An owner runs the read-only probe, shares the log (the probe masks the
serial number), and then, with untested controls enabled, confirms that
each mode and level change is acknowledged and applied. The profile moves
to verified in the same change that adds the log's decoded facts here.
