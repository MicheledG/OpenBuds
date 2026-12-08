---
adr: 0020
title: One-click updates — the apps install their own updates
status: Accepted
date: 2026-12-07
owner: Michele Di Girolamo
supersedes:
superseded-by:
depends-on: [0005, 0006, 0010, 0017]
tags: [android, macos, releases, battery]
---

# ADR 0020 — One-click updates — the apps install their own updates

## Context

Both apps can tell that a newer release exists
(adr/0017-update-check-without-background-work.md, and "Check for Updates…"
on macOS), but installing it still takes the owner through a browser, the
Downloads folder and the system installer on Android, and a Terminal command
on macOS. Every release costs several minutes and many clicks, so updates
get skipped.

The constraints stay as they were:

- Releases are built from tags in CI and published on GitHub Releases
  (adr/0005-release-builds-that-never-expire.md). Each Android APK and each
  macOS zip already has a `.sha256` asset next to it.
- The macOS app is signed with one fixed self-signed certificate, not
  notarized, and installed with a Homebrew cask
  (adr/0006-homebrew-tap-for-macos.md).
- On Android nothing runs in the background for this
  (adr/0010-negligible-battery-impact-on-android.md): checks and installs
  happen only while the owner has the app open.

### Built-in updater rather than Sparkle (macOS)

Sparkle would need an appcast feed, its own EdDSA signing key kept in CI,
and a framework embedded in a Swift package app that has no other
dependency. Everything Sparkle checks is already available: the release
lists the zip and its SHA-256, and a new bundle can be checked against the
running app's own designated requirement (same bundle identifier, same
certificate) with the Security framework. The updater is about two hundred
lines; Sparkle is not adopted.

### Android: as few taps as the system allows

A sideloaded app can install its own updates with a `PackageInstaller`
session. The system always asks once for "Install unknown apps" for the
installing app. From Android 12, `setRequireUserAction(USER_ACTION_NOT_REQUIRED)`
lets an app that installed the current version update it without a
confirmation; from Android 14, update ownership makes OpenBuds that
installer for later updates. The first in-app update on a phone where the
APK was installed from a browser or file manager still shows the system's
confirmation, because another app installed the current version.

## Capability statement

When a newer release is out, each app installs it from inside the app with
one action, after checking the download against the release's SHA-256, and
the app comes back on the new version without the owner reopening it. An
optional setting installs updates without that action, under the same
no-background-work rule. On macOS, an app bundle replaced by anything else
(Homebrew, a manual copy) is noticed and the running app relaunches into it.

## User stories / scenarios

- As the owner, I want to tap "Update now" in the banner and be on the new
  version, so that updating takes seconds.
- As the owner, I want my Mac to pick up a `brew upgrade` without me
  quitting and reopening OpenBuds.
- As the owner, I want updates to install on their own when I open the app,
  but not in the middle of a call and not over mobile data.

## Acceptance criteria

1. Android: the update banner and Settings offer "Update now" when the
   release has both an APK and its `.sha256`; otherwise "Download" opens
   the APK link as before.
2. Android: "Update now" downloads the APK into the app's cache, compares
   its SHA-256 with the `.sha256` asset, and refuses to install on a
   mismatch or a missing checksum. No browser, no Downloads folder.
3. Android: the APK is installed with a `PackageInstaller` session that
   asks for no user action on Android 12 and later and requests update
   ownership on Android 14 and later. When "Install unknown apps" is off,
   the app opens that setting and resumes the update when the owner
   returns with it allowed.
4. Android: after an update started in the app, the app asks to reopen on
   the new version and deletes the downloaded APK. Android may refuse an
   activity start from the background; the update is in place either way.
5. Android: "Install updates automatically" (off by default) installs a
   newer version only when the app is opened, only on an unmetered Wi-Fi
   network, and only once "Install unknown apps" is allowed. No job,
   alarm or service is added.
6. macOS: "Check for Updates…" offers "Update Now" when the release has
   `OpenBuds-macOS-<version>.zip` and its `.sha256`. The app downloads the
   zip, checks its SHA-256, unpacks it, checks the new bundle against the
   running app's designated requirement, replaces itself and relaunches.
   Any failed check leaves the installed app untouched and says why.
7. macOS: when the app's bundle is replaced on disk, a file-system event
   (no polling) makes the running app relaunch into the new version.
8. macOS: a relaunch never happens during a call; it waits for the call to
   end. If the menu bar panel was open, it opens again after the relaunch.
9. macOS: "Install Updates Automatically" (off by default) checks when the
   app starts or its panel opens, at most every six hours, and installs
   without asking.
10. The Homebrew cask leaves a running OpenBuds alone during an upgrade
    (no `uninstall quit:`, no reopen step); the running app relaunches
    itself through criterion 7. Nothing in the cask's install steps can
    fail the upgrade. It declares `auto_updates true` and passes
    `brew audit --strict --online`.
11. Field check on the owner's Pixel (Android 16): the number of taps for
    the first in-app update and for later ones is recorded, and whether the
    app reopens by itself after the update.

## Out of scope

- Background checks or downloads on Android (job scheduler, alarms).
- Delta updates, rollback, release channels.
- Notarization, and any signature beyond the SHA-256 and the macOS code
  signature check.

## Open questions

- Whether Android 16 on the Pixel honours `USER_ACTION_NOT_REQUIRED` for an
  app that became the installer through its own first update, so later
  updates need no confirmation (criterion 11).

## References

- adr/0005-release-builds-that-never-expire.md
- adr/0006-homebrew-tap-for-macos.md
- adr/0010-negligible-battery-impact-on-android.md
- adr/0017-update-check-without-background-work.md
- Android `PackageInstaller.SessionParams.setRequireUserAction`,
  `setRequestUpdateOwnership`.
- Homebrew Cask Cookbook: `auto_updates`, `postflight_steps`.

### Why the cask does not reopen the app

Homebrew 7 runs a cask's `postflight_steps` inside its sandbox. There
`/usr/bin/open` cannot reach Launch Services (it fails with -10810 or
-10827), and a failing step makes Homebrew revert the upgrade: macOS 0.10.0
could not be installed over 0.9.0 for that reason. A cask cannot reopen a
quit app reliably, so it does not quit it either; the running app sees its
bundle replaced and relaunches itself, outside a call.

## Revision History

| Date | Revision | Author | Change |
|------|----------|--------|--------|
| 2026-12-07 | r1 | claude (worker) | Initial draft. |
| 2026-12-07 | r2 | claude (worker) | Criterion 10: the cask no longer quits or reopens the app, because Homebrew's sandboxed install steps cannot open it and the failure reverted the upgrade; the app relaunches itself. |
| 2026-12-08 | r3 | claude (worker) | Accepted by the owner. |

## Approvals

| Role | Name | Date | Signature |
|------|------|------|-----------|
| Owner | Michele Di Girolamo | 2026-12-08 | Accepted (relayed by the coordinator) |
