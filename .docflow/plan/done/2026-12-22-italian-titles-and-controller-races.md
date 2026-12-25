# Italian, short model names, aligned rows, controller races

Owning ADRs: [0024](../../adr/0024-italian-and-per-app-language.md),
[0009](../../adr/0009-android-pixel-style-experience.md),
[0019](../../adr/0019-control-handover-between-devices.md)

## Scope

The owner asked for continued iteration and left the design to the agent.
Android only: Italian with per-app language; titles without the brand; one
horizontal inset for cards and switch rows; plain names for two settings;
races in the controller proven by unit tests; no crash on Android 12, where
the companion association calls are missing. No protocol, command or model
change.

## Exit criteria

- Unit and screenshot tests and lint pass; merged to `main` with CI green.
- On a real phone: per-app language reaches the tile, widgets and
  notifications; the earbuds stop beeping when the controls are released
  during Find earbuds.

## Status

- Claimed by: Claude (agent), 2026-12-22, branch `round4`
- Blockers: not pushed; the real-phone checks need the owner.
- Stopped:

---

Shipped in pull request #49 (https://github.com/MicheledG/OpenBuds/pull/49), released as Android 0.15.0. ADR 0024 waits for the owner's acceptance. The checks on a real phone moved to field-check item 0028.
