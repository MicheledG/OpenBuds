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
4. Add the controls:
   - Quick Settings: swipe down twice, tap the pencil, drag **Liberty Buds
     2** into the active tiles.
   - Home screen: long-press the wallpaper → Widgets → OpenBuds.

Updates install over the previous version.

With a computer: `adb install -r OpenBuds-X.Y.Z.apk`.

## macOS (macOS 14 or later)

### With Homebrew

```sh
brew tap micheledg/tap
brew trust micheledg/tap
brew install --cask openbuds
```

Upgrade with `brew upgrade --cask openbuds`. The first launch, and the first
launch after each upgrade, needs the Gatekeeper step 3 below. macOS also asks
for Bluetooth permission again after each upgrade, because every ad-hoc signed
build looks like a new app.

### From a release

1. Download `OpenBuds-macOS-X.Y.Z.zip` from the latest "OpenBuds for macOS"
   release and unzip it.
2. Move `OpenBuds.app` to Applications and open it. macOS blocks it because
   it is not notarized.
3. Open System Settings → Privacy & Security, scroll to the message about
   OpenBuds and click **Open Anyway**. Alternatively, in Terminal:
   `xattr -dr com.apple.quarantine /Applications/OpenBuds.app`.
4. Allow Bluetooth when asked. The earbuds icon appears in the menu bar.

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
