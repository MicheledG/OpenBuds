# OpenBuds — hand-off briefing

Paste this whole file into a new Claude session (or hand it to a new
maintainer) to continue the project. It is self-contained: it says what
exists, how it works, how it was verified, how to release, where the
secrets live (by name only) and what is still open. It is a builder
document, like `AGENTS.md`; it is not user documentation.

Last refreshed: 2026-12-08 (macOS 0.10.1, Android 0.13.0).

---

You are continuing **OpenBuds** (<https://github.com/MicheledG/OpenBuds>), a
public GPL-3.0-or-later project owned by Michele di Girolamo
(GitHub `MicheledG`). Work in a clone of that repository. Before any change,
read `AGENTS.md`, `.docflow/CONVENTIONS.md`, `.docflow/plan/README.md`,
`.docflow/INDEX.md` and the plan item you are about to work, in that order.

## 1. What OpenBuds is

AirPods/Pixel Buds-style controls for soundcore earbuds, without the vendor
app: switch noise cancelling / transparency / normal, set the
noise-cancelling level, see the battery of each earbud and the case, from
the fastest place on each platform.

- **macOS** (14+, SwiftUI + IOBluetooth): a menu bar item whose icon shows
  where the earbuds are (case, left, right, both out), a system-style panel
  (Liquid Glass on macOS 26) with batteries, listening mode and level, and a
  Settings window (open at login, microphone behaviour, model and firmware).
  Installed with Homebrew (`brew install --cask openbuds` from the
  `micheledg/tap` tap) or from a release zip.
- **Android** (12+, Kotlin, Jetpack Compose, Material 3 Expressive): app
  screen, connect sheet that slides up when the earbuds connect, Quick
  Settings tile (tap cycles modes, long press opens a quick view), small and
  medium Glance widgets, a Live Update while the case charges or the
  battery is low, background presence through the Companion Device Manager
  (no permanent notification). Installed from the signed APK on GitHub
  Releases.
- **Both**: when the microphone opens (call, dictation, recording) the
  earbuds switch to transparency and media pauses; the previous mode comes
  back afterwards. Resume from the case: if taking a bud out paused
  playback, putting it in the case while wearing the other resumes it.
- **Earbud settings (verified model only, both apps)**: Pause when removed
  (wearing detection, read back from the earbuds), equalizer presets, touch
  action per gesture and touch sensitivity, in-ear sound, tap sound, low
  battery alert, game mode, auto power off, find earbuds; the remembered
  devices with connect / disconnect per device and Disconnect for this
  device. Built but gated until a field test passes: the custom equalizer
  write (field-test switch only) and "Switch audio to the other device"
  (`AudioSwitch.appMethod` / `APP_METHOD` is still `nil`).
- **Android permissions**: Bluetooth and notifications only. Notification
  access was dropped in 0.4.2 because Play Protect blocked the install;
  media pause uses audio focus, resume the play media key.
- **Models**: verified only on the soundcore **Liberty Buds 2 (D1206)**,
  firmware 03.61. About 25 other soundcore models are recognised from
  public reverse engineering (mainly OpenSCQ30) and are **read-only by
  default**; a per-model "Enable untested controls for this model" setting
  unlocks mode and level writes at the user's own risk. Unknown soundcore
  devices get a read-only attempt. Firmware is never updated or touched.

## 2. Repository layout

| Path | What |
|---|---|
| `macos/` | Swift package. `OpenBudsKit` (protocol, state, profiles, pure logic), `OpenBudsBluetooth` (RFCOMM over IOBluetooth), `OpenBudsUI` (panel and settings views), `OpenBuds` (the app), `openbuds-probe` (CLI), tests incl. snapshot tests. `scripts/build-app.sh [--version X.Y.Z] [--universal] [--install]` builds the `.app`. |
| `android/` | Gradle project, one `app` module, package `io.github.micheledg.openbuds`. `protocol/` (packets, state, profiles), `bluetooth/BudsConnection`, `service/` (controller, presence, notifier, media pause), `model/` (pure state machines: mode cycle, call transparency, status policy, refresh gate), `tile/`, `widget/`, `ui/`. Unit tests + Roborazzi screenshot tests. |
| `protocol/test-vectors/` | Shared JSON packet vectors (`d1206.json`, `profiles/profiles.json`) both platforms test against. |
| `docs/protocol/` | `soundcore-d1206.md` (the protocol, with confidence per fact), `soundcore-models.md` (what differs between models). |
| `docs/research/` | Prior art, feature inventory, distribution options, `probe-plan.md` (the field-test log, steps 1–3). |
| `docs/design/` | Design notes: `macos-menu.md`, `android.md`, `android-power.md`; `screenshots/` and `icon/`. |
| `docs/install.md` | User install guide and the maintainer's release-key notes. |
| `.docflow/` | ADRs (`adr/`), `INDEX.md`, `CONVENTIONS.md`, plan queue (`plan/todo`, `plan/done`). |
| `.github/workflows/` | `ci.yml` (PRs and main), `android-release.yml`, `macos-release.yml`. |

Architecture decision: the protocol is implemented **natively on each
platform** (Kotlin and Swift), not in a shared core, and kept in step by the
shared test vectors (ADR `.docflow/adr/0002-native-protocol-per-platform.md`).
Device differences live in **device profiles** with a per-model write gate
(`0007`). The full decision list is `.docflow/INDEX.md`.

## 3. Protocol knowledge and how it was verified

Source of truth: `docs/protocol/soundcore-d1206.md`. Summary:

- **Transport**: classic Bluetooth RFCOMM to the vendor service UUID
  `0cf12d31-fac3-4553-bd80-d6832e7d1206` (last 20 bits = model number;
  channel 15 on the D1206). Never fall back to SPP (that is the log
  channel) and never open the "BESOTA" service (firmware update).
- **Framing**: 5-byte direction header (`08 ee 00 00 00` app→buds,
  `09 ff 00 00 01` buds→app), 2-byte command, 2-byte little-endian total
  length, body, 1-byte checksum (sum mod 256). Set commands are the read
  command with the high bit of the id set; the buds ack with an empty body.
- **State** `01 01`: on the D1206 a TLV list (type, length, value). Known:
  battery left/right/case (types 3, 4, 8; level 0–10, `ff ff` while a bud is
  in the case), firmware (5, 6), serial (7, always masked), listening mode
  (36), noise-cancelling level (37). Parsers skip unknown types.
- **Pushes**: `06 01` sound modes (8 bytes: byte 0 mode `00` NC / `01`
  transparency / `02` normal, high nibble of byte 1 the NC level), `01 03`
  batteries, `01 02` in/out of case (triggers a full read), `0b 02`
  multipoint (never logged: carries other devices' addresses).
- **Writes**: `06 81` with the last `06 01` body, changing only byte 0 or
  the level nibble; `01 81` + one byte for wearing detection ("Pause when
  removed").
- **Wearing detection readback**: state entry 27, byte 1 (`01` on, `00`
  off); when a state lacks entry 27 the apps send `41 08 08` and read the
  answer `08 01` / `08 00`. Entry 58 is not the setting.

How it was verified, in order:

1. Read prior art (OpenSCQ30, Gadgetbridge issues), SDP records cached by
   macOS for the service and channel.
2. **Read-only probe** (`cd macos && swift run openbuds-probe watch`) on the
   owner's Liberty Buds 2: decoded the TLV state and the pushes while taking
   earbuds in and out and long-pressing. The probe masks the serial number,
   custom names and other devices' addresses.
3. **Field tests with explicit `--allow-write`**, one command at a time,
   reading the state back after each: NC level 5→3→5 (2026-12-02 12:09),
   mode NC→transparency→normal→NC (16:23), wearing detection off/on (the
   effect on playback observed), then the wearing readback: entry 27
   byte 1 flipped with each write and nothing else changed (probe-plan
   step 2d). Every result is a table in the protocol
   doc. Only after a field test passed was a write turned on by default in
   the apps.
4. Shared vectors and unit tests on both platforms for every decoded packet
   and every write; CI runs them on each PR.

Rules that came out of this: never send a command that has not been field
tested on that model; untested models stay read-only unless the user opts
in; keep raw captures out of the repo (only decoded facts, fake
identifiers such as serial `1206000000000000`).

## 4. Build, test, release

- **CI** (`.github/workflows/ci.yml`, on every PR and on `main`) is the
  verify gate:
  - Android: `cd android && ./gradlew --no-daemon :app:recordRoborazziDebug :app:assembleDebug :app:assembleRelease`
  - macOS (macos-15 runner, newest Xcode): `cd macos && swift test && scripts/build-app.sh --version 0.0.0`
- **Releases are tag-driven**:
  - `git tag android-vX.Y.Z && git push origin android-vX.Y.Z` →
    `android-release.yml` builds and signs the APK, publishes
    "OpenBuds for Android X.Y.Z" on GitHub Releases. Bump `versionCode` /
    `versionName` in `android/app/build.gradle.kts` first.
  - `git tag macos-vX.Y.Z && git push origin macos-vX.Y.Z` →
    `macos-release.yml` runs the tests, signs the app with the release
    certificate (it refuses any other), publishes
    `OpenBuds-macOS-X.Y.Z.zip` as "OpenBuds for macOS X.Y.Z", then bumps the
    cask in `MicheledG/homebrew-tap`.
  - Write release notes for users: what changed, what to check; no ADR
    numbers, no device identifiers.
- Neither build expires: the Android key is valid 100 years; the macOS app
  is signed with a self-signed certificate (no Apple developer account, no
  notarization), so users allow it once in Privacy & Security (or Homebrew
  removes the quarantine flag).

## 5. Secrets — names and locations only

Never print, commit or paste any value.

| Secret | Where |
|---|---|
| Android release keystore, alias and passwords | Bitwarden item **"OpenBuds Android release keystore"**; GitHub Actions secrets `ANDROID_KEYSTORE_BASE64`, `ANDROID_KEYSTORE_PASSWORD`, `ANDROID_KEY_ALIAS`, `ANDROID_KEY_PASSWORD`. Losing it means users must uninstall to update. |
| macOS release signing certificate (self-signed, PKCS#12) and its password | Bitwarden item **"OpenBuds macOS release signing certificate"**; GitHub Actions secrets `MACOS_SIGNING_P12`, `MACOS_SIGNING_P12_PASSWORD`. Its hash is pinned in `macos-release.yml` and `docs/install.md`; replacing it makes every user re-allow Bluetooth once. |
| Homebrew tap deploy key (write access to `MicheledG/homebrew-tap` only) | GitHub Actions secret `HOMEBREW_TAP_DEPLOY_KEY`; public half is a deploy key on the tap repository. Regenerate rather than recover. |

## 6. Conventions you must follow

- **Public repository rule**: no Bluetooth addresses, serial numbers,
  custom device names, account ids, keys or tokens anywhere (code, docs,
  screenshots, commit messages). No raw captures (HCI snoop, pcap, bug
  reports). Read `git diff --cached` before every commit.
- **Not affiliated with Anker**: vendor names only to name supported
  devices, never as the project's name, logo or icon; only generic SF
  Symbols and our own icon.
- **docflow**: one decision per ADR (`.docflow/adr/NNNN-slug.md`,
  contiguous), status `Proposed → Accepted → Implemented`, owner approves
  acceptance; regenerate `.docflow/INDEX.md` after any ADR change; every
  piece of work has a `.docflow/plan/todo/NNNN-slug.md` item before it
  starts, moved to `plan/done/YYYY-MM-DD-slug.md` with a "Shipped" footer
  naming the PR in the last commit of the PR. ADR numbers never appear in
  anything a user reads (UI, logs, README, release notes).
- **Git**: Conventional Commits; `Rationale:` footer on commits touching an
  ADR; `Co-Authored-By` trailer on agent commits; a branch and a pull
  request per change, assigned to `MicheledG`; PR descriptions in plain
  sentences (what, why, how tested).
- **Merging (auto-merge rule)**: the owner authorises agents to merge their
  own pull request once CI is green and review comments are addressed,
  **by rebase or fast-forward only** — never a merge commit. Rebase onto the
  current `main` first and renumber any colliding ADR or plan item.
- **Field-test rule**: a new write command ships disabled (or behind a
  probe `--allow-write`) until the owner has run it on real earbuds and the
  result is recorded in the protocol doc.
- End reports with **Status at a glance** (This run / Overall / Yet to do).

## 7. Releases so far

| Platform | Latest | Highlights |
|---|---|---|
| macOS | 0.10.1 | 0.1.x MVP menu; 0.2.0–0.2.1 system-style panel, presence icon, app icon, call handling, self-signed release certificate; 0.2.2 panel polish, Pause when removed read from the earbuds, resume from the case, System Settings-style settings; 0.3.0 devices, sounds, touch controls, find earbuds; 0.3.1 resume and menu click fixes; 0.4.0 equalizer presets, touch sensitivity, in-ear sound; 0.5.0 disconnect this device, custom equalizer sliders (gated), switch audio (gated); 0.5.1 no more connect-disconnect loop when the control channel times out; 0.5.2 only the controls reconnect automatically, Reconnect earbuds button; 0.6.0 audio-only state when the controls stop answering, only read-back values shown; 0.7.0 control hand-over between devices (holds the control channel only while used; "Connected · controls on <device>", Take control here); 0.8.0 Give controls / Move controls here in Devices, menu bar highlight follows the panel, a click always opens the panel; 0.9.0 event-driven call detection (no once-a-second scan), controls disabled and last values when the controls are not here, link reset only under Troubleshooting, highlight set only by the panel; 0.10.0 updates itself (Update Now, SHA-256 and signature check, relaunch; Install Updates Automatically), relaunches when the bundle is replaced on disk (never during a call); 0.10.1 Homebrew upgrades no longer revert (the cask does not quit or reopen the app) |
| Android | 0.13.0 | 0.1.0 MVP tile, widget, notification; 0.2.0 Pixel-style redesign; 0.3.0 Pause when removed, resume from the case; 0.4.0 devices, sounds, touch controls, find earbuds; 0.4.1 resume fixes; 0.4.2 no notification access (Play Protect); 0.5.0 equalizer presets, touch sensitivity, in-ear sound; 0.6.0 disconnect this device, custom equalizer sliders and switch audio (gated), tile follows the state; 0.6.1 bounded automatic reconnect of the controls, Reconnect controls / Reconnect earbuds in the error state; 0.7.0 update check, audio-only state with the Bluetooth battery level, controls open when the app opens; 0.8.0 control hand-over between devices (same rules as macOS 0.7.0, outline icon for audio only); 0.9.0 Give controls / Move controls here, screens follow the audio link (one-tap Connect), only actions that act; 0.10.0 one source of truth for where the controls are, controls disabled when not here, Open Bluetooth settings only under Troubleshooting, no clipped device names; 0.11.0 Update now installs in the app (SHA-256 check, PackageInstaller session, silent later updates on Android 12+), Install updates automatically on Wi-Fi when the app opens; 0.12.0 the tile reads the earbuds each time the shade opens (it was stale while the controls were let go), long press opens a quick view (batteries, modes, level, quick toggles, Open OpenBuds), connect sheet only when the earbuds connect; 0.13.0 the quick view looks like a system popup (blurred screen behind, dim when blur is off, drops in like the shade, Pixel popup size and corners) |

## 8. Open work (plan queue)

`ls .docflow/plan/todo/` is authoritative. At the time of writing:

1. **0001 Liberty Buds 2 MVP** and **0002 device profiles** — code shipped
   and released; waiting for the owner's sign-off of the exit criteria and
   acceptance of the ADRs, then the move to `plan/done/`.
2. **0003 Android field checks on the Pixel** — presence, connect sheet,
   Live Update while the case charges, tile and widgets, calls and
   recordings. Owner's phone needed.
3. **0004 A day of battery measurement on Android** — 24 h with the
   earbuds connected; target under 1 % per day
   (`docs/design/android-power.md`).
4. **0005 Verify untested soundcore models** — needs owners of other
   models to send masked probe logs and run the field test.
5. **0009 Field check of the earbud settings** (equalizer preset write
   already passed), **0010 resume from the case and the menu bar click**,
   **0012 switch audio, disconnect this device, custom equalizer, tile** —
   all need the owner's Mac, Pixel and earbuds; probe plan steps 6 and 7
   decide whether switch audio and the custom equalizer write get turned
   on. **0023 tile and quick view** (Android 0.13.0) needs the same.
6. Every ADR that is not `Implemented` or `Superseded` is `Accepted` (the
   last ones in pull request #43), except 0023, `Proposed` until the owner
   accepts it.
   On macOS 0.10.1 the owner verified the menu bar icon
   click and Give controls / Move controls here (0016 steps 6 and 7).
7. Android developer verification (from 2026-09-30 in some countries,
   see `docs/install.md`): registering the package name may become
   necessary for sideloaded installs.

Ideas not yet decided (would need an ADR first): macOS widgets and
Shortcuts actions, global keyboard shortcuts, multipoint on/off, LDAC,
forgetting a device, wind reduction, transparency levels. The vendor-app
parity research is in `docs/research/`.

## 9. How to pick up

1. `git clone https://github.com/MicheledG/OpenBuds.git && cd OpenBuds`
2. Read the files listed at the top; `git log --oneline -20`;
   `gh pr list`; `gh release list`.
3. Pick the lowest-numbered `plan/todo` item you can actually do (field
   checks need the owner), record yourself under its Status, branch, work,
   open a PR assigned to `MicheledG`, wait for green CI, rebase-merge.
