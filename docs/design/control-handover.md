# Control hand-over: state matrix

The earbuds serve **one control channel at a time**. While one device holds
it, an open from any other device is refused; the audio keeps playing on
every connected device. Both apps therefore hold the channel only while it
is used on that device and let it go afterwards. The rules are in
`ControlSession` (macOS `macos/Sources/OpenBudsKit/ControlSession.swift`,
Android `model/ControlSession.kt`), tested by `ControlSessionTests` and
`ControlSessionTest`. Decision: `.docflow/adr/0019-control-handover-between-devices.md`.

## Inputs

| Input | macOS | Android |
|---|---|---|
| Audio link | the earbuds' Bluetooth connection to the Mac | A2DP or hands-free profile up |
| UI open | menu panel or Settings window on screen | app screen or connect sheet started |
| User action | any control in the panel, Take control here, Refresh, Connect | the same in the app, the tile, a widget, a notification button |
| Call | the microphone in use (Transparency during calls on) | call mode or a recording (same setting) |
| Playing | audio playing to the earbuds (Resume playback on) | media playing (same setting) |

**Takes** the channel: UI opens, user action, audio link comes up. One
attempt per trigger. **Keeps** it: UI open, call, playing, then 15 s after
the last of these (60 s after playback stops). **Never** retries on a
timer.

## Matrix

Case closed and out of range look the same: the audio link is down. "Here"
is the device the row describes; the other device runs OpenBuds too.

| # | Audio link here | Channel | App here | What the app shows | Icon (macOS menu bar / Android tile and notification) | May try to take the channel |
|---|---|---|---|---|---|---|
| 1 | down (case closed, away) | — | any | Not connected | case symbol, dimmed / disconnected icon | only on Connect (user) |
| 2 | up | held here | open | Connected: battery, mode, controls | earbuds or left/right/case per buds / mode icon | — (already held) |
| 3 | up | held here | background, within 15 s, call, or playing | Connected, live values; notification shows battery | same as 2 | — |
| 4 | up | free (let go by this app) | background | Connected, last values read ("Updated hh:mm") | same as 2, last state | on a user action; on UI open |
| 5 | up | held elsewhere, known by refusal | any | **Connected · controls on Pixel 11 Pro** (or "on another device"), neutral; "Take control here" | macOS `earbuds` dimmed / outline earbuds; tile inactive, "Controls on … · 70%" | on UI open, on Take control here, on any control use; never on a timer |
| 6 | up | held elsewhere, after the user's Take control here | open | as 5, plus "<name> still has them. They move here once OpenBuds is closed there and its audio has stopped for a minute." No link reset: another device has them | as 5 | as 5 |
| 6b | up | refused again, and no other connected device in the last list read | open | as 6 with "another device"; a folded "Troubleshooting": "Resets the Bluetooth connection when the controls are stuck. Audio stops for a few seconds." and Reconnect earbuds (macOS) / Open Bluetooth settings (Android) | as 5 | as 5 |
| 7 | up | being taken, from 5 | open | as 5 (no switch to Connecting); "Taking control…" if the user asked | as 5 | — (one attempt running) |
| 8 | up | being taken, from 1 or no state yet | open | Connecting… | disconnected icon | — |
| 9 | up | held here, then the earbuds stop answering or close it | any | as 5 (controls lost) | as 5 | as 5 |
| 10 | up | open failed for another reason (no control service, permission) | open | Could not connect, the error; Try again | disconnected | on Try again |
| 11 | down | a user's Connect failed | open | Could not connect, "Open the case near …"; Try again only | disconnected | on Try again; the link coming up takes it at once |
| 12 | up | given away by the user here | any | Header "Connected · controls given to <device>"; last values, every control disabled; "It takes them when OpenBuds is opened or used there." and Move controls here | as 2, last state; Android tile and notification "Controls given to <device>" | only on Move controls here (or the tile); not on UI open, not on link up |
| 13 | up | let go here after use, or being taken back when the UI opens | open | Connected, last values labelled "last known", controls disabled until the channel is held here (about a second) | as 2, last state | — (the UI's open is running) |

Android in audio only shows the one overall battery level Android reports
over standard Bluetooth; macOS has no public API for it and shows none.

## One source of truth

Each app derives what every view shows from two things only: the
`ControlSession` (where the controls are) and the state read back from the
earbuds. Android: `ControlView.of(snapshot)` feeds the header, the hero card,
the battery and mode sections, the settings cards, the Devices rows, the
tile and the notification. macOS: `BudsController.panelModel` (with
`controlsHere` and `handedOffTo`) feeds the menu bar icon, the panel and the
Settings window. Controls work only while the controls are here; elsewhere
they are disabled and the values are the last ones read.

## Devices list

Each row of the Devices list (macOS Settings > Devices, Android home screen)
moves the controls without touching any audio link:

| Row | Controls here | Controls not here |
|---|---|---|
| This device | "Controls here" | "Move controls here" |
| The other connected device | "Give controls to <device>", and Disconnect | Disconnect |
| A remembered device | Connect | Connect |

The earbuds cannot hand the channel over and the two apps share no way to
reach each other, so "Give controls" can only let go: the other device takes
the controls the next time OpenBuds is opened or used there. The list says so
under the rows. Disconnect stays a separate action because it drops that
device's audio.

## Two devices

| Mac | Pixel | Who holds | What each shows |
|---|---|---|---|
| panel closed | app open | Pixel | Mac: row 4 or 5. Pixel: row 2. |
| panel opened | app open | Pixel | Mac tries once, refused: row 5. Pixel unchanged. |
| Take control here | app open | Pixel | Mac row 6. Pixel unchanged: the holder is never disturbed. |
| Take control here | app closed 15 s ago, no audio playing | Mac | Mac row 2. Pixel row 4 (it let go). |
| panel open | tile tapped | Mac | Pixel tries once, refused: row 5 on the tile. |
| panel closed 15 s ago | tile tapped | Pixel | Pixel cycles the mode on fresh state, lets go 15 s later. Mac row 4. |
| case opened, both connect | case opened, both connect | the first | the other: row 5; the holder lets go after 15 s if unused. |
| music playing on the Mac | app opened | Mac | Pixel row 5 until the Mac's audio has been stopped for a minute. |
| case closed | case closed | nobody | both row 1. |
| Give controls to Pixel (Settings open) | app closed | nobody | Mac row 12. Pixel row 4 until it is opened or its tile tapped, then row 2. |
| Move controls here | app open | Pixel | Mac row 6 (refused): close the app on the Pixel first. |

The tests `ControlSessionTests` / `ControlSessionTest` cover these
transitions with two simulated devices and one simulated channel.

## Why not keep the channel all the time

The earbuds never tell the holder that someone else wants the channel, and
they refuse the other device without a queue. A device that keeps it locks
every other device out until its link drops. Holding it only while used
costs one channel open (about a second) when the app is next used, and the
values between uses are the last ones read.
