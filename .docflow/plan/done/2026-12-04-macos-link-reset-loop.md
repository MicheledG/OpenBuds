# macOS: stop the automatic link reset loop

Owning ADR: [0004](../../adr/0004-macos-menu-bar-app.md) (criterion 10,
added by this item).

## Problem

Field report on macOS 0.5.0: with the menu bar app running, the Liberty
Buds 2 connected and disconnected every one to two minutes, and the menu
showed "Timed out while opening the control channel". Quitting the app
stopped it at once; the phone and the audio switch were not involved.

Cause: after a channel-open timeout the next open reset the link (close and
reopen the baseband connection), and failed opens were retried for ever
(2 s, 5 s, 15 s, then every 60 s). A reset that did not unstick the channel
timed out again, so every retry bounced the link again.

## Scope

- macOS: a pure `LinkRecovery` policy in `OpenBudsKit`: at most one
  automatic link reset until the user presses Connect or Refresh, at most
  three plain retries, then wait for the user. `BudsController` uses it.
- Android: checked, no change. It never resets the link and does not retry
  a failed open on its own; it opens once per connect event.

## Exit criteria

- ADR 0004 criterion 10 holds; `LinkRecoveryTests` cover it, including a
  channel that always times out.
- CI green, macOS 0.5.1 released and the Homebrew cask bumped.

---

Shipped in pull request #33 (https://github.com/MicheledG/OpenBuds/pull/33) as macOS 0.5.1. The owning ADR 0004 stays Proposed until the owner accepts it.
