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

---

Shipped in pull request #52 (https://github.com/MicheledG/OpenBuds/pull/52), released with Android 0.17.0 and macOS 0.11.0. The tile and widget dialogs, the icon shortcuts, the rotation and the Italian screens were walked on an Android 17 emulator. ADR 0026 stays Proposed until the owner accepts it. The checks with real earbuds are item 0028.
