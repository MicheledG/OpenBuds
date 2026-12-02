# Distribution without expiring builds

Both apps are installed outside the stores and must keep working
indefinitely — no 7-day free provisioning, no paid Apple Developer account.

## Android — signed APK, sideloaded

Same pattern as the owner's other Android projects:

- One **long-lived release keystore** (RSA 4096, validity 30+ years)
  generated once by the owner, kept outside the repository, backed up.
  Android refuses an update signed with a different key, so losing it means
  uninstall and reinstall.
- GitHub Actions secrets: `ANDROID_KEYSTORE_BASE64`,
  `ANDROID_KEYSTORE_PASSWORD`, `ANDROID_KEY_ALIAS`, `ANDROID_KEY_PASSWORD`.
  The workflow decodes the keystore into `$RUNNER_TEMP`, never into the
  tree.
- A tag `android-vX.Y.Z` builds `assembleRelease`, verifies with
  `apksigner verify --print-certs` that the APK carries the release
  certificate, scans it for secret-looking strings, and attaches the APK
  and its SHA-256 to a GitHub Release.
- Install: download the APK on the phone (or `adb install -r`), allow
  "Install unknown apps" for the browser once. Updates install over the old
  version because the key never changes.

Signed APKs do not expire.

## macOS — ad-hoc signed app, GitHub Releases + build from source

Without a paid account there is no Developer ID signing and no
notarization. What still works:

- **Ad-hoc signing** (`codesign --sign -`, Xcode's "Sign to Run Locally").
  Apple Silicon requires every binary to be signed; ad-hoc satisfies that
  and never expires.
- **Gatekeeper:** a downloaded ad-hoc app is quarantined. On macOS 15 and
  later the right-click → Open bypass is gone; the user opens it once from
  System Settings → Privacy & Security → "Open Anyway", or removes the
  quarantine attribute: `xattr -dr com.apple.quarantine /Applications/OpenBuds.app`.
  An app **built locally** from source is not quarantined at all.
- **Homebrew:** the main `homebrew/cask` repository disables casks that
  fail Gatekeeper from September 2026, and `--no-quarantine` is deprecated.
  A personal tap (`MicheledG/homebrew-tap`) can still ship a cask that
  downloads the release zip; its caveats tell the user to run the `xattr`
  command. A build-from-source install script is the zero-friction option.
- **Bluetooth permission (TCC):** the app declares
  `NSBluetoothAlwaysUsageDescription`. TCC remembers the grant by code
  signature; an ad-hoc signature changes with every build, so macOS asks
  again after each update. Signing with a self-made, locally trusted
  code-signing certificate keeps the identity stable across builds on the
  owner's Mac; CI release builds stay ad-hoc.
- **Menu bar item:** a plain `MenuBarExtra` (SwiftUI) with
  `LSUIElement = YES` needs no entitlement and works ad-hoc signed.
- **Widgets (WidgetKit):** widget extensions must be sandboxed and share
  data with the app through an App Group. Reports of ad-hoc-signed widgets
  appearing in the gallery are mixed and none is authoritative. Plan:
  ship the menu bar first; try a widget extension ad-hoc signed on the
  owner's Mac as an experiment, and drop it if the gallery does not list it.
- **Shortcuts:** App Intents in the main app work without a team id and
  give Shortcuts actions (set listening mode, read battery).

The release workflow on tag `macos-vX.Y.Z` builds a universal app on a
macOS runner, ad-hoc signs it, zips it with `ditto`, and attaches it with
its SHA-256 to a GitHub Release.
