# Probe plan — proving the protocol on a real Liberty Buds 2

Nothing is written to the earbuds by default until a real device has shown
the exact bytes work: either the field test in step 2 or the capture in
step 3. Raw captures stay on the owner's machine and are never committed;
only decoded facts (with fake identifiers) go into
`../protocol/soundcore-d1206.md`.

## Step 1 — read-only probe from the Mac

Tool: `openbuds-probe`, in the macOS Swift package (`cd macos && swift run
openbuds-probe watch`). It opens the vendor
RFCOMM channel, sends **only** the state request `08 ee 00 00 00 01 01 0a 00
02`, and prints every packet the buds send for a fixed time, decoded as
TLV. It has no code path that sends anything else. Serial numbers and
Bluetooth addresses are masked in its output.

The probe asks macOS for Bluetooth access under its own name
(`openbuds-probe`), whatever terminal runs it: Terminal.app declares no
Bluetooth usage, so access charged to it is silently denied. On the first
`watch` choose **Allow**. Quit the OpenBuds menu bar app first: only one
program can hold the control channel. If the channel never finishes opening,
`watch --reset-link` reconnects the earbuds' link once before trying.

While it runs, the owner:

1. Long-presses a bud to cycle listening modes (noise cancelling →
   transparency → normal), waiting ~5 s between presses.
2. Takes one bud out of the ear, waits 5 s, puts it back.
3. Puts one bud in the case, waits 5 s, takes it out.

Answers: does the state packet parse as TLV on this unit and firmware; which
types change with the mode, the ear and the case; does the buds push
updates by itself (and with which command), or must the app poll.

Result (2026-12-02, firmware 03.61): the state parses as TLV; the buds push
`06 01` on every mode change, `01 03` battery levels, `01 bc` on ear
removal and `01 02` on case changes. Decoded in
`../protocol/soundcore-d1206.md`.

## Step 2 — field test of the sound modes command

The probe's `set` command sends one `06 81` sound modes packet, built from
the state the buds report, and reads the state back. Without
`--allow-write` it only prints the packet. Quit the menu bar app first.

1. Long-press until the buds are in noise cancelling, earbuds in both ears.
2. No change (sends the state the buds are already in):
   `swift run openbuds-probe set --allow-write`.
   Expected: `<- 06 81  0 bytes  acknowledged`, then
   `RESULT: the state matches the packet.`
3. One level change: `swift run openbuds-probe set --level 3 --allow-write`.
   Expected: the acknowledgement, entry 37 reads `03`, RESULT matches.
4. Restore: `swift run openbuds-probe set --level 5 --allow-write`.

If the buds do not acknowledge, disconnect, or the state does not change,
stop and use step 3.

Result (2026-12-02 12:09–12:11): every write was acknowledged with an
empty `06 81`; the level writes were followed by a `06 01` push with the new
level and entry 37 read back 3, then 5. Level writes are now on by default.

### Step 2b — mode switching

Same setup, starting in noise cancelling, one command at a time with a few
seconds between them:

1. `swift run openbuds-probe set --mode transparency --allow-write`
2. `swift run openbuds-probe set --mode normal --allow-write`
3. `swift run openbuds-probe set --mode nc --allow-write`

Expected each time: the empty `06 81` acknowledgement, a `06 01` push with
the new mode, entry 36 byte 0 = `01`, `02`, `00`, and `RESULT: the state
matches the packet.` You should hear the mode change (the earbuds may also
play their mode prompt).

Result (2026-12-02 16:23): all three writes were acknowledged, each followed
by a `06 01` push with the new mode, entry 36 byte 0 read back `01`, `02`,
`00`, and every step printed `RESULT: the state matches the packet.` Mode
writes are now on by default.

## Step 3 — capture of the vendor app on the Pixel (for write commands)

1. Settings → System → Developer options → "Enable Bluetooth HCI snoop log"
   → **Enabled**. Turn Bluetooth off and on.
2. Open the soundcore app and do, with ~5 s pauses: noise cancelling,
   transparency, normal; ANC level 1, 3, 5; wind noise on, off; Wearing
   Detection off, on; one equalizer preset.
