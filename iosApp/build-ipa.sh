#!/bin/bash
# Builds an IPA for iPhone device from the Kotlin/Native static framework +
# the Swift shell, without any .xcodeproj — pure toolchain calls.
#
# Usage:
#   ./iosApp/build-ipa.sh <framework-dir> <output.ipa>
#       → ad-hoc "sign -" IPA: sideload with AltStore / Sideloadly
#         / Xcode, or re-sign later with sign-ipa.sh.
#
#   ./iosApp/build-ipa.sh <framework-dir> <output.ipa> --virgin
#       → VIRGIN IPA: every pre-existing signature (linker ad-hoc, _CodeSignature)
#         is stripped, so re-signing tools start from zero. On-device signers
#         (ESign/SideStore class) are known to corrupt the replacement of an
#         existing signature blob on LARGE binaries — this variant avoids that
#         path entirely.
#
#   ./iosApp/build-ipa.sh <framework-dir> <output.ipa> \
#         --sign "<distribution identity>" --profile <path.mobileprovision>
#       → FULLY SIGNED IPA: embeds the provisioning profile, applies its
#         entitlements and signs with the given Apple distribution identity.
#         Installs directly on the devices listed in the profile (ad-hoc /
#         enterprise distribution) and is TestFlight-shaped.
set -euo pipefail

FRAMEWORK_DIR="${1:?usage: build-ipa.sh <framework-dir> <output.ipa> [--sign identity --profile profile]}"
OUT_IPA="${2:?usage: build-ipa.sh <framework-dir> <output.ipa>}"
shift 2

SIGN_IDENTITY=""
PROFILE=""
BUNDLE_ID=""
VIRGIN=0

while [ $# -gt 0 ]; do
  case "$1" in
    --sign)    SIGN_IDENTITY="${2:?--sign needs an identity}"; shift 2 ;;
    --profile) PROFILE="${2:?--profile needs a .mobileprovision}"; shift 2 ;;
    --bundle-id) BUNDLE_ID="${2:?--bundle-id needs a value}"; shift 2 ;;
    --virgin)  VIRGIN=1; shift ;;
    *) echo "unknown option: $1" >&2; exit 2 ;;
  esac
done

HERE="$(cd "$(dirname "$0")" && pwd)"
INVOCATION_DIR="$PWD"   # deterministic replacement for fragile $OLDPWD
WORK="$(mktemp -d)"
trap 'rm -rf "$WORK"' EXIT

APP="$WORK/Payload/MetroPulse.app"
mkdir -p "$APP"

