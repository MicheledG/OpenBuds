# Field check: control hand-over between the Mac and the phone

Owning ADR: [0019](../adr/0019-control-handover-between-devices.md). Only
the owner can run it, on real hardware; never mark it done without the
owner's report.

## Steps

1. Earbuds connected to both the Mac (macOS 0.7.0) and the phone (Android
   0.8.0). Open the Android app: battery and modes show.
2. Open the Mac panel while the Android app is on screen: the panel shows
   "Connected · controls on <phone>" calmly, no timeout text, no flicker.
3. Close the Android app (home button), wait 15 s, press Take control
   here on the Mac: battery and modes show on the Mac.
4. With the Mac panel closed for 15 s, tap the Android tile: the mode
   changes.
5. Play music on the Mac, open the Android app: audio only until the Mac's
   music has been stopped for a minute; Take control here then works.
6. In Mac Settings > Devices, press "Give controls to <phone>", then open
   the Android app: battery and modes show there, and both keep audio.
   Press "Move controls here" on the Mac after closing the Android app.
7. With the earbuds not connected, click the menu bar icon: the panel
   opens with Connect. The icon stays highlighted while the panel is open
   and clears when it closes, by a second click or a click outside.
8. On Android, with the earbuds in the closed case, open the case and tap
   Connect once: the app ends on Connected without a second tap.
9. Report anything that loops, flickers or reads as an error.

## Results

- 2026-12-08, macOS 0.10.1: step 6 (Give controls to <phone> and Move
  controls here) and step 7 (menu bar icon click opens the panel, and the
  highlight follows it) verified by the owner. Steps 1–5, 8 and 9 still
  need the owner's report.