3. Connect the phone over USB and run `adb bugreport bugreport.zip`.
4. Turn the snoop log off again.

The `btsnoop_hci.log` inside the zip is parsed locally into the RFCOMM
payloads; only the command bytes for each action are recorded in the
protocol notes.

### Step 2c — wearing detection ("Pause when removed")

The write is `01 81` with one byte, from OpenSCQ30, where the same command
sets wearing detection on older models and auto play/pause on newer ones.

Result (2026-12-02, firmware 03.61): passed for the write.
`set --wearing off --allow-write` got an empty `01 81` acknowledgement and
taking a bud out no longer paused playback; `set --wearing on --allow-write`
was acknowledged too, and removing a bud paused playback and putting it
back resumed it. State entry 58 stayed `02` throughout, so it is not the
setting, and the probe's RESULT now reports the acknowledgement and how to
check by ear instead of comparing entry 58.

`wearingWritesEnabledByDefault` (Swift) and
`WEARING_WRITES_ENABLED_BY_DEFAULT` (Kotlin) are `true`. The readback is
step 2d.

### Step 2d — finding the wearing detection readback

Looks for where the earbuds report the setting: a change in the `01 01`
state body, or an answer to a separate read request. `query` sends only
read requests (`41 08` with `08`, `00`, `03`, `1d`; `41 07` with `03`,
`00`; `05 01`; `01 7f`; `01 10`), never a write. Quit the menu bar app
first; earbuds in both ears, music playing. Run from `macos/`, one command
at a time, and keep all the output in one file:

1. Start from a known "on":
   `swift run openbuds-probe set --wearing on --allow-write --dump 2>&1 | tee -a ~/Desktop/openbuds-readback.txt`
2. Dump with it on:
   `swift run openbuds-probe query 2>&1 | tee -a ~/Desktop/openbuds-readback.txt`
3. Turn it off and diff the state:
   `swift run openbuds-probe set --wearing off --allow-write --dump 2>&1 | tee -a ~/Desktop/openbuds-readback.txt`
   Take a bud out: playback should keep going.
4. Dump with it off:
   `swift run openbuds-probe query 2>&1 | tee -a ~/Desktop/openbuds-readback.txt`
5. Turn it back on and diff the state:
   `swift run openbuds-probe set --wearing on --allow-write --dump 2>&1 | tee -a ~/Desktop/openbuds-readback.txt`
6. Dump with it on again:
   `swift run openbuds-probe query 2>&1 | tee -a ~/Desktop/openbuds-readback.txt`

What to look for: a `byte diff` line in steps 3 and 5 other than battery
bytes, or an answer in step 4 that differs from steps 2 and 6 (for
`41 08 08`, expect `08 01` with it on and `08 00` off).

If nothing changes, the reconnect variant (audio drops for a few seconds
at each `--reset-link`):

7. `swift run openbuds-probe set --wearing off --allow-write 2>&1 | tee -a ~/Desktop/openbuds-readback.txt`
8. `swift run openbuds-probe watch --reset-link --dump --seconds 10 2>&1 | tee -a ~/Desktop/openbuds-readback.txt`
9. `swift run openbuds-probe query 2>&1 | tee -a ~/Desktop/openbuds-readback.txt`
10. `swift run openbuds-probe set --wearing on --allow-write 2>&1 | tee -a ~/Desktop/openbuds-readback.txt`
11. `swift run openbuds-probe watch --reset-link --dump --seconds 10 2>&1 | tee -a ~/Desktop/openbuds-readback.txt`
12. `swift run openbuds-probe query 2>&1 | tee -a ~/Desktop/openbuds-readback.txt`

Compare the state dumps of steps 8 and 11 and the answers of steps 9 and
12. The setting ends on, as it started. If the earbuds disconnect or
behave oddly, stop, turn the setting off and on in the vendor app, and
report the log. Before sharing the log, check it for anything personal;
the probe masks serial numbers and device names.

