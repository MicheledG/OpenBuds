# Android field checks on the Pixel

Owning ADRs:
[0009 — Pixel-style Android experience](../../adr/0009-android-pixel-style-experience.md),
[0008 — transparency and media pause while the microphone is in use](../../adr/0008-transparency-and-pause-while-the-microphone-is-in-use.md)
(Android part).

The redesign shipped in `android-v0.2.0` (PR #13) with unit, screenshot and
emulator checks only. These checks need the owner's Pixel and earbuds.

## Scope

On a Pixel with Android 16, the released APK and the Liberty Buds 2:

1. Background presence: after setup, OpenBuds connects when the earbuds
   connect, with no permanent notification, and lets go when they
   disconnect (including after a reboot).
2. Connect sheet: slides up once per connection, shows the three batteries
   and the mode, dismisses cleanly.
3. Live Update: appears while the case charges and on low battery, updates
   on pushes, disappears when charging stops.
4. Quick Settings tile: tap cycles the modes, long press opens the quick view;
   widgets (small and medium) follow the mode and battery.
5. Calls and recordings: transparency switches on when the microphone
   opens and the previous mode comes back after; media pauses and resumes
   with notification access granted.

## Exit criteria

- Each check above reported as pass or fail by the owner, with the Android
  build and earbuds firmware version.
- Failures become their own fix items; ADR 0009 and the Android part of
  ADR 0008 can then be accepted by the owner.

## Status

- Claimed by:
- Blockers: needs the owner's phone and earbuds.
- Stopped:
