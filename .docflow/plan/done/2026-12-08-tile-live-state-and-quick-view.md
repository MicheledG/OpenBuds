# Tile that follows the earbuds, and a quick view on long press

Owning ADRs: [0021](../../adr/0021-tile-reads-the-earbuds-when-the-shade-opens.md) and [0022](../../adr/0022-tile-long-press-opens-a-quick-view.md), written by this item.

## Scope

- Android: opening the shade reads the state from the earbuds (the tile
  takes the free control channel like the app screen); the no-op
  `requestListeningState` calls go.
- Android: a quick view activity for the tile's long press (batteries, mode,
  level, Pause when removed, game mode, Take control here, Open app),
  replacing the settings screen on long press.
- Screenshot tests of the quick view; an emulator check of the long press and of the shade-open read.
- macOS: no change (the menu bar panel is the quick view); parity noted.

## Exit criteria

- ADR 0021 criteria 1–7 and ADR 0022 criteria 1–6 hold; CI green.
- Android released with the change.
- The owner's check on the Pixel is its own field-check item.

---

Shipped in pull request #42 (https://github.com/MicheledG/OpenBuds/pull/42) as Android 0.12.0; macOS unchanged (the menu bar panel already is the quick view and reads the state when it opens). ADRs 0021 and 0022 stay Proposed until the owner accepts them; the check with real earbuds on the Pixel is field-check item 0023.
