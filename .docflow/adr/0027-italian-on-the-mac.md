---
adr: 0027
title: Italian translation of the Mac app
status: Accepted
date: 2026-12-25
owner: Claude (agent)
supersedes:
superseded-by:
depends-on: [0004, 0024]
tags: [macos, l10n]
---

# ADR 0027 — Italian translation of the Mac app

## Context

The Mac app was English only, while the Android app is available in English
and Italian. macOS picks an app's language from the system's list, and lets
a user choose it per app, from the localizations the bundle declares. The app
is a Swift package assembled by a script, with no Xcode project, so string
catalogs are not available.

## Capability statement

The Mac app is available in English and Italian, follows the Mac's language,
and can be set to either one in the per-app language setting of macOS. It
words things as the Android app does.

## User stories / scenarios

- As an Italian speaker, I read the panel, Settings, the menu, the alerts and
  the connection errors in Italian.

## Acceptance criteria

1. Every user-visible text in the code has an Italian entry with the same
   placeholders, and no entry is unused; a unit test fails otherwise.
2. The bundle declares English and Italian, including the Bluetooth
   permission's explanation.
3. Product names, log messages and the probe tool are not translated.
4. The panel and the Settings window keep their widths in Italian.

## Out of scope

- Other languages, documentation, release notes, the names of system error
  codes.

## Open questions

- None.

## References

- adr/0004-macos-menu-bar-app.md
- adr/0024-italian-and-per-app-language.md

## Revision History

| Date | Revision | Author | Change |
|------|----------|--------|--------|
| 2026-12-25 | r1 | Claude (agent) | Initial draft. |
| 2026-12-26 | r2 | Claude (agent) | Accepted by the owner. |

## Approvals

| Role | Name | Date | Signature |
|------|------|------|-----------|
| Owner | Michele Di Girolamo | 2026-12-26 | Accepted |
