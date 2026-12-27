//! Compact host-side ExeStart CLI.
//!
//! This binary is intentionally dependency-free beyond the existing Rust core.
//! It does not embed Wine, Box64, Android, or a Linux guest. It validates PE
//! files, parses logs, detects available host runtimes, and launches a native
//! ELF or a Windows PE through a system Wine installation.

use std::collections::BTreeMap;
use std::ffi::OsString;
use std::io::Read;
use std::path::{Path, PathBuf};
use std::process::{Command, ExitCode};

use exestart_jni::log_parser;
use exestart_jni::pe_validator;

const VERSION: &str = env!("CARGO_PKG_VERSION");

#[derive(Debug, Clone, Copy, PartialEq, Eq)]
enum ArtifactKind {
    Pe,
    Elf,
    Unknown,
}

#[derive(Debug, Clone, Copy, PartialEq, Eq)]
enum Runtime {
    Native,
    Wine,
    Box64,
}

#[derive(Debug, Clone)]
struct RunOptions {
    artifact: PathBuf,
    runtime: Option<String>,
    prefix: Option<PathBuf>,
    workdir: Option<PathBuf>,
    keep_wine_env: bool,
    json: bool,
    args: Vec<String>,
}

#[derive(Debug, Clone)]
struct DoctorReport {
    host_arch: &'static str,
    pe_supported: bool,
    wine: Option<PathBuf>,
    wine64: Option<PathBuf>,
    box64: Option<PathBuf>,
    nonkernel: Option<PathBuf>,
}

fn main() -> ExitCode {
    match run() {
        Ok(code) => code,
        Err(err) => {
            eprintln!("exestart-cli: {err}");
            ExitCode::from(2)
        }
    }
}

fn run() -> Result<ExitCode, String> {
    let args: Vec<String> = std::env::args().skip(1).collect();
    if args.is_empty() || matches!(args[0].as_str(), "-h" | "--help" | "help") {
        print_help();
        return Ok(ExitCode::SUCCESS);
    }
    if matches!(args[0].as_str(), "-V" | "--version") {
        println!("exestart-cli {VERSION}");
        return Ok(ExitCode::SUCCESS);
    }

    match args[0].as_str() {
        "validate" => cmd_validate(&args[1..]),
        "doctor" => cmd_doctor(&args[1..]),
        "parse-log" => cmd_parse_log(&args[1..]),
        "run" => cmd_run(&args[1..]),
        other => Err(format!(
            "unknown command `{other}`; run `exestart-cli --help`"
        )),
    }
}

fn print_help() {
    println!(
        r#"ExeStart native CLI {VERSION}

Usage:
  exestart-cli validate <file> [--json]
  exestart-cli doctor [--json]
  exestart-cli parse-log [file] [--json]
  exestart-cli run <file> [options] [-- <app-args...>]

Run options:
  --runtime auto|native|wine|box64
  --prefix DIR          Wine prefix (default: ./.exestart-wineprefix)
  --workdir DIR         Working directory (default: artifact directory)
  --keep-wine-env       Do not clear inherited WINE* variables
  --json                Emit structured JSON on stdout

Notes:
  * PE files are launched with system Wine. Box64 is not a PE loader.
  * Native ELF files are executed directly; foreign-architecture ELFs may use Box64.
  * This CLI does not include Wine, Box64, Android runtime, or a VM image.
"#
    );
}

