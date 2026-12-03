# Verify untested soundcore models

Owning ADR:
[0007 — device profiles for soundcore earbuds](../../adr/0007-device-profiles-for-soundcore-models.md).

Every model other than the Liberty Buds 2 (D1206) is recognised from
public reverse engineering and is read-only by default. A model becomes
verified only with a probe log and a field test from someone who owns it
(`docs/protocol/soundcore-models.md`, "How a model becomes verified").

## Scope

Per model, when an owner contributes:

1. Read their masked `openbuds-probe watch` log (issue template in the
   README); never accept raw captures.
2. Add or correct the profile and its shared vectors in
   `protocol/test-vectors/profiles/`; check the state and push decoding.
3. With the owner, field-test the mode and level writes the way the
   D1206 was tested (`docs/research/probe-plan.md` steps 2 and 2b).
4. Mark the profile verified in both apps and in the README table.

## Exit criteria

- Open-ended: one model at a time. A model is done when it is verified in
  both apps, the vectors pass in CI and the README table says so.

## Status

- Claimed by:
- Blockers: needs owners of other models; none so far.
- Stopped:
