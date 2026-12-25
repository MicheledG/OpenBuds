# Field check: language, icon shortcuts and Mac links

Owning ADRs: [0024](../../adr/0024-italian-and-per-app-language.md),
[0009](../../adr/0009-android-pixel-style-experience.md),
[0026](../../adr/0026-links-that-control-the-mac-app.md). Only the owner can
run this, on the Pixel and the Mac with the Liberty Buds 2.

## Steps

1. Pixel, system settings, Languages, OpenBuds: choose the other language.
   The tile, the widgets and the notification follow.
2. Start Find earbuds, then close the app: the earbuds stop beeping within
   a few seconds.
3. Long-press the OpenBuds icon and choose a mode, with the app closed: the
   earbuds change mode within a couple of seconds.
4. On the Mac, run `open openbuds://transparency` and
   `open openbuds://noise-cancelling/3` in Terminal: the mode and the level
   change, and no window opens.
5. Right-click the menu bar icon and choose a mode.

## Exit criteria

- The owner reports the five results.

## Status

- Claimed by:
- Blockers: needs the owner's Pixel, Mac and earbuds.
- Stopped:
