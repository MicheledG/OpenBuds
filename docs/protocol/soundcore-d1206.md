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
| 11 | 2 | `00 00` | Equalizer position: preset id, `fe fe` = custom (vendor code via PairFree; D1203 the same) | high |
| 12 | 32 | all `00` | Custom equalizer / HearID bands | hypothesis |
| 13–20 | 2 | `06 0f`, `01 06`, … | Touch controls, one entry per gesture and side in the order left/right single, double, triple, long. Value = (action with both buds in, action with one bud). Actions: `00` volume up, `01` volume down, `02` previous, `03` next, `04` ambient sound, `05` voice assistant, `06` play/pause, `0f` none. Ours reads single = play/pause, double = volume −/+, triple = previous/next, long = ambient sound | high (vendor code via PairFree, D1203 verified; action `04` may be transparency on the D1206 per PairFree) |
| 25 | 2 | `01 02` | Auto power off: enabled, index (`0` 10, `1` 20, `2` 30, `3` 60 min) — on, 30 min | high (D1203 verified, PairFree) |
| 26 | 1 | `0b` | Tone switches, one bit each: 0 tap tone, 1 low battery, 2 power on/off, 3 wearing (in-ear) tone, 4 connect, 6 ambient sound. Read one with `41 07 <bit>`, write `41 87 <bit> <0/1>` | bits 0 and 3 confirmed by `41 07` answers; rest vendor code |
| 27 | 5 | `08 01 00 00 00` | Feature switches, bit n = byte n/8, bit n%8: 1 game mode, 2 LDAC, 3 multipoint, 8 wearing detection, 14 easy chat, 29 sound field. Read one with `41 08 <bit>`, write `41 88 <bit> <0/1>` | bit 8 **confirmed** (moved with the `01 81` write), bit 3 matches `41 08 03`; rest vendor code |
| 36 | 3 | `00 00 ff` | **Listening mode** in byte 0: `00` noise cancelling, `01` transparency, `02` normal | confirmed |
| 37 | 2 | `05 ff` | **Noise-cancelling level** 1–5 in byte 0 | confirmed by the vendor app reading 5 and the `06 01` push |
| 38 | 2 | `00 ff` | Transparency mode (`00` = fully transparent on newer models) | hypothesis |
| 39 | 3 | `00 5a 00` | Volume limit: enabled flag, limit in dB (`5a` = 90; the issue capture has `01 50 00`, on at 80 dB); write `20 82` enabled, dB | high (vendor code) |
| 44 | 3 | `00 01 00` | Unknown | unknown |
| 46 | 1 | `77` | Modes the long press cycles: low nibble with both buds, high nibble with one; bits noise cancelling 1, transparency 2, normal 4, adaptive 8. Written with `06 82`. Changed to `67` when the right bud went into the case | vendor code |
| 47 | 1 | `01` | Went `00` when the right bud left the ear or went into the case and back to `01` after, but read `00` for a whole later session with both buds in, so it is not an in-ear flag. It may follow audio playback, which pauses on ear removal | unknown |
| 48 | 1 | `02` | Unknown | unknown |
| 51 | 6 | all `00` | HearID: switch, state, time (u32 LE); echoed in the `03 8a` equalizer write | vendor code |
| 52 | 1 + 13 × n | count, then per filter type and gain, Hz, Q as float32 LE | The equalizer filters the earbuds applied, exactly as written with `03 8a` (two flat 1 kHz filters before the first write) | high (probe plan step 5) |
| 58 | 1 | `02` | Touch sensitivity, `0` low to `2` high; write `04 85` + value. Not the wearing detection setting (stayed `02` through off and on) | high (D1203 verified, PairFree) |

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
| `0b 02` | 7 bytes | When playback stops or starts on a connected device (seen with every ear out / in) | Active audio source: flag `00`/`01`, then that device's 6-byte address. Never logged. See Multipoint below |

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

## Setting reads — `41 07` and `41 08` (confirmed)

The vendor app reads one switch at a time. The request body is the bit
number; the answer repeats it and adds the value. Seen on our unit
(2026-12-03, firmware 03.61, three runs of `openbuds-probe query`, probe plan step 2d):

