#!/usr/bin/env bash
set -euo pipefail

# Cross-compile Nullgate's Rust JNI engine (`libnullgate.so`) for Android ABIs
# with 16 KiB ELF LOAD alignment (required for Android 15+ 16KB page-size devices).

SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
REPO_ROOT="$(cd "$SCRIPT_DIR/.." && pwd)"
RUST_DIR="$REPO_ROOT/rust"
JNI_LIBS_DIR="$REPO_ROOT/android/app/src/main/jniLibs"

ANDROID_SDK="${ANDROID_HOME:-${ANDROID_SDK_ROOT:-$HOME/android-sdk}}"
if [[ -z "${ANDROID_NDK_HOME:-}" ]]; then
  ANDROID_NDK_HOME="$(ls -d "$ANDROID_SDK/ndk/"* 2>/dev/null | sort -V | tail -n 1 || true)"
fi

if [[ -z "$ANDROID_NDK_HOME" || ! -d "$ANDROID_NDK_HOME" ]]; then
  echo "ERROR: Android NDK not found. Set ANDROID_NDK_HOME or install NDK under \$ANDROID_HOME/ndk/." >&2
  exit 1
fi

HOST_OS="$(uname -s | tr '[:upper:]' '[:lower:]')"
HOST_ARCH="$(uname -m)"
case "$HOST_OS" in
  linux)  PREBUILT="linux-x86_64" ;;
  darwin) PREBUILT="darwin-x86_64" ;;
  *)      echo "Unsupported host OS: $HOST_OS" >&2; exit 1 ;;
esac

TOOLCHAIN="$ANDROID_NDK_HOME/toolchains/llvm/prebuilt/$PREBUILT/bin"
API_LEVEL="${ANDROID_API_LEVEL:-28}"
ABIS="${1:-arm64-v8a x86_64}"

echo "Using Android NDK: $ANDROID_NDK_HOME (API $API_LEVEL)"

build_abi() {
  local abi="$1"
  local rust_target clang_prefix cargo_env_target

  case "$abi" in
    arm64-v8a)
      rust_target="aarch64-linux-android"
      clang_prefix="aarch64-linux-android${API_LEVEL}"
      cargo_env_target="AARCH64_LINUX_ANDROID"
      ;;
    x86_64)
      rust_target="x86_64-linux-android"
      clang_prefix="x86_64-linux-android${API_LEVEL}"
      cargo_env_target="X86_64_LINUX_ANDROID"
      ;;
    armeabi-v7a)
      rust_target="armv7-linux-androideabi"
      clang_prefix="armv7a-linux-androideabi${API_LEVEL}"
      cargo_env_target="ARMV7_LINUX_ANDROIDEABI"
      ;;
    *)
      echo "Unknown ABI: $abi" >&2
      exit 1
      ;;
  esac

  echo "=== Building libnullgate.so for $abi ($rust_target) ==="
  env \
    "CC_${rust_target//-/_}=$TOOLCHAIN/${clang_prefix}-clang" \
    "AR_${rust_target//-/_}=$TOOLCHAIN/llvm-ar" \
    "CARGO_TARGET_${cargo_env_target}_LINKER=$TOOLCHAIN/${clang_prefix}-clang" \
    "CARGO_TARGET_${cargo_env_target}_RUSTFLAGS=-C link-arg=-Wl,-z,max-page-size=16384" \
    cargo build --release --manifest-path "$RUST_DIR/Cargo.toml" -p nullgate-ffi --target "$rust_target"

  mkdir -p "$JNI_LIBS_DIR/$abi"
  cp "$RUST_DIR/target/$rust_target/release/libnullgate.so" "$JNI_LIBS_DIR/$abi/libnullgate.so"

  local sym_count
  sym_count="$("$TOOLCHAIN/llvm-nm" -D --defined-only "$JNI_LIBS_DIR/$abi/libnullgate.so" | grep -c Java_dev_nullgate_app_vpn_NativeBridge || true)"
  echo "  -> Installed $JNI_LIBS_DIR/$abi/libnullgate.so ($(du -h "$JNI_LIBS_DIR/$abi/libnullgate.so" | awk '{print $1}'), $sym_count JNI symbols)"
}

for abi in $ABIS; do
  build_abi "$abi"
done

echo "Done! All native libraries built and installed."
