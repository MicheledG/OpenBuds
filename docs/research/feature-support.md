# Liberty Buds 2 — what the hardware does vs what the app must add

The target is an AirPods-Pro-like experience on macOS and a
Pixel-Buds-like one on Android. This table maps each wanted feature to the
earbuds' real capability (from the vendor app inventory in
`../devices/d1206-liberty-buds-2.md` and the protocol notes in
`../protocol/soundcore-d1206.md`).

| Feature | On the buds? | OpenBuds work | MVP |
|---|---|---|---|
| Noise cancelling / transparency / off | Yes (ANC off, ANC, Adaptive ANC, Transparency) | Set command (needs capture) | Yes |
| ANC level 1–5 | Yes | Set command (needs capture) | Yes |
| Wind noise reduction | Yes | Toggle | Later |
| Battery left / right / case | Yes, in the state packet | Read and show; poll or listen for updates | Yes |
| Pause on ear removal | **Yes, native** ("Wearing Detection", optical sensor). The buds pause and resume the phone or Mac themselves over AVRCP. | Set it on or off (no readback yet); nothing to emulate | Set it on or off (no readback yet) |
| Conversation awareness (transparency when you speak) | **No.** The vendor app has no "Easy Chat"/speak-to-chat on this model. | Would need app-side voice detection on the phone or Mac microphone — see below | No (experiment later) |
| Equalizer presets / custom EQ | Yes (HearID, presets) | Read preset; write after capture | Later |
| Gaming mode, LDAC, multipoint, touch controls, auto power off, find device | Yes | Settings screen | Later |
| Fit test, firmware update | Yes | Not planned (vendor app) | No |

## Conversation awareness without hardware support

AirPods and Pixel Buds detect the wearer's own voice with an in-ear
voice-pickup sensor; the Liberty Buds 2 do not expose one. An app-side
version would:

- listen on the **phone's or Mac's microphone** (using the earbuds' mic
  would switch Bluetooth to the hands-free profile and drop music quality);
- run voice-activity detection and switch to transparency while speech is
  detected, then restore the previous mode after a few seconds of silence.

Limits: it cannot tell the wearer's voice from people nearby, it needs a
foreground service with microphone access on Android (persistent
notification, battery cost) and microphone permission on macOS, and it
reacts with a delay. It is worth trying as an opt-in experiment once mode
switching works, not as part of the MVP.

## Auto-pause on ear removal

Native on the buds. If Wearing Detection is on, removing a bud pauses media
on whichever device is playing — no app needs to run. OpenBuds sets it on
and off; it cannot show the current value yet, because the earbuds do not
report it in the state. It does not re-implement it.
