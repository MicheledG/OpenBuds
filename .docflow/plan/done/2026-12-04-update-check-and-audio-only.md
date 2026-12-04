# Android update check; audio-only state when the controls are lost

Owning ADRs: [0017](../../adr/0017-update-check-without-background-work.md)
and [0018](../../adr/0018-controls-lost-shows-audio-only.md), written by
this item.

## Scope

- Android: update check when the app opens (six-hour cache) and from
  Settings, banner with Download / Not now, direct APK link.
- Both apps: `ControlLiveness`, the audio-only state with distinct tile and
  menu bar symbols, Reconnect controls; Android overall battery from
  standard Bluetooth in audio only; Android opens the controls when the app
  opens and the audio is up; macOS stops showing unconfirmed writes.
- macOS device list re-read only while the Devices pane is open.
- Field capture of the device list while dual connected: the earbuds
  themselves report the phone as not connected (open protocol question).

## Exit criteria

- ADR 0017 and 0018 criteria hold; unit tests and screenshots on both apps.
- CI green; Android 0.7.0 and macOS 0.6.0 released, Homebrew cask bumped.

---

Shipped in pull request #35 (https://github.com/MicheledG/OpenBuds/pull/35) as Android 0.7.0 and macOS 0.6.0. ADRs 0017 and 0018 stay Proposed until the owner accepts them.
