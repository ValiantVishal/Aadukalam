#!/usr/bin/env bash
# Builds Aadukalam for Linux (.deb) or macOS (.dmg) with its own jlink runtime, like
# build-windows.ps1 does for Windows. Used by .github/workflows/release.yml.
#
#   packaging/build-unix.sh [--skip-tests]
#
# Needs a JDK 21+ with jpackage on PATH or in JAVA_HOME. Linux: dpkg-deb and fakeroot.
# macOS: the app asks for the microphone, so NSMicrophoneUsageDescription goes into Info.plist.
set -euo pipefail

ROOT="$(cd "$(dirname "$0")/.." && pwd)"
PACK="$ROOT/packaging"
OUT="$PACK/out"
WORK="$OUT/work"
APP=Aadukalam
VENDOR=Aadukalam
DESCRIPTION="Ludo with friends on your Wi-Fi, with voice chat"
JAVA_BIN="${JAVA_HOME:+$JAVA_HOME/bin/}"

MVN_ARGS=(-B clean package)
if [[ "${1:-}" == "--skip-tests" ]]; then
  MVN_ARGS+=(-DskipTests)
fi

VERSION="$(sed -n 's:.*<version>\(.*\)</version>.*:\1:p' "$ROOT/pom.xml" | head -1)"
VERSION="${VERSION%-SNAPSHOT}"
echo "Version: $VERSION"

(cd "$ROOT" && bash ./mvnw "${MVN_ARGS[@]}")

rm -rf "$OUT"
mkdir -p "$WORK/input"
cp "$(ls "$ROOT"/client/target/client-*.jar | grep -v original- | head -1)" "$WORK/input/aadukalam.jar"

MODULES="$("${JAVA_BIN}jdeps" --ignore-missing-deps --print-module-deps --multi-release 21 "$WORK/input/aadukalam.jar")"
echo "Modules: $MODULES"
"${JAVA_BIN}jlink" --add-modules "$MODULES" --strip-debug --no-header-files --no-man-pages \
  --compress=zip-9 --output "$WORK/runtime"

COMMON=(--name "$APP" --app-version "$VERSION" --vendor "$VENDOR" --description "$DESCRIPTION")

case "$(uname -s)" in
  Linux)
    "${JAVA_BIN}jpackage" --type deb "${COMMON[@]}" --dest "$OUT" \
      --input "$WORK/input" --main-jar aadukalam.jar --main-class com.ludorooms.client.ChatClient \
      --runtime-image "$WORK/runtime" --icon "$PACK/icons/aadukalam-512.png" \
      --linux-shortcut --linux-menu-group Game --linux-package-name aadukalam
    ;;
  Darwin)
    # .icns from the PNGs
    ICONSET="$WORK/aadukalam.iconset"
    mkdir -p "$ICONSET"
    for s in 16 32 128 256 512; do
      sips -z $s $s "$PACK/icons/aadukalam-512.png" --out "$ICONSET/icon_${s}x${s}.png" >/dev/null
      d=$((s * 2))
      if [[ $d -le 512 ]]; then
        sips -z $d $d "$PACK/icons/aadukalam-512.png" --out "$ICONSET/icon_${s}x${s}@2x.png" >/dev/null
      fi
    done
    iconutil -c icns "$ICONSET" -o "$WORK/aadukalam.icns"

    "${JAVA_BIN}jpackage" --type app-image "${COMMON[@]}" --dest "$WORK/image" \
      --input "$WORK/input" --main-jar aadukalam.jar --main-class com.ludorooms.client.ChatClient \
      --runtime-image "$WORK/runtime" --icon "$WORK/aadukalam.icns"
    PLIST="$WORK/image/$APP.app/Contents/Info.plist"
    /usr/libexec/PlistBuddy -c "Add :NSMicrophoneUsageDescription string 'Aadukalam uses the microphone for push-to-talk voice chat with the other players.'" "$PLIST"
    # the plist changed: sign again (ad hoc, no developer account)
    codesign --force --deep --sign - "$WORK/image/$APP.app"
    "${JAVA_BIN}jpackage" --type dmg --app-image "$WORK/image/$APP.app" "${COMMON[@]}" --dest "$OUT"
    ;;
  *)
    echo "Unsupported system: $(uname -s)" >&2
    exit 1
    ;;
esac

ls -lh "$OUT"
