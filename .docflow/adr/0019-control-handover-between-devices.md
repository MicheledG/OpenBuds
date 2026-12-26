---
adr: 0019
title: Control hand-over between devices — hold the control channel only while used here
status: Superseded
date: 2026-12-04
owner: Michele Di Girolamo
supersedes: [0016]
superseded-by: [0025]
depends-on: [0003, 0004, 0018]
tags: [android, macos, bluetooth, reliability, multipoint]
---

# ADR 0019 — Control hand-over between devices

## Context

Field report, 2026-12-04, macOS 0.6.0 with Android 0.7.0: the Mac showed
"Connected for audio only — Timed out while opening the control channel"
while the Pixel app was open. The Mac log showed every control channel open
from the Mac refused by the earbuds within about a second (RFCOMM connect
result 0x391) while audio kept playing. When the owner pressed Disconnect
in the Android app, the Mac got the controls a moment later. **The earbuds
serve one control channel at a time.** Whoever holds it locks every other
device out, and nothing tells the holder that someone else wants it.

Android 0.7.0 opened the channel when its app opened and kept it for as
long as the earbuds were connected; macOS kept it for as long as the Mac
was connected. With two devices in multipoint, the first to open won for
good, the other showed a timeout as if broken, and the automatic reopens of
adr/0016-bounded-control-channel-recovery.md made the losing app flicker.

## Capability statement

Each app holds the control channel only while something on that device
uses it, then lets it go so another device can take it:

- **Takes it** on a trigger, once per trigger, never in a loop: the app's
  window or panel opens, the user acts (a control, the tile, a widget or
  notification button, "Take control here", Refresh), or the earbuds' audio
  link comes up here.
