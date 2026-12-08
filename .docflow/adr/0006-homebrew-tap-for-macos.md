---
adr: 0006
title: Homebrew tap for the macOS app, bumped by the release workflow
status: Accepted
date: 2026-12-02
owner: Michele Di Girolamo
supersedes:
superseded-by:
depends-on: [0005]
tags: [release, macos, distribution]
---

# ADR 0006 — Homebrew tap for the macOS app, bumped by the release workflow

## Context

adr/0005-release-builds-that-never-expire.md publishes an ad-hoc signed
macOS zip on each `macos-vX.Y.Z` tag and left a Homebrew tap for later.
Downloading, unzipping and moving the app by hand on every release is the
slowest part of updating, and the owner's workstation is managed with a
Brewfile. The official homebrew-cask repository does not accept
unnotarized apps from a single maintainer, so the cask lives in a personal
tap.

## Capability statement

The public repository `MicheledG/homebrew-tap` holds `Casks/openbuds.rb`,
which installs the macOS release zip. When the macOS release workflow has
published a release, it rewrites the cask's `version` and `sha256` and
pushes the change to the tap with a deploy key that can write to the tap
and nothing else.

## User stories / scenarios

- As the owner, I want `brew upgrade --cask openbuds` to install the latest
  macOS release, so that updates take one command.
- As the owner, I want the cask to follow each release without manual
  edits, so that the tap never lags behind GitHub Releases.

## Acceptance criteria

1. `brew audit --cask --strict --online micheledg/tap/openbuds` and
   `brew style` pass on the tap.
2. The cask declares the app's minimum macOS (14), a `livecheck` on GitHub
   releases matching `macos-v` tags, a `zap` of the app's preferences, and
   caveats with the Gatekeeper first-launch step.
3. The cask does not use the deprecated `--no-quarantine` route.
4. The macOS release workflow, after publishing, updates the cask's
   `version` and `sha256` from the zip it built and pushes to the tap's
   `main`; it fails if either field was not rewritten and does nothing if
   the cask already matches.
5. The tap is written only through the deploy key in the secret
   `HOMEBREW_TAP_DEPLOY_KEY`; the private key is never printed or
   committed.
6. `docs/install.md` documents installing and upgrading with Homebrew.

## Out of scope

- Submitting to the official homebrew-cask repository.
- Android distribution.

## Open questions

- None.

## References

- adr/0005-release-builds-that-never-expire.md
- https://github.com/MicheledG/homebrew-tap

## Revision History

| Date | Revision | Author | Change |
|------|----------|--------|--------|
| 2026-12-02 | r1 | claude (worker) | Initial draft. |
| 2026-12-08 | r2 | claude (worker) | Accepted by the owner. |

## Approvals

| Role | Name | Date | Signature |
|------|------|------|-----------|
| Owner | Michele Di Girolamo | 2026-12-08 | Accepted (relayed by the coordinator) |
