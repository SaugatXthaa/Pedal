#!/bin/bash
# Builds the FRAMEWORK-FREE single-binary IPA from the Kotlin/Native
# linkReleaseExecutableIos* output (the pure-Kotlin UIApplicationMain entry in
# KotlinMain.kt). No Swift compiler, no Xcode, and critically NO embedded
# framework: the .app contains exactly ONE Mach-O binary + Info.plist + icons
# + the offline map assets.
#
# Why this variant exists: on-device re-signing tools (ESign/SideStore class)
# corrupt the replacement of an existing signature blob on LARGE EMBEDDED
# FRAMEWORKS — the v1.9.x diagnostic reports show launch validation passing,
# the UI appearing, then a silent SIGKILL when a corrupted framework code page
# first executes. A single-binary .app removes the embedded-framework
# replacement path entirely; it is the shape every such tool handles.
#
# Usage:
#   ./iosApp/build-kt-ipa.sh <executable> <output.ipa> [--adhoc]
#       default  → VIRGIN IPA: every pre-existing signature (the linker's
#                  ad-hoc LC_CODE_SIGNATURE) is stripped, so re-signing tools
#                  start from zero.
#       --adhoc  → keep/sign an ad-hoc signature (simulator installs).
set -euo pipefail

EXE_IN="${1:?usage: build-kt-ipa.sh <executable> <output.ipa> [--adhoc]}"
OUT_IPA="${2:?usage: build-kt-ipa.sh <executable> <output.ipa> [--adhoc]}"
shift 2

ADHOC=0
while [ $# -gt 0 ]; do
  case "$1" in
    --adhoc) ADHOC=1 ;;
    *) echo "unknown option: $1" >&2; exit 2 ;;
  esac
  shift
done

HERE="$(cd "$(dirname "$0")" && pwd)"
INVOCATION_DIR="$PWD"
WORK="$(mktemp -d)"
trap 'rm -rf "$WORK"' EXIT

APP="$WORK/Payload/MetroPulse.app"
mkdir -p "$APP"

echo "▸ single-binary bundling (framework-free kt variant)"
cp "$EXE_IN" "$APP/MetroPulse"
chmod +x "$APP/MetroPulse"
cp "$HERE/Support/Info.plist" "$APP/Info.plist"
# stamp the bundle version from BuildInfo.kt (single source of truth)
APP_VERSION=$(grep -oE 'VERSION_NAME = "[0-9.]+"' \
  "$HERE/../composeApp/src/commonMain/kotlin/com/scriptura/metropulse/update/BuildInfo.kt" \
  | cut -d '"' -f2 || true)
if [ -n "$APP_VERSION" ]; then
  plutil -replace CFBundleShortVersionString -string "$APP_VERSION" "$APP/Info.plist"
  echo "  version -> $APP_VERSION"
fi

# home-screen icons (declared in Info.plist CFBundleIcons)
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
# K/N executable links do NOT carry them either; CI runs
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

if [ "$ADHOC" = "1" ]; then
  echo "▸ ad-hoc signing (simulator/sideload fallback)"
  codesign --force --sign - --timestamp=none "$APP" >/dev/null 2>&1 || codesign --force --sign - "$APP"
  codesign --verify --strict --verbose=1 "$APP"
  echo "  ad-hoc signature verified OK"
else
  echo "▸ virgin mode — stripping the linker's pre-existing ad-hoc signature"
  codesign --remove-signature "$APP/MetroPulse" 2>/dev/null || true
  rm -rf "$APP/_CodeSignature"
  if otool -l "$APP/MetroPulse" | grep -q LC_CODE_SIGNATURE; then
    echo "!! main binary still carries LC_CODE_SIGNATURE — virgin strip failed" >&2
    exit 1
  fi
  echo "  single binary carries zero code signatures"
fi

# ── Structure gate: prove the framework-free shape ──────────────────────────
if [ -d "$APP/Frameworks" ]; then
  echo "!! Frameworks/ dir present — this must be a SINGLE-binary .app" >&2
  exit 1
fi
if otool -l "$APP/MetroPulse" | grep -q 'ComposeApp.framework'; then
  echo "!! binary still links ComposeApp.framework — wrong binary?" >&2
  exit 1
fi
ARCH=$(lipo -info "$APP/MetroPulse" 2>/dev/null | awk -F': ' '{print $NF}')
echo "  binary architecture: $ARCH"
SIZE=$(stat -f%z "$APP/MetroPulse")
echo "  single binary: $SIZE bytes (all Kotlin/Compose/Skia linked in)"
if [ "$SIZE" -lt 1000000 ]; then
  echo "!! binary suspiciously small (< 1 MB) — the Kotlin entry did not link?" >&2
  exit 1
fi
if ! plutil -extract CFBundleExecutable raw -o - "$APP/Info.plist" 2>/dev/null | grep -q MetroPulse; then
  echo "!! Info.plist CFBundleExecutable mismatch" >&2
  exit 1
fi
echo "  framework-free shape OK"

echo "▸ packing $OUT_IPA"
mkdir -p "$(dirname "$INVOCATION_DIR/$OUT_IPA")"
(cd "$WORK" && zip -q -r "$INVOCATION_DIR/$OUT_IPA" Payload)

echo "✓ $OUT_IPA"
