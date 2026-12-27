#!/usr/bin/env bash
# Compact live-runtime smoke test for nonkernel-rs.
#
# The guest is a disposable Linux AArch64 runtime. It verifies that the kernel,
# init path, and command execution work without KVM. It does NOT claim to run
# Android APKs or x86_64 Windows PE files: those require Android/Bionic/Wine
# and are outside the Linux guest ABI.
set -euo pipefail

ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
NONKERNEL="${NONKERNEL_RS:-nonkernel-rs}"
DISTRO="${NONKERNEL_DISTRO:-none}"
MEM="${NONKERNEL_MEM:-128}"
CPUS="${NONKERNEL_CPUS:-1}"
TIMEOUT_MS="${NONKERNEL_TIMEOUT_MS:-60000}"
OUT="${NONKERNEL_SMOKE_JSON:-$ROOT/dist/live-runtime-smoke.json}"

if [[ -f "$HOME/.cargo/env" ]]; then
  # shellcheck disable=SC1091
  source "$HOME/.cargo/env"
fi

# Some sandbox proxies terminate TLS with a private CA. This is opt-in and
# should only be used when the host network is known to require it.
if [[ "${NONKERNEL_TLS_INSECURE:-0}" == "1" ]]; then
  export NONKERNEL_RS_TLS_INSECURE=1
fi

if ! command -v "$NONKERNEL" >/dev/null 2>&1; then
  echo "FATAL: nonkernel-rs not found in PATH; set NONKERNEL_RS=/path/to/nonkernel-rs" >&2
  exit 127
fi

mkdir -p "$(dirname "$OUT")"

# Fetch is idempotent and verifies the pinned artifact. --distro none keeps the
# smoke test compact; the guest still has a shell/init path for `uname`.
"$NONKERNEL" fetch \
  --distro "$DISTRO" \
  --mem "$MEM" \
  --cpus "$CPUS" \
  --json \
  > "$OUT.fetch.json"

set +e
"$NONKERNEL" exec \
  --distro "$DISTRO" \
  --mem "$MEM" \
  --cpus "$CPUS" \
  --timeout-ms "$TIMEOUT_MS" \
  --json \
  -- sh -c 'uname -a; test -x /bin/sh || test -x /bin/busybox' \
  > "$OUT" 2> "$OUT.stderr"
code=$?
set -e

if [[ $code -eq 0 ]]; then
  echo "PASS: nonkernel live Linux runtime executed a guest command"
  echo "JSON: $OUT"
  exit 0
fi

echo "FAIL: nonkernel live runtime smoke exited $code" >&2
echo "stderr: $OUT.stderr" >&2
echo "JSON: $OUT" >&2
exit "$code"
