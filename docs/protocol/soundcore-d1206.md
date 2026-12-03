# soundcore Liberty Buds 2 (D1206) — control protocol

What is known about the protocol the vendor app uses to control the
Liberty Buds 2, and how sure we are of each part. Facts marked
**confirmed** have been seen on a real device; **from prior art** come
from other open-source projects for related soundcore models; **hypothesis**
is our reading and must be checked on a real device before anything is
written to the earbuds on the strength of it.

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

## State packet — command `01 01`, TLV body (confirmed)

Older soundcore models answer `01 01` with a fixed-layout body that differs
per model. The Liberty Buds 2 answers with a **type-length-value** list
instead: each entry is `type (1 byte), length (1 byte), value (length
bytes)`. Confirmed by the read-only probe on firmware 03.61 (2026-12-02): a
209-byte body of 33 entries. A capture posted to the OpenSCQ30 issue
tracker (same firmware, 235 bytes) parses the same way. The buds also send
a full state on their own when an earbud goes into the case.

Values below are from the probe unless noted; the serial number is replaced
with a fake value.

| Type | Len | Example value | Meaning | Confidence |
|---:|---:|---|---|---|
| 1 | 1 | `01` | Went to `00` when the right bud went into the case and stayed `00` after it came out | unknown |
| 2 | 1 | `01` | `00` while a bud is in the case, `01` once both are out | partly confirmed |
| 3 | 2 | `00 08` | Left bud: charging flag, battery level 0–10 (`08` = 80 %) | level confirmed, flag hypothesis |
| 4 | 2 | `00 08` | Right bud, same layout; `ff ff` while the bud sits in the case | level confirmed |
| 5 | 5 | `"03.61"` | Left firmware version (ASCII) | confirmed |
| 6 | 5 | `"03.61"` | Right firmware version (ASCII) | confirmed |
| 7 | 16 | `"1206000000000000"` (fake) | Serial number (ASCII); masked by the probe | confirmed length |
| 8 | 2 | `00 07` | Case: charging flag, battery level (`07` = 70 %) | level confirmed |
| 10 | 1 | `31` | Unknown (`6f` in the issue capture) | unknown |
| 11 | 2 | `00 00` | Equalizer preset id (u16 LE) | hypothesis |
| 12 | 32 | all `00` | Custom equalizer / HearID bands | hypothesis |
| 13–20 | 2 | `06 0f`, `01 06`, … | Touch controls: one type per gesture, value = (left, right) action; `0f` = none | hypothesis |
| 25 | 2 | `01 02` | Ambient sound cycle for the long press | hypothesis |
| 26 | 1 | `0b` | Unknown | unknown |
| 27 | 5 | `08 01 00 00 00` | Byte 1: wearing detection ("Pause when removed"), `01` on, `00` off. Other bytes unknown | confirmed (byte 1) |
| 36 | 3 | `00 00 ff` | **Listening mode** in byte 0: `00` noise cancelling, `01` transparency, `02` normal | confirmed |
| 37 | 2 | `05 ff` | **Noise-cancelling level** 1–5 in byte 0 | confirmed by the vendor app reading 5 and the `06 01` push |
| 38 | 2 | `00 ff` | Transparency mode (`00` = fully transparent on newer models) | hypothesis |
| 39 | 3 | `00 5a 00` | Volume limit: enabled flag, limit in dB (`5a` = 90; the issue capture has `01 50 00`, on at 80 dB) | hypothesis |
| 44 | 3 | `00 01 00` | Unknown | unknown |
| 46 | 1 | `77` | Changed to `67` when the right bud went into the case and stayed there | unknown |
| 47 | 1 | `01` | Went `00` when the right bud left the ear or went into the case and back to `01` after, but read `00` for a whole later session with both buds in, so it is not an in-ear flag. It may follow audio playback, which pauses on ear removal | unknown |
| 48 | 1 | `02` | Unknown | unknown |
| 51 | 6 | all `00` | Unknown | unknown |
| 52 | 27 | float32 LE values | Adaptive ANC or fit-test parameters (53 bytes in the issue capture) | hypothesis |
| 58 | 1 | `02` | Not wearing detection: it stayed `02` while `01 81` turned it off and on; `01` in the issue capture. On the Liberty 5 Pro (D1203) tag 58 is touch sensitivity (OpenSCQ30 pull request 414), which may be what it is here | unknown |

