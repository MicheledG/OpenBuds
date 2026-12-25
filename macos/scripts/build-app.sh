#!/usr/bin/env bash
# Builds OpenBuds.app from source and signs it.
#
#   scripts/build-app.sh [--version X.Y.Z] [--universal] [--install]
#
# Signing: ad-hoc by default. Set OPENBUDS_SIGN_IDENTITY to the name of a
# code-signing certificate in your login keychain (a self-made one is fine) so
# that macOS keeps the Bluetooth permission across rebuilds.
set -euo pipefail

cd "$(dirname "$0")/.."
# The last macOS release in this copy's history, so the app can tell what it is.
version="$(git describe --tags --match 'macos-v*' --abbrev=0 2>/dev/null | sed 's/^macos-v//' || true)"
version="${version:-0.0.0}"
universal=0
install=0
while [ $# -gt 0 ]; do
  case "$1" in
    --version) version="$2"; shift 2 ;;
    --universal) universal=1; shift ;;
    --install) install=1; shift ;;
    *) echo "unknown option $1" >&2; exit 2 ;;
  esac
done

if [ "$universal" = 1 ]; then
  swift build -c release --product OpenBuds --arch arm64 --arch x86_64
  bin=".build/apple/Products/Release/OpenBuds"
else
  swift build -c release --product OpenBuds
  bin="$(swift build -c release --show-bin-path)/OpenBuds"
fi

app="build/OpenBuds.app"
rm -rf "$app"
mkdir -p "$app/Contents/MacOS" "$app/Contents/Resources"
cp "$bin" "$app/Contents/MacOS/OpenBuds"
cp Resources/Info.plist "$app/Contents/Info.plist"
cp -R Resources/en.lproj Resources/it.lproj "$app/Contents/Resources/"

# App icon: the layered Icon Composer icon (Liquid Glass on macOS 26+) when
# this Xcode's actool can compile it, else the committed AppIcon.car and
# AppIcon.icns compiled from it. Recompile both after editing the .icon:
#   xcrun actool "$PWD/Resources/AppIcon.icon" --compile <dir> --platform macosx \
#     --minimum-deployment-target 14.0 --app-icon AppIcon --output-partial-info-plist <dir>/p.plist
# OPENBUDS_PREBUILT_ICON=1 forces the prebuilt files, to test that path.
icon_out="$(mktemp -d)"
if [ -z "${OPENBUDS_PREBUILT_ICON:-}" ] && xcrun actool "$PWD/Resources/AppIcon.icon" --compile "$icon_out" --platform macosx \
     --minimum-deployment-target 14.0 --app-icon AppIcon \
     --output-partial-info-plist "$icon_out/partial.plist" >/dev/null 2>&1 \
   && [ -f "$icon_out/Assets.car" ]; then
  cp "$icon_out/Assets.car" "$icon_out/AppIcon.icns" "$app/Contents/Resources/"
  /usr/libexec/PlistBuddy -c "Add :CFBundleIconName string AppIcon" "$app/Contents/Info.plist"
  echo "app icon: compiled from Resources/AppIcon.icon"
else
  # Prebuilt from the same .icon by a newer actool (macOS 26+ host); the CI
  # runners' actool cannot compile .icon files.
  cp Resources/AppIcon.car "$app/Contents/Resources/Assets.car"
  cp Resources/AppIcon.icns "$app/Contents/Resources/AppIcon.icns"
  /usr/libexec/PlistBuddy -c "Add :CFBundleIconName string AppIcon" "$app/Contents/Info.plist"
  echo "app icon: prebuilt Resources/AppIcon.car and .icns (this actool cannot compile .icon files)"
fi
rm -rf "$icon_out"
/usr/libexec/PlistBuddy -c "Set :CFBundleShortVersionString $version" "$app/Contents/Info.plist"
build_number="$(echo "$version" | awk -F. '{ printf "%d", $1 * 10000 + $2 * 100 + $3 }')"
/usr/libexec/PlistBuddy -c "Set :CFBundleVersion $build_number" "$app/Contents/Info.plist"

identity="${OPENBUDS_SIGN_IDENTITY:--}"
codesign --force --sign "$identity" --timestamp=none "$app"
codesign --verify --strict "$app"
echo "built $app ($version, signed with ${identity/#-/ad-hoc})"

if [ "$install" = 1 ]; then
  pkill -x OpenBuds 2>/dev/null || true
  rm -rf /Applications/OpenBuds.app
  cp -R "$app" /Applications/
  open /Applications/OpenBuds.app
  echo "installed /Applications/OpenBuds.app"
fi
