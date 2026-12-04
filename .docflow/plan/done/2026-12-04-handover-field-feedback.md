# Field feedback on the control hand-over (macOS 0.7.0, Android 0.8.0)

Owning ADRs: [0019](../adr/0019-control-handover-between-devices.md)
(criteria 11–13) and [0004](../adr/0004-macos-menu-bar-app.md) (criteria
11–12).

## Scope

- Devices list on both apps: Move controls here, Controls here, Give
  controls to <device>; Disconnect stays apart; the limits said plainly.
- Android follows the audio link as it changes (Connect needed two taps);
  only actions that act in the current state, same names on both apps.
- macOS menu bar item: highlighted exactly while the panel is open; a click
  always opens the panel; the disconnected panel says how to connect.

## Exit criteria

- Tests for each fixed transition; CI green; macOS 0.8.0 and Android 0.9.0
  released, Homebrew cask bumped. Field check stays item 0016.

---

Shipped in pull request #37 (https://github.com/MicheledG/OpenBuds/pull/37) as macOS 0.8.0 and Android 0.9.0. ADRs 0004 and 0019 stay Proposed until the owner accepts them. The field check stays item 0016.
