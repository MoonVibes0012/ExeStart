#!/usr/bin/env python3
"""
exe_game_profile.py — Windows .exe & game compatibility profiler for ExeStart (ARM64 / Android 8+).

Zero-dependency scanner that inspects DOS/PE/COFF headers, section names, and
embedded runtime strings (DirectX, Vulkan, OpenGL, XInput, Unity, Unreal, Godot,
SDL, FMOD, SteamAPI, UPX packer, anti-cheat) and emits concrete Box64 + Hangover
Wine environment recommendations.

Usage:
  python3 tools/exe_game_profile.py <path/to/game.exe> [--json] [--android-api 26]
"""

from __future__ import annotations

import argparse
import json
import os
import struct
import sys
from typing import Any

MACHINES = {
    0x014C: ("x86_32", "PE32"),
    0x8664: ("x86_64", "PE32+"),
    0xAA64: ("ARM64", "PE32+"),
    0xA641: ("ARM64EC", "PE32+"),
    0x01C4: ("ARMv7-Thumb2", "PE32"),
}

SCAN_CAP = 8 * 1024 * 1024  # scan up to first 8 MiB

FINGERPRINTS: dict[str, list[bytes]] = {
    "d3d9": [b"d3d9.dll"],
    "d3d11": [b"d3d11.dll", b"dxgi.dll"],
    "d3d12": [b"d3d12.dll"],
    "vulkan": [b"vulkan-1.dll"],
    "opengl": [b"opengl32.dll"],
    "xinput": [b"xinput1_3.dll", b"xinput1_4.dll", b"xinput9_1_0.dll"],
    "dinput": [b"dinput8.dll", b"dinput.dll"],
    "sdl": [b"sdl2.dll", b"sdl.dll"],
    "unity": [b"unityplayer.dll", b"mono-2.0-bdwgc.dll", b"gameassembly.dll"],
    "unreal": [b"ue4-", b"unrealengine", b"epicgames"],
    "godot": [b"godot", b"libgodot"],
    "fmod": [b"fmod.dll", b"fmod64.dll", b"fmodstudio.dll"],
    "steam": [b"steam_api64.dll", b"steam_api.dll"],
    "upx_packed": [b"upx0", b"upx1"],
    "anti_cheat": [
        b"easyanticheat",
        b"battleye",
        b"npggnt",
        b"nprotect.dll",
        b"gameguard",
        b"xigncode",
        b"faceit.dll",
        b"eseaclient",
        b"vmprotect",
        b"themida",
    ],
}