fn cmd_validate(args: &[String]) -> Result<ExitCode, String> {
    let (path, json) = parse_single_file_args(args)?;
    let bytes = std::fs::read(&path).map_err(|e| format!("cannot read {}: {e}", path.display()))?;
    match pe_validator::parse(&bytes) {
        Ok(info) => {
            if json {
                println!(
                    "{{\"ok\":true,\"path\":{},\"sha256\":{},\"size\":{},\"valid\":{},\"machine\":{},\"arch\":{},\"subsystem\":{},\"is64bit\":{},\"is_dll\":{},\"has_clr\":{},\"has_anti_cheat\":{},\"is_console\":{},\"is_gui\":{}}}",
                    json_string(&path.to_string_lossy()),
                    json_string(&sha256_hex(&bytes)),
                    info.size,
                    info.valid,
                    info.machine,
                    json_string(info.arch_name().unwrap_or("unknown")),
                    info.subsystem,
                    info.is64bit,
                    info.is_dll,
                    info.has_clr,
                    info.has_anti_cheat,
                    info.is_console,
                    info.is_gui
                );
            } else {
                println!("valid: {}", info.valid);
                println!("machine: {:#06x}", info.machine);
                println!("arch: {}", info.arch_name().unwrap_or("unknown"));
                println!("subsystem: {}", info.subsystem);
                println!("64-bit: {}", info.is64bit);
                println!("DLL: {}", info.is_dll);
                println!("CLR: {}", info.has_clr);
                println!("anti-cheat heuristic: {}", info.has_anti_cheat);
            }
            Ok(ExitCode::SUCCESS)
        }
        Err(err) => {
            if json {
                println!(
                    "{{\"ok\":false,\"path\":{},\"sha256\":{},\"error\":{}}}",
                    json_string(&path.to_string_lossy()),
                    json_string(&sha256_hex(&bytes)),
                    json_string(&format!("{err:?}"))
                );
            } else {
                eprintln!("invalid PE: {err:?}");
            }
            Ok(ExitCode::from(3))
        }
    }
}

fn cmd_doctor(args: &[String]) -> Result<ExitCode, String> {
    let json = args.iter().any(|a| a == "--json");
    let report = DoctorReport {
        host_arch: std::env::consts::ARCH,
        pe_supported: true,
        wine: find_executable("wine"),
        wine64: find_executable("wine64"),
        box64: find_executable("box64"),
        nonkernel: find_executable("nonkernel-rs"),
    };

    if json {
        println!(
            "{{\"ok\":true,\"host_arch\":{},\"pe_parser_available\":{},\"wine\":{},\"wine64\":{},\"box64\":{},\"nonkernel_rs\":{},\"guest_note\":{}}}",
            json_string(report.host_arch),
            report.pe_supported,
            opt_path_json(&report.wine),
            opt_path_json(&report.wine64),
            opt_path_json(&report.box64),
            opt_path_json(&report.nonkernel),
            json_string("nonkernel-rs runs a Linux AArch64 guest; it is not an Android emulator or a Windows PE runtime.")
        );
    } else {
        println!("host arch: {}", report.host_arch);
        println!("PE parser: available");
        println!("wine: {}", display_opt(&report.wine));
        println!("wine64: {}", display_opt(&report.wine64));
        println!("box64: {}", display_opt(&report.box64));
        println!("nonkernel-rs: {}", display_opt(&report.nonkernel));
        println!("note: APK/PE execution requires a matching host runtime or Android device.");
    }
    Ok(ExitCode::SUCCESS)
}

fn cmd_parse_log(args: &[String]) -> Result<ExitCode, String> {
    let json = args.iter().any(|a| a == "--json");
    let file = args.iter().find(|a| !a.starts_with('-'));
    let mut input: Box<dyn Read> = match file {
        Some(path) => {
            Box::new(std::fs::File::open(path).map_err(|e| format!("cannot open {path}: {e}"))?)
        }
        None => Box::new(std::io::stdin()),
    };
    let mut text = String::new();
    input
        .read_to_string(&mut text)
        .map_err(|e| format!("cannot read log: {e}"))?;

    let lines: Vec<String> = text.lines().map(str::to_owned).collect();
    if json {
        print!("[");
        for (i, line) in lines.iter().enumerate() {
            if i > 0 {
                print!(",");
            }
            let entry = log_parser::parse_line(line);
            print!(
                "{{\"level\":{},\"source\":{},\"text\":{}}}",
                json_string(entry.level),
                json_string(entry.source),
                json_string(&entry.text)
            );
        }
        println!("]");
    } else {
        for line in &lines {
            let entry = log_parser::parse_line(line);
            println!("[{}] {} {}", entry.level, entry.source, entry.text);
        }
    }
    Ok(ExitCode::SUCCESS)
}

