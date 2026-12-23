//! PE validator — parse header DOS/PE murni Rust (zero-copy slice).
//!
//! Kontrak (backward-compat dengan exestart_jni.c rev A):
//! - machine: 0x8664 (x86_64 PE32+) · 0x014C (x86 PE32) · 0xAA64 (ARM64 PE32+)
//! - file < 64 byte → None (null di sisi Kotlin — perilaku rev A)
//! - MZ ada tapi PE header rusak → Result valid=false (bukan panic)
//!
//! Extended rev B: is64bit, isDLL, hasCLR (CLR data dir 14), hasAntiCheat
//! (heuristik string import), isConsole/isGUI (subsystem 3/2).

#[derive(Debug, Clone, PartialEq, Eq)]
pub struct PeInfo {
    pub valid: bool,
    pub machine: u16,
    pub subsystem: u16,
    pub size: usize,
    pub is64bit: bool,
    pub is_dll: bool,
    pub has_clr: bool,
    pub has_anti_cheat: bool,
    pub is_console: bool,
    pub is_gui: bool,
}

#[derive(Debug, Clone, PartialEq, Eq)]
pub enum PeError {
    /// file < 64 byte
    TooSmall(usize),
    /// dua byte pertama bukan "MZ"
    BadMz,
    /// e_lfanew out-of-range (0, atau +6 melewati ujung file)
    BadLfanew(u32),
    /// signature bukan "PE\0\0"
    BadPeSig,
    /// COFF header terpotong (machine tidak bisa dibaca)
    TruncatedCoff,
}

const SUBSYSTEM_CUI: u16 = 3; // console
const SUBSYSTEM_GUI: u16 = 2; // windows gui
const CHARACTERISTICS_DLL: u16 = 0x2000;
/// heuristik anti-cheat (case-insensitive, scan maksimal SCAN_CAP byte awal)
/// BH-67: tabel needle const (statis) — tidak ada alokasi Vec per pemanggilan;
/// import file terjadi sekali, tetapi kode ini juga dipakai oleh unit/integrasi
/// yang memanggil parse berulang.
const ANTI_CHEAT_NEEDLES: &[&[u8]] = &[
    b"easyanticheat", b"battleye", b"npggnt", b"nprotect.dll", b"gameguard", b"xigncode",
    b"faceit.dll", b"eseaclient", b"vmprotect", b"themida",
];
const SCAN_CAP: usize = 2 * 1024 * 1024;

impl PeInfo {
    pub fn arch_name(&self) -> Option<&'static str> {
        match self.machine {
            0x8664 => Some("x86_64 · PE32+"),
            0x014C => Some("x86 · PE32"),
            0xAA64 => Some("ARM64 · PE32+"),
            0xA641 => Some("ARM64EC · PE32+"),
            0x01C4 => Some("ARMv7 Thumb-2 · PE32"),
            _ => None,
        }
    }

    pub fn is_supported(&self) -> bool {
        matches!(self.machine, 0x8664 | 0x014C | 0xAA64 | 0xA641)
    }
}

/// Parse penuh. `Ok(None-able)` — lihat kontrak modul. Error untuk file rusak.
pub fn parse(data: &[u8]) -> Result<PeInfo, PeError> {
    if data.len() < 64 {
        return Err(PeError::TooSmall(data.len()));
    }
    if !(data[0] == b'M' && data[1] == b'Z') {
        return Err(PeError::BadMz);
    }
    let e_lfanew = u32::from_le_bytes([data[0x3C], data[0x3D], data[0x3E], data[0x3F]]) as u64;
    if e_lfanew == 0 || e_lfanew + 6 > data.len() as u64 {
        return Err(PeError::BadLfanew(e_lfanew as u32));
    }
    let off = e_lfanew as usize;
    if !(data[off] == b'P' && data[off + 1] == b'E' && data[off + 2] == 0 && data[off + 3] == 0) {
        return Err(PeError::BadPeSig);
    }
    if off + 6 > data.len() {
        return Err(PeError::TruncatedCoff);
    }
    let machine = u16::from_le_bytes([data[off + 4], data[off + 5]]);
    // COFF header mulai di pe+4; Characteristics di COFF offset 18 → absolut pe+22
    // (pe+18 adalah sisa NumberOfSymbols — membaca di sana membuat flag DLL tak pernah terdeteksi).
    let characteristics = if off + 24 <= data.len() {
        u16::from_le_bytes([data[off + 22], data[off + 23]])
    } else {
        0
    };
    // Optional header di pe+24; Magic u16; Subsystem di opt+68.
    let opt = off + 24;
    let (magic, subsystem) = if opt + 70 <= data.len() {
        (
            u16::from_le_bytes([data[opt], data[opt + 1]]),
            u16::from_le_bytes([data[opt + 68], data[opt + 69]]),
        )
    } else {
        (0u16, 0u16)
    };
    let is64bit = magic == 0x20B;
    // PE32 (0x10B): NumberOfRvaAndSizes di opt+92, DataDirectory[0] di opt+96.
    // PE32+ (0x20B): NumberOfRvaAndSizes di opt+108, DataDirectory[0] di opt+112.
    let (rva_count_off, dd_base_off) = if is64bit { (108usize, 112usize) } else { (92usize, 96usize) };
    let num_rva = if opt + rva_count_off + 4 <= data.len() {
        let c = opt + rva_count_off;
        u32::from_le_bytes([data[c], data[c + 1], data[c + 2], data[c + 3]])
    } else {
        0
    };
    // CLR Runtime Header = DataDirectory index 14
    let has_clr = if num_rva > 14 && opt + dd_base_off + 14 * 8 + 4 <= data.len() {
        let base = opt + dd_base_off + 14 * 8;
        u32::from_le_bytes([data[base], data[base + 1], data[base + 2], data[base + 3]]) != 0
    } else {
        false
    };
    let has_anti_cheat = detect_anti_cheat(data);

    Ok(PeInfo {
        valid: true,
        machine,
        subsystem,
        size: data.len(),
        is64bit,
        is_dll: characteristics & CHARACTERISTICS_DLL != 0,
        has_clr,
        has_anti_cheat,
        is_console: subsystem == SUBSYSTEM_CUI,
        is_gui: subsystem == SUBSYSTEM_GUI,
    })
}

