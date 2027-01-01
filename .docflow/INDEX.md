# ADR Index

Generated from each ADR's metadata block — do not edit by hand.

| ADR | Title | Status | Date | Depends on |
|-----|-------|--------|------|------------|
| [0001](adr/0001-record-architecture-decisions.md) | Record architecture decisions as ADRs | Implemented | 2026-10-27 | — |
| [0002](adr/0002-native-protocol-per-platform.md) | Implement the earbud protocol natively per platform with shared test vectors | Implemented | 2026-12-02 | 0001 |
| [0003](adr/0003-android-quick-controls.md) | Android quick controls — Quick Settings tile, widget and notification | Implemented | 2026-12-02 | 0002 |
| [0004](adr/0004-macos-menu-bar-app.md) | macOS menu bar app for listening mode and battery | Implemented | 2026-12-02 | 0002 |
| [0005](adr/0005-release-builds-that-never-expire.md) | Release builds that never expire, from tags, without paid accounts | Implemented | 2026-12-02 | 0003, 0004 |
| [0006](adr/0006-homebrew-tap-for-macos.md) | Homebrew tap for the macOS app, bumped by the release workflow | Accepted | 2026-12-02 | 0005 |
| [0007](adr/0007-device-profiles-for-soundcore-models.md) | Device profiles for soundcore earbuds, verified and unverified | Implemented | 2026-12-02 | 0002 |
| [0008](adr/0008-transparency-and-pause-while-the-microphone-is-in-use.md) | Transparency and media pause while the microphone is in use | Accepted | 2026-12-02 | 0004 |
| [0009](adr/0009-android-pixel-style-experience.md) | Pixel-style Android experience — presence, connect sheet, Live Updates, expressive surfaces | Accepted | 2026-12-02 | 0003 |
| [0010](adr/0010-negligible-battery-impact-on-android.md) | Negligible battery impact on Android | Accepted | 2026-12-02 | 0009 |
| [0011](adr/0011-resume-playback-when-a-bud-goes-into-the-case.md) | Resume playback when the removed bud goes into the case | Accepted | 2026-12-03 | 0004, 0009 |
| [0012](adr/0012-earbud-settings-beyond-listening-mode.md) | Earbud settings beyond listening mode — devices, sounds, touch controls, find | Accepted | 2026-12-03 | 0002, 0003, 0004, 0007 |
| [0013](adr/0013-equalizer-presets-touch-sensitivity-and-in-ear-sound.md) | Equalizer presets, touch sensitivity and in-ear sound | Accepted | 2026-12-03 | 0007, 0012 |
| [0014](adr/0014-switch-audio-and-disconnect-this-device.md) | Switch audio to the other device, and disconnect this device | Accepted | 2026-12-03 | 0012 |
| [0015](adr/0015-custom-equalizer.md) | Custom equalizer curve | Accepted | 2026-12-03 | 0013 |
| [0016](adr/0016-bounded-control-channel-recovery.md) | Bounded control channel recovery, and a link reset only the user starts | Superseded | 2026-12-04 | 0003, 0004 |
| [0017](adr/0017-update-check-without-background-work.md) | Update check on Android without background work | Accepted | 2026-12-04 | 0003, 0005, 0010 |
| [0018](adr/0018-controls-lost-shows-audio-only.md) | Controls lost shows audio only, and only read-back state is shown | Accepted | 2026-12-04 | 0003, 0004, 0016 |
| [0019](adr/0019-control-handover-between-devices.md) | Control hand-over between devices — hold the control channel only while used here | Superseded | 2026-12-04 | 0003, 0004, 0018 |
| [0020](adr/0020-one-click-updates.md) | One-click updates — the apps install their own updates | Accepted | 2026-12-07 | 0005, 0006, 0010, 0017 |
| [0021](adr/0021-tile-reads-the-earbuds-when-the-shade-opens.md) | The Quick Settings tile reads the earbuds when the shade opens | Accepted | 2026-12-08 | 0003, 0010, 0019 |
| [0022](adr/0022-tile-long-press-opens-a-quick-view.md) | A long press on the Quick Settings tile opens a quick view | Accepted | 2026-12-08 | 0003, 0019 |
| [0023](adr/0023-quick-view-looks-like-a-system-layer.md) | The quick view looks like a system layer — blurred backdrop, shade-like motion | Accepted | 2026-12-08 | 0010, 0022 |
| [0024](adr/0024-italian-and-per-app-language.md) | Italian translation and per-app language on Android | Accepted | 2026-12-22 | 0009 |
| [0025](adr/0025-controls-follow-the-device-in-use.md) | Controls follow the device in use — hold the channel briefly, ask again while wanted | Accepted | 2026-12-25 | 0003, 0004, 0018 |
| [0026](adr/0026-links-that-control-the-mac-app.md) | Links that control the Mac app — openbuds:// for shortcuts and automations | Accepted | 2026-12-25 | 0004, 0025 |
| [0027](adr/0027-italian-on-the-mac.md) | Italian translation of the Mac app | Accepted | 2026-12-25 | 0004, 0024 |
