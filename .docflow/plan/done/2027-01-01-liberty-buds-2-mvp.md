# Liberty Buds 2 MVP — Android quick controls and macOS menu bar

Owning ADRs:
[0002 — native protocol per platform](../../adr/0002-native-protocol-per-platform.md),
[0003 — Android quick controls](../../adr/0003-android-quick-controls.md),
[0004 — macOS menu bar app](../../adr/0004-macos-menu-bar-app.md),
[0005 — release builds that never expire](../../adr/0005-release-builds-that-never-expire.md).

## Scope

1. Shared packet test vectors, Kotlin and Swift protocol code (framing, TLV
   state, write policy that blocks every write).
2. Read-only probe for macOS (`openbuds-probe`).
3. Android app: foreground service on connect, Quick Settings tile, Glance
   widget, notification, app screen. Battery first; mode controls disabled.
4. macOS menu bar app with battery, mode (disabled), ANC level, launch at
   login.
5. CI on pull requests; tag-driven release workflows; install guide.
6. After the probe and the Pixel capture: decode the listening mode, enable
   mode writes with test vectors for them.

## Exit criteria

- CI green on both platforms; unit tests run the shared vectors.
- On the owner's devices: battery for left, right and case shows correctly
  on the Mac menu and on the Android tile, widget and notification.
- Mode switching works from both platforms (after item 6).
- A tagged release of each app installs following `docs/install.md`.

## Status

- Claimed by: claude (Orca worker), 2026-12-02, branch `feat/mvp-apps`;
  item 6 on `feat/d1206-sound-modes`
- Progress (item 6): probe run done; mode, level and battery decoded and
  shown live from the pushes (PR #4). Field test 2026-12-02 confirmed the
  `06 81` level write (no-op, 5 → 3, 3 → 5 acknowledged and applied); level
  writes are on by default. Entry 47 / push `01 bc` turned out not to be an
  in-ear flag and are no longer shown.
- Mode switching field test passed 2026-12-02 16:23 (probe-plan step 2b);
  mode writes are on by default in both apps.
- Code shipped: macOS 0.1.x–0.2.x and Android 0.1.x–0.2.0 releases from
  PRs #2–#8, #12, #16; mode, level and battery verified on the owner's
  earbuds on both platforms (2026-12-02).
- Blockers:
- Stopped:

---

Shipped in pull requests #2 to #8, #12 and #16. Signed off by the owner on 2027-01-01; closed in pull request
#58 (https://github.com/MicheledG/OpenBuds/pull/58).
