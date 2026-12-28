#!/bin/sh
# Builds the `shared` Kotlin module with the Kotlin Toolchain (Amper) and packages it as a
# static `Shared.framework` for the watchOS app. The Toolchain has no watchOS app product,
# so the framework step is done here with the Kotlin/Native compiler it already provisions.
#
# Run from Xcode (build phase) or by hand:
#   PLATFORM_NAME=watchsimulator ARCHS=arm64 CONFIGURATION=Debug watchApp/build-kotlin-framework.sh
set -eu

SCRIPT_DIR="$(cd "$(dirname "$0")" && pwd)"
ROOT="$(cd "$SCRIPT_DIR/.." && pwd)"
PLATFORM_NAME="${PLATFORM_NAME:-watchsimulator}"
ARCHS="${ARCHS:-arm64}"
CONFIGURATION="${CONFIGURATION:-Debug}"
OUT_DIR="$SCRIPT_DIR/Frameworks/$CONFIGURATION-$PLATFORM_NAME"

# Xcode runs scripts with a minimal environment; make sure java is found by the wrapper.
export PATH="/usr/bin:/bin:/usr/sbin:/sbin:/opt/homebrew/bin:$PATH"

cd "$ROOT"
./kotlin build -m shared

# Locate konanc: $KONAN_HOME wins, else the one the Toolchain extracted into its cache.
KOTLIN_VERSION="$(sed -n 's/^ *version: *\([0-9.]*\).*/\1/p' shared/module.yaml | head -1)"
CACHE="${KOTLIN_CACHE:-$HOME/Library/Caches/JetBrains/Kotlin}"
if [ -n "${KONAN_HOME:-}" ]; then
  KONANC="$KONAN_HOME/bin/konanc"
else
  KONANC="$(ls -d "$CACHE"/extract.cache/*kotlin-native-prebuilt-"$KOTLIN_VERSION"-*.d/bin/konanc 2>/dev/null | head -1)"
fi
[ -x "${KONANC:-}" ] || { echo "error: konanc $KOTLIN_VERSION not found; set KONAN_HOME" >&2; exit 1; }

# Xcode arch -> Amper platform / konan target
target_for() {
  case "$PLATFORM_NAME/$1" in
    watchsimulator/arm64) echo "WatchosSimulatorArm64 watchos_simulator_arm64" ;;
    watchos/arm64_32)     echo "WatchosArm64 watchos_arm64" ;;
    watchos/arm64)        echo "WatchosDeviceArm64 watchos_device_arm64" ;;
    *) echo "error: unsupported $PLATFORM_NAME/$1" >&2; exit 1 ;;
  esac
}

OPT=""; [ "$CONFIGURATION" = "Release" ] && OPT="-opt"
WORK="$ROOT/build/watch-framework/$CONFIGURATION-$PLATFORM_NAME"
rm -rf "$WORK" && mkdir -p "$WORK"
FRAMEWORKS=""
for ARCH in $ARCHS; do
  set -- $(target_for "$ARCH")
  KLIB="$ROOT/build/tasks/_shared_compile${1}Debug/shared.klib"
  mkdir -p "$WORK/$ARCH"
  "$KONANC" -produce framework -Xstatic-framework $OPT -target "$2" \
    -library "$KLIB" -Xinclude="$KLIB" -module-name Shared -o "$WORK/$ARCH/Shared"
  FRAMEWORKS="$FRAMEWORKS $WORK/$ARCH/Shared.framework"
done

rm -rf "$OUT_DIR" && mkdir -p "$OUT_DIR"
set -- $FRAMEWORKS
cp -R "$1" "$OUT_DIR/Shared.framework"
if [ $# -gt 1 ]; then
  BINS=""; for F in "$@"; do BINS="$BINS $F/Shared"; done
  lipo -create $BINS -output "$OUT_DIR/Shared.framework/Shared"
fi
echo "Shared.framework -> $OUT_DIR"
