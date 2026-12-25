# OpenBuds — hand-off briefing

Hand this whole file to a new coding agent session (or a new maintainer)
to continue the project. It is self-contained and assumes no other
context: it says what exists, how it works, how it was verified, how to
release, where the secrets live (by name only), what is still open and
how to test on a phone. It is a builder document, like `AGENTS.md`; it is
not user documentation. This file is the only copy; keep it current here.

Last refreshed: 2026-12-26 (macOS 0.11.1, Android 0.17.1).

---

You are continuing **OpenBuds** (<https://github.com/MicheledG/OpenBuds>), a
public GPL-3.0-or-later project owned by the GitHub user `MicheledG`
("the owner" below). Work in a clone of that repository. Before any change,
read `AGENTS.md`, `.docflow/CONVENTIONS.md`, `.docflow/plan/README.md`,
`.docflow/INDEX.md` and the plan item you are about to work, in that order.

## 0. State at a glance

| | |
|---|---|
| macOS app | **0.11.1** (tag `macos-v0.11.1`), Homebrew cask `micheledg/tap/openbuds` |
| Android app | **0.17.1** (tag `android-v0.17.1`), `minSdk 31`, `targetSdk 36` |
| Verified earbuds | soundcore Liberty Buds 2 (D1206) only; other models read-only |
| In progress | nothing |
| ADRs | `.docflow/INDEX.md`: 0001 Implemented, 0016 Superseded, 0024 to 0027 Proposed, the rest Accepted |
| Waiting on the owner | Field checks on the Pixel and the Mac (section 8); acceptance of ADRs 0024 to 0027 |

## 1. What OpenBuds is

AirPods/Pixel Buds-style controls for soundcore earbuds, without the vendor
app: switch noise cancelling / transparency / normal, set the
noise-cancelling level, see the battery of each earbud and the case, from
the fastest place on each platform.

- **macOS** (14+, SwiftUI + IOBluetooth): a menu bar item whose icon shows
  where the earbuds are (case, left, right, both out), a system-style panel
  (Liquid Glass on macOS 26) with batteries, listening mode and level, and a
  Settings window (open at login, microphone behaviour, model and firmware);
  `openbuds://` links for Shortcuts, Raycast and scripts; English and
  Italian, following the Mac's language.
  Installed with Homebrew (`brew install --cask openbuds` from the
  `micheledg/tap` tap) or from a release zip.
- **Android** (12+, Kotlin, Jetpack Compose, Material 3 Expressive): app
  screen, connect sheet that slides up when the earbuds connect, Quick
  Settings tile (tap cycles modes, long press opens a quick view), small and
  medium Glance widgets, the listening modes on the app icon's long press, two
  columns on wide screens, a Live Update while the case charges or the
  battery is low, background presence through the Companion Device Manager
  (Android 13+, no permanent notification), Italian and English with a
  per-app language. Installed from the signed APK on GitHub Releases.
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
| `docs/research/` | Prior art, feature inventory, distribution options, `probe-plan.md` (the field-test log). |
| `docs/design/` | Design notes: `macos-menu.md`, `android.md`, `android-power.md`, `control-handover.md`, `resume-from-case.md`; `screenshots/`, `icon/` and `reference/`. |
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

### Build and test locally

- **macOS** (macOS 14+ with a recent Xcode; CI uses the newest Xcode on
  the `macos-15` runner): `cd macos && swift test` runs the unit and
  snapshot tests; `scripts/build-app.sh --version 0.0.0` builds
  `OpenBuds.app` (`--universal` for both architectures, `--install` copies
  it to `/Applications`). A local build is ad-hoc signed unless
  `OPENBUDS_SIGN_IDENTITY` names a certificate (`docs/install.md`).
  `swift run openbuds-probe watch` is the read-only protocol probe.
- **Android** (JDK 21): `cd android && ./gradlew :app:testDebugUnitTest`
  for the unit tests, `:app:recordRoborazziDebug` for the screenshot tests,
  `:app:assembleDebug` for a debug APK. A local release build without the
  signing environment variables is not the release APK.

### CI, the verify gate

`.github/workflows/ci.yml` runs on every pull request and on `main`:

- Android: `cd android && ./gradlew --no-daemon :app:recordRoborazziDebug :app:assembleDebug :app:assembleRelease`
- macOS: `cd macos && swift test && scripts/build-app.sh --version 0.0.0`

A pull request merges only with both jobs green. A `macos` job that is
`cancelled` (runner queue) is not a code failure: re-run it
(`gh run rerun <id> --failed`).

### Releases are tag-driven

Merge to `main` first, with CI green, then tag the merged commit.

- **Android**: `git tag android-vX.Y.Z && git push origin android-vX.Y.Z`
  runs `android-release.yml`. The version comes from the tag:
  `versionName` is `X.Y.Z`, `versionCode` is `X*10000 + Y*100 + Z`
  (nothing to bump in `build.gradle.kts`). The workflow restores the
  keystore from the four repository secrets `ANDROID_KEYSTORE_BASE64`,
  `ANDROID_KEYSTORE_PASSWORD`, `ANDROID_KEY_ALIAS` and
  `ANDROID_KEY_PASSWORD` (already set), runs the unit tests, builds the
  signed release APK, checks it is signed with the release key
  (`CN=OpenBuds`), scans it for secrets and publishes
  `OpenBuds-X.Y.Z.apk` plus its `.sha256` as "OpenBuds for Android
  X.Y.Z". The installed apps find the new release through the GitHub
  Releases API and offer "Update now".
- **macOS**: `git tag macos-vX.Y.Z && git push origin macos-vX.Y.Z` runs
  `macos-release.yml` on `macos-15`: tests, a universal build signed with
  the self-signed release certificate (the workflow refuses any other
  certificate; its hash is pinned there and in `docs/install.md`),
  `OpenBuds-macOS-X.Y.Z.zip` published as "OpenBuds for macOS X.Y.Z".
- **Homebrew cask auto-bump**: the last step of `macos-release.yml`
  checks out `MicheledG/homebrew-tap` with the deploy key
  `HOMEBREW_TAP_DEPLOY_KEY`, rewrites `version` and `sha256` in
  `Casks/openbuds.rb`, and pushes the commit "openbuds X.Y.Z". Nothing to
  do by hand; check the tap afterwards
  (`gh api repos/MicheledG/homebrew-tap/contents/Casks/openbuds.rb`).
  The cask declares `auto_updates true` (the app updates itself from
  0.10.0) and deliberately does not quit or reopen the app: Homebrew's
  sandboxed install steps cannot open it, and the failure reverted
  upgrades (fixed in 0.10.1). Users install with
  `brew tap micheledg/tap && brew trust micheledg/tap && brew install --cask openbuds`.
- **Release notes** are written for users: what changed, what to check.
  No ADR numbers, no device identifiers.
- Neither build expires: the Android key is valid 100 years; the macOS app
  uses a self-signed certificate valid 20 years (no Apple developer
  account, no notarization), so users allow it once in Privacy & Security
  (or Homebrew removes the quarantine flag).

## 5. Secrets — names and locations only

Never print, commit or paste any value. The originals live off-repo with
the owner, in their password manager; the repository only has GitHub
Actions secrets, which nobody can read back.

| Secret | Where |
|---|---|
| Android release keystore (`.jks`), alias and passwords | Off-repo with the owner. GitHub Actions secrets `ANDROID_KEYSTORE_BASE64`, `ANDROID_KEYSTORE_PASSWORD`, `ANDROID_KEY_ALIAS`, `ANDROID_KEY_PASSWORD`, all set. Losing the key means users must uninstall to update; ask the owner, never generate a new one. |
| macOS release signing certificate (self-signed, PKCS#12) and its password | Off-repo with the owner. GitHub Actions secrets `MACOS_SIGNING_P12`, `MACOS_SIGNING_P12_PASSWORD`. Replacing it means updating the pinned hash and makes every user re-allow Bluetooth once. |
| Homebrew tap deploy key (write access to `MicheledG/homebrew-tap` only) | GitHub Actions secret `HOMEBREW_TAP_DEPLOY_KEY`; its public half is a deploy key on the tap repository. Regenerate rather than recover. |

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

`gh release list` is authoritative.

| Platform | Latest | Highlights |
|---|---|---|
| macOS | 0.11.1 | up to 0.6.0 menu panel, call handling, resume from the case, earbud settings, equalizer, audio-only state; 0.7.0–0.9.0 control hand-over between devices; 0.10.0 updates itself; 0.10.1 Homebrew upgrades no longer revert; 0.10.2 noise cancelling level only in noise cancelling, fewer words; 0.11.0 controls follow the device in use, links, modes in the right-click menu, Italian; 0.11.1 fixes from a full review |
| Android | 0.17.1 | up to 0.10.0 tile, widgets, notification, connect sheet, earbud settings, control hand-over; 0.11.0 in-app updates; 0.12.0–0.13.0 tile reads on shade open, quick view; 0.14.0 one card for earbuds and batteries, fewer words; 0.15.0 Italian, short model names, controller race fixes, no crash on Android 12; 0.16.0 plain permission request, widget previews, calmer update card; 0.17.0 controls follow the device in use, modes from the app icon, tile and widgets offered in Settings, wide screens; 0.17.1 fixes from a full review |

## 8. Open items and next steps

`ls .docflow/plan/todo/` is authoritative. Field checks can only be run by
the owner on real hardware; never mark one done without the owner's report.

1. **0016 Field check: control hand-over**, on Android 0.17.1 and macOS
   0.11.1. Both devices must be updated: an older version keeps the controls
   while audio plays or a call runs.
2. **0028 Field check: language, icon shortcuts and Mac links.**
3. **0030 Field session: the untested settings** (Mac, about ten minutes):
   one probe command whose report decides on wind noise reduction, adaptive
   noise cancelling, the volume limit, the long press modes and the custom
   equalizer.
4. **0023 Field check: tile and quick view** (Pixel). Answers the open
   question in ADR 0021.
5. **0003** Android field checks, **0020** one-click updates, **0009**,
   **0010**, **0012** earbud settings, resume from the case, switch audio /
   disconnect / custom equalizer. Probe plan steps 6 and 7
   (`docs/research/probe-plan.md`) decide whether "Switch audio" and the
   custom equalizer write get turned on.
6. **0004** A day of battery measurement on the Pixel (target under 1 % per
   day, `docs/design/android-power.md`).

Later: **0001** and **0002** wait for the owner's sign-off; **0005** needs
owners of other soundcore models; ADRs move to `Implemented` when their field
check passes. Android developer verification (section 10) may need the
package name registered.

Ideas, ranked by value and by what each waits for:
`docs/research/next-features.md`.

## 9. Decisions (ADRs)

`.docflow/INDEX.md` is generated from the ADRs and is authoritative.

| ADR | Decision | Status |
|---|---|---|
| 0001 | Record architecture decisions as ADRs | Implemented |
| 0002 | Earbud protocol implemented natively per platform, shared test vectors | Accepted |
| 0003 | Android quick controls: Quick Settings tile, widget, notification | Accepted |
| 0004 | macOS menu bar app for listening mode and battery | Accepted |
| 0005 | Release builds that never expire, from tags, without paid accounts | Accepted |
| 0006 | Homebrew tap for the macOS app, bumped by the release workflow | Accepted |
| 0007 | Device profiles for soundcore earbuds, verified and unverified | Accepted |
| 0008 | Transparency and media pause while the microphone is in use | Accepted |
| 0009 | Pixel-style Android experience: presence, connect sheet, Live Updates | Accepted |
| 0010 | Negligible battery impact on Android | Accepted |
| 0011 | Resume playback when the removed bud goes into the case | Accepted |
| 0012 | Earbud settings beyond listening mode: devices, sounds, touch, find | Accepted |
| 0013 | Equalizer presets, touch sensitivity and in-ear sound | Accepted |
| 0014 | Switch audio to the other device, and disconnect this device | Accepted |
| 0015 | Custom equalizer curve | Accepted |
| 0016 | Bounded control channel recovery, link reset only the user starts | Superseded |
| 0017 | Update check on Android without background work | Accepted |
| 0018 | Controls lost shows audio only; only read-back state is shown | Accepted |
| 0019 | Control hand-over between devices | Accepted |
| 0020 | One-click updates: the apps install their own updates | Accepted |
| 0021 | The Quick Settings tile reads the earbuds when the shade opens | Accepted |
| 0022 | A long press on the tile opens a quick view | Accepted |
| 0023 | The quick view looks like a system layer | Accepted |
| 0024 | Italian translation and per-app language on Android | Proposed |
| 0025 | Controls follow the device in use (replaces 0019 once accepted) | Proposed |
| 0026 | Links that control the Mac app | Proposed |
| 0027 | Italian on the Mac | Proposed |

## 10. Known limitations

Android platform limits found so far (details in the ADR or design note
named):

- **No popup over the shade.** Only SystemUI's own tiles can show a dialog
  over the open shade. A third-party tile's long press starts the app's
  `ACTION_QS_TILE_PREFERENCES` activity with the shade collapsed, and
  `TileService.showDialog` (only from a tap, which cycles the mode)
  collapses the shade too. The quick view is therefore an activity that
  looks like a system layer (ADR 0022, 0023).
- **Blur is not guaranteed.** Cross-window blur (Android 12+) is off with
  battery saver, the developer setting or on devices without it; the quick
  view then uses a stronger dim (ADR 0023).
- **`startActivityAndCollapse(Intent)`** is not allowed from Android 14 for
  apps targeting 34+ (ADR 0022).
- **No notification access.** Play Protect blocked installs of 0.4.0 and
  0.4.1, which asked for it; from 0.4.2 media pause uses audio focus and
  resume the play media key (`docs/install.md`).
- **No public call to drop one audio device.** "Disconnect this device"
  uses the earbuds' own disconnect with the phone's entry, matched by the
  adapter name; when it cannot be matched the button opens the Bluetooth
  settings (`docs/design/android.md`).
- **Background presence needs the Companion Device Manager association.**
  Without it (declined, or not supported) the app falls back to a
  foreground service with a minimised notification, and the connect sheet
  cannot appear from the background (`docs/design/android.md`).
- **No signal when the controls come free.** The earbuds send nothing to a
  device that does not hold the control channel. The apps let go when
  their own use ends, and a waiting screen asks again (ADR 0025).
- **Android 12** has no background presence.
- **Developer verification.** From 2026-09-30 certified devices in some
  countries install only apps whose package name is registered; Google
  plans every country in 2027. OpenBuds is not registered yet
  (`docs/install.md`, "Android developer verification").
- The emulator cannot connect real earbuds: Bluetooth behaviour is only
  ever checked on the owner's Pixel.

Other limits: only the Liberty Buds 2 is verified; switch audio and the
custom equalizer write are built but off; the macOS app is not notarized.

## 11. How to test on the Pixel

1. Download `OpenBuds-X.Y.Z.apk` from
   <https://github.com/MicheledG/OpenBuds/releases/latest> (macOS releases
   are separate tags), or use "Check for updates" in the app's Settings. It
   updates in place (same signing key).
2. Grant Nearby devices and notifications, accept the companion-device
   pairing, add the OpenBuds tile and, if wanted, the widgets.
3. Run the steps of the plan item and record pass or fail with the app
   version, through a pull request.
4. On a failure, capture `adb logcat` filtered to OpenBuds; remove Bluetooth
   addresses, serial numbers and device names before anything goes into an
   issue or the repository.

## 12. How to pick up

1. `git clone https://github.com/MicheledG/OpenBuds.git && cd OpenBuds`
2. Read the files listed at the top; `git log --first-parent --oneline -20`;
   `gh pr list`; `gh release list`.
3. Pick the lowest-numbered `plan/todo` item you can actually do (field
   checks need the owner), record yourself under its Status, branch, work,
   open a PR with `gh pr create --assignee MicheledG`, wait for green CI,
   rebase-merge (`gh pr merge --rebase`).
4. For a release, follow section 4; then update section 0 and 7 of this
   file.
