# Vendor-app parity — the top five settings on both apps

Owning ADR: [0012](../../adr/0012-earbud-settings-beyond-listening-mode.md),
written by this item; it depends on
[0002](../../adr/0002-native-protocol-per-platform.md),
[0003](../../adr/0003-android-quick-controls.md),
[0004](../../adr/0004-macos-menu-bar-app.md) and
[0007](../../adr/0007-device-profiles-for-soundcore-models.md).

Research: `docs/research/soundcore-app-parity.md` (feature matrix, sources,
risk), `docs/protocol/soundcore-d1206.md` (decoded commands),
`docs/research/probe-plan.md` step 4 (field test).

## Scope

Both apps together (Swift and Kotlin), with shared vectors in
`protocol/test-vectors/`. In value order:

1. **Multipoint devices.** Parse `0b 01` (paged list) and `0b 02` (active
   source); connect / disconnect with `0b 82` / `0b 81`. macOS: a "Devices"
   section in the menu panel. Android: devices in the connect sheet and in
   settings. Multipoint on/off (`0b 84`) in settings only, with the link
   restart handled. Forget (`0b 83`) is out of scope.
2. **Switch values.** Read state entries 26 and 27 and show tap tone,
   wearing tone, low battery tone and game mode next to the wearing detection
   switch that already ships; write them with `41 87` / `41 88` once step 4d
   confirms it.
3. **Find earbuds.** `10 89` left / right / stop. macOS menu item, Android
   settings button and notification action.
4. **Touch controls.** Read entries 13–20, write `04 8c` per gesture and side;
   a controls screen on both.
5. **Equalizer presets.** Show the preset from entry 11; write `03 8a` with
   the vendor filter tables (ported from PairFree, GPL-3.0, notices kept).

Each write stays behind the per-model field-test gate until its row of probe
plan step 4 passes on the owner's earbuds.

## Exit criteria

- The ADR above is Accepted; its acceptance criteria are met on both
  platforms; CI green.
- Probe plan step 4 run on the owner's Liberty Buds 2 and its result
  recorded; every shipped write passed its row.
- No address, device name or serial number in vectors, logs, docs or
  screenshots (test vectors use `00:11:22:33:44:55` and generic names).
- README and user-facing strings name the features without ADR references.

## Status

- Done on 2026-12-03 for items 1–4 and for game mode and auto power off,
  after probe plan step 4 passed on the owner's Liberty Buds 2.
- Changed from the scope above: the device list, the controls and find
  earbuds are in the Settings window on macOS (tabs Earbuds, Controls and
  Devices) and on the home screen on Android, not in the menu panel or the
  connect sheet. Find earbuds repeats the command every 2.5 s, because one
  command plays a single beep cycle. Multipoint on/off stays out (link
  restart). The equalizer (item 5), touch sensitivity and the wearing tone
  moved to `plan/todo/0008-earbud-settings-follow-ups.md`.

---

Shipped in pull request #24 (https://github.com/MicheledG/OpenBuds/pull/24). The owning ADR 0012 stays Proposed until the owner accepts it.
