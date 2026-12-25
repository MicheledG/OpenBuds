# Reach the listening modes from more places

Owning ADRs: [0009](../../adr/0009-android-pixel-style-experience.md),
[0004](../../adr/0004-macos-menu-bar-app.md),
[0026](../../adr/0026-links-that-control-the-mac-app.md) (Proposed)

## Scope

No protocol or command change.

- Android: Settings offers the Quick Settings tile (Android 13 or later) and
  the two widgets through Android's own dialogs; the listening modes on the
  app icon's long press; the earbuds beside their controls on wide screens
  and a low title bar on a phone on its side; Settings survives a rotation;
  the tile sends an update only when something changed.
- macOS: `openbuds://` links; the listening modes in the icon's right-click
  menu.
- The study in `docs/research/next-features.md`.

## Exit criteria

- Unit and screenshot tests pass; merged to `main` with CI green.
- Emulator: tile and widget dialogs, the three shortcuts, rotation.
- The checks on real devices are item 0028.

## Status

- Claimed by: Claude (agent), 2026-12-25, branch `easier-to-reach`
- Blockers:
- Stopped:
