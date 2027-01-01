# soundcore device profiles — other models, read-only by default

Owning ADR:
[0007 — device profiles for soundcore earbuds](../../adr/0007-device-profiles-for-soundcore-models.md).

## Scope

1. Research which soundcore earbuds share the protocol and what differs
   (`docs/protocol/soundcore-models.md`), crediting OpenSCQ30.
2. Protocol layer on both platforms: profiles, detection (control service
   UUID, Bluetooth name, serial-number model digits), per-profile state and
   push decoding, the per-model write gate. Shared vectors in
   `protocol/test-vectors/profiles/`.
3. Apps: detect the model on connect, decode with its profile, a per-model
   "Enable untested controls for this model" setting with a warning, unknown
   devices read-only.
4. README: tested only on the Liberty Buds 2, supported-models table with
   status, how to contribute a probe log, trademark and non-affiliation note.

## Exit criteria

- ADR 0007 acceptance criteria 1-9 met; CI green on both platforms.
- On the owner's Liberty Buds 2 nothing changes: detected as D1206,
  verified, controls as before.

## Status

- Claimed by: claude (Orca worker), 2026-12-02, branches
  `MicheledG/generalise-earbuds-support` (PR #9, merged) and
  `MicheledG/soundcore-profiles-apps` (PR #10)
- Progress: research, ADR, protocol layer and vectors merged (PR #9). App
  wiring, the per-model setting in both apps, probe masking for other models
  and the README in PR #10.
- Code shipped: PR #9 and PR #10 merged; released in macOS 0.2.x and
  Android 0.2.0.
- Blockers: none. Verifying other models is item 0005.
- Stopped:

---

Shipped in pull requests #9 and #10. Signed off by the owner on 2027-01-01; closed in pull request
#58 (https://github.com/MicheledG/OpenBuds/pull/58).