| Request | Packet | Answer | Meaning |
|---|---|---|---|
| `41 08 08` | `08 ee 00 00 00 41 08 0b 00 08 52` | `08 01` on, `08 00` off | Wearing detection — followed the `01 81` write through on → off → on |
| `41 08 00` | `08 ee 00 00 00 41 08 0b 00 00 4a` | `00 00` | Touch controls not locked |
| `41 08 03` | `08 ee 00 00 00 41 08 0b 00 03 4d` | `03 01` | Multipoint on |
| `41 08 1d` | `08 ee 00 00 00 41 08 0b 00 1d 67` | `1d 00` | Sound field off |
| `41 07 03` | `08 ee 00 00 00 41 07 0b 00 03 4c` | `03 01` | Wearing tone on |
| `41 07 00` | `08 ee 00 00 00 41 07 0b 00 00 49` | `00 01` | Tap tone on |
| `01 7f` | `08 ee 00 00 00 01 7f 0a 00 80` | `00` | LDAC off (matches entry 27 bit 2) |
| `05 01` | `08 ee 00 00 00 05 01 0a 00 06` | 15 bytes ending in ASCII `D1206` | Extended info; rest not decoded |
| `01 10` | `08 ee 00 00 00 01 10 0a 00 11` | no answer | — |

The same bits sit in state entries 26 (`41 07`) and 27 (`41 08`), so one
`01 01` gives all of them; the `01 01` diff after each wearing write moved
only entry 27 byte 1. The vendor app writes these switches with `41 87`
(entry 26) and `41 88` (entry 27), body `<bit> <0/1>`; on the Liberty 5 Pro
(D1203) those writes are verified (OpenSCQ30 pull request 414). On ours only
the older `01 81` write has been tried.

## Multipoint — `0b xx` (list, active source, disconnect and connect confirmed)

| Command | Body | Meaning | Source |
|---|---|---|---|
| `0b 01` request | empty | Ask for the remembered devices | OpenSCQ30, Gadgetbridge |
| `0b 01` answer | packet count, packet index (from 1), then per device: `28` (entry length 40), connected flag, 6-byte address, name (UTF-8, zero-padded to 32 bytes) | Remembered devices; may arrive in several packets; also pushed unasked when multipoint is on | OpenSCQ30 (round-trip tests from a real capture), Gadgetbridge |
| `0b 02` request / push | empty / 7 bytes: flag, 6-byte address | The device whose audio is active | Gadgetbridge; push seen on ours |
| `0b 81` | 6-byte address | Disconnect that device | OpenSCQ30, Gadgetbridge, PairFree |
| `0b 82` | 6-byte address | Connect that device | same |
| `0b 83` | 6-byte address | Forget that device | same |
| `0b 84` | `01`/`00` | Multipoint on/off; the buds restart their link | same; PairFree: the D1206 vendor code uses `0b 84` |
| `0b 85` | `00 90` | Pairing mode, to add a device | Gadgetbridge |

Address byte order: Gadgetbridge reads the six bytes as little-endian
(reversed against the usual `AA:BB:…` text); OpenSCQ30 keeps them as sent.
Both echo the bytes exactly as `0b 01` delivered them, which is what OpenBuds
must do. The probe prints `0b` bodies only as "device 1", "device 2", … with the
connected flag and the name's length (`openbuds-probe devices`); the field
test is step 4 of `../research/probe-plan.md`.

Confirmed on ours (2026-12-03, firmware 03.61): `0b 01` lists three remembered
devices with the connected flags, `0b 02` names the active source, and
`0b 81` / `0b 82` disconnect and reconnect a device. A disconnect gets **no
acknowledgement**: read `0b 01` again after a few seconds. **The list order
changes after a disconnect** (the first and second device swapped places), so
a device is identified by its address, never by its position. The apps keep
addresses in memory only. This host's own entry is matched against the Mac's
Bluetooth address in both byte orders; Android cannot read the phone's
address, so it matches the adapter name and offers no disconnect when nothing
matches.

Open question (2026-12-04, firmware 03.61): with a phone and the Mac both
connected for audio, `0b 01` read from the Mac listed the phone as **not
connected** and the Mac as connected; the active source then went to the
Mac, while Android showed the earbuds Active on the phone at the same time.
So the flag does not mean "audio link up" (it may mark the hosts that hold a
control channel; open question). The apps therefore never show "Not
connected" from the flag alone: a device whose flag is `00` reads
"Remembered", the host running the app counts as connected, and so does the
active source from `0b 02`.

The earbuds serve only one control channel at a time (confirmed 2026-12-04):
while the phone held the channel, every open from the Mac was refused within
about a second (RFCOMM connect result `0x391` in the macOS Bluetooth log)
while audio kept playing; once the phone let go, the Mac's next open
succeeded. The holder gets no signal that another device wants the channel.
The apps therefore hold it only while it is used (docs/design/control-handover.md).

