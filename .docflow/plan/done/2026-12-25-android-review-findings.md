# Android: findings of a cold review of 0.17.0

Owning ADRs: [0025](../../adr/0025-controls-follow-the-device-in-use.md),
[0009](../../adr/0009-android-pixel-style-experience.md),
[0020](../../adr/0020-one-click-updates.md).

## Scope

A review of the released app by readers who had not written it, each finding
challenged by a second one. Fixed:

- another soundcore device (a speaker) that leaves no longer marks the
  earbuds as not connected, and is never taken for them;
- without background presence the widgets and the notification follow the
  earbuds when they are put away;
- the connect sheet shows only right after the earbuds connect, never with
  the values of an earlier connection, and scrolls on a low screen;
- the dimmed cards no longer stop the home screen from scrolling, and are
  disabled for a screen reader too; every switch says what it switches;
- an update no longer gets stuck when the phone is turned or the install
  permission is not granted; both update buttons fit at a large font size;
- Disconnect on this phone works while the controls are elsewhere;
- a status notification swiped away stays away until the earbuds reconnect.

The mode of unverified models after a reopen is plan item 0031.

## Exit criteria

- Tests cover the two-device cases, the forgotten values and the late sheet.
- CI is green, and the screens have been walked on the emulator.

## Status

- Claimed by: Claude (agent)
- Blockers:
- Stopped:

---

Shipped in pull request #55 (https://github.com/MicheledG/OpenBuds/pull/55).
