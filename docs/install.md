# Installing OpenBuds

Both builds keep working without renewal: the Android app is signed with a
long-lived key, and the macOS app with a long-lived certificate, with no
provisioning profile to expire.

## Android (Android 12 or later)

1. Download `OpenBuds-X.Y.Z.apk` from the latest "OpenBuds for Android"
   release on GitHub, on the phone.
2. Open it. The first time, allow your browser to install unknown apps.
   Version 0.4.0 and 0.4.1 may be refused by Play Protect ("App blocked to
   protect your device"): they asked for notification access. 0.4.2 and
   later do not.
3. Open OpenBuds, tap **Connect**, and allow **Nearby devices** and
   **Notifications**.
4. Open **Settings** (gear icon) and turn on **Stay connected in the
   background** (Android 13 or later);
   confirm the earbuds in the system dialog. From then on OpenBuds connects
   by itself whenever the earbuds connect, with no permanent notification,
   and a sheet slides up with the batteries.
5. Add the controls:
   - Quick Settings: in OpenBuds, Settings → **Add to Quick Settings**
     (Android 13 or later), or edit the tiles and drag **OpenBuds** into the
     active ones. Tap switches mode; long-press opens a quick view with
     batteries, modes, level and quick toggles.
   - Home screen: Settings → **Widgets**, or long-press the wallpaper →
     Widgets → OpenBuds. There is a small widget (mode and battery) and a
     medium one (all batteries and the modes).
   - App icon: long-press it for the three listening modes; drag one out to
     keep it on the home screen.

Updates install over the previous version. From 0.11.0 on, OpenBuds
installs them itself: when a newer version is out, tap **Update now** in the
banner or in Settings. It downloads the APK, checks it against the
release's SHA-256 checksum and hands it to Android's installer. The first
time, Android asks you to allow OpenBuds to install unknown apps and to
confirm the update; after that one tap is enough. With **Install updates
automatically** on, OpenBuds installs a newer version when you open it on
Wi-Fi, with no tap at all. Nothing runs in the background.

With a computer: `adb install -r OpenBuds-X.Y.Z.apk`.

### What the Android app asks for, and why

| Permission | Why |
|---|---|
| Nearby devices (`BLUETOOTH_CONNECT`) | Talk to the paired earbuds. The only runtime permission besides notifications. |
| Notifications (`POST_NOTIFICATIONS`) | The status notification, its mode buttons and the Live Update. |
| `POST_PROMOTED_NOTIFICATIONS` | Show that notification as a Live Update on Android 16 and later. |
| `FOREGROUND_SERVICE`, `FOREGROUND_SERVICE_CONNECTED_DEVICE` | Keep the connection while the earbuds are connected, when Stay connected in the background is off. |
| `REQUEST_OBSERVE_COMPANION_DEVICE_PRESENCE`, `REQUEST_COMPANION_RUN_IN_BACKGROUND`, `REQUEST_COMPANION_START_FOREGROUND_SERVICES_FROM_BACKGROUND` | Stay connected in the background: Android starts OpenBuds when the earbuds connect, without a permanent notification. |
| `RECEIVE_BOOT_COMPLETED` | Connect to earbuds that are already connected after the phone restarts. |
| `INTERNET` | The update check: when you open the app (at most every six hours) or tap Check for updates, it reads the list of OpenBuds releases on GitHub, and downloads an update when you ask for one. Nothing else goes online and nothing runs in the background. |
| `REQUEST_INSTALL_PACKAGES` | Install an update you asked for, after checking its checksum. Android still asks you to allow it once. |
| `UPDATE_PACKAGES_WITHOUT_USER_ACTION`, `ENFORCE_UPDATE_OWNERSHIP` | Let later updates install without a second confirmation (Android 12 and 14 on). |

No access to notifications, accessibility, SMS, contacts, location or the
microphone. The only network requests are the update check and the update
download above. Pausing media during calls uses audio focus and
resuming uses the play media key; neither needs a permission.

### Android developer verification

From September 30, 2026, certified Android devices in a few countries only
install apps whose developer is verified and whose package name is
registered, wherever the app comes from; Google plans to extend this to
every country in 2027. Installing with `adb` stays possible. OpenBuds is not
registered yet. To keep the APK installable everywhere, the owner registers
once in the Android Developer Console (a free limited-distribution account
for hobbyists, up to 20 devices, or a full account with a one-off fee and an
identity check) and registers the package name `io.github.micheledg.openbuds`
with the release signing certificate, which proves ownership by uploading an
APK signed with the release key.

## macOS (macOS 14 or later)

### With Homebrew

```sh
brew tap micheledg/tap
brew trust micheledg/tap
brew install --cask openbuds
```

From 0.10.0 on, OpenBuds updates itself: **Check for Updates…** offers
**Update Now**, which downloads the release, checks its SHA-256 checksum and
that it is signed with the same certificate, replaces the app and reopens
it. Settings → General → **Install Updates Automatically** does this without
asking when OpenBuds starts or its panel opens, never during a call.

Because the app updates itself, the cask declares `auto_updates`, and
Homebrew upgrades it only with `brew upgrade --greedy --cask openbuds`. A
running OpenBuds notices that Homebrew, or anything else, replaced it and
reopens on the new version within a few seconds (after the call, if one is
in progress). Updating from 0.9.0 or earlier, quit and reopen OpenBuds once
after the upgrade; those versions do not reopen themselves. The cask removes the quarantine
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

### Keyboard shortcuts and automations

OpenBuds answers these links. Open one with the **Open URLs** action of the
Shortcuts app, where a shortcut can have a keyboard shortcut, from Raycast,
or in Terminal with `open`:

| Link | What it does |
|---|---|
| `openbuds://noise-cancelling` | Noise cancelling |
| `openbuds://noise-cancelling/3` | Noise cancelling at a level from 1 to 5 |
| `openbuds://transparency` | Transparency |
| `openbuds://off` | Off |
| `openbuds://next-mode` | The next listening mode |
| `openbuds://connect` | Connects the earbuds, or takes their controls |
| `openbuds://panel` | Opens the panel |

### From source (no Gatekeeper prompt)

Needs Xcode or the Command Line Tools.

```sh
git clone https://github.com/MicheledG/OpenBuds.git
cd OpenBuds/macos
scripts/build-app.sh --install
```

Update such a copy with `git pull` and the same command: **Update Now** only
replaces a released app.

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
