# Controls follow the device in use

Owning ADRs: [0025](../../adr/0025-controls-follow-the-device-in-use.md)
(Proposed), [0011](../../adr/0011-resume-playback-when-a-bud-goes-into-the-case.md)

## Scope

Android and macOS: the control channel is no longer held through playback,
calls or a Settings window left behind other apps; a refused screen or action
asks again until the other device lets go; resume from the case takes the
channel when playback stops. No protocol or command change.

## Exit criteria

- Unit and screenshot tests pass on both platforms; merged to `main` with CI
  green (pull request #51).
- The owner's field check (item 0016).
- ADR 0025 moves to Implemented only after the owner accepts it; ADR 0019 is
  marked Superseded at the same time.

## Status

- Claimed by: Claude (agent), 2026-12-25, branch `controls-follow-use`
- Blockers: field check needs the owner's Pixel, Mac and earbuds.
- Stopped:
