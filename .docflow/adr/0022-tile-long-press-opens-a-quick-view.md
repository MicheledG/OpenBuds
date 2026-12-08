---
adr: 0022
title: A long press on the Quick Settings tile opens a quick view
status: Accepted
date: 2026-12-08
owner: Michele Di Girolamo
supersedes:
superseded-by:
depends-on: [0003, 0019]
tags: [android, ux]
---

# ADR 0022 — A long press on the Quick Settings tile opens a quick view

## Context

A long press on the tile opened the app's settings. The owner asked
(2026-12-08) for a quick view instead, like the Pixel flashlight's strength
dialog (Android 16 QPR3: a long press on the 1×1 tile opens a dialog) and
the Pixel Buds or AirPods control popups: battery, listening mode, level and
a few toggles, all editable, and a way into the full app.

Platform limits:

- Only the system's own tiles can show a dialog over the shade from a long
  press. A third-party tile's long press starts the app activity that
  declares `ACTION_QS_TILE_PREFERENCES` (otherwise App info); the shade
  collapses and the activity draws over the screen below.
- `TileService.showDialog` works only from `onClick`, and a tap keeps
  cycling the mode.
- From Android 14, `startActivityAndCollapse(Intent)` is not allowed for
  apps targeting 34 or later. The long press does not need it: the system
  starts the activity.

## Capability statement

A long press on the tile opens a quick view: a translucent, dialog-style
window over the current screen, in the app's Material 3 Expressive style,
with the batteries of each bud and the case, the listening mode buttons,
the noise-cancelling level, the earbuds' quick toggles (Pause when removed,
game mode, where the model supports them), a way to take the controls back
when they are elsewhere, and an action that opens the full app on its main
screen. It holds the controls while visible, like the app screen.

## User stories / scenarios

- As the owner, I long-press the tile and get a small panel over the
  screen to see the batteries and change the mode and level with taps.
- As the owner, "Open OpenBuds" in that panel opens the app's main screen;
  a tap outside, Back or Done closes the panel.

## Acceptance criteria

1. A long press on the tile opens the quick view, not the settings.
2. The quick view shows left, right and case battery, the mode buttons,
   the noise-cancelling level when the model has one, Pause when removed
   and game mode when the earbuds report them; changes go to the earbuds
   and the view follows what they report back.
3. Values the controls are not here for are shown disabled, as on the main
   screen; Take control here appears when the controls are elsewhere or
   were given away; Connect when the earbuds are not connected (through the
   app screen when the Bluetooth permission is missing).
4. "Open OpenBuds" opens the main screen; a tap outside, Back or Done
   closes the quick view, and it does not stay in the background.
5. It holds the controls while visible and adds no background work.
6. It is exported only for the tile's long press: a launch without the
   tile-preferences action closes at once and takes no controls. (Android
   cannot tell the system's launch apart from an app that sends the same
   action on purpose; the worst such an app gets is the controls for as
   long as the quick view is open.)

## Out of scope

- A dialog drawn over the shade itself (system tiles only).
- macOS: the menu bar panel already is the quick view.

## Open questions

- None.

## References

- adr/0003-android-quick-controls.md
- adr/0019-control-handover-between-devices.md
- Android `TileService.ACTION_QS_TILE_PREFERENCES`

## Revision History

| Date | Revision | Author | Change |
|------|----------|--------|--------|
| 2026-12-08 | r1 | claude (worker) | Initial draft from the owner's field feedback on Android 0.11.0. |
| 2026-12-08 | r2 | claude (worker) | Accepted by the owner. |

## Approvals

| Role | Name | Date | Signature |
|------|------|------|-----------|
| Owner | Michele Di Girolamo | 2026-12-08 | Accepted (relayed by the coordinator) |
