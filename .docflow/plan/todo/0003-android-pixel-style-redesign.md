# Android redesign — Pixel-style, Material 3 Expressive

Owning ADRs:
[0008 — Pixel-style Android experience](../../adr/0008-android-pixel-style-experience.md),
[0009 — transparency during calls](../../adr/0009-transparency-during-calls.md).
Builds on [0003 — Android quick controls](../../adr/0003-android-quick-controls.md).

## Scope

1. Design note `docs/design/android.md` with references.
2. Background presence (Companion Device Manager), foreground service as
   fallback; one controller for the control channel.
3. Connect sheet; Live Update policy with low-battery alerts; Quick Settings
   tile with long press to settings.
4. Small and medium Glance widgets; Material 3 Expressive app screen and
   settings; device state icons; adaptive launcher icon with a themed layer.
5. Transparency during calls.
6. Unit tests (presence, tile cycle, status policy, call state machine),
   Roborazzi screenshot tests, emulator screenshots in the PR.
7. Release `android-v0.2.0`.

## Exit criteria

- CI green; unit and screenshot tests pass.
- PR merged fast-forward/rebase onto `main`, tag pushed, signed APK
  published by the release workflow.
- Owner's field checks listed in the PR (presence, sheet, Live Update while
  the case charges, calls).
