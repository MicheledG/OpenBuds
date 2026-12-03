# First device feedback — tile sync, switch audio, disconnect this device, equalizer

Owning ADRs: [0014](../../adr/0014-switch-audio-and-disconnect-this-device.md)
(switch and disconnect), [0013](../../adr/0013-equalizer-presets-touch-sensitivity-and-in-ear-sound.md)
(presets on), a new ADR for the custom equalizer, and
[0009](../../adr/0009-android-pixel-style-experience.md) (the tile).

## Scope

1. Probe `switch` (probe plan step 6), merged first so the owner can run it.
2. Android Quick Settings tile and widgets follow the same state as the app
   on every push; test for it.
3. Switch audio to the other device, and Disconnect for this device, in both
   apps, with the method step 6 proves (field-test gated until then).
4. Equalizer presets on by default (step 5 passed); custom equalizer
   research, probe commands, and the band sliders behind the field-test
   switch.
5. Release macOS and Android together.

## Exit criteria

- CI green, both releases published, probe-plan steps for what is still
  unverified written down for the owner.

## Status

- Claimed by: claude (worker), 2026-12-03
- Blockers:
- Stopped:
