# OpenBuds

AirPods- and Pixel Buds-style controls for **soundcore earbuds** on
**macOS** and **Android**, without the vendor app. Switch noise cancelling,
transparency and off, set the noise-cancelling level and see the battery of
each earbud and the case — from the menu bar on a Mac, and from Quick
Settings, widgets and a connect sheet on Android.

Free and open source (GPL-3.0-or-later). Not affiliated with Anker or
soundcore.

<p align="center">
  <img src="docs/readme/macos-panel.png" alt="The OpenBuds menu bar panel on macOS, light and dark" width="520">
  &nbsp;
  <img src="docs/readme/android-sheet.png" alt="The OpenBuds connect sheet on Android" width="220">
</p>

> **Tested on one model.** OpenBuds is developed and verified on the
> soundcore **Liberty Buds 2**. Other soundcore earbuds are recognised and
> shown read-only; see [Supported earbuds](#supported-earbuds).

## Install

**macOS 14 or later**, with [Homebrew](https://brew.sh):

```sh
brew tap micheledg/tap
brew trust micheledg/tap
brew install --cask openbuds
```

Or download `OpenBuds-macOS-X.Y.Z.zip` from the
[latest macOS release](https://github.com/MicheledG/OpenBuds/releases?q=macOS).
The app is not notarized, so macOS asks you to allow it once in
System Settings → Privacy & Security.

**Android 12 or later**: download `OpenBuds-X.Y.Z.apk` from the
[latest Android release](https://github.com/MicheledG/OpenBuds/releases?q=Android)
on the phone and open it.

Step-by-step instructions, updates and building from source:
[docs/install.md](docs/install.md).

## Features

### macOS

- **Menu bar icon** that shows where the earbuds are: in the case, left or
  right out, both out, or not connected.
- **Panel** in the style of the system's Bluetooth and Control Center
  menus (Liquid Glass on macOS 26): battery for left, right and case,
  listening mode, noise-cancelling level.
- **Earbud settings** (Liberty Buds 2): equalizer presets, touch controls
  and touch sensitivity, Pause when removed, in-ear sound, tap sound, low
  battery alert, game mode, auto power off, find earbuds.
- **Devices**: see which phones and computers the earbuds remember, which
  are connected and which one plays; connect or disconnect another device,
  or disconnect this Mac.
- **Calls and recordings**: switches to transparency while the microphone
  is in use and pauses media; restores the previous mode afterwards.
- **Resume from the case**: if taking a bud out paused playback, putting
  it in the case while you keep wearing the other one resumes it.
- **Keyboard shortcuts and automations**: `openbuds://` links for the
  Shortcuts app, Raycast or a script ([how](docs/install.md#keyboard-shortcuts-and-automations)).
- Open at login, light and dark, installs and updates with Homebrew.
- **English and Italian**, following the Mac's language.

| Panel | Menu bar icon | Settings |
|---|---|---|
| <img src="docs/readme/macos-panel-states.png" alt="Panel connected and disconnected" width="300"> | <img src="docs/readme/macos-menu-bar-icons.png" alt="Menu bar icon states" width="260"> | <img src="docs/readme/macos-settings.png" alt="Settings window, light and dark" width="300"> |

### Android

- A sheet (**Show when connected**) that slides up when the earbuds connect, like Fast
  Pair: batteries and listening mode at a glance.
- **Quick Settings tile**: tap to cycle noise cancelling → transparency →
  off; long press opens a quick view over the screen with batteries,
  modes, level and quick toggles.
- **Widgets**: a small one (mode and battery) and a medium one (all
  batteries and the modes).
- **App icon shortcuts**: long-press the icon to pick a listening mode.
- **Live Update** while the case charges or a bud runs low, on Android 16.
- **App** in Material 3 Expressive with the wallpaper's colours: batteries,
  listening mode and noise-cancelling level, plus the same earbud settings
  and device list as on the Mac (equalizer, touch controls, find earbuds,
  connect and disconnect devices).
- **Stay connected in the background** through the Companion Device Manager: connects
  when the earbuds do, with no permanent notification and no polling.
- **Calls and recordings**: transparency and media pause while the
  microphone is in use; resume from the case.
- **English and Italian**, also as Android's per-app language.
- **Few permissions**: Bluetooth and notifications, plus the internet for
  updates only (it reads the GitHub releases when you open the app). No
  access to other apps' notifications, accessibility, location or the
  microphone.
- **Updates in the app**: Update now downloads the new version, checks it
  and installs it; Android asks once to allow it. Installing by itself on
  Wi-Fi is optional and off by default.

| App | Settings | Connect sheet | Widgets | Quick Settings tile | Live Update |
|---|---|---|---|---|---|
| <img src="docs/readme/android-app.png" alt="App screen" width="160"> | <img src="docs/readme/android-settings.png" alt="Settings screen" width="160"> | <img src="docs/readme/android-sheet.png" alt="Connect sheet" width="160"> | <img src="docs/readme/android-widgets.png" alt="Small and medium widgets" width="160"> | <img src="docs/readme/android-tile.png" alt="Quick Settings tile" width="160"> | <img src="docs/readme/android-live-update.png" alt="Live Update while the case charges" width="160"> |

## Supported earbuds

| Status | Meaning |
|---|---|
| **Verified** | Tested on real hardware. All controls work. |
| **Unverified** | Recognised from public reverse engineering. Battery is shown, and the listening mode once it changes while OpenBuds is open; controls stay off unless you turn on **Enable untested controls for this model** in Settings, **at your own risk**. Only the listening mode and noise-cancelling level are ever sent; the other earbud settings are Liberty Buds 2 only. |
| Other soundcore earbuds | Read-only attempt; nothing is ever sent. |

OpenBuds **never updates or flashes firmware**, on any model.

<details open>
<summary>Model list</summary>

| Device | Model | Status | Listening modes |
|---|---|---|---|
| soundcore Liberty Buds 2 | D1206 | **Verified** | Noise cancelling (levels 1–5), transparency, normal; plus the earbud settings and devices above |
| soundcore Liberty 4 NC | A3947 | Unverified | Noise cancelling (1–5), transparency, normal |
| soundcore Liberty 4 | A3953 | Unverified | Noise cancelling, transparency, normal |
| soundcore Liberty 4 Pro | A3954 | Unverified | Shown, not changeable |
| soundcore Liberty 5 | A3957 | Unverified | Noise cancelling (1–5), transparency, normal |
| soundcore Liberty 3 Pro | A3952 | Unverified | Noise cancelling (1–3), transparency, normal |
| soundcore Liberty Air 2 Pro | A3951 | Unverified | Noise cancelling, transparency, normal |
| soundcore Liberty 2 Pro+ | A3930 | Unverified | Transparency, normal |
| soundcore Liberty 2 Pro | A3909 | Unverified | Battery only |
| soundcore Space A40 | A3936 | Unverified | Noise cancelling (1–3), transparency, normal |
| soundcore Sport X20 | A3968 | Unverified | Noise cancelling (1–3), transparency, normal |
| soundcore P40i | A3955 | Unverified | Noise cancelling (1–5), transparency, normal |
| soundcore P30i / R50i NC | A3959 | Unverified | Noise cancelling (1–5), transparency, normal |
| soundcore P31i / R60i NC | D1202 | Unverified | Noise cancelling (1–5), transparency, normal |
| soundcore Life Dot 2 NC | A3931 | Unverified | Noise cancelling, transparency, normal |
| soundcore Life Dot 2S | A3926 | Unverified | Noise cancelling, transparency, normal |
| soundcore Life A2 NC | A3935 | Unverified | Noise cancelling, transparency, normal |
| soundcore Life Note 3 | A3933 | Unverified | Noise cancelling, transparency, normal |
| soundcore Life P3 | A3939 | Unverified | Noise cancelling, transparency, normal |
| soundcore Life Note 3S | A3945 | Unverified | Battery only |
| soundcore Life P2 Mini | A3944 | Unverified | Battery only |
| soundcore P20i / P25i / R50i | A3949 | Unverified | Battery only |
| soundcore A20i | A3948 | Unverified | Battery only |
| soundcore AeroClip | A3388 | Unverified | Battery only |
| soundcore C50i | D1101 | Unverified | Battery only |

</details>

What differs between models, and where each fact comes from:
[docs/protocol/soundcore-models.md](docs/protocol/soundcore-models.md).

## How it was built

The earbuds are controlled over a Bluetooth serial (RFCOMM) channel with
the same small binary protocol the vendor app uses. The work went like
this:

1. **Prior art.** [OpenSCQ30](https://github.com/Oppzippy/OpenSCQ30)
   documents the packet framing and many soundcore models.
2. **A read-only probe.** `openbuds-probe`, a command-line tool in
   `macos/`, opens the control channel and prints what the earbuds report
   while you use them. That decoded the state, battery and listening-mode
   packets of the Liberty Buds 2 without sending a single setting.
3. **Field tests, one command at a time.** Each write (noise-cancelling
   level, listening mode, Pause when removed, equalizer presets, touch
   settings, devices) was sent once from the probe
   with an explicit flag, and the state read back to confirm it. Only then
   was it turned on in the apps. The results are in
   [docs/protocol/soundcore-d1206.md](docs/protocol/soundcore-d1206.md).
4. **Native apps, shared tests.** The macOS app (Swift) and the Android app
   (Kotlin) each implement the protocol and are tested against the same
   example packets in [`protocol/test-vectors/`](protocol/test-vectors/).

Design notes for each platform are in [`docs/design/`](docs/design/).

## Help verify your model

If you own an unverified model (or another soundcore model), a probe log
helps move it to verified:

1. On a Mac, with the earbuds connected and the OpenBuds app quit, run
   `cd macos && swift run openbuds-probe watch` and use the earbuds for a
   minute: take them out and put them back, long-press to change the mode.
2. The probe only reads. It masks the serial number, custom device names
   and the addresses of other connected devices. Read the log before you
   share it and remove anything else that looks personal.
3. [Open an issue](https://github.com/MicheledG/OpenBuds/issues/new) with
   the log, the model number (printed on the case or shown in the vendor
   app) and the firmware version.

Never attach raw Bluetooth captures (HCI snoop logs, bug reports): they
contain device addresses.

## Contributing

Issues and pull requests are welcome. Read [`AGENTS.md`](AGENTS.md) first:
it has the project's rules, which apply to people and coding agents alike.
To take over development, start from
[`docs/HANDOFF.md`](docs/HANDOFF.md): the current state, how to build and
release, open work and how to test on a phone.
The most important one: this repository is public, so never commit
Bluetooth captures, device addresses, serial numbers or anything else that
identifies a person or a device. New commands to the earbuds are added only
after a field test on real hardware.

## Disclaimer

OpenBuds is an independent project. It is not affiliated with, endorsed by
or sponsored by Anker Innovations. "soundcore", "Anker" and the product
names above are trademarks of their respective owners and are used only to
identify compatible devices; no logos are used. Using OpenBuds with any
model other than the Liberty Buds 2, and especially turning on untested
controls, is at your own risk. The software comes with no warranty (see the
licence).

## Acknowledgements

[OpenSCQ30](https://github.com/Oppzippy/OpenSCQ30) (GPL-3.0-or-later,
Copyright Oppzippy and contributors) is the main prior art: the packet
framing and the per-model facts behind the unverified profiles come from
it. See [NOTICE](NOTICE).

## License

[GPL-3.0-or-later](LICENSE).