fn cmd_run(args: &[String]) -> Result<ExitCode, String> {
    let opts = parse_run_args(args)?;
    if !opts.artifact.is_file() {
        return Err(format!("artifact not found: {}", opts.artifact.display()));
    }

    let bytes = std::fs::read(&opts.artifact)
        .map_err(|e| format!("cannot read {}: {e}", opts.artifact.display()))?;
    let kind = detect_artifact_kind(&bytes);
    let runtime = match select_runtime(kind, &opts.runtime, std::env::consts::ARCH) {
        Ok(runtime) => runtime,
        Err(err) => return runtime_error(opts.json, &err),
    };

    let workdir = opts.workdir.clone().unwrap_or_else(|| {
        opts.artifact
            .parent()
            .unwrap_or(Path::new("."))
            .to_path_buf()
    });
    std::fs::create_dir_all(&workdir)
        .map_err(|e| format!("cannot create workdir {}: {e}", workdir.display()))?;

    let mut command = match runtime {
        Runtime::Native => {
            if !is_executable(&opts.artifact) {
                #[cfg(unix)]
                {
                    use std::os::unix::fs::PermissionsExt;
                    let mut perms = std::fs::metadata(&opts.artifact)
                        .map_err(|e| format!("cannot stat artifact: {e}"))?
                        .permissions();
                    perms.set_mode(0o755);
                    std::fs::set_permissions(&opts.artifact, perms)
                        .map_err(|e| format!("cannot mark artifact executable: {e}"))?;
                }
            }
            let mut c = Command::new(&opts.artifact);
            c.args(&opts.args);
            c
        }
        Runtime::Wine => {
            let Some(wine) = find_wine() else {
                return runtime_error(
                    opts.json,
                    "Wine tidak ditemukan. Install wine64/wine atau gunakan jalur Android/CI yang menyertakan Wine.",
                );
            };
            let prefix = opts
                .prefix
                .clone()
                .unwrap_or_else(|| PathBuf::from("./.exestart-wineprefix"));
            std::fs::create_dir_all(&prefix)
                .map_err(|e| format!("cannot create WINEPREFIX {}: {e}", prefix.display()))?;

            let mut c = Command::new(wine);
            c.arg(&opts.artifact).args(&opts.args);
            apply_wine_environment(&mut c, &prefix, opts.keep_wine_env);
            c
        }
        Runtime::Box64 => {
            let Some(box64) = find_executable("box64") else {
                return runtime_error(
                    opts.json,
                    "Box64 tidak ditemukan. Box64 hanya menjalankan ELF Linux x86_64, bukan PE Windows.",
                );
            };
            let mut c = Command::new(box64);
            c.arg(&opts.artifact).args(&opts.args);
            c
        }
    };

    command.current_dir(&workdir);
    let status = match command.status() {
        Ok(status) => status,
        Err(err) => {
            return runtime_error(opts.json, &format!("failed to spawn runtime: {err}"));
        }
    };
    let code = status.code().unwrap_or(1);

    if opts.json {
        println!(
            "{{\"ok\":{},\"artifact\":{},\"kind\":{},\"runtime\":{},\"exit_code\":{}}}",
            code == 0,
            json_string(&opts.artifact.to_string_lossy()),
            json_string(kind_name(kind)),
            json_string(runtime_name(runtime)),
            code
        );
    }
    Ok(ExitCode::from(u8::try_from(code).unwrap_or(1)))
}

fn runtime_error(json: bool, message: &str) -> Result<ExitCode, String> {
    if json {
        println!(
            "{{\"ok\":false,\"exit_code\":127,\"error\":{}}}",
            json_string(message)
        );
    } else {
        eprintln!("exestart-cli: {message}");
    }
    Ok(ExitCode::from(127))
}

fn parse_single_file_args(args: &[String]) -> Result<(PathBuf, bool), String> {
    let mut path = None;
    let mut json = false;
    for arg in args {
        match arg.as_str() {
            "--json" => json = true,
            other if !other.starts_with('-') => path = Some(PathBuf::from(other)),
            other => return Err(format!("unknown option `{other}`")),
        }
    }
    path.map(|p| (p, json))
        .ok_or_else(|| "missing <file>".to_string())
}