No command sets the active source: the vendor app's command service (as
read by PairFree), OpenSCQ30 and Gadgetbridge know only `0b 81` to `0b 85`.
Moving the audio to the other device is a sequence of disconnects and
connects; `openbuds-probe switch` tries the candidates (probe plan step 6).

## Settings writes (confirmed 2026-12-03)

Each was acknowledged with an empty body on the same command and read back
from the state (step 4 of `../research/probe-plan.md`).

| Feature | Packet body | State entry |
|---|---|---|
| Tones | `41 87` bit, `01`/`00` (bit 0 tap, 1 low battery, 3 wearing) | 26, same bits |
| Switches | `41 88` bit, `01`/`00` (bit 1 game mode, bit 8 wearing detection); game mode may restart the link | 27, bit n in byte n/8 |
| Touch control | `04 8c` side (`00` left, `01` right), gesture (single `02`, double `00`, triple `05`, long `01`), action with both buds, action with one | 13–20: L/R single, L/R double, L/R triple, L/R long |
| Touch sensitivity | `04 85` `00`–`02` | 58 |
| Auto power off | `01 86` enabled, index (0 = 10, 1 = 20, 2 = 30, 3 = 60 minutes; `00 00` never) | 25 |
| Find earbuds | `10 89` left, right, `00` (`01` beep, `00` stop) | — |

Touch actions: `00` volume up, `01` volume down, `02` previous, `03` next,
`04` ambient sound (listening mode), `05` voice assistant, `06` play/pause,
`0f` none.

Equalizer presets (confirmed 2026-12-03, probe plan step 5; entry 11 reads the position back and entry 52 the filters): `03 8a` with the preset position
(u16 LE, as entry 11 reports it), the HearID switch (`00`), HearID state and
time (u32 LE) echoed from entry 51, the filter count, then per filter its
type byte (`0`, `1` peaking, `2`) and gain in dB, frequency in Hz and Q as
little-endian 32-bit floats. The D1206 presets, in the vendor app's order:
0 Soundcore Signature, 1 Clear Vocals, 2 Powerful Bass, 3 Soothing Calm,
4 Balanced; their filters are in `protocol/test-vectors/settings/d1206.json`
and in the apps (from PairFree's `eq_filters.json`, read from the vendor
app). There are no other presets for the D1206.

Custom curve (not yet tried on ours, probe plan step 7): the same write with
position `fe fe` and eight peaking filters (type 1, Q 0.7) at 100, 200, 400,
800, 1600, 3200, 6400 and 12800 Hz carrying the gains (PairFree, from the
vendor app). OpenBuds limits the gains to ±6 dB in 0.5 dB steps. The curve
is stored on the earbuds (entry 52), not per host.

Find earbuds plays **one beep cycle** on the chosen bud and stops by itself;
to keep it sounding, send `10 89` again every few seconds, and send the stop
when done.

## Other writes known from the vendor code (not yet tried on ours)

| Feature | Packet body | Source |
|---|---|---|
| Long-press cycle | `06 82` + entry 46 byte | PairFree (vendor) |
| LDAC | `01 ff` `01`/`00` (restarts the link, turns multipoint off on other models) | PairFree |
| Volume limit | `20 82` enabled, dB | PairFree, OpenSCQ30 |

The comparison against the vendor app, with risk and UI per feature, is
`../research/soundcore-app-parity.md`.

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
- PairFree (GPL-3.0) `data/soundcore/devices.json` (D1206 entry) and
  `docs/soundcore/PROTOCOL.md`, read at `50eeb5e` (2026-12-03): the vendor
  app's D1206 parsing and commands.
- OpenSCQ30 pull request 414 (Liberty 5 Pro, D1203) — `41 87`, `41 88`,
  `04 8c`, `04 85`, `01 86`, `03 8a`, verified on that model.
- OpenSCQ30 `common/modules/dual_connections`, `common/packet/outbound/dual_connections.rs`.
- Gadgetbridge `SoundcoreProtocolImplV1.java` (AGPL-3.0, read only) — the
  `0b 02` layout and `0b 85`.
- Gadgetbridge issue #7435 "New device: (Anker) Soundcore Liberty Buds 2" —
  firmware 04.68 in the field; Gadgetbridge sees no firmware data with its
  existing soundcore drivers (opened 2026-11-24).
