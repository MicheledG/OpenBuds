# Mac: findings of a cold review of 0.11.0

Owning ADRs: [0025](../../adr/0025-controls-follow-the-device-in-use.md),
[0008](../../adr/0008-transparency-and-pause-while-the-microphone-is-in-use.md),
[0004](../../adr/0004-macos-menu-bar-app.md).

## Scope

A review of the released app by readers who had not written it, each finding
challenged by a second one. Fixed:

- Connect and Disconnect act on the earbuds, not on another connected
  soundcore device; Connect no longer loops when only such a device is there;
- music paused for a call does not start over a call that goes on after the
  earbuds left, and comes back after calls also with players that release
  their audio output late;
- an open update alert no longer holds up call detection and the hand-over;
- Settings says where the controls are and offers them while another device
  has them;
- VoiceOver reads the present mode on the menu bar item; Command-comma opens
  the OpenBuds settings;
- a copy built from source knows its version.

Left as it is: a call that starts within a few seconds of a pause by hand can
start the music again, when the player still holds its audio output. CoreAudio
does not tell the two apart.

## Exit criteria

- CI is green, including the new Settings renders, which have been looked at.

## Status

- Claimed by: Claude (agent)
- Blockers:
- Stopped:

---

Shipped in pull request #56 (https://github.com/MicheledG/OpenBuds/pull/56).