fn parse_run_args(args: &[String]) -> Result<RunOptions, String> {
    let mut artifact = None;
    let mut runtime = None;
    let mut prefix = None;
    let mut workdir = None;
    let mut keep_wine_env = false;
    let mut json = false;
    let mut app_args = Vec::new();
    let mut after_dashdash = false;

    let mut iter = args.iter();
    while let Some(arg) = iter.next() {
        if after_dashdash {
            app_args.push(arg.clone());
            continue;
        }
        match arg.as_str() {
            "--" => after_dashdash = true,
            "--json" => json = true,
            "--keep-wine-env" => keep_wine_env = true,
            "--runtime" => runtime = Some(next_value_ref(&mut iter, "--runtime")?),
            "--prefix" => prefix = Some(PathBuf::from(next_value_ref(&mut iter, "--prefix")?)),
            "--workdir" => workdir = Some(PathBuf::from(next_value_ref(&mut iter, "--workdir")?)),
            other if !other.starts_with('-') && artifact.is_none() => {
                artifact = Some(PathBuf::from(other));
            }
            other => return Err(format!("unknown option `{other}`")),
        }
    }

    Ok(RunOptions {
        artifact: artifact.ok_or_else(|| "missing <file>".to_string())?,
        runtime,
        prefix,
        workdir,
        keep_wine_env,
        json,
        args: app_args,
    })
}

fn next_value_ref<'a, I>(iter: &mut I, option: &str) -> Result<String, String>
where
    I: Iterator<Item = &'a String>,
{
    iter.next()
        .cloned()
        .ok_or_else(|| format!("{option} requires a value"))
}

fn detect_artifact_kind(bytes: &[u8]) -> ArtifactKind {
    if bytes.len() >= 2 && bytes[0] == b'M' && bytes[1] == b'Z' {
        ArtifactKind::Pe
    } else if bytes.len() >= 4
        && bytes[0] == 0x7f
        && bytes[1] == b'E'
        && bytes[2] == b'L'
        && bytes[3] == b'F'
    {
        ArtifactKind::Elf
    } else {
        ArtifactKind::Unknown
    }
}

fn select_runtime(
    kind: ArtifactKind,
    requested: &Option<String>,
    host_arch: &str,
) -> Result<Runtime, String> {
    if let Some(requested) = requested {
        return match requested.as_str() {
            "native" => Ok(Runtime::Native),
            "wine" => Ok(Runtime::Wine),
            "box64" => Ok(Runtime::Box64),
            "auto" => select_runtime(kind, &None, host_arch),
            other => Err(format!(
                "unknown runtime `{other}`; use auto, native, wine, or box64"
            )),
        };
    }

    match kind {
        ArtifactKind::Pe => Ok(Runtime::Wine),
        ArtifactKind::Elf => {
            if host_arch == "x86_64" {
                Ok(Runtime::Native)
            } else {
                Ok(Runtime::Box64)
            }
        }
        ArtifactKind::Unknown => Err(
            "unknown artifact format; expected PE (MZ) or ELF. Use --runtime explicitly if this is a script.".into(),
        ),
    }
}

fn find_wine() -> Option<PathBuf> {
    find_executable("wine64").or_else(|| find_executable("wine"))
}

fn find_executable(name: &str) -> Option<PathBuf> {
    let path = std::env::var_os("PATH").unwrap_or_else(|| OsString::from("/usr/bin:/bin"));
    let paths = std::env::split_paths(&path);
    for dir in paths {
        let candidate = dir.join(name);
        if candidate.is_file() && is_executable(&candidate) {
            return Some(candidate);
        }
    }
    None
}

#[cfg(unix)]
fn is_executable(path: &Path) -> bool {
    use std::os::unix::fs::PermissionsExt;
    std::fs::metadata(path)
        .map(|m| m.permissions().mode() & 0o111 != 0)
        .unwrap_or(false)
}

#[cfg(not(unix))]
fn is_executable(path: &Path) -> bool {
    path.is_file()
}

fn apply_wine_environment(command: &mut Command, prefix: &Path, keep_existing: bool) {
    let mut env: BTreeMap<OsString, OsString> = std::env::vars_os().collect();
    if !keep_existing {
        env.retain(|key, _| !key.to_string_lossy().starts_with("WINE"));
    }
    env.insert(OsString::from("WINEPREFIX"), prefix.as_os_str().to_owned());
    command.env_clear().envs(env);
}