def inspect_exe(path: str, android_api: int = 26) -> dict[str, Any]:
    size = os.path.getsize(path)
    with open(path, "rb") as f:
        data = f.read(min(size, SCAN_CAP))

    if len(data) < 64 or data[:2] != b"MZ":
        return {"file": os.path.basename(path), "valid": False, "reason": "Missing MZ header or file < 64 bytes"}

    e_lfanew = struct.unpack_from("<I", data, 0x3C)[0]
    if e_lfanew == 0 or e_lfanew + 24 > len(data):
        return {"file": os.path.basename(path), "valid": False, "reason": "Invalid e_lfanew offset"}
    if data[e_lfanew : e_lfanew + 4] != b"PE\x00\x00":
        return {"file": os.path.basename(path), "valid": False, "reason": "Missing PE\\0\\0 signature"}

    machine, num_sections, _, _, _, opt_size, chars = struct.unpack_from("<HHIIIHH", data, e_lfanew + 4)
    is_dll = bool(chars & 0x2000)
    is_laa = bool(chars & 0x0020)

    opt_off = e_lfanew + 24
    magic = struct.unpack_from("<H", data, opt_off)[0] if opt_off + 2 <= len(data) else 0
    is_64 = magic == 0x20B
    subsystem = struct.unpack_from("<H", data, opt_off + 68)[0] if opt_off + 70 <= len(data) else 0

    rva_count_off, dd_base_off = (108, 112) if is_64 else (92, 96)
    num_rva = struct.unpack_from("<I", data, opt_off + rva_count_off)[0] if opt_off + rva_count_off + 4 <= len(data) else 0
    has_clr = False
    if num_rva > 14 and opt_off + dd_base_off + 14 * 8 + 4 <= len(data):
        clr_va = struct.unpack_from("<I", data, opt_off + dd_base_off + 14 * 8)[0]
        has_clr = clr_va != 0

    # Parse section names
    sec_off = opt_off + opt_size
    sections: list[str] = []
    for i in range(min(num_sections, 32)):
        off = sec_off + i * 40
        if off + 8 > len(data):
            break
        raw_name = data[off : off + 8].split(b"\x00", 1)[0].decode("ascii", errors="replace")
        sections.append(raw_name)

    lower = data.lower()
    detected = [tag for tag, needles in FINGERPRINTS.items() if any(n in lower for n in needles)]
    arch, pe_fmt = MACHINES.get(machine, (f"unknown(0x{machine:04x})", "PE?"))

    env: dict[str, str] = {
        "BOX64_DYNAREC": "1",
        "BOX64_DYNAREC_BIGBLOCK": "2",
        "BOX64_DYNAREC_SAFEFLAGS": "1",
        "BOX64_DYNAREC_STRONGMEM": "1",
        "WINE_LARGE_ADDRESS_AWARE": "1",
    }
    notes: list[str] = []

    if arch in ("ARM64", "ARM64EC"):
        env.pop("BOX64_DYNAREC", None)
        notes.append("Native ARM64/ARM64EC PE — run directly under Hangover Wine without x86 JIT.")
    elif arch == "x86_32":
        notes.append("32-bit x86 game/exe — requires BOX32=ON or WoW64 build.")
        if not is_laa:
            notes.append("IMAGE_FILE_LARGE_ADDRESS_AWARE not set; WINE_LARGE_ADDRESS_AWARE=1 helps memory stability.")
    elif arch == "ARMv7-Thumb2":
        notes.append("ARMv7 PE is not covered by arm64-v8a only builds.")

    if "unity" in detected:
        env["BOX64_DYNAREC_BIGBLOCK"] = "1"
        env["BOX64_DYNAREC_FASTROUND"] = "0"
        notes.append("Unity detected — lower BIGBLOCK=1 improves GC/Mono stability on ARM64.")
    if "unreal" in detected:
        env["BOX64_DYNAREC_BIGBLOCK"] = "2"
        env["BOX64_DYNAREC_STRONGMEM"] = "2"
        notes.append("Unreal detected — STRONGMEM=2 reduces race crashes on multi-threaded ARM64.")
    if "d3d11" in detected or "d3d12" in detected:
        env["WINEDLLOVERRIDES"] = "d3d11,dxgi=n,b"
        notes.append("DX11/DX12 detected — use DXVK on Vulkan-capable GPUs, or WineD3D fallback on older Android 8 GPUs.")
    elif "d3d9" in detected:
        notes.append("DX9 detected — WineD3D OpenGL or DXVK d3d9 wrapper supported.")
    if "opengl" in detected:
        env["MESA_GL_VERSION_OVERRIDE"] = "3.3COMPAT"
    if "xinput" in detected:
        notes.append("XInput detected — ExeStart virtual controller XInput bitmask maps directly.")
    elif "dinput" in detected:
        notes.append("DirectInput detected — ensure Wine dinput8 bridge maps ExeStart events.")
    if "upx_packed" in detected:
        notes.append("UPX-packed binary detected — unpacking or BOX64_DYNAREC_SAFEFLAGS=2 improves launch reliability.")
        env["BOX64_DYNAREC_SAFEFLAGS"] = "2"
    if "anti_cheat" in detected:
        notes.append("Anti-cheat string detected — likely incompatible with Wine/Box64.")
    if has_clr:
        notes.append(".NET/CLR header detected — requires Wine Mono or native .NET runtime.")
    if android_api < 28:
        notes.append("Android 8 (API 26–27): use compat/posix_spawn_shim + compat/android8_compat_shim (memfd/getrandom).")

    return {
        "file": os.path.basename(path),
        "valid": True,
        "size_bytes": size,
        "arch": arch,
        "format": pe_fmt,
        "subsystem": "GUI" if subsystem == 2 else ("CUI" if subsystem == 3 else f"other({subsystem})"),
        "is_dll": is_dll,
        "is_large_address_aware": is_laa,
        "has_clr": has_clr,
        "sections": sections,
        "detected_features": detected,
        "recommended_env": env,
        "notes": notes,
    }


def main() -> int:
    ap = argparse.ArgumentParser(description="ExeStart Windows .exe & game compatibility profiler")
    ap.add_argument("exe", help="Path to Windows .exe/.dll")
    ap.add_argument("--android-api", type=int, default=26, help="Target Android API level (default: 26)")
    ap.add_argument("--json", action="store_true", help="Print JSON output")
    args = ap.parse_args()

    res = inspect_exe(args.exe, android_api=args.android_api)
    if args.json:
        print(json.dumps(res, indent=2, ensure_ascii=False))
    else:
        for k, v in res.items():
            print(f"{k}: {v}")
    return 0 if res.get("valid") else 1


if __name__ == "__main__":
    raise SystemExit(main())
