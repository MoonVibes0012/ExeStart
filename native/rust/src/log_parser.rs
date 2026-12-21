//! Log parser — baris output proses (pipe stdout/stderr) → struktur → JSON.
//! Sumber: WINE (wine:/err:/fixme:/0009:...), BOX64 (BOX64:), sisanya EXE.

#[derive(Debug, Clone, PartialEq, Eq)]
pub struct LogEntry {
    pub level: &'static str,  // ERR | WARN | FIXME | INFO
    pub source: &'static str, // WINE | BOX64 | EXE
    pub text: String,
}

pub fn parse_line(line: &str) -> LogEntry {
    let t = line.trim_start();
    // pola wine: "0024:err:module:..." / "0024:warn:..." / "wine: ..."
    if let Some(idx) = find_thread_prefix(t) {
        let rest = &t[idx..];
        if rest.starts_with("err:") {
            return LogEntry { level: "ERR", source: "WINE", text: line.to_string() };
        }
        if rest.starts_with("warn:") {
            return LogEntry { level: "WARN", source: "WINE", text: line.to_string() };
        }
        if rest.starts_with("fixme:") || rest.starts_with("FIXME:") {
            return LogEntry { level: "FIXME", source: "WINE", text: line.to_string() };
        }
        if rest.starts_with("trace:") {
            return LogEntry { level: "DEBUG", source: "WINE", text: line.to_string() };
        }
    }
    if t.starts_with("wine: ") || t.starts_with("Wine: ") {
        let tl = t.to_ascii_lowercase();
        let lvl = if tl.contains("failed") || tl.contains("error") || tl.contains("segfault")
            || tl.contains("fatal") || tl.contains("unhandled page fault") {
            "ERR"
        } else if tl.contains("warn") {
            "WARN"
        } else {
            "INFO"
        };
        return LogEntry { level: lvl, source: "WINE", text: line.to_string() };
    }
    if t.starts_with("BOX64:") || t.starts_with("Box64:") {
        let tl = t.to_ascii_lowercase();
        let lvl = if tl.contains("error") || tl.contains("missing") || tl.contains("sigsegv") || tl.contains("abort") {
            "ERR"
        } else if tl.contains("warning") || tl.contains("warn") {
            "WARN"
        } else {
            "INFO"
        };
        return LogEntry { level: lvl, source: "BOX64", text: line.to_string() };
    }
    LogEntry { level: "INFO", source: "EXE", text: line.to_string() }
}

/// prefix thread wine: digit hex ':' (mis. "0024:") — return panjang prefix.
fn find_thread_prefix(t: &str) -> Option<usize> {
    let bytes = t.as_bytes();
    let mut i = 0;
    while i < 8 && i < bytes.len() && bytes[i].is_ascii_hexdigit() { i += 1; }
    if i >= 2 && i < bytes.len() && bytes[i] == b':' && i + 1 < bytes.len() {
        return Some(i + 1);
    }
    None
}

/// JSON satu baris: {"level":"ERR","source":"WINE","text":"..."}
pub fn to_json(e: &LogEntry) -> String {
    format!(
        "{{\"level\":\"{}\",\"source\":\"{}\",\"text\":\"{}\"}}",
        e.level,
        e.source,
        escape(&e.text)
    )
}

fn escape(s: &str) -> String {
    let mut sb = String::with_capacity(s.len() + 8);
    for ch in s.chars() {
        match ch {
            '"' => sb.push_str("\\\""),
            '\\' => sb.push_str("\\\\"),
            '\n' => sb.push_str("\\n"),
            '\r' => sb.push_str("\\r"),
            '\t' => sb.push_str("\\t"),
            c if (c as u32) < 0x20 => sb.push_str(&format!("\\u{:04x}", c as u32)),
            c => sb.push(c),
        }
    }
    sb
}

/// Parse batch → JSON array (untuk channel ke Kotlin).
pub fn to_json_batch(lines: &[String]) -> String {
    let items: Vec<String> = lines.iter().map(|l| to_json(&parse_line(l))).collect();
    format!("[{}]", items.join(","))
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn wine_err_thread_prefix() {
        let e = parse_line("0024:err:module:import_dll Library MSVCP140.dll not found");
        assert_eq!(e.level, "ERR");
        assert_eq!(e.source, "WINE");
    }

    #[test]
    fn wine_warn_and_fixme() {
        assert_eq!(parse_line("0009:warn:file:...").level, "WARN");
        let f = parse_line("0009:fixme:ntdll:NtQueryObject unsupported class");
        assert_eq!(f.level, "FIXME");
    }

    #[test]
    fn wine_prefix_line() {
        let e = parse_line("wine: created prefix at /data");
        assert_eq!(e.source, "WINE");
        assert_eq!(e.level, "INFO");
        let e2 = parse_line("wine: failed to start process");
        assert_eq!(e2.level, "ERR");
    }

    #[test]
    fn box64_lines() {
        assert_eq!(parse_line("BOX64: Warning, missing symbol").level, "ERR");
        assert_eq!(parse_line("BOX64: Dynarec = yes").level, "INFO");
        assert_eq!(parse_line("BOX64: Warning...").level, "WARN");
    }

    #[test]
    fn exe_stdout_default() {
        let e = parse_line("Hello from Win32!");
        assert_eq!(e.source, "EXE");
        assert_eq!(e.level, "INFO");
    }

    #[test]
    fn json_escaping() {
        let e = parse_line("say \"hi\"\nnewline\ttab");
        let j = to_json(&e);
        assert!(j.contains("\\\"hi\\\""));
        assert!(j.contains("\\n"));
        assert!(j.contains("\\t"));
        // valid JSON? round-trip via parser sederhana: cek awal/akhir
        assert!(j.starts_with("{\"level\":"));
        assert!(j.ends_with("}"));
    }

    #[test]
    fn batch_json() {
        let lines = vec!["Hello".to_string(), "BOX64: Dynarec = yes".to_string()];
        let j = to_json_batch(&lines);
        assert!(j.starts_with('[') && j.ends_with(']'));
        assert!(j.contains("\"source\":\"EXE\""));
        assert!(j.contains("\"source\":\"BOX64\""));
    }
}
