# Field session: the untested settings

Owning ADRs: [0012](../../adr/0012-earbud-settings-beyond-listening-mode.md),
[0015](../../adr/0015-custom-equalizer.md). Only the owner can run this, on
the Mac with the Liberty Buds 2.

## Steps

1. Probe plan step 8 (`docs/research/probe-plan.md`): the dry run, then
   `swift run openbuds-probe session --allow-write`.
2. Send back the report it prints.

## Exit criteria

- The report is in the probe plan and the protocol notes.
- Each setting that was read back, noticed and put back gets its own plan
  item for the apps; the custom equalizer is turned on (item 0012, step 2).

## Status

- Claimed by:
- Blockers: needs the owner's Mac and earbuds.
- Stopped:
