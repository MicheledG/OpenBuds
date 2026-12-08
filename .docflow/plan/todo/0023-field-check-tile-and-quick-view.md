# Field check: tile that reads the earbuds, and the quick view

Owning ADRs: [0021](../../adr/0021-tile-reads-the-earbuds-when-the-shade-opens.md)
and [0022](../../adr/0022-tile-long-press-opens-a-quick-view.md). Only the
owner can run this, on the Pixel with the Liberty Buds 2.

## Steps

1. With Android 0.13.0, earbuds connected, no music playing, wait a minute
   (the controls are let go). Change the mode with a long press on a bud,
   then pull the shade: the tile shows the new mode within a couple of
   seconds.
2. Same with the battery: leave the earbuds in use for a while, pull the
   shade, compare the tile with the app screen.
3. With the Mac's panel open (controls on the Mac), pull the shade: the
   tile shows audio only and the Mac keeps the controls.
4. Long-press the tile: the quick view drops in over the blurred, lightly
   dimmed screen (a stronger dim without blur, e.g. with battery saver on)
   and lifts away on Done or Back;
   change mode, level, Pause when removed and game mode; Open OpenBuds
   opens the main screen; a tap outside closes it.
5. A quick look at the shade does not bring up the connect sheet; the sheet
   still slides up when the earbuds connect.
6. After closing the shade, the Mac can take the controls within about
   15 s (the release is not delayed by a frozen app).

## Exit criteria

- The owner reports the six results; ADRs 0021 and 0022 can be accepted,
  and the open question in ADR 0021 is answered.

## Status

- Claimed by:
- Blockers: needs the owner's Pixel, Mac and earbuds.
- Stopped:
