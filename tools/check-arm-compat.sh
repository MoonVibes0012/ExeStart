#!/usr/bin/env bash
# Audit .so hasil build: arsitektur, p_align, dependensi ELF.
set -euo pipefail
DIR="${1:-app/src/main/jniLibs/arm64-v8a}"
READELF=${READELF:-llvm-readelf}
command -v "$READELF" >/dev/null || READELF=readelf
# BH-26: glob tanpa file jangan dianggap kegagalan (shell polos dengan set -e).
shopt -s nullglob
files=("$DIR"/*.so)
shopt -u nullglob
if [ "${#files[@]}" -eq 0 ]; then
  echo "Tidak ada .so di $DIR (mode no-wine/box64 belum dibuild) — lewati audit ELF."
  exit 0
fi
for f in "${files[@]}"; do
  echo "=== $f"
  file "$f"
  "$READELF" -h "$f" | grep -E 'Class|Machine|Type'
  "$READELF" -lW "$f" | grep -E 'LOAD' | head -4 || true
  if "$READELF" -lW "$f" | grep -q "0x4000"; then echo "  page_align: 16KB OK"; else echo "  WARN page_align: <16KB (rebuild dengan -Wl,-z,max-page-size=16384)"; fi
  "$READELF" -d "$f" | grep NEEDED | head -10 || true
done