Result (2026-12-03, firmware 03.61): passed. Entry 27 (0x1b) byte 1, offset
133 of the state body, went `01` → `00` on the off write and `00` → `01` on
the on write; nothing else in the state changed. `41 08 08` answered
`08 01`, `08 00`, `08 01` in step, and the behaviour matched each time.
The apps now read the setting from entry 27 (with `41 08 08` as fallback)
and show it as a switch. The probe's `set --wearing` RESULT compares the
setting the state reports after the write.

Logs from probe builds before this result print the serial number in the
`--dump` state lines; mask entry 7 before sharing such a log. Later builds
mask it.

## Step 4 — vendor-app parity: read first, then reversible writes

Ordered by value to the owner (`soundcore-app-parity.md`). The probe prints
multipoint devices only as "device 1", "device 2", … with a name length and
says which one is this Mac; it never prints an address or a name. Each
`send` reads the state (or the device list), prints the packet, sends it
only with `--allow-write`, reads back and prints `RESULT`. Without
`--allow-write` it is a dry run.

Quit the menu bar app first; buds in both ears unless said otherwise; the
Pixel connected to the buds as well; run from `macos/`, one command at a
time, and keep the output:
`… 2>&1 | tee -a ~/Desktop/openbuds-parity.txt`. Stop at the first step
whose RESULT is not the expected one, and restore that setting in the
vendor app.

### 4a — read-only (no risk)

1. `swift run openbuds-probe devices`
   Expected: a `0b 01` device list with two devices connected (this Mac and
   the Pixel), "this Mac is device N", and `active source: device N` for
   the one playing (or `none`).
2. `swift run openbuds-probe query`
   Expected, besides the known answers: `0b 01` and `0b 02` as above,
   `41 08 01` → `01 00` (game mode off), `41 08 02` → `02 00` (LDAC off),
   `41 07 01` → `01 01` (low battery tone on), `41 07 02` → `02 00`,
   `41 07 06` → `06 00`.
3. Turn the Pixel's Bluetooth off, run `swift run openbuds-probe devices`,
   turn it back on, run it again. Expected: the Pixel's device flagged
   "not connected", then "connected".

### 4b — find earbuds (low risk, loud: take both buds out of the ears)

4. `swift run openbuds-probe send find left --allow-write` — the left bud beeps.
5. `swift run openbuds-probe send find stop --allow-write` — it stops.
6. `swift run openbuds-probe send find right --allow-write`, then
   `swift run openbuds-probe send find stop --allow-write`.

### 4c — multipoint disconnect and reconnect (medium: audio moves)

Nothing playing on the Pixel. N is the Pixel's number from step 1 (the
probe refuses this Mac's own number).

7. `swift run openbuds-probe send device disconnect N --allow-write`
   Expected: `RESULT: device N is now not connected`; the Pixel shows the
   buds disconnected; the probe's link stays up.
8. `swift run openbuds-probe send device connect N --allow-write`
   Expected: `RESULT: device N is now connected`. If not, tap the buds in the
   Pixel's Bluetooth settings.

### 4d — reversible settings (low risk), each a change then a restore

9. `swift run openbuds-probe send tone tap off --allow-write --dump` —
   entry 26 `0b → 0a`, RESULT shows the write; tapping a bud is silent.
10. `swift run openbuds-probe send tone tap on --allow-write` — entry 26 `0b`.
11. `swift run openbuds-probe send switch wearing off --allow-write --dump` —
    entry 27 byte 1 `01 → 00`; a bud taken out keeps playing.
12. `swift run openbuds-probe send switch wearing on --allow-write`.
13. `swift run openbuds-probe send touch left triple previous --allow-write` —
    no change (entry 17 stays `02 0f`), RESULT shows the write.
14. `swift run openbuds-probe send touch left triple next --allow-write` —
    entry 17 `03 0f`; a triple tap on the left skips forward.
15. `swift run openbuds-probe send touch left triple previous --allow-write` — restored.
16. `swift run openbuds-probe send auto-off 60 --allow-write` — entry 25 `01 03`.
17. `swift run openbuds-probe send auto-off 30 --allow-write` — entry 25 `01 02`.
18. `swift run openbuds-probe send sensitivity medium --allow-write` — entry 58 `01`.
19. `swift run openbuds-probe send sensitivity high --allow-write` — entry 58 `02`.
20. `swift run openbuds-probe send switch game on --allow-write --dump` —
    entry 27 byte 0 `08 → 0a`; the link may restart (the probe then exits
    with "control channel closed"; run step 21 anyway).
21. `swift run openbuds-probe send switch game off --allow-write`.

The values in 13–19 restore the state read on 2026-12-02 (triple left =
previous, auto power off 30 min, sensitivity high); if step 1 or a `--dump`
shows different values, restore those instead.

Not in this step and refused by the probe: multipoint off (`0b 84`) and LDAC
(`01 ff`, `41 88 02`) restart the link and drop the second device; forget
(`0b 83`) needs re-pairing; the equalizer write (`03 8a`) waits for the
filter tables.

Result (2026-12-03, firmware 03.61): passed; every setting restored.

- 4a: three remembered devices, two connected (this Mac and the Pixel), and
  the active source reported. The query answers were the expected ones:
  `41 08 01` → `01 00`, `41 08 02` → `02 00`, `41 07 01` → `01 01`,
  `41 07 02` → `02 00`, `41 07 06` → `06 00`.
- 4b: `find left` and `find right` each made that bud beep and were
  acknowledged, but a bud plays **one beep cycle and stops by itself**. The
  apps therefore repeat `10 89` every 2.5 s while "Playing sound" is shown,
  until the user stops it, a bud goes in an ear (`01 bc` push) or 60 s pass,
  and then send the stop, as AirPods' "Play Sound" does; a confirmation
  comes first because the sound is loud.
- 4c: disconnecting the Pixel worked with **no acknowledgement**; the list
  then showed it not connected, and the reconnect worked. **The `0b 01` list
  order changes after a disconnect**: this Mac moved from first to second
  and the Pixel from second to first. Devices must be identified by their
  address (kept in memory, never shown or logged), never by position. The
  probe's "device N" labels now follow the address within a run (numbered in
  the order an address first appears), so a number stays the same device
  even when the list reorders.
- 4d: tap tone off/on, wearing switch off/on, left triple tap next/previous,
  auto power off 60/30, touch sensitivity medium/high and game mode on/off
  each printed `RESULT: the state shows the write`, and each was restored
  (game mode reads `01 00` again; both devices connected afterwards).
- Not run: step 3 (Pixel Bluetooth off and on), which the 4c disconnect and
  reconnect cover.

The apps now offer these controls on the Liberty Buds 2: the device list with connect and disconnect, the sounds, game
mode, auto power off, touch controls and find earbuds.

## Step 5 — equalizer preset, and the new app controls

The equalizer write (`03 8a`) is rebuilt from the vendor app's code and
preset table (via PairFree) and has not been tried on our earbuds, so the
apps keep it behind the field-test switch until this step passes. Touch
sensitivity and the in-ear sound were proven in step 4 and are on in the
apps. Buds in the ears, music playing, menu bar app quit for 1–3; from
`macos/`, keeping the output as in step 4.

1. `swift run openbuds-probe send eq bass` — dry run: prints entry 11 (the
   preset now, `00 00` = Soundcore Signature), entry 51 and the packet.
2. `swift run openbuds-probe send eq bass --allow-write --dump` — expected:
   acknowledged, entry 11 `02 00`, `RESULT: the state shows the write`, and
   clearly more bass.
3. `swift run openbuds-probe send eq signature --allow-write` — expected:
   entry 11 `00 00` again, the sound as before. If the vendor app showed
   another preset before step 1, pick that one again in the vendor app.
4. In OpenBuds for macOS, Settings › Controls: set Touch Sensitivity to
   Medium, then High again; Settings › Earbuds: turn In-Ear Sound off, put a
   bud in (no sound), and on again. Each control should follow.
5. On the Pixel, OpenBuds 0.5.0: the same two controls on the home screen.

Result (2026-12-03, items 1–3): `send eq bass` and `send eq signature`
each printed `RESULT: the state shows the write`. Entry 11 read `02 00` and
`00 00`, and entry 52 changed with them: it holds the filters the earbuds
applied (a count, then 13 bytes a filter, as in the write), exactly the
preset's. Before the first write it held two flat filters at 1 kHz. The apps
now offer the presets. Items 4–5 not reported yet.


