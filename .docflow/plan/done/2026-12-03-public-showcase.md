# Public showcase — docflow refresh, hand-off, README, repository polish

Owning ADRs: none (documentation and repository settings only). The
README describes what [0003](../../adr/0003-android-quick-controls.md),
[0004](../../adr/0004-macos-menu-bar-app.md),
[0006](../../adr/0006-homebrew-tap-for-macos.md) and
[0007](../../adr/0007-device-profiles-for-soundcore-models.md) shipped,
without naming them.

## Scope

1. Bring the docflow layout to the current conventions: PR-based rebase
   integration with the CI gate, the merge rule, concurrency guardrails,
   a correct `INDEX.md`, and queue items for the open field work.
2. `docs/HANDOFF.md`: a self-contained briefing to continue the project in
   a new session (state, architecture, protocol, release, secret names,
   open items, conventions). No secret values, no serial numbers.
3. README for visitors: what it is, features per platform, screenshots of
   the latest releases, install, supported models, how it was built,
   disclaimers, contributing, licence.
4. GitHub repository: description, topics, social preview image, clear
   release notes on the latest releases.

## Exit criteria

- PR merged with CI green; README renders on GitHub with every image.
- Repository description, topics and social preview set.

---

Shipped in pull requests #19 (docflow refresh, hand-off) and #23 (README,
screenshots from macOS 0.5.0 and Android 0.6.0, social preview, hand-off
refresh). Repository description, topics, social preview and release notes
are set on GitHub after the merge. No owning ADR.
