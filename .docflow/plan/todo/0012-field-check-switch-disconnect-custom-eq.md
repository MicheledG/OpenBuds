# Field check — switch audio, disconnect this device, custom equalizer, tile

Owning ADRs: [0014](../../adr/0014-switch-audio-and-disconnect-this-device.md),
[0015](../../adr/0015-custom-equalizer.md) and
[0009](../../adr/0009-android-pixel-style-experience.md).
Only the owner can run this; never mark it done without the owner's report.

## Scope

1. Probe plan step 6 (switch methods). The method that moves the audio
   becomes `AudioSwitch.appMethod` / `APP_METHOD` on both platforms, which
   shows the switch in the apps; release.
2. Probe plan step 7 (custom curve). If it passes, turn on
   `customEqualizerWritesEnabledByDefault` on both platforms; release.
3. macOS Disconnect: the Mac drops, the Pixel keeps the earbuds and takes the
   audio, the panel shows Connect, and Connect brings the Mac back.
4. Android Disconnect on this phone's row: the phone drops (the earbuds'
   `0b 81` with its own entry), the Mac takes the audio, and Connect in the
   app brings the phone back with audio.
5. The Quick Settings tile changes with the mode while the shade is open
   (change it on the buds with a long press).

## Exit criteria

- The owner's report for each item, recorded in the probe plan or here.

## Status

- Claimed by:
- Blockers: the owner's field-check session.
- Stopped:
