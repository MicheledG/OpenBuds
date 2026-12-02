# Installing OpenBuds

Both builds keep working without renewal: the Android app is signed with a
long-lived key, and the macOS app is ad-hoc signed, with no provisioning
profile to expire.

## Android (Android 12 or later)

1. Download `OpenBuds-X.Y.Z.apk` from the latest "OpenBuds for Android"
   release on GitHub, on the phone.
2. Open it. The first time, allow your browser to install unknown apps.
3. Open OpenBuds, tap **Connect**, and allow **Nearby devices** and
   **Notifications**.
4. Open **Settings** (gear icon) and turn on **Background presence**;
   confirm the earbuds in the system dialog. From then on OpenBuds connects
   by itself whenever the earbuds connect, with no permanent notification,
   and the connect sheet slides up.
5. Optional: under **Calls and microphone**, tap **Open notification
   access** and allow OpenBuds, so it can pause and resume any player when
   the microphone opens.
6. Add the controls:
   - Quick Settings: swipe down twice, tap the pencil, drag **Liberty Buds
     2** into the active tiles. Tap switches mode; long-press opens the
     settings.
   - Home screen: long-press the wallpaper → Widgets → OpenBuds. There is a
     small widget (mode and battery) and a medium one (all batteries and the
     modes).

Updates install over the previous version.

With a computer: `adb install -r OpenBuds-X.Y.Z.apk`.

## macOS (macOS 14 or later)

### With Homebrew

```sh
brew tap micheledg/tap
brew trust micheledg/tap
brew install --cask openbuds
```

Upgrade with `brew upgrade --cask openbuds`. The cask removes the quarantine
flag after installing, so there is no Gatekeeper prompt; Homebrew has already
checked the download against the checksum in the cask. That skips the
system's own check of an app that is not notarized, which is the tradeoff of
this personal tap; install from a release (below) if you prefer the
Gatekeeper prompt.

Releases from 0.2.0 on are signed with the same self-signed certificate, so
macOS keeps the Bluetooth permission across upgrades. Allow Bluetooth once
more when you first upgrade from 0.1.x.

### From a release

1. Download `OpenBuds-macOS-X.Y.Z.zip` from the latest "OpenBuds for macOS"
   release and unzip it.
2. Move `OpenBuds.app` to Applications and open it. macOS blocks it because
   it is not notarized.
3. Open System Settings → Privacy & Security, scroll to the message about
   OpenBuds and click **Open Anyway**. Alternatively, in Terminal:
   `xattr -dr com.apple.quarantine /Applications/OpenBuds.app`.
4. Allow Bluetooth when asked. The earbuds icon appears in the menu bar.

The release certificate is self-signed ("OpenBuds Release Signing", SHA-1
`772AA3FBFE79B739F35DCB89DF77FA476DFB555C`). It is not trusted by macOS, so
it does not replace the Gatekeeper step; it only gives every release the
same code identity, which is what lets macOS remember the Bluetooth
permission. Check a download with
`codesign -d -r- /Applications/OpenBuds.app`: the requirement names that
hash.

### From source (no Gatekeeper prompt)

Needs Xcode or the Command Line Tools.

```sh
git clone https://github.com/MicheledG/OpenBuds.git
cd OpenBuds/macos
scripts/build-app.sh --install
```

macOS asks for Bluetooth permission again after each rebuild, because each
ad-hoc signature is different. To avoid that, create a code-signing
certificate once in Keychain Access (Certificate Assistant → Create a
Certificate, type Code Signing) and build with
`OPENBUDS_SIGN_IDENTITY="<certificate name>" scripts/build-app.sh --install`.

## Release keys (maintainer)

The macOS release certificate (self-signed, 20 years) lives only in the
repository secrets `MACOS_SIGNING_P12` and `MACOS_SIGNING_P12_PASSWORD`; the
release workflow refuses to publish an app signed with anything else. If it
is ever lost, make a new one the same way (a code-signing certificate, PKCS#12),
update the secrets and the hash in `.github/workflows/macos-release.yml` and
above: users then allow Bluetooth once more.

Create the Android release key once and keep it, with its passwords, in a
password manager. Losing it means users must uninstall to update.

```sh
keytool -genkeypair -v -keystore openbuds-release.jks -alias openbuds \
  -keyalg RSA -keysize 4096 -validity 36500 -dname "CN=OpenBuds"
base64 -i openbuds-release.jks | gh secret set ANDROID_KEYSTORE_BASE64
gh secret set ANDROID_KEYSTORE_PASSWORD
gh secret set ANDROID_KEY_ALIAS --body openbuds
gh secret set ANDROID_KEY_PASSWORD
```

Then tag: `git tag android-v0.1.0 && git push origin android-v0.1.0`
(or `macos-v0.1.0`).
