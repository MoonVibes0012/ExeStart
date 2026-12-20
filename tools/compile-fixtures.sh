#!/usr/bin/env bash
# Compile test fixture .exe dengan mingw-w64 (kecil, boleh di-commit).
set -euo pipefail
cd "$(dirname "$0")/../tests/fixtures/exe"
cat > hello.c <<'EOF'
#include <stdio.h>
int main(int argc, char **argv) {
    printf("Hello from Win32!\n");
    printf("argv[0]: %s\n", argv[0]);
    return 0;
}
EOF
x86_64-w64-mingw32-gcc hello.c -o hello.exe
i686-w64-mingw32-gcc hello.c -o hello32.exe || echo "[i] hello32 skip (opsional rev A)"
file hello.exe hello32.exe 2>/dev/null; ls -lh hello*.exe
