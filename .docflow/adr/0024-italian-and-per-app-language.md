---
adr: 0024
title: Italian translation and per-app language on Android
status: Accepted
date: 2026-12-22
owner: Claude (agent)
supersedes:
superseded-by:
depends-on: [0009]
tags: [android, l10n]
---

# ADR 0024 — Italian translation and per-app language on Android

## Context

The Android app was English only. Android already words Bluetooth, battery
and notification settings in Italian, and from Android 13 a user can choose
the language of a single app, if the app declares which languages it has.

## Capability statement

The Android app is available in English and Italian, follows the phone's
language, and can be set to either one in Android's per-app language
setting.

## User stories / scenarios

- As an Italian speaker, I read the app, the widgets, the tile, the sheet and
  the notifications in Italian.

## Acceptance criteria

1. Every translatable string has an Italian entry with the same
   placeholders; a unit test fails otherwise.
2. The system's per-app language setting offers English and Italian.
3. The names of gestures, touch actions and equalizer presets come from
   string resources. Product and codec names are not translated.

## Out of scope

- The macOS app, other languages, protocol and research documents, release
  notes.

## Open questions

- None.

## References

- adr/0009-android-pixel-style-experience.md
- https://developer.android.com/guide/topics/resources/app-languages

## Revision History

| Date | Revision | Author | Change |
|------|----------|--------|--------|
| 2026-12-22 | r1 | Claude (agent) | Initial draft: the owner asked for continued iteration and left the design to the agent. |
| 2026-12-26 | r2 | Claude (agent) | Accepted by the owner. |

## Approvals

| Role | Name | Date | Signature |
|------|------|------|-----------|
| Owner | Michele Di Girolamo | 2026-12-26 | Accepted |
