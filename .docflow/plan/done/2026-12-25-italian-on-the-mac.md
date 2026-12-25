# Italian on the Mac

Owning ADR: [0027](../../adr/0027-italian-on-the-mac.md).

## Scope

The Mac app's texts in Italian, worded as on Android: a string table, the
bundle's declared localizations, a test that keeps the table complete, and
Italian snapshot renders.

## Exit criteria

- CI is green on the pull request, including the Italian renders, which have
  been looked at for text that does not fit.
- The owner accepts or changes the ADR.

## Status

- Claimed by: Claude (agent)
- Blockers:
- Stopped:

---

Shipped in pull request #53 (https://github.com/MicheledG/OpenBuds/pull/53), released as macOS 0.11.0. The Italian renders from CI were looked at. ADR 0027 stays Proposed until the owner accepts it.
