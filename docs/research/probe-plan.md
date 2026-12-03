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
