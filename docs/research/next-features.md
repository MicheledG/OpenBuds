# What to build next

Written 2026-12-25. It ranks what is left by value to someone who wears the
Liberty Buds 2 every day, and says what each item waits for. Commands and
their sources are in
[soundcore-app-parity.md](soundcore-app-parity.md) and
[the protocol notes](../protocol/soundcore-d1206.md); nothing here has been
sent to real earbuds unless it says so.

## No new command needed

| Feature | Why | State |
|---|---|---|
| Controls that follow the device in use | The earbuds' most frequent annoyance with two devices | Pull request #51, field check in plan item 0016 |
| Listening modes from the app icon, the tile and widgets offered in Settings (Android) | Fastest controls are useless if nobody adds them | Pull request #52 |
| `openbuds://` links (macOS) | Keyboard shortcuts through the Shortcuts app and Raycast, with no shortcut recorder to build | Pull request #52 |
| Wide layout (Android) | A phone on its side and tablets showed one stretched column | Pull request #52 |
| macOS in Italian | Android has it since 0.15.0 | Not started |

## Waits for a field test

In this order. Each write starts from what the earbuds report and is put
back afterwards.

| # | Feature | Read | Write | Confidence | Risk |
|---|---|---|---|---|---|
| 1 | Switch audio to the other device | `0b 02` push | disconnect and reconnect, both confirmed separately | The sequence is untested: probe plan step 6 | Audio moves for a few seconds |
| 2 | Modes the long press steps through | entry 46 | `06 82` + byte | Vendor code; entry read here | Low |
| 3 | Wind noise reduction | `06 01` byte 4 | `06 81` byte 4 | Vendor code and two sibling models | Low |
| 4 | Custom equalizer | entries 11, 12, 52 | `03 8a` | Preset write tried; the curve is probe plan step 7 | Low |
| 5 | Volume limit | entry 39 | `20 82` enabled, dB | Vendor code | Low; a wrong value only makes them quieter |
| 6 | Adaptive noise cancelling | `06 01` byte 3 | `06 81` byte 3 | Vendor code | Low |

Items 2, 3, 5 and 6 can share one session of about ten minutes with the
probe on the Mac once the probe can send them.

## Not worth it now

- **Multipoint off and LDAC**: both restart the link, and LDAC turns the
  second device off on other models. That works against the first item.
- **Hearing test, spatial sound**: a large screen or an effect not confirmed
  on this model, for a setting changed once.
- **Conversation awareness**: the earbuds do not report speech; a phone
  microphone kept open would cost battery and privacy.
- **Telling the other device to let go**: the earbuds have no such message.
  The two apps could talk over the local network, but that needs pairing, a
  permission on both and a listening service. Worth a decision only if the
  field check shows that waiting is not enough.
