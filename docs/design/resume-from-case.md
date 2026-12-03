# Resume playback when a bud goes into the case

The earbuds pause playback when a bud leaves the ear ("Pause When Removed")
and resume only when that bud goes back in the ear. If you put it in the case
and keep wearing the other one, playback stays paused. AirPods resume in that
case, and so do both OpenBuds apps (on by default, "Resume Playback" in
Settings).

## The rule

1. **Arm.** A bud signal while both buds are out of the case and media plays
   (or played up to 2 s before), or playback stopping within 10 s of a bud
   signal.
2. **Pause seen.** Playback stops after arming. Some apps keep their audio
   output running for a while after a pause, so the stop may come late; it
   only has to come before the bud reaches the case.
3. **Resume.** Within 2 minutes of arming, the earbuds go from both buds out
   to exactly one bud out (one went into the case, the other is still out),
   the pause was seen and nothing plays: OpenBuds resumes once.
4. **Cancel.** Playback starting again after the pause (you resumed, or
   another app played), both buds going into the case, the link dropping, or
   2 minutes passing. Never during a call or recording that the microphone
   behaviour handles.

The same state machine runs on both platforms: `CaseResume` in
`macos/Sources/OpenBudsKit` and in the Android `model` package, with the same
tests.

## Permission

Resuming presses the play/pause key on macOS, which needs the permission
System Settings calls **Device Control and Data Access** (macOS 27 and later;
**Accessibility** before). When it is off and pausing or resuming media is
on, the panel and Settings show "Permission needed" with a button that opens
Privacy & Security at that list. In the 0.2.2 field check the permission was
off, so the key was never sent. On Android, resuming needs notification
access; Settings shows the hint when it is off.

## Logs

Every step is logged: the bud signal with its bytes, which apps hold the
audio output when it starts or stops, arming, the pause, presence changes,
and the decision with its reason.

- macOS: `log show --predicate 'subsystem == "io.github.micheledg.openbuds" && category == "resume"' --last 10m`
  (or stream it live: `log stream --predicate 'subsystem == "io.github.micheledg.openbuds"'`).
- Android: `adb logcat -s OpenBuds/resume`.

## Signals

| Signal | What we use it for | Confidence |
|---|---|---|
| `01 bc` push | A bud left or entered the ear | Pushed on every in/out-of-ear change (seen in captures); not decoded per bud, so we do not know which bud |
| `01 02` push | A bud went into or out of the case | Pushed on case changes (seen); layout not decoded. The app reads the state after it |
| Bud battery `ff` in the state | That bud is in the case | Confirmed: a bud in the case reports `ff` |
| Firmware pause on removal | Playback stops when a bud leaves the ear | Confirmed by the owner, with Pause When Removed on |
| macOS: CoreAudio process output | Whether media plays on the earbuds (the earbuds must be the default output) | Unverified: some apps keep their output running for a while after a pause. The rule waits for the stop until the bud reaches the case; if the output never stops, nothing resumes and the log says so |
| macOS: Now Playing (MediaRemote) | Would say exactly what plays and whether it is paused | Not used: since macOS 15.4 the framework answers only Apple's own apps |
| Android: audio playback callback and `isMusicActive` | Whether media plays | Likely: the callback fires on every player change; the music stream goes idle shortly after a pause |

"That same bud" is approximated: we cannot tell which bud left the ear, so the
rule fires when one bud goes into the case while the other is still out.

## How it resumes

- **macOS** presses the play/pause media key, which needs the Accessibility
  permission (the same one as pausing media during calls). The key goes to the
  app that owns Now Playing, usually the one that was paused.
- **Android** sends the play media key, which Android delivers to the media
  session that played last. No permission is needed. (Up to 0.4.1 it used
  notification access, which Play Protect blocks for sideloaded apps.)

## Field check

Before starting, on the Mac: OpenBuds 0.3.1 or later (Android 0.4.1), Settings › Earbuds ›
Resume Playback on, no "Permission needed" banner in the panel (otherwise
turn OpenBuds on in Privacy & Security › Device Control and Data Access),
Pause When Removed on in the panel, and the earbuds as the Mac's sound
output. In Terminal, start the log:

    log stream --predicate 'subsystem == "io.github.micheledg.openbuds"'

**Apple Music**

1. Play a song in Music, both buds in your ears.
2. Take the left bud out. The song pauses (the earbuds do this). The log
   shows `armed: bud signal 01 bc …` and, within a few seconds,
   `pause seen`.
3. Within 2 minutes, put the left bud in the case and keep the right one in.
   Within about 2 s the song continues. The log ends with
   `… right still out: resume` and `resumed: play/pause key sent`.

**A browser** (YouTube in Safari or Chrome)

4. Repeat steps 1–3 with a video playing in the browser. Note whether the
   log shows `pause seen`: browsers may keep their audio output open after a
   pause.

**Must not resume**

5. Take a bud out, press play and then pause yourself, then put the bud in
   the case: no resume (`disarmed: playback started again`).
6. Take a bud out, then put both buds in the case: no resume.
7. Take a bud out and wait more than 2 minutes before putting it in the
   case: no resume.

**Android** (Pixel, `adb logcat -s OpenBuds/resume`):
repeat steps 1–3 with YouTube Music.

For any failed step, send the log lines from the attempt.
