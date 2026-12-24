#!/usr/bin/env bash
# BH-109: watcher commit + push realtime.
#
# Tujuan: setiap perubahan file di working tree segera dikomit dan dipush ke
# `main` agar tidak ada pekerjaan yang tertahan bila sesi/token berhenti.
# Kredensial tidak pernah ditulis ke repo: remote memakai URL polos dan
# credential diambil dari git credential helper (~/.git-credentials, 0600).
#
# Pemakaian:
#   bash tools/auto-commit-watcher.sh          # interval default 5 detik
#   AUTO_COMMIT_INTERVAL=15 bash tools/auto-commit-watcher.sh
#
# Aman dihentikan: Ctrl/Cmd+C; hanya commit bila ada perubahan ter-stage.
set -u

ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
cd "$ROOT" || { echo "tidak bisa masuk $ROOT"; exit 1; }

INTERVAL="${AUTO_COMMIT_INTERVAL:-5}"
BRANCH="${AUTO_COMMIT_BRANCH:-main}"

# Lapisan kedua keamanan: remote tidak boleh memuat token inline.
case "$(git config --get remote.origin.url || true)" in
  *ghp_*|*gho_*|*github_pat_*)
    echo "FATAL: remote.origin.url memuat token — perbaiki ke URL polos sebelum watcher jalan."
    exit 1 ;;
esac

echo "[auto-commit] root=$ROOT branch=$BRANCH interval=${INTERVAL}s"

while true; do
  sleep "$INTERVAL"

  # Tidak ada perubahan → idle.
  [ -z "$(git status --porcelain --untracked-files=all)" ] && continue

  git add -A

  # Artefak/secret lokal yang tidak boleh ter-commit meski lolos .gitignore.
  git reset -q -- local.properties 2>/dev/null || true
  git reset -q -- '*.apk' '*.aab' '*.so' '*.jks' '*.keystore' 2>/dev/null || true

  # Tolak commit bila ada string token GitHub yang ikut ter-stage.
  if git grep --cached -Iq -E 'ghp_[A-Za-z0-9]{20,}|gho_[A-Za-z0-9]{20,}|github_pat_[A-Za-z0-9_]{20,}'; then
    echo "[auto-commit] DITOLAK: pola token ter-stage — file tidak dikomit. Periksa diff."
    git reset -q
    continue
  fi

  git diff --cached --quiet && continue

  msg="chore(auto): realtime sync $(date '+%Y-%m-%d %H:%M:%S %Z')"
  if ! git commit -m "$msg" >/dev/null 2>&1; then
    echo "[auto-commit] commit gagal (tree kosong/lock) — coba lagi siklus berikutnya"
    continue
  fi

  pushed=0
  for attempt in 1 2 3; do
    if git push origin "$BRANCH" >/tmp/exestart-auto-push.log 2>&1; then
      pushed=1
      echo "[auto-commit] pushed: $msg"
      break
    fi
    echo "[auto-commit] push percobaan $attempt gagal — lihat /tmp/exestart-auto-push.log"
    sleep 5
  done
  [ "$pushed" -eq 1 ] || echo "[auto-commit] perubahan lokal sudah dikomit; push belum berhasil (token/network)."
done
