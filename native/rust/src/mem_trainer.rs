//! Offline single-player memory scanner / trainer engine for ExeStart child processes.
//!
//! Safety & design:
//! - Operates ONLY on `/proc/<pid>/maps` + `/proc/<pid>/mem` for a PID owned by the
//!   current app UID (no root required, no external processes).
//! - Scans writable private memory regions (`rw-p`), skipping special mappings
//!   like `[vvar]`, `[vdso]`, `/dev/`, and files exceeding `MAX_REGION_BYTES`.
//! - Pure buffer/maps logic (`scan_buffer`, `narrow_matches`, `parse_maps_line`)
//!   is fully unit-testable on host (`cargo test`).

use std::fs::{File, OpenOptions};
use std::io::{BufRead, BufReader, Read, Seek, SeekFrom, Write};

pub const MAX_MATCHES: usize = 65_536;
pub const MAX_REGION_BYTES: u64 = 128 * 1024 * 1024; // 128 MiB cap per region
pub const CHUNK_BYTES: usize = 256 * 1024; // 256 KiB read chunk

#[derive(Debug, Clone, Copy, PartialEq, Eq)]
pub enum NarrowMode {
    Exact = 0,
    Changed = 1,
    Unchanged = 2,
    Increased = 3,
    Decreased = 4,
}

impl NarrowMode {
    pub fn from_i32(v: i32) -> Option<Self> {
        match v {
            0 => Some(Self::Exact),
            1 => Some(Self::Changed),
            2 => Some(Self::Unchanged),
            3 => Some(Self::Increased),
            4 => Some(Self::Decreased),
            _ => None,
        }
    }
}

#[derive(Debug, Clone, PartialEq, Eq)]
pub struct MemRegion {
    pub start: u64,
    pub end: u64,
    pub perms: String,
    pub label: String,
}

#[derive(Debug, Clone, Copy, PartialEq, Eq)]
pub struct MatchI32 {
    pub addr: u64,
    pub last_value: i32,
}

#[derive(Debug, Clone, Copy, PartialEq, Eq)]
pub struct FreezeEntry {
    pub addr: u64,
    pub value: i32,
    pub enabled: bool,
}

#[derive(Debug, Default)]
pub struct MemTrainer {
    pub pid: Option<i32>,
    pub matches: Vec<MatchI32>,
    pub freezes: Vec<FreezeEntry>,
}

/// Parse one line from `/proc/<pid>/maps` and return writable private regions.
pub fn parse_maps_line(line: &str) -> Option<MemRegion> {
    let mut parts = line.split_whitespace();
    let range = parts.next()?;
    let perms = parts.next()?;
    let _offset = parts.next()?;
    let _dev = parts.next()?;
    let _inode = parts.next()?;
    let label = parts.collect::<Vec<&str>>().join(" ");

    // Only private writable mappings (heap, anon, data)
    if !perms.starts_with("rw") || !perms.ends_with('p') {
        return None;
    }
    // Skip kernel/device pseudo-mappings
    if label.starts_with("/dev/") || label == "[vvar]" || label == "[vdso]" || label == "[vsyscall]" {
        return None;
    }

    let (start_hex, end_hex) = range.split_once('-')?;
    let start = u64::from_str_radix(start_hex, 16).ok()?;
    let end = u64::from_str_radix(end_hex, 16).ok()?;
    if end <= start || (end - start) > MAX_REGION_BYTES {
        return None;
    }
    Some(MemRegion {
        start,
        end,
        perms: perms.to_string(),
        label,
    })
}

/// Pure exact-value scan over a byte buffer (4-byte aligned `i32` little-endian).
pub fn scan_buffer_i32(base_addr: u64, buf: &[u8], target: i32, out: &mut Vec<MatchI32>, cap: usize) {
    let needle = target.to_le_bytes();
    let mut off = 0usize;
    while off + 4 <= buf.len() && out.len() < cap {
        if buf[off..off + 4] == needle {
            out.push(MatchI32 {
                addr: base_addr + off as u64,
                last_value: target,
            });
        }
        off += 4;
    }
}

/// Decide whether a previous match survives a narrow-scan step.
pub fn match_narrow_i32(prev: i32, current: i32, mode: NarrowMode, target: i32) -> bool {
    match mode {
        NarrowMode::Exact => current == target,
        NarrowMode::Changed => current != prev,
        NarrowMode::Unchanged => current == prev,
        NarrowMode::Increased => current > prev,
        NarrowMode::Decreased => current < prev,
    }
}

/// Pure `f32` scan helper with epsilon tolerance (aligned 4 bytes).
pub fn scan_buffer_f32(base_addr: u64, buf: &[u8], target: f32, eps: f32, out: &mut Vec<(u64, f32)>, cap: usize) {
    let mut off = 0usize;
    while off + 4 <= buf.len() && out.len() < cap {
        let val = f32::from_le_bytes([buf[off], buf[off + 1], buf[off + 2], buf[off + 3]]);
        if val.is_finite() && (val - target).abs() <= eps {
            out.push((base_addr + off as u64, val));
        }
        off += 4;
    }
}

impl MemTrainer {
    pub fn attach(&mut self, pid: i32) -> Result<(), String> {
        if pid <= 0 {
            return Err("invalid pid".to_string());
        }
        let maps_path = format!("/proc/{pid}/maps");
        if !std::path::Path::new(&maps_path).exists() {
            return Err(format!("process {pid} not accessible"));
        }
        self.pid = Some(pid);
        self.matches.clear();
        Ok(())
    }

    pub fn clear(&mut self) {
        self.matches.clear();
        self.freezes.clear();
    }

    pub fn set_freeze(&mut self, addr: u64, value: i32, enabled: bool) -> usize {
        if let Some(entry) = self.freezes.iter_mut().find(|e| e.addr == addr) {
            entry.value = value;
            entry.enabled = enabled;
        } else if enabled {
            self.freezes.push(FreezeEntry { addr, value, enabled });
        }
        self.freezes.retain(|e| e.enabled);
        self.freezes.len()
    }

    fn read_regions(pid: i32) -> Result<Vec<MemRegion>, String> {
        let f = File::open(format!("/proc/{pid}/maps")).map_err(|e| e.to_string())?;
        let reader = BufReader::new(f);
        let mut regions = Vec::new();
        for line in reader.lines().map_while(Result::ok) {
            if let Some(r) = parse_maps_line(&line) {
                regions.push(r);
            }
        }
        Ok(regions)
    }

    pub fn scan_exact_i32(&mut self, target: i32) -> Result<usize, String> {
        let pid = self.pid.ok_or_else(|| "not attached".to_string())?;
        let regions = Self::read_regions(pid)?;
        let mut mem = File::open(format!("/proc/{pid}/mem")).map_err(|e| e.to_string())?;
        let mut found = Vec::new();
        let mut buf = vec![0u8; CHUNK_BYTES];

        for r in regions {
            if found.len() >= MAX_MATCHES {
                break;
            }
            let mut cursor = r.start;
            while cursor < r.end && found.len() < MAX_MATCHES {
                let to_read = ((r.end - cursor) as usize).min(CHUNK_BYTES);
                if mem.seek(SeekFrom::Start(cursor)).is_err() {
                    break;
                }
                match mem.read(&mut buf[..to_read]) {
                    Ok(n) if n >= 4 => {
                        let aligned = n & !3;
                        scan_buffer_i32(cursor, &buf[..aligned], target, &mut found, MAX_MATCHES);
                        cursor += n as u64;
                    }
                    _ => break,
                }
            }
        }
        self.matches = found;
        Ok(self.matches.len())
    }