Parsers must skip unknown types by their length so that a newer firmware
(04.68 is already in the field) with extra entries keeps working.

## Pushes — confirmed

The buds push these on their own. Polling `01 01` is still useful for the
fields that have no push.

| Command | Body | When | Meaning |
|---|---|---|---|
| `06 01` | 8 bytes, e.g. `01 50 00 00 00 ff 00 ff` | Every listening-mode change: a long press, and when an earbud leaves or returns to the ear | Sound modes, see below |
| `01 03` | 3 bytes, e.g. `08 08 07` | Now and then, and when a bud goes into or out of the case | Battery levels 0–10: left, right, case; `ff` = unknown (a bud in the case) |
| `01 bc` | 2 bytes, `01 00` / `01 01` | An earbud taken out of / put back in the ear | Not decoded. Byte 1 moved with entry 47, which is not an in-ear flag (see above); possibly playback state |
| `01 02` | 2 bytes, `00 00` in the case, `00 01` out | An earbud goes into / comes out of the case | Not decoded; the apps read the full state when it arrives |
| `0b 02` | 7 bytes | Connection changes | Multipoint; carries other devices' addresses, so never logged |

Taking an earbud out of the ear switches the buds to **normal** (`06 01`
byte 0 → `02`) and putting it back restores the previous mode; the apps just
follow the push.

### Sound modes body

The `06 01` body matches the layout OpenSCQ30 uses for the newer TLV-era
models (D1202, D1402, A3955 and others):

| Byte | Value seen | Meaning | Confidence |
|---:|---|---|---|
| 0 | `00`/`01`/`02` | Listening mode, as entry 36 | confirmed |
| 1 | `50` | High nibble: noise-cancelling level 1–5 (as entry 37); low nibble: adaptive level on other models | high nibble matches entry 37; low nibble unknown |
| 2 | `00` | Transparency mode (as entry 38) | hypothesis |
| 3 | `00` | Noise-cancelling mode (manual / adaptive) on other models | hypothesis |
| 4 | `00` | Wind-noise reduction on other models | hypothesis |
| 5–7 | `ff 00 ff` | Unknown | unknown |

## Write commands — sound modes (level confirmed, mode switching not yet tested)

Every soundcore model OpenSCQ30 supports sets the sound modes with `06 81`,
and the TLV-era models send **the same body as their `06 01` push**. So the
most likely Liberty Buds 2 command is `06 81` with the 8-byte body above,
changing only byte 0 (mode) or the high nibble of byte 1 (level) and keeping
every other byte as the buds last sent it. OpenSCQ30 notes that the D1402
ignores the level unless it is already in noise-cancelling mode, so the apps
only offer the level in that mode. The buds acknowledge a set command with
an empty-body packet carrying the same command.

