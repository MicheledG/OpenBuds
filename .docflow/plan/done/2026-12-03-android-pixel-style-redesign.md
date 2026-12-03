# Android redesign — Pixel-style, Material 3 Expressive

Owning ADRs:
[0009 — Pixel-style Android experience](../../adr/0009-android-pixel-style-experience.md),
[0010 — negligible battery impact on Android](../../adr/0010-negligible-battery-impact-on-android.md),
and the Android part of
[0008 — transparency and media pause while the microphone is in use](../../adr/0008-transparency-and-pause-while-the-microphone-is-in-use.md).
Builds on [0003 — Android quick controls](../../adr/0003-android-quick-controls.md).

## Scope

1. Design note `docs/design/android.md` with references.
2. Background presence (Companion Device Manager), foreground service as
   fallback; one controller for the control channel.
3. Connect sheet; Live Update policy with low-battery alerts; Quick Settings
   tile with long press to settings.
4. Small and medium Glance widgets; Material 3 Expressive app screen and
   settings; device state icons; adaptive launcher icon with a themed layer.
5. Transparency and media pause during calls and recordings (Android part
   of ADR 0008).
6. Negligible battery impact (ADR 0010): no polling, alarms or wake locks;
   1-hour idle `batterystats` runs, screen on and off, reported in
   `docs/design/android-power.md` and the PR.
7. Unit tests (presence, tile cycle, status policy, call state machine),
   Roborazzi screenshot tests, emulator screenshots in the PR.
8. Release `android-v0.2.0`.

## Exit criteria

- CI green; unit and screenshot tests pass.
- PR merged fast-forward/rebase onto `main`, tag pushed, signed APK
  published by the release workflow.
- Owner's field checks listed in the PR (presence, sheet, Live Update while
  the case charges, calls, a day's battery use with the earbuds connected).

---

Shipped 2026-12-03 in PR #13, fast-forwarded to `main` at
`d2d936db55c510d94114a86f36503c6f37ba5eb8` (CI green on the same tree).
Released as `android-v0.2.0`. ADR 0009 and ADR 0010 stay Proposed until the
owner accepts them; open field checks (presence, sheet, Live Update while
charging, calls, a day's battery use with the earbuds connected) are listed
in the PR.