    pub fn narrow_i32(&mut self, mode: NarrowMode, target: i32) -> Result<usize, String> {
        let pid = self.pid.ok_or_else(|| "not attached".to_string())?;
        let mut mem = File::open(format!("/proc/{pid}/mem")).map_err(|e| e.to_string())?;
        let mut buf = [0u8; 4];
        let mut next = Vec::with_capacity(self.matches.len().min(4096));

        for m in &self.matches {
            if mem.seek(SeekFrom::Start(m.addr)).is_ok() && mem.read_exact(&mut buf).is_ok() {
                let cur = i32::from_le_bytes(buf);
                if match_narrow_i32(m.last_value, cur, mode, target) {
                    next.push(MatchI32 {
                        addr: m.addr,
                        last_value: cur,
                    });
                }
            }
        }
        self.matches = next;
        Ok(self.matches.len())
    }

    pub fn write_i32(&self, addr: u64, value: i32) -> Result<(), String> {
        let pid = self.pid.ok_or_else(|| "not attached".to_string())?;
        let mut mem = OpenOptions::new()
            .write(true)
            .open(format!("/proc/{pid}/mem"))
            .map_err(|e| e.to_string())?;
        mem.seek(SeekFrom::Start(addr)).map_err(|e| e.to_string())?;
        mem.write_all(&value.to_le_bytes()).map_err(|e| e.to_string())
    }

    /// Re-apply all active frozen values. Returns number of successful writes.
    pub fn freeze_tick(&self) -> usize {
        let pid = match self.pid {
            Some(p) => p,
            None => return 0,
        };
        let mut mem = match OpenOptions::new().write(true).open(format!("/proc/{pid}/mem")) {
            Ok(f) => f,
            Err(_) => return 0,
        };
        let mut ok = 0usize;
        for entry in &self.freezes {
            if !entry.enabled {
                continue;
            }
            if mem.seek(SeekFrom::Start(entry.addr)).is_ok()
                && mem.write_all(&entry.value.to_le_bytes()).is_ok()
            {
                ok += 1;
            }
        }
        ok
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn maps_line_filtering() {
        let heap = "7f10000000-7f10021000 rw-p 00000000 00:00 0 [heap]";
        let r = parse_maps_line(heap).unwrap();
        assert_eq!(r.start, 0x7f10000000);
        assert_eq!(r.end, 0x7f10021000);
        assert!(parse_maps_line("7f10000000-7f10021000 r-xp 00000000 08:01 12 /lib.so").is_none());
        assert!(parse_maps_line("7f10000000-7f10021000 rw-s 00000000 00:05 1 /dev/ashmem").is_none());
    }

    #[test]
    fn scan_and_narrow_i32() {
        let mut buf = Vec::new();
        for v in [100i32, 250, 100, 999] {
            buf.extend_from_slice(&v.to_le_bytes());
        }
        let mut hits = Vec::new();
        scan_buffer_i32(0x1000, &buf, 100, &mut hits, 16);
        assert_eq!(hits.len(), 2);
        assert_eq!(hits[0].addr, 0x1000);
        assert_eq!(hits[1].addr, 0x1008);
        assert!(match_narrow_i32(100, 80, NarrowMode::Decreased, 0));
        assert!(!match_narrow_i32(100, 120, NarrowMode::Decreased, 0));
        assert!(match_narrow_i32(100, 120, NarrowMode::Increased, 0));
    }

    #[test]
    fn scan_f32_with_epsilon() {
        let mut buf = Vec::new();
        for v in [1.0f32, 99.5, 100.01] {
            buf.extend_from_slice(&v.to_le_bytes());
        }
        let mut hits = Vec::new();
        scan_buffer_f32(0x2000, &buf, 100.0, 0.1, &mut hits, 16);
        assert_eq!(hits.len(), 1);
        assert_eq!(hits[0].0, 0x2008);
    }

    #[test]
    fn freeze_list_upsert_and_disable() {
        let mut t = MemTrainer::default();
        assert_eq!(t.set_freeze(0x1234, 999, true), 1);
        assert_eq!(t.set_freeze(0x1234, 500, true), 1);
        assert_eq!(t.freezes[0].value, 500);
        assert_eq!(t.set_freeze(0x1234, 500, false), 0);
    }
}
