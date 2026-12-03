# Fixes from the macOS 0.2.2 field check: menu click and resume from the case

Owning ADRs:
[0004 — macOS menu bar app](../../adr/0004-macos-menu-bar-app.md) (criteria 7–8),
[0011 — resume playback when the removed bud goes into the case](../../adr/0011-resume-playback-when-a-bud-goes-into-the-case.md).

Michele's field check of macOS 0.2.2 found two problems.

## Scope

1. After a right-click (menu shown and dismissed), the next left click on the
   menu bar item did not open the panel. Fix the click handling so any left
   click after the menu opens the panel, and closing by a click outside, Esc
   or the menu leaves no stale state. Test the sequence left, left, right,
   dismiss, left.
2. Resume from the case did not work. On this Mac OpenBuds' Accessibility
   permission is off, so the play key was never sent. Show the missing
   permission in the panel and in Settings with a way to fix it, log every
   rule step (subsystem `io.github.micheledg.openbuds`, category `resume`;
   Android tag `OpenBuds/resume`), and make the rule tolerate apps whose
   audio output keeps running after a pause. Same rule changes on Android.
3. Exact field-test steps for Michele with Apple Music and a browser.

## Exit criteria

- CI green; `macos-v0.2.3` and the matching Android release published; the
  tap at 0.2.3; installed and relaunched on the owner's Mac.
- The hardware field check is a separate queue item
  (`0010-resume-from-case-field-check.md`).

---

Shipped in PR #25 (macos-v0.2.3 and the matching Android release). ADR 0011
and ADR 0004 stay Proposed until the owner accepts them; the hardware check
is plan item 0010.
