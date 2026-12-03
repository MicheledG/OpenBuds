# Resume playback when a bud goes into the case

The earbuds pause playback when a bud leaves the ear ("Pause When Removed")
and resume only when that bud goes back in the ear. If you put it in the case
and keep wearing the other one, playback stays paused. AirPods resume in that
case, and so do both OpenBuds apps (on by default, "Resume Playback" in
Settings).

## The rule

1. **Arm.** Playback stops within 3 s of a bud signal while both buds are out
   of the case.
2. **Resume.** Within 2 minutes, the earbuds go from both buds out to exactly
   one bud out (one went into the case, the other is still out). If nothing
   is playing at that moment, OpenBuds resumes once.
3. **Cancel.** Playback starting again (you resumed, or another app played),
   both buds going into the case, the link dropping, or 2 minutes passing.
   Never during a call or recording that the microphone behaviour handles.

The same state machine runs on both platforms: `CaseResume` in
`macos/Sources/OpenBudsKit` and in the Android `model` package, with the same
tests.

## Signals

| Signal | What we use it for | Confidence |
|---|---|---|
| `01 bc` push | A bud left or entered the ear | Pushed on every in/out-of-ear change (seen in captures); not decoded per bud, so we do not know which bud |
| `01 02` push | A bud went into or out of the case | Pushed on case changes (seen); layout not decoded. The app reads the state after it |
| Bud battery `ff` in the state | That bud is in the case | Confirmed: a bud in the case reports `ff` |
| Firmware pause on removal | Playback stops when a bud leaves the ear | Confirmed by the owner, with Pause When Removed on |
| macOS: CoreAudio process output | Whether media plays on the earbuds (the earbuds must be the default output) | Unverified: some apps keep their output running for a while after a pause; then the pause is missed and nothing resumes |
| Android: audio playback callback and `isMusicActive` | Whether media plays | Likely: the callback fires on every player change; the music stream goes idle shortly after a pause |

"That same bud" is approximated: we cannot tell which bud left the ear, so the
rule fires when one bud goes into the case while the other is still out.

## How it resumes

- **macOS** presses the play/pause media key, which needs the Accessibility
  permission (the same one as pausing media during calls). The key goes to the
  app that owns Now Playing, usually the one that was paused.
- **Android** plays the most recent paused media session. That needs
  notification access (the same as pausing media during calls); without it,
  nothing resumes.

## Field check

With Pause When Removed on and Resume Playback on (and on macOS, the
Accessibility permission):

1. Play music in Music or Spotify (macOS) or YouTube Music (Android) on the
   earbuds, both buds in your ears.
2. Take the left bud out. Playback pauses (the earbuds do this).
3. Within 2 minutes, put the left bud in the case and close nothing; keep the
   right bud in. Playback should resume within about 2 s.
4. Repeat, but press play and pause yourself between steps 2 and 3: it must
   not resume.
5. Repeat, but put both buds in the case: it must not resume.

Report which app was playing and whether step 3 resumed. If it did not on
macOS, the app probably kept its audio output running after the pause.
