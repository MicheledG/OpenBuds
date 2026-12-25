# Field check: control hand-over between the Mac and the phone

Owning ADRs: [0025](../adr/0025-controls-follow-the-device-in-use.md),
[0019](../adr/0019-control-handover-between-devices.md). Only the owner can
run it, on real hardware; never mark it done without the owner's report.

## Steps

Use builds of both apps that include the change of item 0026. Connect the
earbuds to the Mac and the phone, with Stay connected in the background on.
Report anything that flickers or reads as an error.

1. Open the phone app, then the Mac menu. The Mac should say the controls
   are on the phone.
2. Leave the Mac menu open and close the phone app. Within about 15 seconds
   the Mac should show the modes, with no click.
3. Close the Mac menu, play music on the Mac, then open the phone app. The
   modes should appear on the phone while the music keeps playing.
4. Open Mac Settings, click another app, then open the phone app. The phone
   should get the controls.
5. Close the phone app, open and close the Mac menu, then tap the phone tile
   at once. The mode should change within about 10 seconds.
6. Close the app screens. Play music for 10 seconds, take one bud out and
   put it in the case at once. The music should pause, then resume. Try on
   both devices.
7. Close the app screens and start a call. Transparency should come on
   within a few seconds, and your mode should return after the call.
8. In Mac Settings > Devices give the controls to the phone, then open the
   phone app: it should have them. Open the Mac menu and close the phone
   app: the Mac should get them back.

The step numbers under Results refer to the earlier list of steps.

## Results

- 2026-12-08, macOS 0.10.1: step 6 (Give controls to <phone> and Move
  controls here) and step 7 (menu bar icon click opens the panel, and the
  highlight follows it) verified by the owner. Steps 1–5, 8 and 9 still
  need the owner's report.
