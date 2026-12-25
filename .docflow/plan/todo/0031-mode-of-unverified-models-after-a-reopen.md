# The listening mode of unverified models after the channel reopens

Owning ADR: [0007](../../adr/0007-device-profiles-for-soundcore-models.md).

## Scope

The older soundcore models report their listening mode only when it changes.
The apps let the control channel go while nobody uses them, so a mode changed
on the earbuds meanwhile is missed: the apps go on showing the old one, a tap
on it does nothing, and a level change sends the old mode along. Found by a
code review, not seen on hardware; it needs untested controls turned on.

Clearing the mode when the channel reopens is not enough: the mode buttons
start from the last body the earbuds pushed, so they would stay off until the
mode is changed on a bud. Wanted: no mode selected and no level after a
reopen, any mode can be chosen, the first push makes it known again.

## Exit criteria

- Tests on both platforms: after a reopen no mode shows as selected, each
  mode can be sent once, the level waits for a push.

## Status

- Claimed by:
- Blockers: best done with an owner of such a model (item 0005).
- Stopped:
