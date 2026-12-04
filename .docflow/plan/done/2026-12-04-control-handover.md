# Control hand-over between devices

Owning ADR: [0019](../../adr/0019-control-handover-between-devices.md), written
by this item. Supersedes 0016; revises 0018.

## Scope

- Both apps: `ControlSession` (take on UI open, user action, link up; keep
  while UI open, call, playback, 15 s linger; let go after; no automatic
  retries), with the same unit tests and a two-device simulation.
- Audio only as a good state: "Connected · controls on <name>", neutral
  styling, "Take control here"; the explanation and Reconnect earbuds only
  after the user's attempt is refused again.
- Icons: macOS dimmed `earbuds` symbol; Android outline earbuds on the tile
  and notification.
- macOS treats a failed or unfinished channel open with audio up as a
  refusal; Android's notification action releases the controls.
- State matrix in `docs/design/control-handover.md`.

## Exit criteria

- ADR 0019 criteria hold; unit tests and screenshots on both apps.
- CI green; macOS 0.7.0 and Android 0.8.0 released, Homebrew cask bumped.
- Field check by the owner is item 0016.

---

Shipped in pull request #36 (https://github.com/MicheledG/OpenBuds/pull/36) as macOS 0.7.0 and Android 0.8.0. ADR 0019 stays Proposed until the owner accepts it. The field check is plan item 0016.
