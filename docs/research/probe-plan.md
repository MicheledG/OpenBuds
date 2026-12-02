# Probe plan — proving the protocol on a real Liberty Buds 2

Nothing is written to the earbuds until these two steps have shown the exact
bytes. Raw captures stay on the owner's machine and are never committed;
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

## Step 2 — capture of the vendor app on the Pixel (for write commands)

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
