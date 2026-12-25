# One field session for the untested settings: the tool

Owning ADRs: [0012](../../adr/0012-earbud-settings-beyond-listening-mode.md),
[0015](../../adr/0015-custom-equalizer.md).

## Scope

`openbuds-probe session`: tries the writes nobody has sent to the Liberty
Buds 2 yet, one at a time and each with its undo, asks what the wearer
notices and prints a report. The writes are refused outside such a session.

## Exit criteria

- Tests cover each write and its undo, and the refusal outside a session.
- CI is green. The session itself is plan item 0030.

## Status

- Claimed by: Claude (agent)
- Blockers:
- Stopped:

---

Shipped in pull request #54 (https://github.com/MicheledG/OpenBuds/pull/54).
