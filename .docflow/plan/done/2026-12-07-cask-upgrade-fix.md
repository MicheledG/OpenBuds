# Homebrew upgrade from 0.9.0 to 0.10.0 fails and reverts

Owning ADR: [0020](../../adr/0020-one-click-updates.md), criterion 10 (revised in r2).

## Scope

- Cask: drop the `open` postflight step and `uninstall quit:`; the
  quarantine step may not fail the install. Homebrew 7 runs install steps
  in a sandbox where `open` cannot launch an app, and the failure reverted
  the upgrade.
- macOS app: the relaunch after an update retries `open` for a few seconds.
- Release macOS 0.10.1, bump the cask, upgrade the owner's Mac with
  `brew upgrade --greedy --cask openbuds` and check that the running app
  relaunches itself.

## Exit criteria

- `brew audit --strict --online` clean; the upgrade from 0.9.0 and from
  0.10.0 completes; CI green; macOS 0.10.1 released.

---

Shipped in pull request #40 (https://github.com/MicheledG/OpenBuds/pull/40) as macOS 0.10.1, with homebrew-tap 9a4500e. ADR 0020 stays Proposed until the owner accepts it.