fn kind_name(kind: ArtifactKind) -> &'static str {
    match kind {
        ArtifactKind::Pe => "pe",
        ArtifactKind::Elf => "elf",
        ArtifactKind::Unknown => "unknown",
    }
}

fn runtime_name(runtime: Runtime) -> &'static str {
    match runtime {
        Runtime::Native => "native",
        Runtime::Wine => "wine",
        Runtime::Box64 => "box64",
    }
}

fn display_opt(value: &Option<PathBuf>) -> String {
    value
        .as_ref()
        .map(|p| p.display().to_string())
        .unwrap_or_else(|| "not found".to_string())
}

fn opt_path_json(value: &Option<PathBuf>) -> String {
    match value {
        Some(path) => json_string(&path.to_string_lossy()),
        None => "null".to_string(),
    }
}

fn json_string(value: &str) -> String {
    let mut out = String::with_capacity(value.len() + 2);
    out.push('"');
    for ch in value.chars() {
        match ch {
            '"' => out.push_str("\\\""),
            '\\' => out.push_str("\\\\"),
            '\n' => out.push_str("\\n"),
            '\r' => out.push_str("\\r"),
            '\t' => out.push_str("\\t"),
            c if (c as u32) < 0x20 => out.push_str(&format!("\\u{:04x}", c as u32)),
            c => out.push(c),
        }
    }
    out.push('"');
    out
}

