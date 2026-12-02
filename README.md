# OpenBuds

An open-source companion app for true-wireless earbuds, for Android and
macOS. The goal: switch noise cancelling and transparency, and see battery,
from wherever is fastest — without opening the vendor app.

> **Status: early preview.** OpenBuds was developed and tested **only on a
> soundcore Liberty Buds 2** (model D1206). On it, battery, the listening mode
> and the noise-cancelling level show on both platforms and can be changed
> from both apps. Other soundcore earbuds are recognised from public reverse
> engineering and are **read-only by default**; see
> [Supported devices](#supported-devices). Install: [docs/install.md](docs/install.md).

## Planned features

**Android**
- Quick Settings tile that cycles noise cancelling → transparency → off.
- Home-screen widgets with battery for each earbud and the case, and
  one-tap listening modes.
- Notification actions while the earbuds are connected.
- Noise-cancelling and transparency levels, wind reduction, touch controls,
  wear detection.

**macOS**
- Menu bar item with battery and listening modes, in the spirit of the
  AirPods controls.
- Widgets and Shortcuts actions, plus global keyboard shortcuts.
- Install with Homebrew.

## How it works

The earbuds are controlled over a Bluetooth serial (RFCOMM) channel with the
same commands the vendor app sends. The Android app (Kotlin) and the macOS
app (Swift) each implement that small protocol natively and are tested
against the same set of example packets. Research notes live in
[`docs/`](docs/).

## Supported devices

OpenBuds was developed and tested only on a soundcore Liberty Buds 2. Support
for every other model is based on public reverse engineering (mainly
[OpenSCQ30](https://github.com/Oppzippy/OpenSCQ30)) and has **not been tested
or approved** by anyone: neither by this project nor by the manufacturer.

- **Verified** models were tested on real hardware. All controls work.
- **Unverified** models show battery and, once the earbuds report it, the
  listening mode. Controls stay off unless you turn on **Enable untested
  controls for this model** in the app's settings. Doing so is **at your own
  risk**: the commands are untested on that model and could change the wrong
  setting. They only ever switch the listening mode and the noise-cancelling
  level; nothing else is sent.
- **Other soundcore earbuds** get a read-only attempt that never sends any
  setting.
- OpenBuds **never updates or flashes firmware**, on any model.

| Device | Model | Status | Listening modes |
|---|---|---|---|
| soundcore Liberty Buds 2 | D1206 | Verified | Noise cancelling (levels 1–5), transparency, normal |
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

What differs between models, and where each fact comes from, is in
[docs/protocol/soundcore-models.md](docs/protocol/soundcore-models.md).

### Help verify your model

If you own one of the unverified models (or another soundcore model), a
probe log helps move it to verified:

1. On a Mac, with the earbuds connected and the OpenBuds menu bar app quit,
   run `cd macos && swift run openbuds-probe watch` and use the earbuds for a
   minute: take them out and put them back, long-press to change the mode.
2. The probe only reads. It masks the serial number, custom device names and
   the addresses of other connected devices. Read the log before you share
   it and remove anything else that looks personal.
3. Open an issue with the log, the model number (printed on the case or in
   the vendor app) and the firmware version.

Never attach raw Bluetooth captures (HCI snoop logs, bug reports): they
contain device addresses.

## Contributing

Read [`AGENTS.md`](AGENTS.md) first. This repository is public: never commit
Bluetooth captures, device addresses, serial numbers or anything else that
identifies a person or a device.

## Acknowledgements

[OpenSCQ30](https://github.com/Oppzippy/OpenSCQ30) (GPL-3.0-or-later,
Copyright Oppzippy and contributors) documents the protocol of many
soundcore devices and is the main prior art for this project: the packet
framing and the per-model facts behind the unverified profiles come from it.
See [NOTICE](NOTICE).

## Disclaimer

OpenBuds is an independent project. It is not affiliated with, endorsed by
or sponsored by Anker. "soundcore", "Anker" and the product names above are
trademarks of their respective owners and are used here only to identify
compatible devices (nominative use); no logos are used. Using OpenBuds with
any model other than the Liberty Buds 2, and especially turning on untested
controls, is at your own risk. OpenBuds never updates firmware.

## License

[GPL-3.0-or-later](LICENSE).