## Step 6 — switch the audio to the other device, and disconnect this Mac

The earbuds have no command that picks the active source, so the apps need
a sequence of disconnect and connect writes that moves the audio. This step
finds which one works. Setup: multipoint on, the Mac and the Pixel both
connected, the menu bar app quit, from `macos/`. Before each method, play
audio on the Mac and leave a paused player open on the Pixel. Keep the
output; addresses are masked.

1. `swift run openbuds-probe switch bounce-other` — dry run: prints the
   device list, the active source and the plan.
2. `swift run openbuds-probe switch reconnect --allow-write` — a connect
   request to the Pixel while it is still connected.
3. `swift run openbuds-probe switch bounce-other --allow-write` — the Pixel
   is disconnected and connected again 3 s later.
4. `swift run openbuds-probe switch bounce-self --allow-write` — the earbuds
   disconnect the Mac, which reconnects 3 s later.
5. `swift run openbuds-probe switch drop-self --allow-write` — the
   Disconnect for this Mac through the earbuds: the Mac stays off for 10 s
   and then reconnects.
6. `swift run openbuds-probe switch close-link --allow-write` — the same
   from the Mac's side, without writing to the earbuds.

For each, note the RESULT line, where the audio played afterwards, whether
the Pixel resumed on its own or needed a tap, and, for 5 and 6, whether the
Pixel took the audio while the Mac was off.

Result: not run yet.

## Step 7 — custom equalizer curve

The custom curve is the same `03 8a` write with position `fe fe` and eight
peaking filters at 100, 200, 400, 800, 1600, 3200, 6400 and 12800 Hz, Q 0.7
(PairFree, from the vendor app). The gain range the earbuds accept is not
known; OpenBuds sends -6 to 6 dB in 0.5 dB steps. The apps keep it behind
the field-test switch until this step passes. Buds in, music playing, menu
bar app quit, from `macos/`.

1. `swift run openbuds-probe send eq custom 3,2,0,0,0,0,1.5,2` — dry run:
   prints entries 11, 51 and 52 and the packet.
2. `swift run openbuds-probe send eq custom 3,2,0,0,0,0,1.5,2 --allow-write --dump`
   — expected: acknowledged, entry 11 `fe fe`, entry 52 eight filters with
   these gains, `RESULT: the state shows the write`, a little more bass and
   treble.
3. `swift run openbuds-probe send eq custom -6,-6,0,0,0,0,6,6 --allow-write`
   — the range ends: clearly thinner, brighter sound. Note whether it
   distorts.
4. Open the vendor app (Mac app quit, the vendor app on the phone): does it
   show the custom curve the probe wrote? Then quit it again.
5. `swift run openbuds-probe send eq signature --allow-write` — back to the
   default.

Result: not run yet.

## Step 8 — one session for the untested settings

One command tries, in about ten minutes, every setting OpenBuds has not
written to the Liberty Buds 2 yet: wind noise reduction and adaptive noise
cancelling (`06 81` bytes 4 and 3), the volume limit (`20 82`), the custom
equalizer curve of step 7 (`03 8a`) and the modes the long press steps
through (`06 82`). It starts from what the earbuds report, skips a trial whose
present value it does not know, reads back every write, and puts every
setting back before the next trial; Ctrl-C puts the current one back too.

Quit the menu bar app and close OpenBuds and the vendor app on the phone.
Buds in, noise cancelling on, music playing at a low volume, from `macos/`:

1. `swift run openbuds-probe session` — dry run: prints the packets of the
   last three trials. The first two start from a packet the earbuds push only
   after a change, so the dry run skips them.
2. `swift run openbuds-probe session --allow-write` — answers a question per
   trial. Expected: `Read back: yes` and `Put back: yes` on each line.
3. Copy the report between the two marked lines. It holds no address, name
   or serial number.

One trial can be repeated alone: `swift run openbuds-probe session wind
--allow-write`.

Result: not run yet.
