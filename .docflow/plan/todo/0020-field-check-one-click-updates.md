# Field check: one-click updates

Owning ADR: [0020](../../adr/0020-one-click-updates.md), criterion 11 and the
macOS relaunch criteria. Only the owner can run this, on his devices.

## Steps

1. Pixel (Android 16): install Android 0.11.0 by hand once. When the next
   release is out, tap "Update now" and count the taps until the new
   version runs, including "Install unknown apps". Note whether OpenBuds
   reopens by itself.
2. Repeat on the release after that and count again (expected: one tap,
   or none with "Install updates automatically" on Wi-Fi).
3. Mac: on 0.10.0, use "Check for Updates…" → "Update Now" for the next
   release; the app should reopen with the panel as it was.
4. Mac: `brew upgrade --greedy --cask openbuds` should quit and reopen
   OpenBuds; a manual copy of a newer `OpenBuds.app` over the old one
   should make the running app relaunch within a few seconds, but not
   during a call.

## Exit criteria

- The owner reports the tap counts and the four results; ADR 0020's open
  question is answered.