echo "▸ compiling Swift entry (arm64, iOS 14+)"
# every Swift source in Source/ (MetroPulseApp.swift + CrashBox.swift black box)
# -rpath @executable_path/Frameworks: the dynamic ComposeApp.framework is
# embedded in Frameworks/, so dyld must resolve @rpath from there at launch.
xcrun -sdk iphoneos swiftc \
  -target arm64-apple-ios14.0 \
  -parse-as-library \
  -framework ComposeApp -F "$FRAMEWORK_DIR" \
  -Xlinker -rpath -Xlinker @executable_path/Frameworks \
  "$HERE"/Source/*.swift \
  -o "$APP/MetroPulse"

echo "▸ bundling"
cp "$HERE/Support/Info.plist" "$APP/Info.plist"
# stamp the bundle version from BuildInfo.kt (single source of truth) so the
# Settings page and OTA reports always agree with the Kotlin VERSION_NAME
APP_VERSION=$(grep -oE 'VERSION_NAME = "[0-9.]+"' \
  "$HERE/../composeApp/src/commonMain/kotlin/com/scriptura/metropulse/update/BuildInfo.kt" \
  | cut -d '"' -f2 || true)
if [ -n "$APP_VERSION" ]; then
  plutil -replace CFBundleShortVersionString -string "$APP_VERSION" "$APP/Info.plist"
  echo "  version -> $APP_VERSION"
fi
# profiles with a SPECIFIC application-identifier (non-wildcard, e.g. an
# in-house MDM profile for one exact app id) require the app bundle id to
# match — override it at packaging time, BEFORE the sanity check below
if [ -n "$BUNDLE_ID" ]; then
  plutil -replace CFBundleIdentifier -string "$BUNDLE_ID" "$APP/Info.plist"
  echo "  bundle id -> $BUNDLE_ID"
fi
mkdir -p "$APP/Frameworks"
# Embed the dynamic Kotlin/Compose framework — the app binary is only the
# small Swift shell; ALL Kotlin/Compose/Skia code ships inside this framework
# (standard Flutter/RN-style layout that every re-signing tool handles).
if [ ! -d "$FRAMEWORK_DIR/ComposeApp.framework" ]; then
  echo "!! expected dynamic framework at $FRAMEWORK_DIR/ComposeApp.framework" >&2
  echo "   (isStatic must be false in composeApp/build.gradle.kts)" >&2
  exit 1
fi
cp -R "$FRAMEWORK_DIR/ComposeApp.framework" "$APP/Frameworks/ComposeApp.framework"
echo "  embedded ComposeApp.framework: $(du -sh "$APP/Frameworks/ComposeApp.framework" | cut -f1)"
# home-screen icons (declared in Info.plist CFBundleIcons) — without them the
# app installs with a blank white tile (TrollStore/sideload installers)
if [ -d "$HERE/Icons" ]; then
  cp "$HERE/Icons/"*.png "$APP/"
fi
# offline bible packs (bundled translations — NSBundle.mainBundle/bible/*.json)
if [ -d "$HERE/Resources/bible" ]; then
  mkdir -p "$APP/bible"
  cp "$HERE/Resources/bible/"*.json "$APP/bible/"
  echo "  bundled bible packs: $(ls "$APP/bible" | wc -l | tr -d ' ') files, $(du -sh "$APP/bible" | cut -f1)"
fi
# real tuner reference tones (NSBundle.mainBundle/tuner/*.pcm)
if [ -d "$HERE/Resources/tuner" ]; then
  mkdir -p "$APP/tuner"
  cp "$HERE/Resources/tuner/"*.pcm "$APP/tuner/"
  echo "  bundled tuner notes: $(ls "$APP/tuner" | wc -l | tr -d ' ') files, $(du -sh "$APP/tuner" | cut -f1)"
fi

# exact chord-diagram library data (NSBundle.mainBundle/chords/<inst>/*.json)
if [ -d "$HERE/Resources/chords" ]; then
  cp -R "$HERE/Resources/chords" "$APP/chords"
  echo "  bundled chord data: $(find "$APP/chords" -name '*.json' | wc -l | tr -d ' ') files, $(du -sh "$APP/chords" | cut -f1)"
fi

# offline songbook (bundled songs — NSBundle.mainBundle/songs/*.json): the
# full 4,142-song library + every lyric book, so Songs works fully offline
if [ -d "$HERE/Resources/songs" ]; then
  mkdir -p "$APP/songs"
  cp "$HERE/Resources/songs/"*.json "$APP/songs/"
  echo "  bundled songbook: $(ls "$APP/songs" | wc -l | tr -d ' ') files, $(du -sh "$APP/songs" | cut -f1)"
fi

# Compose resources (IBM Plex fonts etc.) — CMP 1.7.x reads them at runtime
# from NSBundle.mainBundle.resourcePath/compose-resources, i.e. the .app ROOT.
# Gradle framework outputs do NOT carry them; CI runs
# :composeApp:exportIosComposeResources and points COMPOSE_RESOURCES_DIR here.
# Missing set = MissingResourceException at the first font draw (v1.38.1 crash).
RES_SRC="${COMPOSE_RESOURCES_DIR:-}"
if [ -z "$RES_SRC" ] || [ ! -d "$RES_SRC" ]; then
  echo "!! COMPOSE_RESOURCES_DIR is not set or missing: '$RES_SRC'" >&2
  echo "   run :composeApp:exportIosComposeResources before packaging — without" >&2
  echo "   the merged compose-resources/ dir in the .app bundle the app CRASHES" >&2
  echo "   on the first Compose font draw (Tetrad IBM Plex fonts)." >&2
  exit 1
fi
cp -R "$RES_SRC" "$APP/compose-resources"
if [ ! -f "$APP/compose-resources/font/ibm_plex_sans_regular.ttf" ]; then
  echo "!! compose-resources/font/ibm_plex_sans_regular.ttf missing after copy" >&2
  echo "   export is incomplete — refusing to ship a resource-less IPA:" >&2
  ls -R "$APP/compose-resources" >&2 | head -40 || true
  exit 1
fi
echo "  compose-resources: $(du -sh "$APP/compose-resources" | cut -f1), $(find "$APP/compose-resources" -type f | wc -l | tr -d ' ') files, fonts: $(ls "$APP/compose-resources/font" | wc -l | tr -d ' ')"


if [ -n "$SIGN_IDENTITY" ]; then
  echo "▸ signing (identity: $SIGN_IDENTITY)"

  if [ -z "$PROFILE" ] || [ ! -f "$PROFILE" ]; then
    echo "!! --sign was given but the provisioning profile is missing" >&2
    exit 1
  fi

  # 1. sanity: the profile must match the app's bundle id
  security cms -D -i "$PROFILE" > "$WORK/profile.plist"
  APP_ID_ENT=$(plutil -extract 'Entitlements.application-identifier' raw -o - "$WORK/profile.plist" 2>/dev/null || echo "")
  BUNDLE_ID=$(plutil -extract CFBundleIdentifier raw -o - "$APP/Info.plist")
  if [ -n "$APP_ID_ENT" ] && [[ "$APP_ID_ENT" != *"$BUNDLE_ID" ]]; then
    echo "!! provisioning profile is for '$APP_ID_ENT' but the app is '$BUNDLE_ID'" >&2
    echo "   create the profile for bundle id com.scriptura.metropulse" >&2
    exit 1
  fi

  # 2. embed the profile + extract its entitlements for codesign
  cp "$PROFILE" "$APP/embedded.mobileprovision"
  plutil -extract Entitlements xml1 -o "$WORK/entitlements.plist" "$WORK/profile.plist"

  # 3. sign nested code first (defensive — static framework has none), then the app
  find "$APP/Frameworks" -name "*.framework" -print0 2>/dev/null | while IFS= read -r -d '' fw; do
    codesign --force --sign "$SIGN_IDENTITY" --timestamp=none "$fw"
  done
  codesign --force --sign "$SIGN_IDENTITY" \
    --entitlements "$WORK/entitlements.plist" \
    --timestamp=none --generate-entitlement-der \
    "$APP"

  echo "▸ verifying signature"
  codesign --verify --strict --verbose=1 "$APP"
  codesign -dvv "$APP" 2>&1 | sed 's/^/    /'
else
  if [ "$VIRGIN" = "1" ]; then
    # VIRGIN variant: strip EVERY pre-existing signature so the user's signing
    # tool signs from zero instead of replacing an existing blob — the
    # replacement path is what corrupts large binaries on on-device signers.
    echo "▸ virgin mode — stripping every pre-existing signature"
    codesign --remove-signature "$APP/MetroPulse" 2>/dev/null || true
    find "$APP/Frameworks" -name "*.framework" -print0 2>/dev/null | while IFS= read -r -d '' fw; do
      codesign --remove-signature "$fw" 2>/dev/null || true
    done
    rm -rf "$APP/_CodeSignature"
    if otool -l "$APP/MetroPulse" | grep -q LC_CODE_SIGNATURE; then
      echo "!! main binary still carries LC_CODE_SIGNATURE — virgin strip failed" >&2
      exit 1
    fi
    FW_BIN="$APP/Frameworks/ComposeApp.framework/ComposeApp"
    if otool -l "$FW_BIN" | grep -q LC_CODE_SIGNATURE; then
      echo "!! framework binary still carries LC_CODE_SIGNATURE — virgin strip failed" >&2
      exit 1
    fi
    echo "  main binary + framework carry zero code signatures"
  else
    echo "▸ ad-hoc signing (unsigned IPA — sideload via AltStore/Sideloadly/Xcode)"
    # sign nested code first (the dynamic framework), then the app bundle —
    # same order the real-signing path uses
    find "$APP/Frameworks" -name "*.framework" -print0 2>/dev/null | while IFS= read -r -d '' fw; do
      codesign --force --sign - --timestamp=none "$fw"
    done
    codesign --force --sign - --timestamp=none "$APP" >/dev/null 2>&1 || codesign --force --sign - "$APP"
    # structural integrity gate: a broken ad-hoc signature would make every
    # re-signing tool start from a corrupt CodeDirectory
    codesign --verify --strict --verbose=1 "$APP"
    echo "  ad-hoc signature verified OK"
  fi
fi

# ── Structure gate: prove the IPA has the re-signing-tool-friendly shape ──
MAIN_BIN="$APP/MetroPulse"
FW_BIN="$APP/Frameworks/ComposeApp.framework/ComposeApp"
MAIN_SIZE=$(stat -f%z "$MAIN_BIN")
FW_SIZE=$(stat -f%z "$FW_BIN")
if [ "$MAIN_SIZE" -gt 8000000 ]; then
  echo "!! main binary is $MAIN_SIZE bytes — expected the small Swift shell (< 8 MB)." >&2
  echo "   A monolithic executable breaks free-cert re-signing tools." >&2
  exit 1
fi
if otool -l "$MAIN_BIN" | grep -q 'name.*@rpath/ComposeApp.framework/ComposeApp'; then
  echo "  main binary links @rpath/ComposeApp.framework/ComposeApp ✓"
else
  echo "!! main binary does NOT link the dynamic framework" >&2; exit 1
fi
if otool -l "$MAIN_BIN" | grep -q 'path.*@executable_path/Frameworks'; then
  echo "  main binary has LC_RPATH @executable_path/Frameworks ✓"
else
  echo "!! main binary missing LC_RPATH @executable_path/Frameworks" >&2; exit 1
fi
if otool -l "$FW_BIN" | grep -q 'name.*@rpath/ComposeApp.framework/ComposeApp'; then
  echo "  framework install name @rpath ✓"
else
  echo "!! framework install name is not @rpath-based" >&2; exit 1
fi
echo "  main binary: $MAIN_SIZE bytes | framework: $FW_SIZE bytes — shape OK"

echo "▸ packing $OUT_IPA"
mkdir -p "$(dirname "$INVOCATION_DIR/$OUT_IPA")"
(cd "$WORK" && zip -q -r "$INVOCATION_DIR/$OUT_IPA" Payload)

echo "✓ $OUT_IPA"