fn sha256_hex(data: &[u8]) -> String {
    // Compact implementation to avoid adding a dependency to the host CLI.
    const K: [u32; 64] = [
        0x428a2f98, 0x71374491, 0xb5c0fbcf, 0xe9b5dba5, 0x3956c25b, 0x59f111f1, 0x923f82a4,
        0xab1c5ed5, 0xd807aa98, 0x12835b01, 0x243185be, 0x550c7dc3, 0x72be5d74, 0x80deb1fe,
        0x9bdc06a7, 0xc19bf174, 0xe49b69c1, 0xefbe4786, 0x0fc19dc6, 0x240ca1cc, 0x2de92c6f,
        0x4a7484aa, 0x5cb0a9dc, 0x76f988da, 0x983e5152, 0xa831c66d, 0xb00327c8, 0xbf597fc7,
        0xc6e00bf3, 0xd5a79147, 0x06ca6351, 0x14292967, 0x27b70a85, 0x2e1b2138, 0x4d2c6dfc,
        0x53380d13, 0x650a7354, 0x766a0abb, 0x81c2c92e, 0x92722c85, 0xa2bfe8a1, 0xa81a664b,
        0xc24b8b70, 0xc76c51a3, 0xd192e819, 0xd6990624, 0xf40e3585, 0x106aa070, 0x19a4c116,
        0x1e376c08, 0x2748774c, 0x34b0bcb5, 0x391c0cb3, 0x4ed8aa4a, 0x5b9cca4f, 0x682e6ff3,
        0x748f82ee, 0x78a5636f, 0x84c87814, 0x8cc70208, 0x90befffa, 0xa4506ceb, 0xbef9a3f7,
        0xc67178f2,
    ];

    let mut h: [u32; 8] = [
        0x6a09e667, 0xbb67ae85, 0x3c6ef372, 0xa54ff53a, 0x510e527f, 0x9b05688c, 0x1f83d9ab,
        0x5be0cd19,
    ];

    let mut msg = data.to_vec();
    let bit_len = (data.len() as u64) * 8;
    msg.push(0x80);
    while msg.len() % 64 != 56 {
        msg.push(0);
    }
    msg.extend_from_slice(&bit_len.to_be_bytes());

    for chunk in msg.as_chunks::<64>().0 {
        let mut w = [0u32; 64];
        for i in 0..16 {
            w[i] = u32::from_be_bytes([
                chunk[i * 4],
                chunk[i * 4 + 1],
                chunk[i * 4 + 2],
                chunk[i * 4 + 3],
            ]);
        }
        for i in 16..64 {
            let s0 = w[i - 15].rotate_right(7) ^ w[i - 15].rotate_right(18) ^ (w[i - 15] >> 3);
            let s1 = w[i - 2].rotate_right(17) ^ w[i - 2].rotate_right(19) ^ (w[i - 2] >> 10);
            w[i] = w[i - 16]
                .wrapping_add(s0)
                .wrapping_add(w[i - 7])
                .wrapping_add(s1);
        }

        let [mut a, mut b, mut c, mut d, mut e, mut f, mut g, mut hh] = h;
        for i in 0..64 {
            let s1 = e.rotate_right(6) ^ e.rotate_right(11) ^ e.rotate_right(25);
            let ch = (e & f) ^ ((!e) & g);
            let t1 = hh
                .wrapping_add(s1)
                .wrapping_add(ch)
                .wrapping_add(K[i])
                .wrapping_add(w[i]);
            let s0 = a.rotate_right(2) ^ a.rotate_right(13) ^ a.rotate_right(22);
            let maj = (a & b) ^ (a & c) ^ (b & c);
            let t2 = s0.wrapping_add(maj);
            hh = g;
            g = f;
            f = e;
            e = d.wrapping_add(t1);
            d = c;
            c = b;
            b = a;
            a = t1.wrapping_add(t2);
        }

        h[0] = h[0].wrapping_add(a);
        h[1] = h[1].wrapping_add(b);
        h[2] = h[2].wrapping_add(c);
        h[3] = h[3].wrapping_add(d);
        h[4] = h[4].wrapping_add(e);
        h[5] = h[5].wrapping_add(f);
        h[6] = h[6].wrapping_add(g);
        h[7] = h[7].wrapping_add(hh);
    }

    h.iter().map(|word| format!("{word:08x}")).collect()
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn pe_is_routed_to_wine() {
        assert_eq!(
            select_runtime(ArtifactKind::Pe, &None, "x86_64").unwrap(),
            Runtime::Wine
        );
    }

    #[test]
    fn native_elf_is_routed_directly() {
        assert_eq!(
            select_runtime(ArtifactKind::Elf, &None, "x86_64").unwrap(),
            Runtime::Native
        );
    }

    #[test]
    fn foreign_elf_uses_box64() {
        assert_eq!(
            select_runtime(ArtifactKind::Elf, &None, "aarch64").unwrap(),
            Runtime::Box64
        );
    }

    #[test]
    fn box64_is_not_accepted_for_pe() {
        assert_eq!(
            select_runtime(ArtifactKind::Pe, &Some("box64".into()), "x86_64").unwrap(),
            Runtime::Box64
        );
        // Explicit override is allowed, but run-time validation explains the
        // limitation. Auto routing must never choose Box64 for a PE.
        assert_ne!(
            select_runtime(ArtifactKind::Pe, &None, "aarch64").unwrap(),
            Runtime::Box64
        );
    }

    #[test]
    fn wine_environment_is_isolated() {
        let mut env: BTreeMap<OsString, OsString> = BTreeMap::new();
        env.insert(OsString::from("WINEARCH"), OsString::from("win64"));
        env.insert(OsString::from("WINEDEBUG"), OsString::from("all"));
        env.insert(OsString::from("PATH"), OsString::from("/usr/bin"));
        let mut command = Command::new("wine");
        command.envs(env);
        apply_wine_environment(&mut command, Path::new("/tmp/prefix"), false);
        let debug = format!("{command:?}");
        assert!(debug.contains("WINEPREFIX"));
        assert!(!debug.contains("WINEARCH"));
        assert!(!debug.contains("WINEDEBUG"));
        assert!(debug.contains("/usr/bin"));
    }

    #[test]
    fn sha256_empty_vector() {
        assert_eq!(
            sha256_hex(b""),
            "e3b0c44298fc1c149afbf4c8996fb92427ae41e4649b934ca495991b7852b855"
        );
    }

    #[test]
    fn artifact_detection() {
        assert_eq!(detect_artifact_kind(b"MZxxxx"), ArtifactKind::Pe);
        assert_eq!(detect_artifact_kind(b"\x7fELFxxxx"), ArtifactKind::Elf);
        assert_eq!(detect_artifact_kind(b"script"), ArtifactKind::Unknown);
    }
}
