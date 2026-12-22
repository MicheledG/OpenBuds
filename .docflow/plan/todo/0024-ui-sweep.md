# UI sweep: one hero card, fewer words

Owning ADRs: [0009 — Pixel-style Android experience](../../adr/0009-android-pixel-style-experience.md), [0004 — macOS menu bar app](../../adr/0004-macos-menu-bar-app.md)

## Scope

No protocol, command or model change. Android: one-line device name; hero card
with illustration and batteries; level hidden outside noise cancelling (app
screen and quick view); non-affiliation note moved to a Settings About group;
supporting texts that restate their label removed. macOS: the same level and
text trimming, and the Bluetooth button under the "not paired" text.

## Exit criteria

- Android unit and screenshot tests pass in light, dark and font scales 1.3
  and 2.0.
- macOS tests and app build pass in CI; snapshot images regenerated on a Mac.
- Merged to `main` with CI green.

## Status

- Claimed by: Claude (agent), 2026-12-22, branch `ui-sweep`
- Blockers: the macOS sources cannot be built on the authoring machine.
- Stopped:
