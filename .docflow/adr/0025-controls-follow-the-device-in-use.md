---
adr: 0025
title: Controls follow the device in use — hold the channel briefly, ask again while wanted
status: Accepted
date: 2026-12-25
owner: Michele Di Girolamo
supersedes: [0019]
superseded-by:
depends-on: [0003, 0004, 0018]
tags: [android, macos, bluetooth, reliability, multipoint]
---

# ADR 0025 — Controls follow the device in use

## Context

The earbuds serve one control channel at a time and never tell the holder
that another device wants it. The rules of
adr/0019-control-handover-between-devices.md share it by holding it only
while it is used and trying once per trigger.

On 2026-12-25 the owner reported that moving between devices still has
problems. Reading the code (not a field test) shows these causes:

- the channel was held for as long as audio played, so music or a browser
  tab kept it for hours;
- it was held for the whole of a call or recording;
- it was held while the macOS Settings window was open, also behind other
  apps;
- a device that was refused tried once and stopped, so the controls did not
  move when the holder let go.

This decision replaces adr/0019. What it does not change is
carried over below.

## Capability statement

Each app holds the control channel only while someone uses it on that
device, and while someone wants it there and another device has it, asks
again quietly until that device lets go. Nothing is asked when nobody wants
it.

**Uses.** The channel is taken for these and then let go:

| Use | Held after it opens | Asked for, with no screen open, up to |
|---|---|---|
| A screen is open (macOS: the panel, or the Settings window while the app is in front; Android: the app, the quick view, the connect sheet, the open shade) | while open, then 5 s | while open |
| A user action (a control, the tile, a widget, a notification button, Take control here) | 5 s | 12 s |
| The earbuds' audio link comes up here | 5 s | 25 s |
| Android: the overall battery level the system reports changes, so that low battery alerts and the notification keep up | 5 s | 25 s |
| A call or recording starts or ends (Transparency during calls on) | 12 s | 20 s |
| Playback has gone on for 5 s and the state was not read since it started (Resume playback on) | 5 s | 25 s |
| Playback that lasted at least 5 s stops (Resume playback on) | 10 s | 4 s |
| A bud left the ear around that pause | 45 s from then | — (already held) |

Playback and a call in progress do not keep the channel.

**Asking again.** After a refusal or a lost channel the app retries after
1, 2, 3, then every 4 seconds, and every 8 seconds after more than 16
failures in a row. An answer from the earbuds, a new user action or a newly
opened screen starts the count again. A retry does not change what is on
screen.

**Refused.** With the audio link up the app shows audio only, as a good
state: "Connected · controls on <name>" or "… on another device", with
"The controls move here as soon as that device stops using them." and Take control
here. The name comes from the last device list read here: the one other
connected device, else the one other remembered device. A refusal that
nobody is watching (no screen open, no request by the user) keeps the last
values on screen instead, as Connected.

**Given away.** "Give controls to <device>" lets the channel go at once.
Only a use of OpenBuds here takes it back: a user action, opening the macOS
panel, or a new visit to the Android app (the app, quick view or connect
sheet, not the shade and not a screen that left and came straight back). The
link going down also clears it. A call never takes it back.

**Stuck link.** The link reset stays a user action, folded under
Troubleshooting. It is offered only when the user asked, at least 8 attempts
in a row have failed and no other connected device is in the last list read.

The rules live in one pure type per platform (`ControlSession`). The state
matrix is in `docs/design/control-handover.md`.

## Trade-offs

- **Resume from the case** (adr/0011) no longer sees the earbuds' pushes
  during playback. It depends on opening the channel right after the pause
  and on the earbuds switching the mode to Normal when a bud leaves the ear.
  If the mode was already Normal, a bud that reaches the case more than 10 s
  after the pause may not resume playback. Another device holding the
  channel at the pause also prevents it. The state is read once shortly
  after playback starts, so that a bud cased before the music is not taken
  for one that just left the ear.
- The channel stays at most 45 s for a removed bud, so with no screen open a
  bud that reaches the case later than that is not seen, although the resume
  rule itself waits 2 minutes.
- **Android without background presence**: the automatic parts that follow
  calls and playback only work while a screen is open (or while the hosting
  service is still running).
- Each use after the channel was let go costs one open, about a second.
- While a screen is open and another device keeps the channel, the app keeps
  attempting to open it.

## User stories / scenarios

- As the owner playing music on my Mac, I want to change the mode from my
  phone without touching the Mac.
- As the owner, I want an open app to get the controls by itself as soon as
  the other device stops using them.
- As the owner, I want controls held elsewhere to read as a normal state,
  not as an error.

## Acceptance criteria

Tests named below are in `ControlSessionTests` (macOS) and
`ControlSessionTest` (Android) unless another class is given.

1. An open screen keeps the channel; closing the last one lets it go 5 s
   later. `testThePanelTakesTheChannelAndLetsItGoAfterTheLinger`.
2. Playback and calls do not hold the channel: a device that only plays
   audio leaves the controls to the other.
   `testMusicOnTheMacLeavesTheControlsToThePhone` (Android:
   `aMacThatOnlyPlaysLeavesTheControlsToThePhone`).
3. A call or recording takes the channel at its start and at its end, long
   enough for the mode change, then lets it go.
   `testACallTakesItAtBothEndsForTheModeChange`. Putting the earlier mode
   back happens only if the mode read then is still Transparency. No test on
   Android's controller path.
4. A screen that was refused asks again quietly, slows down, and stops when
   it closes. `testAnOpenPanelAsksAgainQuietlyAndSlowsDown`,
   `testAChannelThatOpensButNeverAnswersSlowsDown`.
5. With no screen open, asking ends with the window of the use; a lost
   channel is not reopened; an open that cannot work is not repeated.
   `testARefusalWithNobodyLookingEndsWithTheWindow`,
   `testALostChannelWithNobodyLookingStaysClosed`,
   `testAClaimThatCannotStartIsNotRepeated`.
6. An open screen gets the controls when the other device closes its own,
   without a tap. `testTheControlsMoveToTheOpenAppWhenTheOtherOneCloses`.
7. An action right after the other device was used succeeds once that
   device's 5 s are over.
   `testATileTapRightAfterTheMacWasUsedWaitsForItsLinger`. An action that
   cannot run within 12 s is dropped, not run later (no test).
8. Two devices that connect at once are both read, one after the other, and
   neither keeps the channel.
   `testBothDevicesConnectingAtOnceAreReadOneAfterTheOther`,
   `testTheReadAfterTheLinkComesUpLetsGoALingerAfterItOpens`.
9. After a pause the channel is taken; if a bud left the ear it stays up to
   45 s. A bud in the case, or a mode that went to Normal, counts as the
   missed signal. `testARemovedBudHoldsTheChannelUntilItCanReachTheCase`;
   `CaseResumeTests` / `CaseResumeTest`:
   `testAStateReadAfterThePauseTellsWhetherABudLeftTheEar`,
   `testAMissedSignalSeenInTheNextStateStillResumes`. Only a state read
   during that playback is compared, so a pause by hand is not undone
   (Android `aBudCasedBeforeTheMusicDoesNotUndoAManualPause`,
   `aBudCasedAroundThePauseResumesTheMusic`; macOS no test).
10. The user's attempt shows "Taking control…"; quiet retries show nothing
    and do not switch the screen to Connecting.
    `testTheUsersRequestShowsOnceAndItsExplanationStaysThroughTheRepeats`,
    `testAUserWhoAsksDuringAQuietRepeatSeesIt`,
    `testAnOldRequestDoesNotComeBackOnTheNextVisit`. An automatic attempt that
    fails is not shown as an error, and a refusal nobody is watching keeps the
    last values (no test).
11. Given away: the channel goes at once, an open still under way closes
    when it lands, and only a use here takes it back; a waiting device gets
    it. `testGivingTheControlsAwayLetsGoAtOnceUntilTheAppIsUsedAgain`,
    `testTheDeviceThatWaitsGetsTheControlsGivenAway`,
    `testMoveControlsHereAfterGivingThemAway`,
    `testAnOpenThatLandsAfterGivingTheControlsAwayLetsGoAtOnce`.
12. The audio link going down forgets everything; macOS also lets go when
    the Mac sleeps and, with a window still shown, asks again on wake.
    `testTheLinkGoingDownForgetsEverything` (sleep and wake: no test).
13. Whatever happened before, the one device in use ends up with the
    controls, never two devices hold them, and nobody holds them a while
    after use ends. `testTheControlsAlwaysFollowTheDeviceInUse` (randomised,
    two devices).
14. Only actions that act are offered, with the same names on both apps, and
    the link reset only as described above. `StatusActionsTest` (Android),
    `PanelActionsTests` (macOS).
15. One source of truth per app: `ControlSession` and the state read back
    drive every view. When the controls are not here the controls are
    disabled, the values are labelled as the last ones read, and "given
    away" and "held here" never show together.

## Out of scope

- Telling the holder that another device wants the controls: the earbuds
  give no signal, and the apps share no channel of their own (no account, no
  server, no local network pairing).
- Moving the channel by multipoint commands; those need the channel.
- Asking for the channel when nobody wants it (no background polling;
  adr/0010 and adr/0018 stand).

## Open questions

- How this behaves on real earbuds: field check
  `plan/todo/0016-field-check-control-handover.md`.
- Does a refused open always mean that another device holds the channel?
- Does repeated asking have a visible battery or audio cost?

## References

- adr/0019-control-handover-between-devices.md (superseded by this ADR).
- adr/0011-resume-playback-when-a-bud-goes-into-the-case.md
- adr/0018-controls-lost-shows-audio-only.md
- `docs/design/control-handover.md`, `docs/design/resume-from-case.md`

## Revision History

| Date | Revision | Author | Change |
|------|----------|--------|--------|
| 2026-12-25 | r1 | claude (worker) | Initial draft, from the owner's report and a code reading. |
| 2026-12-26 | r2 | Claude (agent) | Accepted by the owner. |

## Approvals

| Role | Name | Date | Signature |
|------|------|------|-----------|
| Owner | Michele Di Girolamo | 2026-12-26 | Accepted |
