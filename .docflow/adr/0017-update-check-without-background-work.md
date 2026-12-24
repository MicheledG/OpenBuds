---
adr: 0017
title: Update check on Android without background work
status: Accepted
date: 2026-12-04
owner: Michele Di Girolamo
supersedes:
superseded-by:
depends-on: [0003, 0005, 0010]
tags: [android, macos, releases, battery]
---

# ADR 0017 — Update check on Android without background work

## Context

The Android app is sideloaded from GitHub Releases, so nothing tells the
owner that a newer version exists. The macOS app already has "Check for
Updates…" (adr/0004-macos-menu-bar-app.md criterion 8) and Homebrew. Battery
comes first on Android (adr/0010-negligible-battery-impact-on-android.md): no
WorkManager, alarms, jobs or polling. Until now the Android app had no
network access at all.

## Capability statement

The Android app reads the project's GitHub releases only when its screen
opens (at most once every six hours, cached) or when the user taps "Check for
updates" in Settings. It compares the newest published `android-v` release
with the installed version and, when newer, shows a dismissible banner on the
main screen with the version and a link straight to the signed
APK. The APK opens in the browser; the app does not install packages itself.

## User stories / scenarios

- As the owner, I want to see that a new version is out when I open the app,
  so that I do not have to watch the releases page.
- As the owner, I want the download link to be the right APK, so that I do
  not pick the macOS zip by mistake.
- As the owner, I want no background work for this, so that battery is not
  spent on it.

## Acceptance criteria

1. The source is `https://api.github.com/repos/MicheledG/OpenBuds/releases`
   unauthenticated; only tags `android-vX.Y.Z` count, drafts and prereleases
   are ignored, versions compare numerically per component.
2. The automatic check runs only when the main screen resumes, and only when
   the last successful or rate-limited check is six hours old or more.
   No WorkManager, AlarmManager, JobScheduler or service is used for it.
3. The download link is the release's `.apk` asset URL; without one, the
   release page.
4. The banner shows the version and at most 160 characters of release
   notes, with Download and Not now; Not now hides it for that version only.
5. Settings shows the installed version, the latest known version and the
   result of the last check (up to date, available, rate limited, offline),
   with "Check for updates" and, when newer, "Download X".
6. Offline and rate limits (HTTP 403/429) are handled quietly: no error
   dialogs; a rate limit waits the full interval.
7. The only new permission is `INTERNET`; `REQUEST_INSTALL_PACKAGES` is not
   requested (installing stays with the browser and the system installer).

## Out of scope

- Installing the APK from inside the app.
- macOS: its existing manual check and Homebrew already cover it; no change.

## Open questions

- None.

## References

- adr/0010-negligible-battery-impact-on-android.md
- adr/0005-release-builds-that-never-expire.md

## Revision History

| Date | Revision | Author | Change |
|------|----------|--------|--------|
| 2026-12-04 | r1 | claude (worker) | Initial draft. |
| 2026-12-08 | r2 | claude (worker) | Accepted by the owner. |
| 2026-12-24 | r3 | Claude (agent) | The banner no longer shows release notes: they were installation instructions for developers. Design left to the agent; not reviewed by the owner. |

## Approvals

| Role | Name | Date | Signature |
|------|------|------|-----------|
| Owner | Michele Di Girolamo | 2026-12-08 | Accepted (relayed by the coordinator) |
