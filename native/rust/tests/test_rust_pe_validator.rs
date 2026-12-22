//! Integration test — PE validator: semua kontrak lama + edge case baru.
//! Jalankan: cargo test --manifest-path native/rust/Cargo.toml (termasuk tests/)

use exestart_jni::pe_validator::*;

fn build_pe(machine: u16, subsystem: u16, chars: u16, clr: u32, extra: &[u8]) -> Vec<u8> {
    let mut b = vec![0u8; 0x200];
    b[0] = b'M'; b[1] = b'Z';
    let lf = 0x40u32;
    b[0x3C..0x40].copy_from_slice(&lf.to_le_bytes());
    let off = lf as usize;
    b[off..off + 4].copy_from_slice(b"PE\0\0");
    b[off + 4..off + 6].copy_from_slice(&machine.to_le_bytes());
    b[off + 22..off + 24].copy_from_slice(&chars.to_le_bytes());
    let opt = off + 24;
    let magic: u16 = if machine == 0x014C { 0x10B } else { 0x20B };
    b[opt..opt + 2].copy_from_slice(&magic.to_le_bytes());
    b[opt + 68..opt + 70].copy_from_slice(&subsystem.to_le_bytes());
    let dd_base: usize = if magic == 0x10B { 96 } else { 112 };
    let rva_count_off = opt + (if magic == 0x10B { 92 } else { 108 });
    b[rva_count_off..rva_count_off + 4].copy_from_slice(&16u32.to_le_bytes());
    let clro = opt + dd_base + 14 * 8;
    b[clro..clro + 4].copy_from_slice(&clr.to_le_bytes());
    b.extend_from_slice(extra);
    b
}

#[test]
fn kontrak_lama_tiga_arsitektur() {
    for (m, name, sup) in [
        (0x8664, "x86_64 · PE32+", true),
        (0x014C, "x86 · PE32", true),
        (0xAA64, "ARM64 · PE32+", true),
    ] {
        let info = parse(&build_pe(m, 3, 0, 0, &[])).unwrap();
        assert_eq!(info.arch_name(), Some(name));
        assert_eq!(info.is_supported(), sup);
    }
}

#[test]
fn edge_lengkap() {
    assert_eq!(parse(&[]), Err(PeError::TooSmall(0)));
    assert_eq!(parse(&[0u8; 10]), Err(PeError::TooSmall(10)));
    let mut mz = vec![0u8; 64]; mz[0] = b'M'; mz[1] = b'Z';
    assert!(matches!(parse(&mz), Err(PeError::BadLfanew(0))));
    let mut pdf = b"%PDF-1.7".to_vec(); pdf.resize(64, 0);
    assert_eq!(parse(&pdf), Err(PeError::BadMz));
}

#[test]
fn fitur_extended() {
    let dll = parse(&build_pe(0x8664, 3, 0x2000, 0, &[])).unwrap();
    assert!(dll.is_dll);
    let net = parse(&build_pe(0x8664, 3, 0, 0x400000, &[])).unwrap();
    assert!(net.has_clr);
    let gui = parse(&build_pe(0x8664, 2, 0, 0, &[])).unwrap();
    assert!(gui.is_gui && !gui.is_console);
    let mut ac = build_pe(0x8664, 3, 0, 0, &[]);
    ac.extend_from_slice(b"\x00BattlEye\x00");
    assert!(parse(&ac).unwrap().has_anti_cheat);
}
