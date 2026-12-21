#!/usr/bin/env bash
# Audit .so hasil build: arsitektur, p_align, dependensi ELF.
set -euo pipefail
DIR="${1:-app/src/main/jniLibs/arm64-v8a}"
READELF=${READELF:-llvm-readelf}
command -v "$READELF" >/dev/null || READELF=readelf
for f in "$DIR"/*.so; do
  echo "=== $f"
  file "$f"
  "$READELF" -h "$f" | grep -E 'Class|Machine|Type'
  "$READELF" -lW "$f" | grep -E 'LOAD' | head -4 || true
  if "$READELF" -lW "$f" | grep -q "0x4000"; then echo "  page_align: 16KB OK"; else echo "  WARN page_align: <16KB (rebuild dengan -Wl,-z,max-page-size=16384)"; fi
  "$READELF" -d "$f" | grep NEEDED | head -10 || true
done
