# A day of battery measurement on Android

Owning ADR:
[0010 — negligible battery impact on Android](../../adr/0010-negligible-battery-impact-on-android.md).

The 1-hour idle `batterystats` runs (screen on and off) are in
`docs/design/android-power.md`. The target is under 1 % of battery per day
with the earbuds connected and the phone idle, which needs a real day.

## Scope

1. On the owner's Pixel with the released APK and background presence on,
   reset `batterystats`, keep the earbuds connected for about 24 hours of
   normal use.
2. Record OpenBuds' share (`adb shell dumpsys batterystats
   io.github.micheledg.openbuds`: wakeups, CPU time, Bluetooth) following
   "How to measure on a phone with the earbuds" in
   `docs/design/android-power.md`.
3. Add the result to `docs/design/android-power.md` (no device
   identifiers).

## Exit criteria

- The measured daily share is recorded; under 1 % passes ADR 0010
  acceptance, more than that opens a fix item.

## Status

- Claimed by:
- Blockers: needs the owner's phone for a full day.
- Stopped:
