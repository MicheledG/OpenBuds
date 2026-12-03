# Field check — equalizer write and the shipped earbud settings

Owning ADRs: [0012](../../adr/0012-earbud-settings-beyond-listening-mode.md) and [0013](../../adr/0013-equalizer-presets-touch-sensitivity-and-in-ear-sound.md).
Only the owner can run this, on the Liberty Buds 2 with the Mac and the
Pixel; never mark it done without the owner's report.

## Scope

1. Probe plan step 5 (`docs/research/probe-plan.md`): the equalizer preset
   write, read back from entry 11. If it passes, turn the equalizer write on
   by default in both apps (`equalizerWritesEnabledByDefault`) and release.
   Done 2026-12-03: passed; the presets are on in macOS 0.5.0 and Android 0.6.0.
2. Touch sensitivity and the in-ear sound from both apps (step 5, items 4–5).
3. The device list on the Mac and on the Pixel: disconnect the other device
   from each, and check that the Pixel recognises its own entry (otherwise
   Android offers no disconnect).
4. Find earbuds from each app: the sound repeats until Stop.
5. Android 0.4.2 or later installs from the browser without the Play Protect
   block, and the install dialog shows the OpenBuds icon.

## Exit criteria

- The owner's report for each item, recorded in the probe plan or here.

## Status

- Claimed by:
- Blockers: the owner's field-check session.
- Stopped:
