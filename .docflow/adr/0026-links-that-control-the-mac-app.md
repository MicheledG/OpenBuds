---
adr: 0026
title: Links that control the Mac app — openbuds:// for shortcuts and automations
status: Accepted
date: 2026-12-25
owner: Claude (agent)
supersedes:
superseded-by:
depends-on: [0004, 0025]
tags: [macos, automation]
---

# ADR 0026 — Links that control the Mac app

## Context

On the Mac the listening mode takes two clicks: the icon, then the mode.
People who work from the keyboard use the Shortcuts app, Raycast or a
script. A shortcut recorder inside OpenBuds would serve only the keyboard,
and actions for the Shortcuts app need metadata that a Swift package build
without an Xcode project does not produce.

## Capability statement

The macOS app answers a small, stable set of `openbuds://` links, each doing
what one control of the menu does.

| Link | Action |
|---|---|
| `openbuds://noise-cancelling` | Noise cancelling |
| `openbuds://noise-cancelling/<1-5>` | Noise cancelling at that level |
| `openbuds://transparency` | Transparency |
| `openbuds://off` | Off |
| `openbuds://next-mode` | The next mode the model has |
| `openbuds://connect` | Connect, or take the controls here |
| `openbuds://panel` | Open the panel |

A link counts as the user acting on this Mac, so it takes the controls as a
click does (adr/0025-controls-follow-the-device-in-use.md).

## User stories / scenarios

- As someone at the keyboard, I press one shortcut to hear the room and
  another to go back to noise cancelling.

## Acceptance criteria

1. Each link in the table does its action; any other link does nothing.
   `AppLinkTests`.
2. A link sends nothing the menu could not send: the write policy and the
   untested-controls setting apply. Same code path as the menu.
3. No window opens, except for `openbuds://panel`.
4. The links are documented in `docs/install.md`.

## Out of scope

- Reading the state from outside, settings of the earbuds, disconnecting.
  Any web page can offer a link (the browser asks first), so links only do
  what is harmless and easy to undo.
- A shortcut recorder in OpenBuds.

## Open questions

- None.

## References

- adr/0004-macos-menu-bar-app.md
- adr/0025-controls-follow-the-device-in-use.md

## Revision History

| Date | Revision | Author | Change |
|------|----------|--------|--------|
| 2026-12-25 | r1 | Claude (agent) | Initial draft. |
| 2026-12-26 | r2 | Claude (agent) | Accepted by the owner. |

## Approvals

| Role | Name | Date | Signature |
|------|------|------|-----------|
| Owner | Michele Di Girolamo | 2026-12-26 | Accepted |
