# Control hand-over: state matrix

The earbuds serve **one control channel at a time**. While one device holds
it, an open from any other device is refused; the audio keeps playing on
every connected device, and the holder is never told. So each app holds the
channel only while it is used on that device, and while someone wants it
there and another device has it, asks again quietly until that device lets
go. The rules are in `ControlSession` (macOS
`macos/Sources/OpenBudsKit/ControlSession.swift`, Android
`model/ControlSession.kt`), tested by `ControlSessionTests` and
`ControlSessionTest`. Decision (proposed):
`.docflow/adr/0025-controls-follow-the-device-in-use.md`.

## Inputs

| Input | macOS | Android | Held after it opens | Asked for, with no screen open, up to |
|---|---|---|---|---|
| Screen open | menu panel; Settings window while the app is in front | app, quick view, connect sheet, open shade | while open, then 5 s | while open |
| User action | a control, Take control here, Move controls here, Refresh, Connect | the same in the app, the tile, a widget, a notification button (Disconnect there gives the controls away) | 5 s | 12 s |
| Audio link up | the earbuds connect to the Mac | A2DP or hands-free profile up | 5 s | 25 s |
| Call starts or ends (Transparency during calls on) | the microphone opens or closes, before the debounce | call mode or a recording | 12 s | 20 s |
| Battery moved | — | Android's overall Bluetooth level changes while the channel is not here | 5 s | 25 s |
| Playback goes on for 5 s (Resume playback on), state not read since it started | audio to the earbuds | media | 5 s | 25 s |
| Playback stops (Resume playback on) | after 5 s or more of audio to the earbuds | after 5 s or more of media | 10 s | 4 s |
| A bud left the ear | the pause armed the resume rule | the same | 45 s | — |

Playback and a call in progress do not keep the channel. On Android the call
and playback inputs act only while the app can host the channel: background
presence, an open screen or the running service.

**Asking again.** Only after a refusal or a lost channel, and only while a
screen is open or inside the window above: after 1, 2, 3, then every 4
seconds; every 8 after more than 16 failures in a row. An answer from the
earbuds, a user action or a newly opened screen starts the count again. A
user action that cannot run within 12 s is dropped.

**Letting go** also happens on "Give controls", when the audio link goes
down, when the Mac sleeps (a window still shown asks again on wake) and when
Android's hosting service goes away with no screen open.

## Matrix

Case closed and out of range look the same: the audio link is down. "Here"
is the device the row describes; the other device runs OpenBuds too.

| # | Audio link here | Channel | App here | What the app shows | Icon (macOS menu bar / Android tile and notification) | Takes or asks for the channel |
|---|---|---|---|---|---|---|
| 1 | down (case closed, away) | — | any | Not connected | case symbol, dimmed / disconnected icon | only on Connect (user) |
| 2 | up | held here | screen open | Connected: battery, mode, controls | earbuds or left/right/case per buds / mode icon | — (already held) |
| 3 | up | held here | no screen, inside a hold | Connected, live values | same as 2 | — |
| 4 | up | free (let go by this app) | no screen | Connected, last values read | same as 2, last state | on any input above |
| 5 | up | held elsewhere | screen open | **Connected · controls on <name>** (or "on another device"), "The controls move here as soon as that device stops using them.", Take control here | macOS `earbuds` dimmed / outline earbuds; tile and notification "Controls on …" | again by itself while the screen is open |
| 6 | up | held elsewhere | no screen | as 5 if the user asked or no state was read yet; otherwise (a pause, a call, the link coming up again) the last values stay, as 4 | as 5 or 4 | inside the window of the last input, then not until the next one |
| 7 | up | being asked for by the user | open | as 5 with "Taking control…" | as 5 | one attempt running |
| 8 | up | being retried quietly | any | as 5, nothing changes | as 5 | one attempt running |
| 9 | up | being taken, from 1 or no state yet | open | Connecting… | disconnected icon | — |
| 10 | up | as 5, user asked, 8 or more failures, no other connected device in the last list | open | as 5 plus a folded "Troubleshooting": Reconnect earbuds (macOS) / Open Bluetooth settings (Android) | as 5 | as 5 |
| 11 | up | held here, then the earbuds stop answering or close it | any | as 5 | as 5 | only while a screen is open |
| 12 | up | the open cannot work (no permission, no control service) | open | Could not connect, the error; Try again. An automatic attempt on a link that dropped shows no error | disconnected | on Try again |
| 13 | up | given away by the user here | any | "Connected · controls given to <device>", last values, controls disabled, Move controls here | as 2, last state; Android "Controls given to <device>" | only on a use here: an action, opening the macOS panel, a new visit to the Android app. Not the shade, the audio link, a pause or a call |
| 14 | up | free, being taken because a screen opened | open | Connected, last values, controls disabled until the channel is here (about a second) | as 2, last state | one attempt running |

<name> is the one other connected device in the last list read, else the one
other remembered device. Android in audio only shows the one overall battery
level Android reports over standard Bluetooth; macOS shows none.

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

| Mac | Pixel | Who ends up holding | What happens |
|---|---|---|---|
| panel closed | app open | Pixel | Mac: row 4 or 6. |
| panel opened | app open | Pixel | Mac: row 5, asking again. The holder is not disturbed. |
| panel open | app closed | Mac | The Pixel lets go after 5 s; the Mac gets it on its next retry. |
| music playing | app opened | Pixel | Playback does not hold the channel. |
| Settings window open behind other apps | app opened | Pixel | The window counts only while the app is in front. |
| panel closed a moment ago | tile tapped | Pixel | Refused until the Mac's 5 s are over, then the tap runs. |
| case opened, both connect | case opened, both connect | nobody | One reads the state, lets go, then the other reads it. |
| music paused, a bud taken out | idle | Mac for up to 45 s | Then free again. |
| call starts | app closed | Mac briefly | Switches to Transparency, lets go, takes it again at the end of the call. |
| Give controls to Pixel | app open | Pixel | Mac row 13. |
| Move controls here | app open | Pixel | Mac row 5 until the Pixel's screen closes. |

The tests `ControlSessionTests` / `ControlSessionTest` cover these
transitions with two simulated devices and one simulated channel, including
a randomised run.

## Why hold it briefly and ask again

The earbuds never tell the holder that someone else wants the channel, and
they refuse the other device without a queue. So the holder must let go
without being asked, as soon as its own use ends, and the device that wants
the channel must keep asking until then. The costs are one channel open
(about a second) on each new use, values that are the last ones read in
between, and a resume from the case that has to reopen the channel after a
pause (see `resume-from-case.md`).
