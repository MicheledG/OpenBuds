# Quick view that looks like a system layer

Owning ADR: [0023](../../adr/0023-quick-view-looks-like-a-system-layer.md), written by this item.

## Scope

- Android: window blur behind the quick view with a dim fallback that
  follows the system's blur setting; shade-like enter and exit motion; the
  system popups' size, corners and colour.
- Unit test for the backdrop values; screenshots refreshed; emulator check
  with blur on and off.
- Hand-off: open-work item on ADR status (all accepted in pull request #43).

## Exit criteria

- ADR 0023 criteria 1–5 hold; CI green; Android released.
- The look on the Pixel is part of field check 0023.

## Status

- Claimed by: claude (worker), 2026-12-08, branch `MicheledG/quick-view-system-layer`
- Blockers:
- Stopped:

---

Shipped in pull request #44 (https://github.com/MicheledG/OpenBuds/pull/44) as Android 0.13.0; macOS unchanged (its menu bar panel is already a system popover). ADR 0023 stays Proposed until the owner accepts it; the look on the Pixel is part of field-check item 0023.
