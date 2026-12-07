# One-click updates on both apps

Owning ADR: [0020](../../adr/0020-one-click-updates.md), written by this item.

## Scope

- Android: "Update now" in the banner and Settings; download, SHA-256 check
  and `PackageInstaller` session inside the app; "Install unknown apps"
  flow that resumes; "Install updates automatically" on app open and Wi-Fi.
- macOS: built-in updater (zip, SHA-256, designated requirement, swap,
  relaunch), "Update Now" in the update alert, "Install Updates
  Automatically", relaunch when the bundle changes on disk, never during a
  call, panel reopened.
- Homebrew cask: `auto_updates true`, `uninstall quit:`, reopen after
  install; `brew audit --strict` clean.

## Exit criteria

- ADR 0020 criteria 1–10 hold; unit tests for the release parsing.
- CI green; Android 0.11.0 and macOS 0.10.0 released, cask bumped.
- Criterion 11 is its own field-check item for the owner.

---

Shipped in pull request #39 (https://github.com/MicheledG/OpenBuds/pull/39) as Android 0.11.0 and macOS 0.10.0, with the Homebrew cask quitting and reopening the app and declaring auto_updates. ADR 0020 stays Proposed until the owner accepts it; criterion 11 (tap counts on the Pixel) is field-check item 0020.