| Action | Packet |
|---|---|
| Noise cancelling, level 5 (no change from the probe's state) | `08 ee 00 00 00 06 81 12 00 00 50 00 00 00 ff 00 ff dd` |
| Noise cancelling, level 3 | `08 ee 00 00 00 06 81 12 00 00 30 00 00 00 ff 00 ff bd` |
| Transparency | `08 ee 00 00 00 06 81 12 00 01 50 00 00 00 ff 00 ff de` |
| Normal | `08 ee 00 00 00 06 81 12 00 02 50 00 00 00 ff 00 ff df` |

**Field test, 2026-12-02 12:09–12:11, firmware 03.61** (`openbuds-probe
set`, earbuds in noise cancelling):

| Write | Packet | Answer | State read back |
|---|---|---|---|
| No change (level 5) | `08 ee 00 00 00 06 81 12 00 00 50 00 00 00 ff 00 ff dd` | `09 ff 00 00 01 06 81 0a 00 9a` (empty ack) | entry 37 `05 ff`, unchanged |
| Level 3 | `08 ee 00 00 00 06 81 12 00 00 30 00 00 00 ff 00 ff bd` | empty ack, then push `06 01` `00 30 00 00 00 ff 00 ff` | entry 37 `03 ff` |
| Level 5 | `08 ee 00 00 00 06 81 12 00 00 50 00 00 00 ff 00 ff dd` | empty ack, then push `06 01` `00 50 00 00 00 ff 00 ff` | entry 37 `05 ff` |

So the level write in noise cancelling mode is **confirmed** and on by
default in both apps.

**Field test, 2026-12-02 16:23, firmware 03.61** (`openbuds-probe set
--mode`, level 5 throughout):

| Write | Packet | Answer | State read back |
|---|---|---|---|
| Noise cancelling → transparency | `08 ee 00 00 00 06 81 12 00 01 50 00 00 00 ff 00 ff de` | empty ack, then push `06 01` (transparency, level 5) | entry 36 `01 00 ff`, body `01 50 00 00 00 ff 00 ff` |
| Transparency → normal | `08 ee 00 00 00 06 81 12 00 02 50 00 00 00 ff 00 ff df` | empty ack, then push `06 01` (normal, level 5) | entry 36 `02 00 ff`, body `02 50 00 00 00 ff 00 ff` |
| Normal → noise cancelling | `08 ee 00 00 00 06 81 12 00 00 50 00 00 00 ff 00 ff dd` | empty ack, then push `06 01` (noise cancelling, level 5) | entry 36 `00 00 ff`, body `00 50 00 00 00 ff 00 ff` |

So switching the listening mode (byte 0) is **confirmed** too and on by
default in both apps. Other changes within one mode (the level outside
noise cancelling, the transparency byte) stay blocked outside a field
test. No other write command is sent.

## Wearing detection — write `01 81`, read entry 27 or `41 08 08` (confirmed)

OpenSCQ30 sets wearing detection on older soundcore models (A3951, A3952,
A3933 and others) with `01 81` and a one-byte flag, and uses the same
command for auto play/pause on newer ones (A3947, D1402): the "pause when
an earbud is removed" behaviour the Liberty Buds 2 app calls Wearing
Detection. On the Liberty Buds 2:

| Action | Packet | Answer |
|---|---|---|
| Off | `08 ee 00 00 00 01 81 0b 00 00 83` | empty `01 81` |
| On | `08 ee 00 00 00 01 81 0b 00 01 84` | empty `01 81` |
| Read | `08 ee 00 00 00 41 08 0b 00 08 52` | `41 08` with body `08 01` (on) or `08 00` (off) |

The setting is also in the `01 01` state: entry 27 (0x1b), value byte 1,
`01` on and `00` off (offset 133 of the state body on firmware 03.61).

Field tests on firmware 03.61: on 2026-12-02 both writes were acknowledged
and the behaviour followed (off: playback keeps going when a bud is taken
out; on: it pauses and resumes when the bud goes back). On 2026-12-03
(`../research/probe-plan.md`, step 2d) entry 27 byte 1 went `01` → `00` on
the off write and `00` → `01` on the on write, with no other byte of the
state changing, and `41 08 08` answered `08 01`, `08 00`, `08 01` in step.
Entry 58, which earlier notes took for the setting, stayed `02`.

The apps read the setting from entry 27 and send `41 08 08` only when a
state lacks it. After a write they read the state back, so the switch
shows what the earbuds report, including a change made from another
device connected to the same earbuds. The read request `41 08` comes from
OpenSCQ30 pull request 414 (Liberty 5 Pro, D1203), where `41 08 08` reads
the same setting.

## Sources

- OpenSCQ30 `lib/src/devices/soundcore/common/packet.rs`, `checksum.rs`,
  `outbound/*.rs` — framing and command ids (GPL-3.0-or-later).
- OpenSCQ30 `lib/src/devices/soundcore/common/packet/outbound.rs`
  (`SET_WEARING_DETECTION_COMMAND`, `SET_AUTO_PLAY_PAUSE_COMMAND`) and
  `common/modules/flag/state_modifier.rs` — the `01 81` one-byte flag.
- OpenSCQ30 `lib/src/devices/soundcore/d1202/structures.rs`,
  `d1402/structures.rs`, `common/modules/sound_modes_v2/` — the sound modes
  body and its `06 81` write on newer models.
- OpenSCQ30 issue #411 "Add support for Soundcore Liberty Buds 2" — the
  state packet decoded above (opened 2026-10-19).
- Gadgetbridge issue #7435 "New device: (Anker) Soundcore Liberty Buds 2" —
  firmware 04.68 in the field; Gadgetbridge sees no firmware data with its
  existing soundcore drivers (opened 2026-11-24).
