# Field check: resume from the case and the menu bar click

Owning ADRs:
[0011 — resume playback when the removed bud goes into the case](../../adr/0011-resume-playback-when-a-bud-goes-into-the-case.md),
[0004 — macOS menu bar app](../../adr/0004-macos-menu-bar-app.md).

Needs the owner's Mac, Pixel and Liberty Buds 2. Steps are in
`docs/design/resume-from-case.md` (Field check).

## Exit criteria

- The owner reports pass or fail for each step, with the app versions and the
  `resume` log lines of any failed attempt.

## Results

- 2026-12-08, macOS 0.10.1: the menu bar icon click verified by the owner
  (step 7 of `0016-field-check-control-handover.md`). The resume-from-case
  steps still need the owner's report.
