# Liberty Buds 2 — what the vendor app does that OpenBuds does not (yet)

Research of 2026-12-03, no hardware touched. It compares the soundcore app's
Liberty Buds 2 (D1206) screens (`../devices/d1206-liberty-buds-2.md`) with
OpenBuds, and for each feature gives the command that reads it, the one that
writes it, how sure we are, and what a write risks. Protocol details are in
`../protocol/soundcore-d1206.md`; the field test that settles the open ones
is step 4 of `probe-plan.md`.

## Sources and how much to trust them

- **Our probe logs** (firmware 03.61, 2026-12-02 and 2026-12-03): the `01 01` state, the
  `query` answers to `41 07` / `41 08` and the masked `0b 02` pushes.
  Confidence **confirmed** when a value changed with the setting on our unit.
- **PairFree** ([Omega-Destroyer/PairFree](https://github.com/Omega-Destroyer/PairFree),
  GPL-3.0, read at `50eeb5e` on 2026-12-03): its D1206 entry in
  `data/soundcore/devices.json` and `docs/soundcore/PROTOCOL.md` are read from
  the vendor app's own code (`D1206AnalysisService`, `D1206CmdService`,
  `D1206MoreDataProvider`, Soundcore 5.0.35). PairFree says none of its D1206
  writes has been tried on earbuds. Confidence **vendor code**.
- **OpenSCQ30 pull request 414** (Liberty 5 Pro, D1203, open): the same
  `41 87` / `41 88` / `04 8c` / `01 86` / `04 85` commands, verified on a
  real D1203. Confidence **sibling model, tested**.
- **OpenSCQ30** `common/modules/dual_connections` (GPL-3.0) and
  **Gadgetbridge** `SoundcoreProtocolImplV1` (AGPL-3.0, read only, nothing
  copied): the multipoint `0b xx` family, used on several older models.
  Confidence **other models**.
- Public pages: soundcore's specification page for the Liberty Buds 2 lists
  two-device connection and LDAC (Android only).

Risk scale for a write: **low** — a preference, undone by sending the old
value or from the vendor app; **medium** — interrupts audio or the link for a
few seconds, or changes what the buds do until undone; **high** — needs
re-pairing or a factory reset to undo; **never** — firmware, OTA, factory
reset: OpenBuds will not send these.

## Feature matrix

"Read" and "write" name the command; `rec N` is entry N of the `01 01` state.

