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

## Outcome

- Probe `switch` merged first (PR #30); no command sets the active source, so
  the apps carry the sequences and show the switch once step 6 names one.
- The tile collects the shared state while listening (PR #31), with a test.
- Presets on by default; custom curve encoded, probed (step 7) and offered as
  band sliders behind the field-test switch (PRs #31 and this one).
- Disconnect for this device: macOS closes its own link, Android sends the
  earbuds' `0b 81` with its own entry (Bluetooth settings when unmatched),
  with a confirmation when another device takes over.
- Released as macOS 0.5.0 and Android 0.6.0. The owner's checks are in
  `plan/todo/0012-field-check-switch-disconnect-custom-eq.md`.

---

Shipped in pull requests #30, #31 and #32. ADRs 0014 and 0015 stay Proposed until the owner accepts them.
