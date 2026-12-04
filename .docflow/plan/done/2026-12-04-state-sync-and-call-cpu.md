# One source of truth for the controls; event-driven call detection

Owning ADRs: [0019](../adr/0019-control-handover-between-devices.md)
(criteria 6, 13–15), [0004](../adr/0004-macos-menu-bar-app.md) (criteria
10–11) and [0008](../adr/0008-transparency-and-pause-while-the-microphone-is-in-use.md)
(criterion 5).

## Scope

- CPU during calls on macOS: measure, and replace the once-a-second
  CoreAudio scan with property listeners.
- Both apps: every view reads where the controls are from one derived
  state; given away and held here never show together; controls disabled
  and values labelled last known when the controls are not here; the
  header says where the controls are.
- Link reset only for a stuck link, under Troubleshooting ("Open Bluetooth
  settings" on Android).
- Android: no clipped text in the Devices rows, long names included.
- macOS: the menu bar item's highlight set only by the panel's state.

## Exit criteria

- Unit and screenshot tests for the fixed transitions; CI green; macOS
  0.9.0 and Android 0.10.0 released, Homebrew cask bumped. The click and
  the CPU in a real call are checked by the owner (item 0016).

---

Shipped in pull request #38 (https://github.com/MicheledG/OpenBuds/pull/38) as macOS 0.9.0 and Android 0.10.0. ADRs 0004, 0008 and 0019 stay Proposed until the owner accepts them. The real-call CPU and the menu bar click stay with field check 0016.
