---
adr: 0009
title: Pixel-style Android experience — presence, connect sheet, Live Updates, expressive surfaces
status: Accepted
date: 2026-12-02
owner: Michele Di Girolamo
supersedes:
superseded-by:
depends-on: [0003]
tags: [android, ux]
---

# ADR 0009 — Pixel-style Android experience — presence, connect sheet, Live Updates, expressive surfaces

## Context

ADR 0003 put listening mode and battery on a tile, a widget and a
foreground-service notification. On a Pixel running Android 16 or 17 that
left a permanent notification, a plain app screen and one widget size. The
owner wants the earbuds to feel like Pixel Buds: a sheet when they connect,
Material 3 Expressive surfaces with dynamic color, and nothing on screen that
is not useful at that moment, at parity with the macOS app. Mode writes were
field-tested on 2026-12-02 and are enabled. The design research is in
`docs/design/android.md`.

## Capability statement

OpenBuds keeps the control channel open while the earbuds are connected
through a Companion Device Manager association (background presence), with
the connected-device foreground service as fallback. On connect it shows a
bottom sheet with battery and mode controls. It posts a notification only
when the user's Live Update policy asks for one (default: a progress Live
Update while the case charges, plus a one-off low-battery alert), with the
listening mode in the status bar chip. The Quick Settings tile, a small and a
medium Glance widget and a Material 3 Expressive app screen show the same
state, including where the earbuds are (disconnected, in the case, left only,
right only, both).

## User stories / scenarios

- As the owner, when I open the case, I want a sheet with battery and mode
  to slide up and go away by itself.
- As the owner, I want no permanent notification, but a Live Update while the
  case charges and an alert when a bud runs low.
- As the owner, I want to tap the tile to switch mode and long-press it to
  reach the settings.
- As the owner, I want a small widget to switch mode and a medium widget with
  all batteries, the modes and the level.

## Acceptance criteria

1. With background presence set up, the control channel opens when the
   earbuds connect and closes when they disconnect, with no foreground
   service and no notification; without it, the foreground service fallback
   of ADR 0003 still works.
2. The connect sheet appears once per connection when the setting is on,
   presence is set up and the app is not in front; it dismisses after 8 s
   without a touch, on swipe, on Done and on disconnect.
3. The status notification follows the policy table in
   `docs/design/android.md`: none by default unless the case charges; it
   requests promotion, is ongoing, titled, not colorized, standard or
   progress style, and carries the mode as short critical text; a dismissed
   one is not reposted until the earbuds reconnect.
4. A low-battery alert posts once when a bud or the case crosses 20 % or
   10 % downwards.
5. The tile shows the mode as label and icon and the battery as subtitle; a
   tap cycles or toggles per the setting; a long press opens the settings.
6. The small widget toggles the mode; the medium widget shows three battery
   rings, three mode buttons and the level; both use dynamic colors.
7. Device presence maps as documented: no bud level while connected means
   that bud is in the case; disconnected covers case closed and out of range.
8. Screens have accessibility labels for every control and battery, work in
   light and dark, edge-to-edge, with predictive back.
9. Unit tests cover the presence mapping, the tile cycle and the status
   policy; screenshot tests render the app screen, settings, connect sheet
   and widgets in light and dark.
10. Titles (app screen, connect sheet, quick view, widgets, notifications)
    show a known model's own name without the brand; an unknown model is
    named generically.
11. The settings that control background presence and the connect sheet are
    named for what the person gets: "Stay connected in the background" and
    "Show when connected".
12. Background presence needs Android 13. On Android 12 it is shown as
    unavailable, the foreground service fallback applies, and the app does
    not crash (unit test on API 31 and 32).
13. Without the Nearby devices permission the app screen says so and its button
    asks for it; when Android no longer shows the question, the button opens
    the app's system settings.
14. The widget picker shows both widgets drawn with sample values, under
    different names (Android 15 and later).
15. A low battery alert goes away once nothing in use is low.

## Out of scope

- Equalizer, touch controls and firmware settings.
- Multiple earbud models at once (the device profiles of ADR 0007 decide
  which model is connected; this ADR shows one).

## Open questions

- Whether the case charging flag (first byte of the battery entry) is right;
  the default Live Update depends on it.
- Whether a bound `CompanionDeviceService` keeps the RFCOMM socket alive
  through long Doze periods on every Pixel build.

## References

- adr/0003-android-quick-controls.md
- adr/0007-device-profiles-for-soundcore-models.md
- adr/0008-transparency-and-pause-while-the-microphone-is-in-use.md
- docs/design/android.md

## Revision History

| Date | Revision | Author | Change |
|------|----------|--------|--------|
| 2026-12-02 | r1 | claude (worker) | Initial draft. |
| 2026-12-08 | r2 | claude (worker) | Accepted by the owner. |
| 2026-12-22 | r3 | Claude (agent) | Criteria 10 and 11: titles without the brand, plain setting names. Criterion 12: the association calls used do not exist on Android 12, where the app crashed. The owner asked for continued iteration and left the design to the agent; not reviewed by the owner. |
| 2026-12-24 | r4 | Claude (agent) | Criteria 13 to 15, from a simulated usability round. Design left to the agent; not reviewed by the owner. |

## Approvals

| Role | Name | Date | Signature |
|------|------|------|-----------|
| Owner | Michele Di Girolamo | 2026-12-08 | Accepted (relayed by the coordinator) |
