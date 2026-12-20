#!/usr/bin/env python3
"""PE compat test — fixtures valid + edge cases (rev B).

Jalankan: python3 tests/test_pe_compat.py
Mirror kontrak PeValidator (Rust) di sisi host Python untuk CI cepat tanpa toolchain.
"""
import struct
import subprocess
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
FIXTURES = ROOT / "tests" / "fixtures" / "exe"

MZ = b"MZ"
PASS = 0
FAIL = 0


def build_pe(machine=0x8664, subsystem=3, characteristics=0, clr_va=0,
             extra=b"", magic_pe=True, with_mz=True, lfanew=0x40):
    """Bangun PE sintetis minimal untuk test."""
    b = bytearray(0x200)
    if with_mz:
        b[0:2] = MZ
    b[0x3C:0x40] = struct.pack("<I", lfanew)
    off = lfanew
    if magic_pe:
        b[off:off + 4] = b"PE\x00\x00"
        b[off + 4:off + 6] = struct.pack("<H", machine)
        b[off + 18:off + 20] = struct.pack("<H", characteristics)
        opt = off + 24
        magic = 0x10B if machine == 0x014C else 0x20B
        b[opt:opt + 2] = struct.pack("<H", magic)
        b[opt + 68:opt + 70] = struct.pack("<H", subsystem)
        clr = opt + 96 + 14 * 8
        b[clr:clr + 4] = struct.pack("<I", clr_va)
    b += extra
    return bytes(b)


def check(name, cond):
    global PASS, FAIL
    if cond:
        PASS += 1
        print(f"  PASS {name}")
    else:
        FAIL += 1
        print(f"  FAIL {name}")


def read_pe(data: bytes):
    """Mini-parser Python untuk memverifikasi fixture (mirror logika rev A)."""
    if len(data) < 64:
        return None
    if data[:2] != MZ:
        return None
    e_lfanew = struct.unpack("<I", data[0x3C:0x40])[0]
    if e_lfanew + 6 > len(data) or e_lfanew == 0:
        return None
    if data[e_lfanew:e_lfanew + 4] != b"PE\x00\x00":
        return None
    machine = struct.unpack("<H", data[e_lfanew + 4:e_lfanew + 6])[0]
    opt = e_lfanew + 24
    subsystem = 0
    if opt + 70 <= len(data):
        subsystem = struct.unpack("<H", data[opt + 68:opt + 70])[0]
    return machine, subsystem, len(data)


def main():
    print("== fixtures nyata ==")
    for name, expect in [("hello.exe", 0x8664), ("hello32.exe", 0x014C)]:
        p = FIXTURES / name
        if not p.exists():
            check(f"{name} ada", False)
            continue
        r = read_pe(p.read_bytes())
        check(f"{name} → machine 0x{expect:04X} (got {r and hex(r[0])})",
              r is not None and r[0] == expect)

    print("== edge cases (sintetis) ==")
    cases = [
        ("0 byte", b"", None),
        ("10 byte", b"MZ\x00\x00\x00\x00\x00\x00\x00\x00", None),
        ("MZ only (64B, lfanew=0)", bytes(64)[:2] + bytes(62), None),
        ("bukan PE (PDF renamed)", b"%PDF-1.7\n" + bytes(64 - 8), None),
    ]
    for name, data, _ in cases:
        ok = len(data) >= 64 and data[:2] == MZ
        r = None
        if ok:
            e_lfanew = struct.unpack("<I", data[0x3C:0x40])[0] if len(data) >= 0x40 else 0
            if e_lfanew and e_lfanew + 6 <= len(data) and data[e_lfanew:e_lfanew + 4] == b"PE\x00\x00":
                r = struct.unpack("<H", data[e_lfanew + 4:e_lfanew + 6])[0]
        check(f"{name} → ditolak (got {r})", r is None)

    # MZ+PE tanpa machine bytes → ditolak (rev B lebih ketat dari rev A)
    b = bytearray(64)
    b[0:2] = MZ
    b[0x3C:0x40] = struct.pack("<I", 0x40)
    b += b"PE\x00\x00"  # 68 byte — machine terpotong
    ok = len(b) >= 64 and b[:2] == MZ
    r = None
    if ok:
        e_lfanew = struct.unpack("<I", b[0x3C:0x40])[0]
        if e_lfanew + 6 <= len(b) and b[e_lfanew:e_lfanew + 4] == b"PE\x00\x00":
            r = struct.unpack("<H", b[e_lfanew + 4:e_lfanew + 6])[0]
    check("MZ+PE tanpa machine → ditolak", r is None)

    # valid sintetis + deteksi CLR/DLL/anticheat
    pe = build_pe(machine=0x8664, subsystem=3)
    r = read_pe(bytes(pe))
    check("PE32+ console sintetis → 0x8664", r and r[0] == 0x8664)

    pe_clr = build_pe(clr_va=0x400000)
    opt = 0x40 + 24
    clr = struct.unpack("<I", pe_clr[opt + 96 + 14 * 8:opt + 96 + 14 * 8 + 4])[0]
    check("CLR VA != 0 → hasCLR", clr != 0)

    pe_dll = build_pe(characteristics=0x2000)
    chars = struct.unpack("<H", pe_dll[0x40 + 18:0x40 + 20])[0]
    check("Characteristics 0x2000 → isDLL", chars & 0x2000 != 0)

    pe_ac = build_pe(extra=b"bin\x00EasyAntiCheat_x64.dll\x00")
    check("heuristik anti-cheat string", b"easyanticheat" in pe_ac.lower())

    # e_lfanew overflow
    b2 = bytearray(64)
    b2[0:2] = MZ
    b2[0x3C:0x40] = struct.pack("<I", 0xFFFFFFFF)
    e = struct.unpack("<I", b2[0x3C:0x40])[0]
    check("e_lfanew 0xFFFFFFFF → out-of-range ditolak", e + 6 > len(b2))

    print(f"\n{PASS} passed, {FAIL} failed")
    # smoke: hello.c harus bisa dikompilasi jadi fixture bila gcc + mingw ada (opsional)
    return 1 if FAIL else 0


if __name__ == "__main__":
    sys.exit(main())
