---
adr: 0002
title: Implement the earbud protocol natively per platform with shared test vectors
status: Implemented
date: 2026-12-02
owner: Michele Di Girolamo
supersedes:
superseded-by:
depends-on: [0001]
tags: [protocol, architecture]
---

# ADR 0002 — Implement the earbud protocol natively per platform with shared test vectors

## Context

The README promised "a shared core" and the conventions mention a Rust core.
The research (`docs/research/prior-art.md`) shows the soundcore framing is
small (5-byte direction, 2-byte command, 2-byte length, body, additive
checksum) and that the Liberty Buds 2 answers with a TLV state packet that
no existing library parses. A Rust core shared through UniFFI would add the
Rust toolchain, the Android NDK and a static library in the macOS build for
roughly 200 lines of protocol code per language.

## Capability statement

OpenBuds encodes and decodes the earbud protocol in Kotlin for Android and in
Swift for macOS. Both implementations are checked against one set of packet
test vectors stored in the repository, so a protocol change is made once in
the vectors and must pass on both platforms.

## User stories / scenarios

- As the maintainer, I want to build each app with only its platform's
  standard toolchain, so that CI and local builds stay simple.
- As a contributor adding a device, I want one file of example packets that
  both apps must decode identically, so that the platforms do not drift.

## Acceptance criteria

1. `protocol/test-vectors/*.json` holds packets (hex) with their expected
   decoded meaning; identifiers in them are fake.
2. The Kotlin unit tests and the Swift unit tests both load every vector and
   pass.
3. Framing, checksum and TLV parsing exist once per platform, with the
   OpenSCQ30 attribution in the file header.
4. Unknown TLV types are skipped by length on both platforms (vector with an
   extra type proves it).

## Out of scope

- Supporting soundcore models other than the Liberty Buds 2.
- A Rust core. If more models are added later, revisit by superseding this
  ADR (OpenSCQ30 as a library is the likely option).

## Open questions

- None.

## References

- docs/research/prior-art.md
- docs/protocol/soundcore-d1206.md
- https://github.com/Oppzippy/OpenSCQ30

## Revision History

| Date | Revision | Author | Change |
|------|----------|--------|--------|
| 2026-12-02 | r1 | claude (worker) | Initial draft. |
| 2026-12-08 | r2 | claude (worker) | Accepted by the owner. |
| 2027-01-01 | r3 | claude (DevOps) | Implemented: the owner signed off the exit criteria of the work item. |

## Approvals

| Role | Name | Date | Signature |
|------|------|------|-----------|
| Owner | Michele Di Girolamo | 2026-12-08 | Accepted (relayed by the coordinator) |