/// Versi kompat rev A (dipakai JNI `validate`): <64 byte atau rusak → None-style.
/// Return Option supaya JNI bisa mengembalikan NULL sesuai perilaku rev A.
pub fn parse_opt(data: &[u8]) -> Option<PeInfo> {
    parse(data).ok()
}

/// Scan heuristik anti-cheat: single-pass, zero-alloc (tabel first-byte).
/// Case-insensitive tanpa menyalin buffer — perbandingan per kandidat saja.
fn detect_anti_cheat(data: &[u8]) -> bool {
    let cap = data.len().min(SCAN_CAP);
    let buf = &data[..cap];
    // tabel 256-bit: first-byte yang menarik (dari needle statis)
    let mut first = [false; 256];
    for n in ANTI_CHEAT_NEEDLES {
        first[n[0] as usize] = true;
    }
    for (i, &b) in buf.iter().enumerate() {
        if !first[b.to_ascii_lowercase() as usize] {
            continue;
        }
        // Hindari false-positive substring di tengah identifier (mis. AllocationProtect).
        if i > 0 && buf[i - 1].is_ascii_alphanumeric() {
            continue;
        }
        let rest = &buf[i..];
        if ANTI_CHEAT_NEEDLES.iter().any(|n| {
            rest.len() >= n.len()
                && rest[..n.len()].eq_ignore_ascii_case(*n)
        }) {
            return true;
        }
    }
    false
}

#[cfg(test)]
mod tests {
    use super::*;

    fn pe_bytes(machine: u16, opts: &[u8], subsystem: u16, characteristics: u16,
                clr_va: u32, extra: &[u8]) -> Vec<u8> {
        let mut b = vec![0u8; 0x200];
        b[0] = b'M'; b[1] = b'Z';
        let lf = 0x40u32;
        b[0x3C..0x40].copy_from_slice(&lf.to_le_bytes());
        let off = lf as usize;
        b[off] = b'P'; b[off + 1] = b'E'; b[off + 2] = 0; b[off + 3] = 0;
        b[off + 4..off + 6].copy_from_slice(&machine.to_le_bytes());
        b[off + 22..off + 24].copy_from_slice(&characteristics.to_le_bytes());
        let opt = off + 24;
        let magic: u16 = if machine == 0x014C { 0x10B } else { 0x20B };
        b[opt..opt + 2].copy_from_slice(&magic.to_le_bytes());
        b[opt + 68..opt + 70].copy_from_slice(&subsystem.to_le_bytes());
        let (rva_off, dd_off) = if magic == 0x20B { (108, 112) } else { (92, 96) };
        b[opt + rva_off..opt + rva_off + 4].copy_from_slice(&16u32.to_le_bytes());
        let clr = opt + dd_off + 14 * 8;
        b[clr..clr + 4].copy_from_slice(&clr_va.to_le_bytes());
        for (i, v) in opts.iter().enumerate() { b[opt + 2 + i] = *v; }
        b.extend_from_slice(extra);
        b
    }

    #[test]
    fn x86_64_console_valid() {
        let info = parse(&pe_bytes(0x8664, &[], SUBSYSTEM_CUI, 0, 0, &[])).unwrap();
        assert!(info.valid);
        assert_eq!(info.machine, 0x8664);
        assert_eq!(info.arch_name(), Some("x86_64 · PE32+"));
        assert!(info.is64bit);
        assert!(info.is_console);
        assert!(!info.is_gui);
        assert!(info.is_supported());
    }

    #[test]
    fn x86_32_valid_pe32() {
        let info = parse(&pe_bytes(0x014C, &[], SUBSYSTEM_CUI, 0, 0, &[])).unwrap();
        assert!(info.is_supported());
        assert!(!info.is64bit);
        assert_eq!(info.arch_name(), Some("x86 · PE32"));
    }

    #[test]
    fn arm64_and_arm64ec_supported() {
        let info = parse(&pe_bytes(0xAA64, &[], SUBSYSTEM_CUI, 0, 0, &[])).unwrap();
        assert_eq!(info.arch_name(), Some("ARM64 · PE32+"));
        assert!(info.is_supported());
        let ec = parse(&pe_bytes(0xA641, &[], SUBSYSTEM_CUI, 0, 0, &[])).unwrap();
        assert_eq!(ec.arch_name(), Some("ARM64EC · PE32+"));
        assert!(ec.is_supported());
    }

    #[test]
    fn dll_flag_detected() {
        let info = parse(&pe_bytes(0x8664, &[], SUBSYSTEM_CUI, 0x2000, 0, &[])).unwrap();
        assert!(info.is_dll);
    }

    #[test]
    fn clr_detected() {
        let info = parse(&pe_bytes(0x8664, &[], SUBSYSTEM_CUI, 0, 0x400000, &[])).unwrap();
        assert!(info.has_clr);
        let clean = parse(&pe_bytes(0x8664, &[], SUBSYSTEM_CUI, 0, 0, &[])).unwrap();
        assert!(!clean.has_clr);
    }

    #[test]
    fn subsystem_gui_detected() {
        let info = parse(&pe_bytes(0x8664, &[], SUBSYSTEM_GUI, 0, 0, &[])).unwrap();
        assert!(info.is_gui);
        assert!(!info.is_console);
    }

    #[test]
    fn anti_cheat_heuristic() {
        let mut b = pe_bytes(0x8664, &[], SUBSYSTEM_CUI, 0, 0, &[]);
        b.extend_from_slice(b"bin\x00EasyAntiCheat_x64.dll\x00");
        assert!(parse(&b).unwrap().has_anti_cheat);
    }

    #[test]
    fn edge_zero_byte() {
        assert_eq!(parse(&[]), Err(PeError::TooSmall(0)));
    }

    #[test]
    fn edge_ten_byte() {
        assert_eq!(parse(&[0x4D, 0x5A, 0, 0, 0, 0, 0, 0, 0, 0]), Err(PeError::TooSmall(10)));
    }

    #[test]
    fn edge_mz_only() {
        let mut b = vec![0u8; 64];
        b[0] = b'M'; b[1] = b'Z';
        assert_eq!(parse(&b), Err(PeError::BadLfanew(0)));
    }

    #[test]
    fn edge_pdf_renamed_to_exe() {
        let mut b = b"%PDF-1.7\n%test".to_vec();
        b.resize(64, 0);
        assert_eq!(parse(&b), Err(PeError::BadMz));
    }

    #[test]
    fn edge_mz_plus_pe_without_machine() {
        // PE sig di ujung file — machine terpotong
        let mut b = vec![0u8; 64];
        b[0] = b'M'; b[1] = b'Z';
        let lf = 0x40u32;
        b[0x3C..0x40].copy_from_slice(&lf.to_le_bytes());
        b.extend_from_slice(b"PE\0\0"); // len = 68 → off+6 = 70 > 68
        assert_eq!(parse(&b), Err(PeError::BadLfanew(0x40)));
        // tambahkan 2 byte machine → cukup
        let mut b2 = b.clone();
        b2.extend_from_slice(&0x8664u16.to_le_bytes());
        let info = parse(&b2).unwrap();
        assert!(info.valid);
        assert_eq!(info.machine, 0x8664);
        assert_eq!(info.subsystem, 0); // optional header tidak ada → 0
    }

    #[test]
    fn edge_zero_byte_in_middle() {
        let mut b = pe_bytes(0x8664, &[], SUBSYSTEM_CUI, 0, 0, &[]);
        b[0x50] = 0x00; // byte nol di tengah — tidak mempengaruhi header
        assert!(parse(&b).unwrap().valid);
    }

    #[test]
    fn edge_e_lfanew_overflow() {
        let mut b = vec![0u8; 64];
        b[0] = b'M'; b[1] = b'Z';
        b[0x3C..0x40].copy_from_slice(&u32::MAX.to_le_bytes());
        assert_eq!(parse(&b), Err(PeError::BadLfanew(u32::MAX)));
    }

    #[test]
    fn edge_truncated_opt_header() {
        let mut b = vec![0u8; 64];
        b[0] = b'M'; b[1] = b'Z';
        let lf = 0x40u32;
        b[0x3C..0x40].copy_from_slice(&lf.to_le_bytes());
        b.extend_from_slice(b"PE\0\0");
        b.extend_from_slice(&0x8664u16.to_le_bytes()); // machine
        b.extend_from_slice(&[0x01, 0x00]); // sections
        // berhenti — tidak ada optional header lengkap
        let info = parse(&b).unwrap();
        assert!(info.valid);
        assert_eq!(info.subsystem, 0);
        assert!(!info.has_clr);
    }

    #[test]
    fn parse_opt_matches_rev_a_null_contract() {
        // <64 byte → None (null JNI, perilaku rev A)
        assert!(parse_opt(&[0u8; 10]).is_none());
        assert!(parse_opt(&pe_bytes(0x8664, &[], SUBSYSTEM_CUI, 0, 0, &[])).is_some());
    }
}
