# soundcore Liberty Buds 2 (D1206) — control protocol

What is known about the protocol the vendor app uses to control the
Liberty Buds 2, and how sure we are of each part. Facts marked
**confirmed** have been seen on a real device; **from prior art** come
from other open-source projects for related soundcore models; **hypothesis**
is our reading of a single packet and must be checked by the read-only probe
before any code relies on it.

## Transport — confirmed

- Classic Bluetooth **RFCOMM** (not BLE GATT). OpenSCQ30 connects to the
  vendor service whose UUID matches `0cf12d31-fac3-4553-bd80-d6832e7xxxxx`
  (the last 20 bits vary per model) and falls back to the Serial Port
  Profile UUID `00001101-0000-1000-8000-00805f9b34fb`.
- **Confirmed on a Liberty Buds 2** (SDP records cached by macOS, read on
  2026-12-02): the control service is named "soundcore Liberty NC", UUID
  `0cf12d31-fac3-4553-bd80-d6832e7d1206`, RFCOMM channel 15 — the model
  number is the last 20 bits. The other RFCOMM services are
  "Anker_Log_Spp" (Serial Port Profile UUID, channel 16), "RFCOMM COM"
  (`df21fe2c-2515-4fdb-8886-f12c4d67927c`, channel 17), "BESOTA"
  (channel 13, firmware update — never open it) and the hands-free profiles
  on channel 1. The SPP fallback would hit the log channel, so OpenBuds
  only uses the vendor UUID.
- The buds publish the service class as a bare UUID instead of the usual
  sequence of UUIDs; SDP parsers must accept both.
- The earbuds must already be paired and connected for audio; the control
  channel is opened next to A2DP/HFP and does not disturb playback.
- Android opens it with `BluetoothDevice.createRfcommSocketToServiceRecord`;
  macOS with `IOBluetoothDevice.openRFCOMMChannelSync` after an SDP lookup.

## Framing — from prior art, confirmed for D1206 by a third-party capture

Every packet:

| Bytes | Meaning |
|---|---|
| 5 | Direction: `08 ee 00 00 00` app → buds, `09 ff 00 00 01` buds → app |
| 2 | Command (group, id). Set commands have the high bit of the id set (`06 81` sets what `06 01` reports). |
| 2 | Total packet length, little-endian, header and checksum included |
| n | Body |
| 1 | Checksum: sum of all previous bytes, modulo 256 |

The buds acknowledge a set command with an empty-body packet carrying the
same command.

Example — request the full state (read-only):

```text
08 ee 00 00 00  01 01  0a 00  02
```

## State packet — command `01 01`, TLV body (hypothesis)

Older soundcore models answer `01 01` with a fixed-layout body that differs
per model. The Liberty Buds 2 answers with a **type-length-value** list
instead: each entry is `type (1 byte), length (1 byte), value (length
bytes)`. A capture posted publicly to the OpenSCQ30 issue tracker (firmware
03.61) parses cleanly as 33 TLV entries that consume the whole 235-byte
body, which is strong evidence for the TLV reading. The meaning of each
type below is our hypothesis from the values and from the field order of
older models; the serial number is replaced with a fake value.

| Type | Len | Example value | Hypothesis |
|---:|---:|---|---|
| 1 | 1 | `01` | Both earbuds connected to each other (TWS link) |
| 2 | 1 | `01` | Host device / which bud is primary |
| 3 | 2 | `00 09` | Left bud: charging flag, battery level (0–10 → 90 %) |
| 4 | 2 | `00 09` | Right bud: charging flag, battery level |
| 5 | 5 | `"03.61"` | Left firmware version (ASCII) |
| 6 | 5 | `"03.61"` | Right firmware version (ASCII) |
| 7 | 16 | `"1206000000000000"` (fake) | Serial number (ASCII, starts with the model number) |
| 8 | 2 | `00 05` | Case: charging flag, battery level — or unknown |
| 10 | 1 | `6f` | Unknown |
| 11 | 2 | `02 00` | Equalizer preset id (u16 LE) |
| 12 | 32 | all `00` | Custom equalizer / HearID bands |
| 13–20 | 2 | `01 0f`, `00 0f`, `03 06`, … | Touch controls: one type per gesture, value = (left, right) action; `0f` = none |
| 25 | 2 | `01 02` | Ambient sound cycle for the long press |
| 26 | 1 | `0b` | Unknown |
| 27 | 5 | `08 01 00 40 01` | Unknown, possibly HearID / sound settings |
| 36 | 3 | `02 00 ff` | Listening mode (2 = ?), sub-mode |
| 37 | 2 | `05 ff` | Noise-cancelling level 1–5 |
| 38 | 2 | `00 ff` | Transparency level or wind-noise reduction |
| 39 | 3 | `01 50 00` | Volume limit: enabled, 80 dB |
| 44 | 3 | `00 01 00` | Unknown (gaming mode / LDAC / multipoint candidates) |
| 46 | 1 | `65` | Unknown |
| 47 | 1 | `00` | Unknown |
| 48 | 1 | `02` | Unknown |
| 51 | 6 | all `00` | Unknown |
| 52 | 53 | float32 LE values | Adaptive ANC or fit-test parameters |
| 58 | 1 | `01` | Wearing detection on/off (candidate) |

Parsers must skip unknown types by their length so that a newer firmware
(04.68 is already in the field) with extra entries keeps working.

## Live updates — to be probed

Older models push a packet when something changes on the buds: `01 03`
battery level, `01 04` charging, `06 01` listening mode, `01 02` TWS
status. Whether the Liberty Buds 2 pushes the same commands, TLV-encoded
partial updates, or nothing (so the app must poll `01 01`) is the first
thing the probe answers.

## Write commands — unknown until captured

The set commands of older models (`06 81` listening mode, `01 81` wearing
detection, `02 81`/`03 87` equalizer) send a fixed body. For a TLV device
the most likely shape is the same command with a TLV body, but **nothing is
written to the earbuds until a capture of the vendor app shows the exact
bytes** (see `../research/probe-plan.md`).

## Sources

- OpenSCQ30 `lib/src/devices/soundcore/common/packet.rs`, `checksum.rs`,
  `outbound/*.rs` — framing and command ids (GPL-3.0-or-later).
- OpenSCQ30 issue #411 "Add support for Soundcore Liberty Buds 2" — the
  state packet decoded above (opened 2026-10-19).
- Gadgetbridge issue #7435 "New device: (Anker) Soundcore Liberty Buds 2" —
  firmware 04.68 in the field; Gadgetbridge sees no firmware data with its
  existing soundcore drivers (opened 2026-11-24).
