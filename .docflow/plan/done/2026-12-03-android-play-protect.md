# Android install blocked by Play Protect — drop notification access

Owning ADRs: [0008](../../adr/0008-transparency-and-pause-while-the-microphone-is-in-use.md)
and [0011](../../adr/0011-resume-playback-when-a-bud-goes-into-the-case.md)
(criteria revised in this item).

## Scope

The owner's Pixel (Android 17) refused OpenBuds 0.4.0 with Play Protect's
"App blocked to protect your device — This app can request access to
sensitive data". Play Protect blocks sideloaded apps that declare a
notification listener (also SMS and accessibility). OpenBuds declared one
only to control media sessions.

1. Remove the notification listener; pause media with transient audio focus
   and resume by releasing it; resume from the case with the play media key.
2. List the final permissions and why in `docs/install.md`.
3. Write down what Android developer verification asks of the owner.
4. The blocked dialog showed the generic Android icon: add raster launcher
   icons next to the adaptive one, for parsers that cannot read it.

## Exit criteria

- The manifest declares no notification listener, accessibility service or
  SMS permission; CI green; released as an Android-only patch.
- Field check by the owner: 0.4.2 installs from the browser without the
  Play Protect block, and the install dialog shows the OpenBuds icon.

## Status

- Done on 2026-12-03 except the owner's field check (listed in the report).
