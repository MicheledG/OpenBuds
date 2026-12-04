# Two-level recovery on both apps: controls automatically, the link only by the user

Owning ADR: [0016](../../adr/0016-bounded-control-channel-recovery.md),
written by this item; amends criterion 10 of
[0004](../../adr/0004-macos-menu-bar-app.md).

## Scope

- macOS: `ControlRecovery` replaces the 0.5.1 `LinkRecovery`. Automatic
  reopens of the control channel only (2 s, 5 s, 15 s, then stop). The
  error state shows "Reconnect controls" and "Reconnect earbuds (audio drops
  briefly)"; only the second resets the link.
- Android: the same `ControlRecovery`, automatic reopens while the presence
  service is bound, the same two actions in the error state (the second
  opens Bluetooth settings), and a socket that failed to connect is closed.
- Release macOS 0.5.2 and Android 0.6.1 together.

## Exit criteria

- ADR 0016 criteria 1–7 hold; `ControlRecoveryTests` / `ControlRecoveryTest`
  pass, and screenshots of the error state on both apps.
- CI green; both releases published and the Homebrew cask bumped.

---

Shipped in pull request #34 (https://github.com/MicheledG/OpenBuds/pull/34) as macOS 0.5.2 and Android 0.6.1. The owning ADR 0016 stays Proposed until the owner accepts it.
