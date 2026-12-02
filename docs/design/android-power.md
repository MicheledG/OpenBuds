# Android power design

Requirement: the app's battery impact must be negligible. Target: under 1 %
of battery per day with the earbuds connected and the phone idle.

## Principle: events only

The app never wakes itself. Every piece of work starts from an event the
system already delivers:

| Event | Source | Work |
|---|---|---|
| Earbuds connect / disconnect | Companion Device Manager presence (`CompanionDeviceService`), or the `ACL_CONNECTED` broadcast without an association | Open or close the control channel |
| Earbuds push a packet | Blocking read on the RFCOMM socket (no CPU while idle) | Apply it; read the full state once if the packet cannot be applied alone |
| Someone looks | Screen on (receiver registered only while connected), app resumed, tile shown | Read the full state, at most once every 30 s |
| Call or recording starts / ends | `AudioManager` mode listener and recording callback | Debounced mode switch, media pause and resume |
| User acts | Tile, widget, notification action, app | Send one command |

What the app does not use: `AlarmManager`, wake locks, WorkManager or
JobScheduler jobs, widget `updatePeriodMillis` (both widgets declare `0`),
location, the microphone, or a foreground service while the earbuds are
disconnected.

## Why there is no poll

The earbuds push listening-mode and battery changes, but not every change:
the case charging flag, for one, only shows up in a full state read. The
first redesign therefore asked for the full state every 60 s. That is 1440
Bluetooth round trips, each waking the CPU, every day, for a value nobody
is looking at.
Now the state is read when someone could see it: the screen turns on, the
app comes to the front or the tile is shown. Widgets and the notification
are redrawn from those reads and from pushes.

## Process lifetime

- **With background presence (default after setup):** the system binds
  `PresenceService` while the earbuds are connected and unbinds it when they
  disconnect. No foreground service and no notification. When the earbuds
  disconnect, the channel closes and the process can be reclaimed.
- **Without it:** a `connectedDevice` foreground service runs only while the
  earbuds are connected and stops itself on disconnect. Its notification sits
  on a minimised channel.

## The channel stays open while the screen is off

The RFCOMM channel shares the Bluetooth link that already carries audio, so
an idle channel adds no radio traffic and no wakeups. Closing it on screen
off and reopening on screen on would add a service lookup and a connection
handshake on every unlock. It would also drop the pushes the call behaviour
needs (the mode the user picks on the earbuds during a call). So the channel
stays open while the earbuds are connected and closes when they disconnect.

## Notification

The status notification exists only while it has something to show. By
default that means while the case charges. It is updated from state changes,
never on a timer, and it is not reposted after the user dismisses it.

## Measurement

Emulator, Android 17 (API 37), debug build, 2 December 2026. Two
instances ran side by side, one with the screen on and one with the screen
off. In each, the app was opened once, set to a connected sample state and
sent to the background; the battery was unplugged with `dumpsys battery
unplug` and the stats were reset.

The host machine was overloaded during the run, and the emulators were
suspended for most of the planned hour: batterystats recorded about
8 minutes on battery for each instance. The numbers below cover those
8 minutes. They are a sanity check of the app at rest, not the 1-hour
figure.

| | Screen on | Screen off |
|---|---|---|
| Time on battery recorded | 8 min 27 s | 8 min 20 s (99 % screen off) |
| App process state | cached 8 min 25 s (top 2 s at start) | cached 8 min 20 s |
| App CPU time | 95 ms (36 user + 59 kernel) | 16 ms (11 user + 5 kernel) |
| Wake locks | none | none |
| Alarm wakeups | none | none |
| Jobs / WorkManager | none | none |
| Foreground service time | 0 | 0 |
| Estimated power (app) | below the report's resolution | below the report's resolution |

The emulator cannot connect real earbuds, so the run does not include the
open control channel. The open channel is a blocking socket read: it uses
no CPU until the earbuds push a packet. The figure that settles the target
(under 1 % per day) is a day with real earbuds on a Pixel. The procedure
is below.

## How to measure on a phone with the earbuds

1. Connect the earbuds, open OpenBuds once, then lock the phone.
2. `adb shell dumpsys batterystats --reset`, then unplug USB, or use
   `adb shell dumpsys battery unplug` over Wi-Fi debugging.
3. After an hour (or a day):
   `adb shell dumpsys batterystats io.github.micheledg.openbuds`.
   Read the app's `Wake lock`, `Wakeup alarm`, `Job`, `Foreground service`
   and `Cpu` lines and the estimated power use (`Estimated power use`, `Uid`
   line for the app).
4. Optional: `adb bugreport bugreport.zip` and load it in Battery Historian
   (<https://github.com/google/battery-historian>).
5. `adb shell dumpsys battery reset` afterwards.
