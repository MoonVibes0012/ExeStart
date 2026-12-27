#!/usr/bin/env bash
# Build the compact host-side ExeStart CLI for Linux x86_64.
#
# This is NOT a full Android-to-Linux port. It produces a small native binary
# for PE validation, log parsing, runtime detection, and launching a native ELF
# or a Windows PE through system Wine. It does not download Wine/Box64 and does
# not require Android SDK, NDK, Gradle, KVM, Docker, or a guest image.
set -euo pipefail

ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
CRATE="$ROOT/native/rust"
DIST="$ROOT/dist"
STAGE="$DIST/exestart-linux"
TARGET_TRIPLE="${EXESTART_LINUX_TARGET:-x86_64-unknown-linux-gnu}"

# Non-login shells (CI, cron, minimal containers) may not have Cargo on PATH.
if [[ -f "$HOME/.cargo/env" ]]; then
  # shellcheck disable=SC1091
  source "$HOME/.cargo/env"
fi

command -v cargo >/dev/null 2>&1 || {
  echo "FATAL: cargo not found; install Rust toolchain first." >&2
  exit 127
}

mkdir -p "$STAGE/bin" "$STAGE/docs"
(
  cd "$CRATE"
  cargo build --release --locked --target "$TARGET_TRIPLE"
)

BIN="$CRATE/target/$TARGET_TRIPLE/release/exestart-cli"
if [[ ! -x "$BIN" ]]; then
  # Some hosts use a different default target directory/triple.
  BIN="$(find "$CRATE/target" -path '*/release/exestart-cli' -type f -perm -111 | head -1)"
fi
[[ -n "$BIN" && -x "$BIN" ]] || { echo "FATAL: exestart-cli binary not found" >&2; exit 1; }

cp -f "$BIN" "$STAGE/bin/exestart-cli"
cp -f "$ROOT/docs/LINUX_NATIVE.md" "$STAGE/README.md"
chmod +x "$STAGE/bin/exestart-cli"

# Keep the package reproducible and small.
tar -C "$DIST" -czf "$DIST/exestart-linux-$TARGET_TRIPLE.tar.gz" exestart-linux
(
  cd "$DIST"
  sha256sum "exestart-linux-$TARGET_TRIPLE.tar.gz" > "exestart-linux-$TARGET_TRIPLE.tar.gz.sha256"
)

echo "Built: $DIST/exestart-linux-$TARGET_TRIPLE.tar.gz"
echo "SHA-256: $(awk '{print $1}' "$DIST/exestart-linux-$TARGET_TRIPLE.tar.gz.sha256")"
"$STAGE/bin/exestart-cli" --version
