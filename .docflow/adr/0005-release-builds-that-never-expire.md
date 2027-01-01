---
adr: 0005
title: Release builds that never expire, from tags, without paid accounts
status: Implemented
date: 2026-12-02
owner: Michele Di Girolamo
supersedes:
superseded-by:
depends-on: [0003, 0004]
tags: [release, ci]
---

# ADR 0005 — Release builds that never expire, from tags, without paid accounts

## Context

The apps are sideloaded. Free Apple provisioning expires after 7 days and
is not acceptable; there is no paid Apple Developer account. Signing
material must never enter this public repository.

## Capability statement

A tag `android-vX.Y.Z` produces an APK signed with a long-lived
self-managed keystore held only in GitHub Actions secrets; a tag
`macos-vX.Y.Z` produces a zipped macOS app signed with one fixed
self-signed certificate. Both are
attached with SHA-256 checksums to a GitHub Release. Every pull request
builds both apps and runs their unit tests.

## User stories / scenarios

- As the owner, I want to install an update over the previous APK, so that
  I keep settings and do not re-pair.
- As the owner, I want a macOS build that keeps working without renewing
  anything, so that the menu bar item is always there.

## Acceptance criteria

1. Pull requests run Android unit tests + `assembleDebug` and Swift tests +
   app build; both must pass.
2. The Android release job fails if the APK is not signed with the release
   certificate or contains a secret-looking string.
3. The keystore and passwords come only from the secrets
   `ANDROID_KEYSTORE_BASE64`, `ANDROID_KEYSTORE_PASSWORD`,
   `ANDROID_KEY_ALIAS`, `ANDROID_KEY_PASSWORD`.
4. The macOS release is signed with the fixed self-signed release
   certificate (the workflow refuses any other), verified with
   `codesign --verify`, zipped with `ditto`. Builds outside the release
   workflow are ad-hoc signed.
5. `docs/install.md` explains installing each build, including the
   Gatekeeper "Open Anyway" step.

## Out of scope

- Play Store, F-Droid, Mac App Store, notarization.
- A Homebrew tap (later, once releases exist).

## Open questions

- None.

## References

- docs/research/distribution.md

## Revision History

| Date | Revision | Author | Change |
|------|----------|--------|--------|
| 2026-12-02 | r1 | claude (worker) | Initial draft. |
| 2026-12-08 | r2 | claude (worker) | Accepted by the owner. |
| 2027-01-01 | r3 | claude (DevOps) | Releases are signed with one fixed self-signed certificate (see ADR 0020), no longer ad-hoc. Implemented: the owner signed off the exit criteria of the work item. |

## Approvals

| Role | Name | Date | Signature |
|------|------|------|-----------|
| Owner | Michele Di Girolamo | 2026-12-08 | Accepted (relayed by the coordinator) |
