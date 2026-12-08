---
adr: 0014
title: Switch audio to the other device, and disconnect this device
status: Accepted
date: 2026-12-03
owner: Michele Di Girolamo
supersedes:
superseded-by:
depends-on: [0012]
tags: [macos, android, protocol, multipoint]
---

# ADR 0014 — Switch audio to the other device, and disconnect this device

## Context

With multipoint on, the Liberty Buds 2 keep two devices connected and play
from one of them (the active source, `0b 02`). The owner wants two things
the AirPods menu has: from the device that is playing, one tap that moves
the audio to the other connected device, and a Disconnect for the device in
use. ADR 0012 offers disconnect only for the other devices, so that the app
never cuts its own link.

No known command makes a device the active source. The vendor app's command
service (as read by PairFree), OpenSCQ30 and Gadgetbridge know only `0b 81`
disconnect, `0b 82` connect, `0b 83` forget, `0b 84` multipoint on/off and
`0b 85` pairing mode. A switch therefore has to be a sequence of those, plus
what the host can do itself (pause, close its own link). Which sequence
moves the audio on the D1206 is unknown until the field test in probe plan
step 6.

## Capability statement

On a verified model with two connected devices, the app on the device that
plays offers "Switch audio to <other device>", which pauses here and runs
the sequence step 6 proves, so the other device becomes the active source.
Both apps also offer Disconnect for this device, behind a confirmation when
another device would take over the audio.

## User stories / scenarios

- Music plays from the Mac; I take the phone and tap "Switch audio to Pixel"
  in the menu bar; the phone takes over.
- I leave my desk and disconnect the Mac from the earbuds from its menu, as
  with AirPods; the phone keeps them.

## Acceptance criteria

1. `openbuds-probe switch <method>` reads the device list and the active
   source, prints the plan with addresses masked, runs it only with
   `--allow-write`, reads both again and prints RESULT. Methods: reconnect,
   bounce-other, bounce-self, drop-self, close-link.
2. The sequences are defined once per platform (`AudioSwitch`), with tests,
   and every write in them passes the write policy on the Liberty Buds 2.
3. The switch is offered only when this host's entry is known, exactly one
   other device is connected, and this host is the active source.
4. The apps use the method step 6 proves; until then the switch stays behind
   the field-test switch.
5. Disconnect for this device: on macOS the Mac closes its own link; on
   Android the earbuds' `0b 81` with the phone's entry, which needs the
   entry matched by name. Without a match Android opens the Bluetooth
   settings instead.
6. The app then shows the disconnected state with Connect.

## Out of scope

- Making a device the active source without any link change, unless a
  command for it turns up.
- Starting playback on the other device: nothing on this host can press
  play there.

## Open questions

- Which method moves the audio (step 6), and whether the other device
  resumes on its own or needs a tap.

## References

- docs/protocol/soundcore-d1206.md (Multipoint)
- docs/research/probe-plan.md (step 6)
- adr/0012-earbud-settings-beyond-listening-mode.md
- PairFree `data/soundcore/commands.json`; Gadgetbridge
  `SoundcoreProtocolImplV1.java`; OpenSCQ30 `dual_connections.rs`

## Revision History

| Date | Revision | Author | Change |
|------|----------|--------|--------|
| 2026-12-03 | r1 | claude (worker) | Initial draft with the probe's switch field test. |
| 2026-12-08 | r2 | claude (worker) | Accepted by the owner. |

## Approvals

| Role | Name | Date | Signature |
|------|------|------|-----------|
| Owner | Michele Di Girolamo | 2026-12-08 | Accepted (relayed by the coordinator) |