- **Keeps it** while the app's window or panel is open, during a call or
  recording (with Transparency during calls on), while audio plays here
  (with Resume playback on, which needs the buds' case signals) and for a
  minute after it stops, and for 15 seconds after the last of the other
  reasons ends.
- **Lets it go** when none of these hold. The last state read stays on
  screen as Connected: the controls are free.
- **Refused** while the audio link is up: the app settles in audio only,
  shown as a good state — "Connected · controls on Pixel 11 Pro" (the other
  device's name from the last device list read here when exactly one other
  device is connected, else "another device") — with neutral styling and a
  calm "Take control here". No automatic retry.
- **Lost** while held (the channel closes or stops answering, see
  adr/0018-controls-lost-shows-audio-only.md): same audio-only state, no
  reopen.
- The Bluetooth link reset stays a user action only, and only for a stuck
  link: "Take control here" was refused again and nothing says another
  device holds the controls (no other connected device in the last list
  read). It sits under a folded "Troubleshooting" with one sentence:
  "Resets the Bluetooth connection when the controls are stuck. Audio stops
  for a few seconds." macOS: "Reconnect earbuds"; Android, where it only
  opens the Bluetooth settings: "Open Bluetooth settings".

The rules live in one pure type per platform (`ControlSession`), with the
same unit tests, including two simulated devices sharing one channel. The
state matrix, with the text, icon and allowed retries per cell, is in
`docs/design/control-handover.md`.

## User stories / scenarios

- As the owner, with the earbuds on my Mac and my phone, I want to change
  the mode from whichever device I am using, without quitting the app on
  the other one.
- As the owner, I want "controls are on my phone" to read as a normal
  state, not as an error.
- As the owner, I do not want an app that lost the controls to keep
  retrying and flickering.

## Acceptance criteria

1. Opening the macOS panel or Settings window, or the Android app screen or
   connect sheet, takes the channel once when it is not here; closing the
   last of them lets it go 15 s later unless another reason holds.
2. A user action on any surface (macOS panel, Android app, tile, widget,
   notification) takes the channel when needed and then runs the action
   on freshly read state; it keeps the channel for 15 s after.
3. The earbuds' audio link coming up takes the channel once, reads the
   state, and lets it go 15 s later unless another reason holds.
4. A call or recording (Transparency during calls on) and audio playing
   here (Resume playback on) keep the channel; playback for 60 s after it
   stops. These do not take the channel on their own, except a call's mode
   change, which is one attempt.
5. A refused open with the audio link up shows audio only: macOS title
   "Connected · controls on <name>" or "… on another device", Android the
   same title on the app screen and "Controls on <name> · <battery>%" on
   the tile and notification. Neutral colours, no error styling, a
   "Take control here" button. No retry is scheduled.
6. "Take control here" refused again explains how control moves ("<name>
   still has them. They move here once OpenBuds is closed there and its
   audio has stopped for a minute."). Reconnect earbuds is not offered
   while another device is known to hold the controls (criterion 15).
7. No flicker: while an attempt runs from audio only, the screen stays on
   audio only ("Taking control…" for the user's attempt), and Connecting
   shows only when there is nothing else to show.
8. Icons: audio only uses the same earbuds shape as full control. macOS:
   the `earbuds` symbol, dimmed (the system's secondary rendering, right in
   light and dark menu bars); Android tile and notification: an outline of
   the both-earbuds icon. Other states unchanged.
9. The macOS app treats a failed or unfinished channel open with the
   audio link up as a refusal; other failures keep their error text.
10. Both apps implement the rules in `ControlSession` with the same unit
    tests, including control moving between two simulated devices.
11. The Devices list on both apps moves the controls without touching any
    audio link: "Move controls here" on this device's row when the controls
    are not here, "Controls here" when they are, and "Give controls to
    <device>" on the other connected device's row while they are here.
    Disconnect stays a separate button. Giving the controls away lets the
    channel go at once, even with the app open, and nothing but a user
    action here takes it back (not the app opening, not the earbuds
    connecting). The list says the limit plainly: the other device takes the
    controls the next time OpenBuds is opened or used there; until then
    nobody holds them. The main screen and panel say where the controls
    went and offer "Move controls here".
12. Every screen follows the audio link as it changes, whoever caused it:
    Android listens to the A2DP and hands-free connection broadcasts (no
    polling), so a Connect whose first attempt failed while the link was
    still coming up ends as Connected without a second tap; a link that goes
    down shows Not connected at once. macOS clears an error when the link
    comes up.
13. Only actions that do something in the current state are offered, with
    the same names on both apps: Connect (not connected), Try again (after
    an error), Take control here (controls elsewhere), Move controls here
    (controls given away), and the link reset only as criterion 15 says.
    Tested by `StatusActionsTest` (Android) and `PanelActionsTests`
    (macOS).
14. One source of truth per app: where the controls are (`ControlSession`)
    and the state read back from the earbuds drive every view (header,
    hero or status row, battery, modes, settings, Devices rows, tile,
    notification, macOS menu bar icon, panel and Settings window); no view
    keeps its own copy. "Given away" and "held here" never show together,
    even when an open still under way lands after the user gave the
    controls away (it lets go at once). When the controls are not here,
    every control is disabled and the values are labelled as the last ones
    read; the header says where the controls are ("Connected · controls on
    <device>", "Connected · controls given to <device>").
15. The link reset is offered only for a stuck link, folded under
    "Troubleshooting" (see the capability statement); never in a normal
    state, audio only with another device holding the controls included.

## Out of scope

- Telling the holder that another device wants the controls: the earbuds
  give no signal for it. Without the channel the earbuds send no pushes
  either, so an app in audio only cannot see the channel come free; it
  tries again on the next trigger.
- Moving the channel by multipoint commands; those need the channel.
- A cross-device nudge for "Give controls": the apps share no channel
  (no account, no server, no local network pairing), and the earbuds send
  nothing to a device without the control channel. The other device
  takes the controls on its next trigger.
- Background polling of any kind (adr/0010 and adr/0018 rules stand).

## Open questions

- Does 0x391 always mean "held by another device"? Every refusal seen came
  while the other device's app held the channel.

## References

- adr/0016-bounded-control-channel-recovery.md (superseded: no automatic
  reopens; the user-only link reset is kept here).
- adr/0018-controls-lost-shows-audio-only.md (liveness and read-back rules
  kept; its audio-only wording is replaced by criterion 5).
- `docs/design/control-handover.md` — the state matrix.

## Revision History

| Date | Revision | Author | Change |
|------|----------|--------|--------|
| 2026-12-04 | r1 | claude (worker) | Initial draft, after the one-channel field test. |
| 2026-12-04 | r2 | claude (worker) | 0.7.0/0.8.0 feedback: move controls without disconnecting (11), screens follow the audio link (12), only actions that act (13). |
| 2026-12-04 | r3 | claude (worker) | 0.8.0/0.9.0 feedback: one source of truth, controls disabled when not here (14); link reset only for a stuck link, under Troubleshooting (15); criteria 6 and 13 narrowed. |
| 2026-12-08 | r4 | claude (worker) | Accepted by the owner. |
| 2026-12-26 | r5 | Claude (agent) | Superseded by adr/0025-controls-follow-the-device-in-use.md, accepted by the owner. |

## Approvals

| Role | Name | Date | Signature |
|------|------|------|-----------|
| Owner | Michele Di Girolamo | 2026-12-08 | Accepted (relayed by the coordinator) |
