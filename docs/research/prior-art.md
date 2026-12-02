# Prior art — open-source projects to learn from or reuse

Checked on 2026-12-02. OpenBuds is GPL-3.0-or-later, so GPL-3.0 code can be
copied with its notices kept; AGPL-3.0 code can be combined under GPLv3 §13
but then the combined work carries the AGPL network clause, so we read it
and do not copy it.

| Project | Licence | What it gives us | How we use it |
|---|---|---|---|
| [OpenSCQ30](https://github.com/Oppzippy/OpenSCQ30) | GPL-3.0-or-later | Rust library for 40+ soundcore models: packet framing, checksum, command ids, per-model state layouts, RFCOMM backends for Android, Linux, Windows and **macOS** (IOBluetooth). Android app via UniFFI. No Liberty Buds 2 support yet (upstream issue #411 has its state packet). | Main protocol reference. Framing and command ids are ported to Kotlin and Swift with attribution. D1206 findings can go back upstream. |
| [Gadgetbridge](https://codeberg.org/Freeyourgadget/Gadgetbridge) | AGPL-3.0 | Java/Kotlin soundcore drivers (Liberty 4 NC, Liberty, Space One, Sport X20…). Issue #7435 asks for Liberty Buds 2; its drivers see no firmware info on it. | Read-only reference for Android RFCOMM handling. No code copied. |
| [LibrePods](https://github.com/librepods-org/librepods) | GPL-3.0 | AirPods features on Android/Linux: listening modes, ear detection, conversation awareness UI, battery widget, Quick Settings tile. | UX reference for the Android side (tile, widget, notification). Code reusable if needed, with notices. |
| [MagicPods](https://github.com/steam3d/MagicPods-Windows) | none published (all rights reserved) | AirPods-style popup and battery UI on Windows/Steam Deck. | Look-and-feel reference only. |
| [MonitorControl](https://github.com/MonitorControl/MonitorControl) | MIT | macOS menu-bar utility distributed outside the App Store via GitHub Releases and a Homebrew cask. | Reference for menu-bar app structure and distribution. |

## Why not build on OpenSCQ30 directly

OpenSCQ30 would give us many models for free, but for this project's goal
it costs more than it saves:

- It does not support the Liberty Buds 2; the TLV state packet needs a new
  parser either way.
- Using it means a Rust toolchain, the Android NDK and UniFFI on Android, and
  a Rust static library linked into the macOS app — three build systems in
  CI for a protocol whose framing fits in ~200 lines per language.
- Its Android app is a full settings app; OpenBuds wants a tile, a widget and
  a menu-bar item.

So OpenBuds implements the small protocol natively in Kotlin and Swift,
cross-checked by one shared set of packet test vectors, and credits
OpenSCQ30 for the framing. Contributing the D1206 parser back to OpenSCQ30
stays an option once the probe has confirmed it.
