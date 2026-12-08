---
adr: 0023
title: The quick view looks like a system layer — blurred backdrop, shade-like motion
status: Accepted
date: 2026-12-08
owner: Michele Di Girolamo
supersedes:
superseded-by:
depends-on: [0010, 0022]
tags: [android, ux]
---

# ADR 0023 — The quick view looks like a system layer — blurred backdrop, shade-like motion

## Context

Field feedback on Android 0.12.0 (2026-12-08): the quick view a long press
on the tile opens (adr/0022-tile-long-press-opens-a-quick-view.md) works and
shows the right data, but the shade collapses and the home screen shows
plainly underneath. The owner wanted it like the Pixel flashlight or
Internet popup, a layer over the open shade.

That cannot be done by a third-party tile. A long press makes SystemUI start
the tile's preferences activity with the shade dismissed, and
`TileService.showDialog` from a tap makes SystemUI force-collapse the panels
too (checked on an Android 17 emulator: the dialog shows, the shade goes).
The Pixel popups are SystemUI's own dialogs.

The owner chose to keep the long press and make the quick view look like a
system layer instead. Android 12 and later can blur the screen behind a
window (`FLAG_BLUR_BEHIND`, `blurBehindRadius`); the window manager turns
cross-window blur off at times (battery saver, the developer setting, devices
without it) and tells the app through `isCrossWindowBlurEnabled` and its
listener.

## Capability statement

The quick view draws over a blurred, lightly dimmed copy of the screen
behind, like the shade and the system's own popups; when Android cannot
blur, it uses a stronger dim alone, switching while open if blur is turned
on or off. The panel enters from above with an emphasized deceleration, the
backdrop fading in with it, and leaves upward faster, the backdrop fading
out, before the window closes. The panel has the size and shape of the
system popups: 28 dp corners, at most 412 dp wide, 16 dp from the screen
edges, on the dialog surface colour.

## User stories / scenarios

- As the owner, I long-press the tile and the quick view settles over a
  blurred screen, as a system panel would, not over a sharp home screen.
- As the owner, Done, Back or a tap outside closes it with a short motion
  that lifts it away, and the blur clears with it.

## Acceptance criteria

1. With cross-window blur enabled, the window blurs behind it (32 dp radius)
   with a 0.3 dim; with blur disabled or unsupported, no blur and a 0.6 dim.
   A change of the blur setting while open applies at once.
2. Enter: about 350 ms, the panel fades in, slides down from a fifth of its
   height above and scales from 0.94 (top-centred), with Material emphasized
   decelerate easing; blur and dim rise with it.
3. Exit (Done, Back, a tap outside): about 200 ms upward and fading with
   emphasized accelerate easing, blur and dim falling with it; the activity
   finishes when the motion ends. Open OpenBuds goes straight to the app.
4. Panel: 28 dp corners, at most 412 dp wide, 16 dp margins, surface
   container high colour.
5. Nothing runs while the quick view is closed; blur costs only while it is
   on screen.

## Out of scope

- Drawing over the open shade (not possible for third-party tiles).
- Changing what a tap on the tile does.

## Open questions

- None.

## References

- adr/0022-tile-long-press-opens-a-quick-view.md
- adr/0010-negligible-battery-impact-on-android.md
- Android window blurs: `WindowManager.LayoutParams.blurBehindRadius`, `WindowManager.isCrossWindowBlurEnabled`

## Revision History

| Date | Revision | Author | Change |
|------|----------|--------|--------|
| 2026-12-08 | r1 | claude (worker) | Initial draft from the owner's choice after Android 0.12.0. |
| 2026-12-08 | r2 | claude (worker) | Accepted by the owner. |

## Approvals

| Role | Name | Date | Signature |
|------|------|------|-----------|
| Owner | Michele Di Girolamo | 2026-12-08 | Accepted (relayed by the coordinator) |
