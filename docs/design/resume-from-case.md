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

## How the signal is obtained

The apps do not keep the control channel while media plays, so they usually
do not receive the bud push at the moment the bud leaves the ear.

1. Playback that has lasted 5 s: the app reads the state once and lets the
   channel go, unless it was already read since playback started.
2. Playback that lasted at least 5 s stops: the app takes the channel (asking
   for up to 4 s if another device has it) and holds it for 10 s.
3. The first state read is compared with the one read during that playback;
   an older one is not used, as a bud cased before the music would look like
   one that just left the ear and undo a pause by hand. A bud now in the
   case, or a mode that went to Normal (the earbuds switch to Normal by
   themselves when a bud is taken out), counts as the bud signal.
4. A push that arrives while the channel is held counts as before.
5. Once armed, the app holds the channel for 45 s so that it sees the bud
   reach the case.

Limits:

- If the mode was already Normal, only the case shows that a bud was taken
  out: a bud that reaches the case more than 10 s after the pause may not
  resume playback.
- With no screen open, a bud that reaches the case after the 45 s hold is not
  seen, although the rule waits 2 minutes.
- If another device holds the channel at the pause, nothing is read and
  nothing resumes.
- The comparison is with the state read shortly after playback started. If
  another device held the channel then, only a push after the pause counts.
- On Android, without background presence this works only while a screen is
  open.

## Permission

Resuming presses the play/pause key on macOS, which needs the permission
System Settings calls **Device Control and Data Access** (macOS 27 and later;
**Accessibility** before). When it is off and pausing or resuming media is
on, the panel and Settings show "Permission needed" with a button that opens
Privacy & Security at that list. In the 0.2.2 field check the permission was
off, so the key was never sent. Android needs no permission to resume.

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
| `01 bc` push (only while the channel is held) | A bud left or entered the ear | Pushed on every in/out-of-ear change (seen in captures); not decoded per bud, so we do not know which bud |
| `01 02` push (only while the channel is held) | A bud went into or out of the case | Pushed on case changes (seen); layout not decoded. The app reads the state after it |
| Bud battery `ff` in the state | That bud is in the case | Confirmed: a bud in the case reports `ff` |
| Mode in the state after a pause | A bud was taken out if it went to Normal | Depends on the earbuds switching to Normal by themselves; not field checked as a resume signal |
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

Steps are in the field check items of the plan queue
(`.docflow/plan/todo/`). Start the log first; on the Mac:

    log stream --predicate 'subsystem == "io.github.micheledg.openbuds"'

A working attempt shows the bud signal (a push, or "seen in the state after
the pause"), `armed`, `pause seen` and `resume`. Must not resume: playback
started again in between, both buds in the case, or more than 2 minutes. For
any failed step, send the log lines.