| Feature | Vendor app | OpenBuds today | Read | Write | Evidence | Confidence | Risk | Proposed UI (macOS / Android) |
|---|---|---|---|---|---|---|---|---|
| **Remembered devices and which are connected** | Dual device connection screen: list, toggle each | **Yes** (macOS 0.3.0, Android 0.4.0) | `0b 01` (empty body) → paged list: count, index, then per device `28`, connected flag, 6-byte address, 32-byte name | — | OpenSCQ30, Gadgetbridge, PairFree (vendor table) | **field-tested 2026-12-03** (probe plan step 4) | none (read) | Menu: "Devices" section, a row per device with a check when connected / Settings → Devices list, also in the connect sheet |
| **Which device is playing** | Implied by the list | **Yes** (macOS 0.3.0, Android 0.4.0) | `0b 02` push, 7 bytes: flag `00`/`01` + address of the active audio source; also answers an empty `0b 02` request | — | Our logs: 7-byte `0b 02` pushes exactly when playback stops and resumes (ear out / in); layout from Gadgetbridge | **field-tested 2026-12-03** (probe plan step 4) | none | Dot next to the playing device |
| **Connect / disconnect a remembered device** | Toggle per device | **Yes** (macOS 0.3.0, Android 0.4.0) | — | `0b 82` + address (connect), `0b 81` + address (disconnect); the address bytes echoed exactly as `0b 01` gave them | OpenSCQ30, Gadgetbridge, PairFree | **field-tested 2026-12-03** (probe plan step 4) | medium: drops or takes over that device's audio; undo with the opposite command or from the device's Bluetooth settings | Click a device row to connect/disconnect / tap the row in Settings and in the connect sheet; Quick Settings tile long-press opens it |
| **Multipoint on/off** | Toggle | No | `41 08 03` → `03 01` (on), and rec 27 byte 0 bit 3 | `0b 84 01/00` (PairFree: D1206 keeps `0b 84`; `41 88 03` is the D1203's) | Our query answer `03 01`; rec 27 byte 0 = `08` | read **confirmed** (value only, not toggled); write vendor code | medium: the buds restart their link (control channel closes, audio drops a few seconds); off disconnects the second device | Toggle in Settings on both; not in the menu |
| **Forget a device** | Not seen in recordings | No | — | `0b 83` + address | OpenSCQ30, PairFree | other models | **high**: that device must pair again | Settings → Devices → "Forget" with confirmation; ship last, if at all |
| **Pairing mode** (add a device) | "Connect new device" | No | — | `0b 85 00 90` | Gadgetbridge | other models | medium: buds become discoverable | Settings → Devices → "Pair another device" |
| Listening mode, ANC level | Yes | **Yes** (read + write) | rec 36, 37; `06 01` push | `06 81` 8 bytes | Field tests 2026-12-02 | confirmed | low | Done |
| Adaptive ANC | 4th ambient state | No | rec 36 byte 1 / `06 01` byte 3 (manual/adaptive) | `06 81` byte 3 | PairFree (vendor `06 81` layout: mode, level, hear guard, automation, wind, 0, multi-scene, 0) | vendor code | low | Fourth mode button / fourth tile state |
| Wind noise reduction | Toggle under ANC | No | `06 01` byte 4 | `06 81` byte 4 | PairFree (vendor layout), D1202/A3959 siblings | vendor code | low | Toggle under noise cancelling in the menu / in the mode sheet |
| Transparency option | Not seen | No | rec 38 / `06 01` byte 2 | `06 81` byte 2 | PairFree calls it "hear guard" on the D1206 | hypothesis | low | Later |
| Wearing detection (pause on removal) | Toggle | **Yes** (read + write) | rec 27 byte 1 bit 0; `41 08 08` → `08 01`/`08 00` | `01 81 01/00` (works); vendor app sends `41 88 08 01/00` | Probe plan step 2d | confirmed | low | Done (switch on both) |
| Wearing tone (in-ear tone) | Prompt tones | **Yes** (macOS 0.4.0, Android 0.5.0) | `41 07 03` → `03 01`; rec 26 bit 3 | `41 87 03 01/00` (vendor); `01 8c` older | Our query `03 01`; rec 26 = `0b` | **field-tested 2026-12-03** (probe plan step 4) | low | Settings → Sounds |
| Tap (touch) tone | Prompt tones | **Yes** (macOS 0.3.0, Android 0.4.0) | `41 07 00` → `00 01`; rec 26 bit 0 | `41 87 00 01/00` | Our query `00 01`; rec 26 = `0b` | **field-tested 2026-12-03** (probe plan step 4) | low | Settings → Sounds |
| Low battery tone | Prompt tones | **Yes** (macOS 0.3.0, Android 0.4.0) | `41 07 01`; rec 26 bit 1 (`1` on ours) | `41 87 01 01/00` | PairFree, D1203 | **field-tested 2026-12-03** (probe plan step 4) | low | Settings → Sounds |
| Power on/off and connect tones | Prompt tones (vendor screen lists them) | No | rec 26 bits 2 and 4 | `41 87 02/04 …` | PairFree (vendor bit table) | vendor code | low | Settings → Sounds |
| **Touch controls** per gesture and side | Single, double, triple, long, each side | **Yes** (macOS 0.3.0, Android 0.4.0) | rec 13–20: L/R single, L/R double, L/R triple, L/R long; value = (action with both buds in, action with one bud) | `04 8c` side, gesture (single 2, double 0, triple 5, long 1), action both, action one | Our rec values read as a coherent mapping (single = play/pause, double = vol−/vol+, triple = previous/next, long = ambient); D1203 verified write; PairFree vendor code | **field-tested 2026-12-03** (probe plan step 4) | low: reset from the vendor app's "Reset to defaults" | Settings → Controls: a picker per gesture and side, on both |
| Touch controls on/off | Master toggle | No | `41 08 00` → `00 00` = controls work | `41 88 00 01/00` (1 = locked) | Our query; D1203 | read confirmed (value only), write sibling tested | low, but locked controls cannot unlock themselves from the buds | Settings → Controls |
| Touch sensitivity | High / Medium / Low | **Yes** (macOS 0.4.0, Android 0.5.0) | rec 58 (`02` = high on ours) | `04 85 00/01/02` | D1203 tested, PairFree | **field-tested 2026-12-03** (probe plan step 4) | low | Settings → Controls |
| Long-press mode cycle | Ambient Sound setting | No | rec 46: low nibble both buds, high nibble one bud; bits NC 1, transparency 2, normal 4, adaptive 8 (ours `77`) | `06 82` + byte | PairFree (vendor) | vendor code; `77` fits | low | Settings → Controls → "Long press cycles" checkboxes |
| **Find earbuds** | Find Device, left/right | **Yes** (macOS 0.3.0, Android 0.4.0) | — | `10 89` left, right, case (1 beep, 0 stop) | PairFree (vendor `CmmBtCmdService`), Gadgetbridge | **field-tested 2026-12-03** (probe plan step 4) | low, but loud: buds out of ears | Menu item "Find earbuds…" with Left/Right/Stop / button in Settings and a notification action |
| **Equalizer preset** | HearID / presets | Read; write behind the field-test switch (macOS 0.4.0, Android 0.5.0) | rec 11 = position (`00 00` on ours = Signature/default; `fe fe` custom) | `03 8a` parametric (position, HearID bytes from rec 51, then filters) | PairFree (vendor), OpenSCQ30 PR 414 verified the same command on D1203 | write rebuilt from vendor code; field test in probe plan step 5 | low: pick the preset again in the vendor app | Menu submenu "Equalizer" / chips in Settings |
| Custom EQ | 8 bands 100 Hz–12.8 kHz | No | gains not reported (rec 12 is 32 zero bytes) | `03 8a` position `fe fe` + 8 peaking filters | PairFree, D1203 | vendor code | low | Settings → Equalizer sliders |
| HearID test | Hearing test in app | No | rec 51 (state, time) | `03 86`/`03 87` older models | — | unknown | low | Not planned (needs a tone test UI) |
| Game mode (low latency) | Toggle on main screen | **Yes** (macOS 0.3.0, Android 0.4.0) | `41 08 01`; rec 27 byte 0 bit 1 (`0` on ours) | `41 88 01 01/00` (vendor); `01 87` older | PairFree vendor bit table | **field-tested 2026-12-03** (probe plan step 4) | low (possibly a link restart) | Menu toggle / Quick Settings or Settings toggle |
| LDAC | Toggle (Android) | No | `41 08 02`; rec 27 byte 0 bit 2 (`0` on ours); `01 7f` answered `00` | `01 ff 01/00` (PairFree for D1206) or `41 88 02` | Our `01 7f` = `00`, rec 27 bit 2 = 0 | read high, write vendor code | medium: restarts link, turns multipoint off | Android Settings only, with a warning |
| Auto power off | 10/20/30/60 min, never | **Yes** (macOS 0.3.0, Android 0.4.0) | rec 25 = enabled, index (`01 02` = on, 30 min) | `01 86` enabled, index (0=10, 1=20, 2=30, 3=60) | D1203 tested, PairFree | **field-tested 2026-12-03** (probe plan step 4) | low | Settings → General |
| Volume limit | Hearing Health | No | rec 39 = enabled, dB, ? (`00 5a 00` off, 90 dB) | `20 82` enabled, dB (75–100 step 5) | PairFree, OpenSCQ30 | vendor code | low | Settings → Hearing |
| Real-time volume monitoring | Hearing Health | No | unknown | `20 81` refresh rate (older) | OpenSCQ30 | unknown | low | Not planned |
| Spatial audio / sound field | Not seen on D1206 screens | No | `41 08 1d` → `1d 00`; rec 44 | `41 88 1d` | Our query; D1203 | read seen, feature unclear on D1206 | low | Not planned until the vendor app shows it |
| Fit test | Yes | No | — | `09 01` (answer after ~9 s) | PairFree | vendor code | low (plays test tones) | Not planned (vendor app) |
| Battery, firmware, model | Yes | **Yes** (battery, firmware), `05 01` answers with the model id `D1206` | rec 3–8, `05 01` | — | Probe | confirmed | none | Done |
| Device name | Rename | No | — | not decoded | — | unknown | medium | Not planned |
| Firmware update | Yes | No | — | BESOTA channel | — | — | **never** | Not planned |
| Factory reset | In the app | No | — | not decoded | — | — | **never** | Not planned |

## Top five by value to the owner

1. **Multipoint device list, connect and disconnect.** Switching the earbuds
   between the Mac and the Pixel is the most frequent reason to open the vendor
   app. Needs: read-only `0b 01` / `0b 02` in the probe with addresses masked
   (step 4a), then one disconnect/connect round trip on the device that is not
   playing (step 4c); parser + vectors; a device section in the macOS menu and
   in the Android connect sheet and settings.
2. **Tones and the other switches with their current value.** Wearing
   detection already reads entry 27; the tap, wearing and low battery tones
   are bits of entry 26 (two confirmed by `41 07` answers), game mode and LDAC
   bits of entry 27. Needs: parsing and vectors (code only) to show them; the
   `41 87` / `41 88` writes need step 4d before they ship.
3. **Find earbuds.** One command (`10 89`), obvious UI, no state. Needs: one
   field test with the buds out of the ears.
4. **Touch controls per gesture.** The state is already readable (rec 13–20);
   the write is one `04 8c` packet. Needs: a no-op write and one change +
   restore in the field test; a pickers screen on both platforms.
5. **Equalizer presets.** Read the preset now (rec 11); the write needs the
   vendor filter tables (PairFree's `eq_filters.json`, GPL-3.0, copyable with
   notice) and a field test of one preset and back.

Next after these: game mode, auto power off, wind noise reduction, adaptive
ANC, touch sensitivity — each a single small write once step 4 confirms it.

Status (2026-12-03): step 4 of the probe plan passed for items 1–4 and for
game mode and auto power off, and both apps now offer them on the Liberty
Buds 2. The equalizer (item 5), touch sensitivity, the wearing tone, wind
noise reduction and adaptive ANC are not in the apps yet.

Status (2026-12-03, later): touch sensitivity and the in-ear sound are in
both apps; the equalizer presets show in both and can be changed once probe
plan step 5 confirms the write.

## Things to keep in mind

- Multipoint and LDAC changes restart the earbuds' link on other models; the
  apps must expect the control channel to close and reopen.
- `0b 01` and `0b 02` carry other devices' names and Bluetooth addresses. They
  never go into logs, test vectors or this repository; vectors use
  `00:11:22:33:44:55` and names like "Phone".
- The vendor app on the D1206 writes the switches with `41 87` / `41 88`; the
  older `01 81` wearing-detection write also works on ours. Prefer the
  vendor's command when a field test confirms it, so both apps behave the same
  as the vendor app on newer firmware.
