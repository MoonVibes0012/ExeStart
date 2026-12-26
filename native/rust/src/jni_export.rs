//! Batas FFI — semua ekspor JNI. Aturan rev B:
//! - signature backward-compat dengan rev A C (Kotlin TIDAK berubah)
//! - catch_unwind di setiap batas (panic Rust tidak boleh crash VM)
//! - zero-copy: slice langsung dari GetArrayElements (NoCopyBack = JNI_ABORT)

use std::panic::{catch_unwind, AssertUnwindSafe};
use std::sync::atomic::{AtomicI32, Ordering};
use std::sync::{Mutex, OnceLock};

use jni::objects::{JByteArray, JClass, JObjectArray, JString, JValue};
use jni::sys::{jboolean, jint, jintArray, jlong, jlongArray, jobject, jobjectArray, jstring};
use jni::JNIEnv;

use crate::gamepad_state::GamepadState;
use crate::mem_trainer::{MemTrainer, NarrowMode};
use crate::pe_validator;
use crate::state::{StateMachine, AppEvent};

// ---------------- gamepad global state ----------------

static GAMEPAD: OnceLock<Mutex<GamepadState>> = OnceLock::new();
static STATE_MACHINE: OnceLock<Mutex<StateMachine>> = OnceLock::new();
static TRAINER: OnceLock<Mutex<MemTrainer>> = OnceLock::new();
static ACTIVE_CHILD_PID: AtomicI32 = AtomicI32::new(0);

fn trainer() -> &'static Mutex<MemTrainer> {
    TRAINER.get_or_init(|| Mutex::new(MemTrainer::default()))
}

fn gamepad() -> &'static Mutex<GamepadState> {
    GAMEPAD.get_or_init(|| Mutex::new(GamepadState::default()))
}

fn state_machine() -> &'static Mutex<StateMachine> {
    STATE_MACHINE.get_or_init(|| Mutex::new(StateMachine::default()))
}

fn lock_ok<T>(m: &Mutex<T>) -> std::sync::MutexGuard<'_, T> {
    m.lock().unwrap_or_else(|poisoned| poisoned.into_inner())
}

// ---------------- PeValidator.validate (kontrak rev A) ----------------

#[no_mangle]
pub extern "system" fn Java_com_onisonge_exestart_PeValidator_validate(
    mut env: JNIEnv,
    _class: JClass,
    data: JByteArray,
) -> jobject {
    catch_unwind(AssertUnwindSafe(|| validate_impl(&mut env, &data)))
        .unwrap_or(std::ptr::null_mut())
}

fn validate_impl(env: &mut JNIEnv, data: &JByteArray) -> jobject {
    let len = match env.get_array_length(data) { Ok(l) => l as usize, Err(_) => return std::ptr::null_mut() };
    let info = match read_bytes(env, data) {
        Some(bytes) => match pe_validator::parse(&bytes) {
            Ok(info) => info,
            Err(_) => return std::ptr::null_mut(), // rev A: null untuk rusak/<64
        },
        None => return std::ptr::null_mut(),
    };
    let _ = len;
    let valid = info.valid;
    let machine = info.machine as i32;
    let subsystem = info.subsystem as i32;
    let size = info.size as i32;
    let obj = env.new_object(
        "com/onisonge/exestart/PeValidator$Result",
        "(ZIII)V",
        &[
            JValue::Bool(valid as u8),
            JValue::Int(machine),
            JValue::Int(subsystem),
            JValue::Int(size),
        ],
    );
    match obj {
        Ok(o) => o.into_raw(),
        Err(_) => std::ptr::null_mut(),
    }
}

// ---------------- PeValidatorExt.validateExt (rev B) ----------------

#[no_mangle]
pub extern "system" fn Java_com_onisonge_exestart_PeValidatorExt_validateExtNative(
    mut env: JNIEnv,
    _class: JClass,
    data: JByteArray,
) -> jobject {
    catch_unwind(AssertUnwindSafe(|| validate_ext_impl(&mut env, &data)))
        .unwrap_or(std::ptr::null_mut())
}

fn validate_ext_impl(env: &mut JNIEnv, data: &JByteArray) -> jobject {
    let bytes = match read_bytes(env, data) {
        Some(b) => b,
        None => return std::ptr::null_mut(),
    };
    // Kontrak ext: file rusak pun tetap kembalikan Result valid=false bila ≥64 byte
    let info = match pe_validator::parse(&bytes) {
        Ok(i) => i,
        Err(_e) => pe_validator::PeInfo {
            valid: false, machine: 0, subsystem: 0, size: bytes.len(),
            is64bit: false, is_dll: false, has_clr: false,
            has_anti_cheat: false, is_console: false, is_gui: false,
        },
    };
    let obj = env.new_object(
        "com/onisonge/exestart/PeValidatorExt$ExtResult",
        "(ZIIIZZZZZZ)V",
        &[
            JValue::Bool(info.valid as u8),
            JValue::Int(info.machine as i32),
            JValue::Int(info.subsystem as i32),
            JValue::Int(info.size as i32),
            JValue::Bool(info.is64bit as u8),
            JValue::Bool(info.is_dll as u8),
            JValue::Bool(info.has_clr as u8),
            JValue::Bool(info.has_anti_cheat as u8),
            JValue::Bool(info.is_console as u8),
            JValue::Bool(info.is_gui as u8),
        ],
    );
    match obj {
        Ok(o) => o.into_raw(),
        Err(_) => std::ptr::null_mut(),
    }
}

fn read_bytes<'local>(env: &mut JNIEnv, data: &JByteArray<'local>) -> Option<Vec<u8>> {
    let len = env.get_array_length(data).ok()? as usize;
    // SAFETY: elems dipin selama scope; baca-only; release NoCopyBack (JNI_ABORT).
    let elems = unsafe { env.get_array_elements(data, jni::objects::ReleaseMode::NoCopyBack).ok()? };
    let slice: &[u8] = unsafe { std::slice::from_raw_parts(elems.as_ptr() as *const u8, len) };
    Some(slice.to_vec()) // batas JNI: perlu owned agar guard release aman
}

// ---------------- ExeStartJni.execWine / execBox64 (kontrak rev A) ----------------

#[derive(Clone, Copy, PartialEq, Eq)]
enum RunMode {
    Wine,
    Box64,
}

#[no_mangle]
pub extern "system" fn Java_com_onisonge_exestart_ExeStartJni_execWine(
    mut env: JNIEnv,
    _class: JClass,
    wine_path: JString,
    exe_path: JString,
    args: jobjectArray,
    prefix: JString,
    work_dir: JString,
    stdout_fd: jint,
    stderr_fd: jint,
) -> jint {
    catch_unwind(AssertUnwindSafe(|| {
        spawn_program(&mut env, RunMode::Wine, wine_path, exe_path, args, prefix, work_dir, stdout_fd, stderr_fd)
    }))
    .unwrap_or(-1)
}

/** BH-42: fallback Box64 langsung (emulasi x86_64/x86) bila Wine tidak bisa menjalankan PE. */
#[no_mangle]
pub extern "system" fn Java_com_onisonge_exestart_ExeStartJni_execBox64(
    mut env: JNIEnv,
    _class: JClass,
    box_path: JString,
    exe_path: JString,
    args: jobjectArray,
    work_dir: JString,
    stdout_fd: jint,
    stderr_fd: jint,
) -> jint {
    catch_unwind(AssertUnwindSafe(|| {
        let empty = unsafe { JString::from_raw(std::ptr::null_mut()) };
        spawn_program(&mut env, RunMode::Box64, box_path, exe_path, args, empty, work_dir, stdout_fd, stderr_fd)
    }))
    .unwrap_or(-1)
}

#[allow(clippy::too_many_arguments)]
fn spawn_program(
    env: &mut JNIEnv,
    mode: RunMode,
    bin: JString,
    exe: JString,
    args: jobjectArray,
    prefix: JString,
    work_dir: JString,
    stdout_fd: jint,
    stderr_fd: jint,
) -> jint {
    use std::ffi::CString;
    use std::os::raw::c_char;

    let bin_s = jstring_to_string(env, &bin);
    if bin_s.is_empty() || !std::path::Path::new(&bin_s).exists() {
        return 127;
    }
    let exe_s = jstring_to_string(env, &exe);
    let prefix_s = if prefix.is_null() {
        String::new()
    } else {
        jstring_to_string(env, &prefix)
    };
    let work_s = if work_dir.is_null() { None } else { Some(jstring_to_string(env, &work_dir)) };

    let args_arr = unsafe { JObjectArray::from_raw(args) };
    let argc = env.get_array_length(&args_arr).unwrap_or(0);
    // BH-54: execve memakai ELF aman dari nativeLibraryDir, tetapi argv[0]
    // diarahkan ke salinan staging yang bersebelahan ntdll.so. loader/main.c
    // Wine mencoba dlopen(dirname(argv0)/ntdll.so) setelah /proc/self/exe;
    // tanpa ini loader dari lib/arm64 tidak menemukan ntdll.so.
    let argv0 = if mode == RunMode::Wine && !prefix_s.is_empty() {
        let mut candidate: Option<String> = None;
        if let Some(root) = std::path::Path::new(&prefix_s).parent() {
            for rel in ["wine/bin/wine64", "wine/loader/wine", "wine/bin/wine"] {
                let f = root.join(rel);
                if f.exists() {
                    candidate = Some(f.to_string_lossy().into_owned());
                    break;
                }
            }
        }
        candidate.unwrap_or_else(|| bin_s.clone())
    } else {
        bin_s.clone()
    };
    let mut arg_strings: Vec<CString> = Vec::with_capacity(argc as usize + 2);
    arg_strings.push(CString::new(argv0).unwrap_or_default());
    arg_strings.push(CString::new(exe_s).unwrap_or_default());
    for i in 0..argc {
        if let Ok(o) = env.get_object_array_element(&args_arr, i) {
            let s = jstring_to_string(env, &JString::from(o));
            arg_strings.push(CString::new(s).unwrap_or_default());
        }
    }
    let bin_c = CString::new(bin_s).unwrap_or_default();
    let prefix_c = CString::new(prefix_s).unwrap_or_default();
    let workdir_c = work_s.as_ref().and_then(|s| CString::new(s.clone()).ok());

    let mut argv: Vec<*const c_char> = arg_strings.iter().map(|s| s.as_ptr()).collect();
    argv.push(std::ptr::null());

    let mut env_strings: Vec<CString> = Vec::new();
    match mode {
        RunMode::Wine => build_wine_env(&mut env_strings, &bin_c, &prefix_c),
        RunMode::Box64 => build_box64_env(&mut env_strings, &bin_c, &prefix_c, &workdir_c),
    }
    let mut envp: Vec<*const c_char> = env_strings.iter().map(|s| s.as_ptr()).collect();
    envp.push(std::ptr::null());

    let pid = unsafe { libc::fork() };
    if pid == 0 {
        // child — murni async-signal-safe (setpgid, chdir, dup2, execve, _exit)
        // BH-79: byte-string literal disini disebabkan kebutuhan async-signal-safe
        // (tidak boleh alokasi CString di child sebelum execve); allow lint manual_c_str.
        #[allow(clippy::manual_c_str_literals)]
        unsafe {
            libc::setpgid(0, 0);
            // BH-73: JVM Android biasanya mengabaikan SIGPIPE; penanganan
            // ignored mewaris ke execve, sehingga tulisan ke pipe tertutup
            // menghasilkan EPIPE alih-alih SIGPIPE dan bisa membingungkan
            // emulator. Kembalikan ke default sebelum execve.
            libc::signal(libc::SIGPIPE, libc::SIG_DFL);
            // BH-98: matikan core dump di child. Wine/Box64 yang crash berulang
            // dapat menulis core file ratusan MB–GB ke workdir privat dalam
            // hitungan detik (penyebab utama storage meledak sebelum guard poll
            // 1 detik sempat bertindak). RLIMIT_CORE=0 memotong di sumbernya.
            let core_zero = libc::rlimit {
                rlim_cur: 0,
                rlim_max: 0,
            };
            libc::setrlimit(libc::RLIMIT_CORE, &core_zero);
            if let Some(wd) = &workdir_c {
                // BH-70: catat errno bila chdir ke workdir privat gagal (mis. dir
                // belum dibuat); execve tetap dicoba dengan CWD warisan.
                if libc::chdir(wd.as_ptr()) != 0 {
                    let ce = std::io::Error::last_os_error().raw_os_error().unwrap_or(0);
                    let mut cbuf = [0u8; 240];
                    let cn = libc::snprintf(
                        cbuf.as_mut_ptr() as *mut c_char,
                        cbuf.len(),
                        b"chdir(%s) gagal: errno=%d (%s) - lanjut dengan CWD warisan\n\0".as_ptr() as *const c_char,
                        wd.as_ptr(),
                        ce,
                        libc::strerror(ce),
                    );
                    if cn > 0 {
                        libc::write(libc::STDERR_FILENO, cbuf.as_ptr() as *const libc::c_void, cn as usize);
                    }
                }
            }
            dup_fds(stdout_fd, stderr_fd);
            libc::execve(bin_c.as_ptr(), argv.as_ptr(), envp.as_ptr());
            // BH-40: kernel menolak execve (ENOENT/EACCES/ENOEXEC/ELIBBAD...) —
            // tulis errno ke pipe log sebelum keluar 127, bukan diam tanpa pesan.
            // std::io::Error memakai binding errno yang benar per-target
            // (__errno bionic Android / __errno_location glibc host).
            let errno = std::io::Error::last_os_error().raw_os_error().unwrap_or(0);
            let mut buf = [0u8; 360];
            let fmt = b"execve(%s) gagal: errno=%d (%s)\n\0";
            let n = libc::snprintf(
                buf.as_mut_ptr() as *mut c_char,
                buf.len(),
                fmt.as_ptr() as *const c_char,
                bin_c.as_ptr(),
                errno,
                libc::strerror(errno),
            );
            if n > 0 {
                libc::write(libc::STDERR_FILENO, buf.as_ptr() as *const libc::c_void, n as usize);
            }
            libc::_exit(127);
        }
    }
    if pid < 0 {
        return -1;
    }
    ACTIVE_CHILD_PID.store(pid, Ordering::SeqCst);
    let mut status: i32 = 0;
    loop {
        let waited = unsafe { libc::waitpid(pid, &mut status, 0) };
        if waited >= 0 {
            break;
        }
        if std::io::Error::last_os_error().raw_os_error() != Some(libc::EINTR) {
            break;
        }
    }
    ACTIVE_CHILD_PID.store(0, Ordering::SeqCst);
    if libc::WIFEXITED(status) {
        return libc::WEXITSTATUS(status);
    }
    if libc::WIFSIGNALED(status) {
        return 128 + libc::WTERMSIG(status);
    }
    -2
}

unsafe fn dup_fds(stdout_fd: jint, stderr_fd: jint) {
    if stdout_fd >= 0 && stderr_fd == libc::STDOUT_FILENO {
        let saved_err = libc::dup(stderr_fd);
        if stdout_fd != libc::STDOUT_FILENO {
            libc::dup2(stdout_fd, libc::STDOUT_FILENO);
        }
        if saved_err >= 0 {
            libc::dup2(saved_err, libc::STDERR_FILENO);
            libc::close(saved_err);
        }
    } else {
        if stdout_fd >= 0 && stdout_fd != libc::STDOUT_FILENO {
            libc::dup2(stdout_fd, libc::STDOUT_FILENO);
        }
        if stderr_fd >= 0 && stderr_fd != libc::STDERR_FILENO {
            libc::dup2(stderr_fd, libc::STDERR_FILENO);
        } else if stdout_fd >= 0 {
            // BH-70: tanpa fd stderr terpisah, arahkan stderr ke stdout aktif
            // agar pesan errno/BH-40 dan `err:` Wine tidak hilang ke log Android.
            libc::dup2(libc::STDOUT_FILENO, libc::STDERR_FILENO);
        }
    }
}

// ---------------- BH-119: dev-compat.env overlay (LinuxCompatTuner) ----------------

/// Kunci staging yang tidak boleh ditimpa file tuner: bila ditimpa, loader
/// bisa kehilangan path runtime privat, keamanan anti-trace, atau prefix Wine.
const COMPAT_PROTECTED_KEYS: &[&str] = &[
    "WINEPREFIX",
    "WINEARCH",
    "HOME",
    "TMPDIR",
    "TEMP",
    "TMP",
    "LD_LIBRARY_PATH",
    "WINEDLLPATH",
    "WINESERVER",
    "PATH",
    "BOX64_DYNACACHE",
    "BOX64_DUMP",
    "BOX64_TRACE",
    "BOX64_TRACE_INIT",
    "BOX64_DYNAREC_DUMP",
    "WINEESYNC",
    "WINEFSYNC",
    "WINEDLLOVERRIDES",
];

/// Parsis `KEY=VALUE` satu baris; abaikan komentar, baris kosong, CRLF, dan
/// kunci staging yang dilindungi. Nilai tidak diexpansi shell.
fn parse_compat_env(text: &str) -> Vec<(String, String)> {
    let mut out = Vec::new();
    for raw in text.lines() {
        let line = raw.trim_end_matches('\r').trim();
        if line.is_empty() || line.starts_with('#') {
            continue;
        }
        let Some((key, value)) = line.split_once('=') else {
            continue;
        };
        let key = key.trim();
        if key.is_empty() || COMPAT_PROTECTED_KEYS.contains(&key) {
            continue;
        }
        out.push((key.to_string(), value.trim().to_string()));
    }
    out
}

/// Cari `dev-compat.env` di anchor (prefix/workdir) lalu menelusur ke atas
/// sampai 8 tingkat; filesDir merupakan induk dari keduanya di produksi.
fn find_compat_file(anchor: &str) -> Option<std::path::PathBuf> {
    let start = std::path::Path::new(anchor);
    let mut cur = start
        .parent()
        .unwrap_or(start)
        .to_path_buf();
    for _ in 0..8 {
        let candidate = cur.join("dev-compat.env");
        if candidate.is_file() {
            return Some(candidate);
        }
        cur = cur.parent()?.to_path_buf();
    }
    None
}

/// Overlay tuner untuk satu anchor; kosong bila file belum ditulis/terbaca.
fn compat_overrides(anchor: &str) -> Vec<(String, String)> {
    let Some(file) = find_compat_file(anchor) else {
        return Vec::new();
    };
    std::fs::read_to_string(file)
        .map(|text| parse_compat_env(&text))
        .unwrap_or_default()
}

/// BH-121: Wine runtime selalu dikonfigurasi dari prefix privat dan layout
/// staging. Jangan mewarisi WINEARCH/WINESERVER/WINEDLLPATH/WINEPATH dari
/// launcher, shell, atau proses lain yang mungkin memakai UID yang sama.
fn should_inherit_wine_env(key: &str) -> bool {
    !key.starts_with("WINE")
}

/// Hapus entri `KEY=` lama lalu dorong nilai baru; aman bila key belum ada.
fn upsert_compat_env(env: &mut Vec<std::ffi::CString>, overrides: &[(String, String)]) {
    use std::ffi::CString;
    for (key, value) in overrides {
        env.retain(|entry| {
            entry
                .to_str()
                .ok()
                .and_then(|s| s.split('=').next())
                .map(|existing| existing != key.as_str())
                .unwrap_or(true)
        });
        if let Ok(entry) = CString::new(format!("{key}={value}")) {
            env.push(entry);
        }
    }
}

fn build_wine_env(
    env_strings: &mut Vec<std::ffi::CString>,
    wine_c: &std::ffi::CString,
    prefix_c: &std::ffi::CString,
) {
    use std::ffi::CString;

    let prefix_str = prefix_c.to_string_lossy().into_owned();
    let wine_dir = std::path::Path::new(wine_c.to_string_lossy().as_ref())
        .parent()
        .map(|p| p.to_string_lossy().into_owned());
    let fallback_tmp = format!("{prefix_str}/drive_c/windows/temp");

    let mut tmp: Vec<CString> = std::env::vars()
        .filter(|(k, _)| {
            // BH-121: semua variabel WINE* dari proses induk dibuang. Nilai yang
            // dibutuhkan (WINEPREFIX, WINEARCH, WINEDEBUG, WINESERVER,
            // WINEDLLPATH, dll.) ditetapkan eksplisit di bawah agar tidak ada
            // duplikasi env atau path DLL/prefix dari launcher lain.
            should_inherit_wine_env(k)
                && k != "TMPDIR"
                && k != "TEMP"
                && k != "TMP"
                && k != "HOME"
                && !k.starts_with("XDG_")
                && !k.starts_with("LD_") // BH-65: jangan warisi LD_PRELOAD/LD_LIBRARY_PATH host
                // BH-62/BH-65: environment emulator tidak boleh ikut menulis trace/log
                // di luar prefix; socket/display host juga tidak diwariskan ke Wine.
                && !k.starts_with("BOX64")
                && !k.starts_with("BOX86")
                && !k.starts_with("BOX32")
                && !k.starts_with("DBUS_")
                && !k.starts_with("WAYLAND_")
                && k != "DISPLAY"
        })
        .filter_map(|(k, v)| CString::new(format!("{k}={v}")).ok())
        .collect();
    if let Ok(s) = CString::new(format!("WINEPREFIX={prefix_str}")) {
        tmp.push(s);
    }
    if let Ok(s) = CString::new("WINEARCH=win64") {
        // BH-74: arsitektur prefix eksplisit win64; pada build arm64ec multi-arch
        // deteksi otomatis bisa memilih arsitektur salah saat prefix baru dibuat.
        tmp.push(s);
    }
    if let Ok(s) = CString::new("WINEDEBUG=err+warn") {
        // BH-73: dulu `-all` mematikan seluruh pesan Wine termasuk `err:module`
        // DLL hilang yang menjadi petunjuk utama di HP. fixme/trace tetap mati;
        // hanya error+warning yang diteruskan ke pipe log (bukan disk).
        tmp.push(s);
    }
    if let Ok(s) = CString::new("WINEESYNC=0") {
        tmp.push(s);
    }
    if let Ok(s) = CString::new("WINEFSYNC=0") {
        tmp.push(s);
    }
    if let Ok(s) = CString::new("WINEDLLOVERRIDES=winemenubuilder.exe=d") {
        tmp.push(s);
    }
    // BH-62: HOME dan semua variabel temp dipaksa ke prefix privat; jangan
    // mewarisi HOME/TMPDIR dari launcher atau shell yang bisa menulis ke sdcard.
    if !prefix_str.is_empty() {
        if let Ok(s) = CString::new(format!("HOME={prefix_str}")) {
            tmp.push(s);
        }
        for (key, value) in [
            ("TMPDIR", fallback_tmp.clone()),
            ("TEMP", fallback_tmp.clone()),
            ("TMP", fallback_tmp),
            ("XDG_CACHE_HOME", format!("{prefix_str}/cache")),
            ("XDG_DATA_HOME", format!("{prefix_str}/xdg-data")),
        ] {
            if let Ok(s) = CString::new(format!("{key}={value}")) {
                tmp.push(s);
            }
        }
    }
    // BH-33: kandidat tata letak runtime di filesDir/wine. Loader Wine mencari
    // ntdll.so di beberapa pola (bin, loader, dlls/ntdll, lib/wine/<arch>);
    // APK aset hanya diekstrak di filesDir, jadi LD_LIBRARY_PATH + WINEDLLPATH
    // harus mencakup seluruh pola tersebut, bukan hanya folder binary loader.
    let mut rt_paths: Vec<String> = Vec::new();
    if let Some(ref wd) = wine_dir {
        rt_paths.push(wd.clone());
        for rel in ["lib/wine/aarch64-unix", "lib/wine/aarch64-windows", "../bin", "../loader", "../dlls/ntdll"] {
            let cand = std::path::Path::new(wd).join(rel);
            if cand.exists() {
                rt_paths.push(cand.to_string_lossy().into_owned());
            }
        }
    }
    if !prefix_str.is_empty() {
        for rel in [
            "wine",
            "wine/bin",
            "wine/loader",
            "wine/dlls/ntdll",
            "wine/aarch64-unix",
            "wine/aarch64-windows",
            "wine/lib/wine/aarch64-unix",
            "wine/lib/wine/aarch64-windows",
        ] {
            let cand = std::path::Path::new(&prefix_str).join("..").join(rel);
            if cand.exists() {
                rt_paths.push(cand.to_string_lossy().into_owned());
            }
        }
    }
    let mut seen: std::collections::BTreeSet<String> = std::collections::BTreeSet::new();
    rt_paths.retain(|p| seen.insert(p.clone()));

    // BH-65: LD_LIBRARY_PATH hanya dari layout runtime privat; warisan host
    // (libc/vendor lama) bisa membuat loader memilih .so salah (ELIBBAD/abort).
    let ld_val = rt_paths.join(":");
    if !ld_val.is_empty() {
        if let Ok(s) = CString::new(format!("LD_LIBRARY_PATH={ld_val}")) {
            tmp.push(s);
        }
    }
    // BH-22/BH-32/BH-33: wineserver berdampingan dengan loader atau di filesDir/wine/bin;
    // WINEDLLPATH mencakup semua pola arsitektur.
    if let Some(ref wd) = wine_dir {
        let ws = std::path::Path::new(wd).join("libwineserver.so");
        if ws.exists() && std::env::var_os("WINESERVER").is_none() {
            if let Ok(s) = CString::new(format!("WINESERVER={}", ws.to_string_lossy())) {
                tmp.push(s);
            }
        }
    }
    if std::env::var_os("WINESERVER").is_none() && !prefix_str.is_empty() {
        for rel in ["wine/bin/wineserver", "wine/libwineserver.so", "wine/aarch64-unix/libwineserver.so"] {
            let cand = std::path::Path::new(&prefix_str).join("..").join(rel);
            if cand.exists() {
                if let Ok(s) = CString::new(format!("WINESERVER={}", cand.to_string_lossy())) {
                    tmp.push(s);
                }
                break;
            }
        }
    }
    if std::env::var_os("WINEDLLPATH").is_none() && !rt_paths.is_empty() {
        let merged = rt_paths.join(":");
        if let Ok(s) = CString::new(format!("WINEDLLPATH={merged}")) {
            tmp.push(s);
        }
    }
    // BH-119: overlay tuner dev-compat.env (tier hardware/verbositas/locale).
    // Kunci staging aman tidak ikut ditimpa (lihat COMPAT_PROTECTED_KEYS).
    let compat = compat_overrides(&prefix_str);
    upsert_compat_env(&mut tmp, &compat);
    env_strings.append(&mut tmp);
}

fn build_box64_env(
    env_strings: &mut Vec<std::ffi::CString>,
    bin_c: &std::ffi::CString,
    prefix_c: &std::ffi::CString,
    workdir_c: &Option<std::ffi::CString>,
) {
    use std::ffi::CString;

    for (k, v) in std::env::vars() {
        // BH-62/BH-65: semua env emulator/Wine dan semua lokasi temp luar dibuang.
        // Jangan mewarisi BOX64_*/BOX86_*/BOX32_* apa pun; trace/dynrec-log dapat
        // tumbuh tak terbatas saat emulasi jalan dan diatur ulang di bawah ini.
        // LD_* (termasuk LD_PRELOAD) dan socket/display host juga dibuang agar
        // proses emulasi tidak memuat .so host atau tersambung ke DBus/Wayland.
        let blocked = k.starts_with("BOX64")
            || k.starts_with("BOX86")
            || k.starts_with("BOX32")
            || k.starts_with("WINE")
            || k.starts_with("LD_")
            || k.starts_with("DBUS_")
            || k.starts_with("WAYLAND_")
            || k == "DISPLAY"
            || k == "WINEDLLOVERRIDES"
            || k == "PATH"
            || k == "HOME"
            || k == "TMPDIR"
            || k == "TEMP"
            || k == "TMP"
            || k.starts_with("XDG_");
        if blocked {
            continue;
        }
        if let Ok(s) = CString::new(format!("{k}={v}")) {
            env_strings.push(s);
        }
    }
    // Banner/trace default mati; stdout aplikasi saja yang diteruskan.
    if let Ok(s) = CString::new("BOX64_NOBANNER=1") {
        env_strings.push(s);
    }
    if let Ok(s) = CString::new("BOX64_LOG=0") {
        env_strings.push(s);
    }
    let home = if !prefix_c.to_bytes().is_empty() {
        prefix_c.to_string_lossy().into_owned()
    } else {
        workdir_c.as_ref().map(|c| c.to_string_lossy().into_owned()).unwrap_or_default()
    };
    if !home.is_empty() {
        let tmp_dir = format!("{home}/tmp");
        let cache_dir = format!("{home}/cache");
        for (key, value) in [
            ("HOME", home.clone()),
            ("TMPDIR", tmp_dir.clone()),
            ("TEMP", tmp_dir.clone()),
            ("TMP", tmp_dir),
            ("XDG_CACHE_HOME", cache_dir),
            ("XDG_DATA_HOME", format!("{home}/xdg-data")),
        ] {
            if let Ok(s) = CString::new(format!("{key}={value}")) {
                env_strings.push(s);
            }
        }
    }
    // BH-62: DynaCache Box64 bisa menulis puluhan ratusan MB hingga 2 GB ke
    // ~/.cache/box64. Untuk hello.exe bukan game; matikan disk cache dan batasi
    // folder bila binary lama tetap membaca pengaturan default.
    for (key, value) in [
        ("BOX64_DYNACACHE", "0"),
        ("BOX64_DYNACACHE_LIMIT", "32"),
        ("BOX64_DYNAREC_DUMP", "0"),
        ("BOX64_DUMP", "0"),
        ("BOX64_TRACE", "0"),
        ("BOX64_TRACE_INIT", "0"),
    ] {
        if let Ok(s) = CString::new(format!("{key}={value}")) {
            env_strings.push(s);
        }
    }
    if let Some(wd) = std::path::Path::new(bin_c.to_string_lossy().as_ref()).parent() {
        if let Ok(s) = CString::new(format!("LD_LIBRARY_PATH={}", wd.to_string_lossy())) {
            env_strings.push(s);
        }
    }
    // BH-65: PATH minimal sistem; /data/local/tmp (world-writable, sering
    // absent di produksi) tidak diwariskan ke proses emulasi.
    if let Ok(s) = CString::new("PATH=/system/bin:/vendor/bin:/system/xbin") {
        env_strings.push(s);
    }
    // BH-119: overlay tuner dev-compat.env; anchor diprioritaskan ke workdir
    // privat agar tetap ketemu ketika prefix kosong pada fallback Box64.
    let compat_anchor = workdir_c
        .as_ref()
        .map(|c| c.to_string_lossy().into_owned())
        .unwrap_or_else(|| prefix_c.to_string_lossy().into_owned());
    let compat = compat_overrides(&compat_anchor);
    upsert_compat_env(env_strings, &compat);
}

// ---------------- BH-40: diagnostik ELF sebelum fork ----------------

#[no_mangle]
pub extern "system" fn Java_com_onisonge_exestart_ExeStartJni_wineDiagnose(
    mut env: JNIEnv,
    _class: JClass,
    path: JString,
) -> jstring {
    catch_unwind(AssertUnwindSafe(|| {
        let p = jstring_to_string(&mut env, &path);
        let report = diagnose_elf(&p);
        env.new_string(report).map(|s| s.into_raw()).unwrap_or(std::ptr::null_mut())
    }))
    .unwrap_or(std::ptr::null_mut())
}

fn diagnose_elf(path: &str) -> String {
    let meta = match std::fs::metadata(path) {
        Ok(m) => m,
        Err(e) => return format!("diagnose: metadata gagal untuk {path}: {e}"),
    };
    let mut out = format!("diagnose: {path} ({} byte)", meta.len());
    #[cfg(unix)]
    {
        use std::os::unix::fs::MetadataExt;
        let mode = meta.mode();
        let exec = mode & 0o111 != 0;
        out.push_str(&format!(" · mode={:o} exec={}", mode & 0o777, exec));
    }
    let data = match std::fs::read(path) {
        Ok(d) => d,
        Err(e) => return format!("{out}\nbaca file gagal: {e}"),
    };
    if data.len() < 20 {
        return format!("{out}\nfile terlalu kecil ({} byte) — bukan binary sah", data.len());
    }
    if &data[0..4] != b"\x7fELF" {
        let magic: String = data[0..4].iter().map(|b| format!("{:02x}", b)).collect();
        return format!(
            "{out}\nmagic={magic} BUKAN ELF — loader Android menolak exec (ENOEXEC); kemungkinan PE/MZ atau skrip"
        );
    }
    let class = data[4];
    let endian = data[5];
    let machine = u16::from_le_bytes([data[18], data[19]]);
    let mname = match machine {
        0xB7 => "AArch64",
        0x3E => "x86_64",
        0x28 => "ARM32",
        0xF3 => "RISC-V64",
        _ => "unknown",
    };
    let etype = u16::from_le_bytes([data[16], data[17]]);
    out.push_str(&format!(
        "\nmagic=7f454c46 ELF{} endian={} machine={:04X} ({}) type={}",
        if class == 2 { "64" } else { "32" },
        endian,
        machine,
        mname,
        etype
    ));
    if machine != 0xB7 {
        out.push_str(" · PERINGATAN: bukan AArch64 — exec di HP arm64 akan gagal");
    }

    let (phoff, phentsize, phnum) = if class == 2 {
        let off = u64::from_le_bytes(data[32..40].try_into().unwrap_or([0u8; 8])) as usize;
        let ents = u16::from_le_bytes(data[54..56].try_into().unwrap_or([0u8; 2])) as usize;
        let num = u16::from_le_bytes(data[56..58].try_into().unwrap_or([0u8; 2])) as usize;
        (off, ents, num)
    } else {
        let off = u32::from_le_bytes(data[28..32].try_into().unwrap_or([0u8; 4])) as usize;
        let ents = u16::from_le_bytes(data[42..44].try_into().unwrap_or([0u8; 2])) as usize;
        let num = u16::from_le_bytes(data[44..46].try_into().unwrap_or([0u8; 2])) as usize;
        (off, ents, num)
    };
    let ph_entry = if class == 2 { 56 } else { 32 };
    let mut interp: Option<String> = None;
    let mut dyn_off = 0usize;
    let mut dyn_sz = 0usize;
    let mut loads: Vec<(u64, u64, usize)> = Vec::new(); // vaddr, memsz, file offset
    for i in 0..phnum {
        let ph = phoff + i * phentsize;
        if ph + ph_entry > data.len() {
            break;
        }
        let p_type = u32::from_le_bytes(data[ph..ph + 4].try_into().unwrap_or([0u8; 4]));
        let (p_offset, p_filesz, p_vaddr, p_memsz) = if class == 2 {
            (
                u64::from_le_bytes(data[ph + 8..ph + 16].try_into().unwrap_or([0u8; 8])) as usize,
                u64::from_le_bytes(data[ph + 32..ph + 40].try_into().unwrap_or([0u8; 8])) as usize,
                u64::from_le_bytes(data[ph + 16..ph + 24].try_into().unwrap_or([0u8; 8])),
                u64::from_le_bytes(data[ph + 40..ph + 48].try_into().unwrap_or([0u8; 8])),
            )
        } else {
            (
                u32::from_le_bytes(data[ph + 4..ph + 8].try_into().unwrap_or([0u8; 4])) as usize,
                u32::from_le_bytes(data[ph + 16..ph + 20].try_into().unwrap_or([0u8; 4])) as usize,
                u32::from_le_bytes(data[ph + 8..ph + 12].try_into().unwrap_or([0u8; 4])) as u64,
                u32::from_le_bytes(data[ph + 20..ph + 24].try_into().unwrap_or([0u8; 4])) as u64,
            )
        };
        match p_type {
            3 => {
                if p_offset + p_filesz <= data.len() && p_filesz > 0 {
                    let raw = &data[p_offset..p_offset + p_filesz.min(data.len() - p_offset)];
                    let s = String::from_utf8_lossy(raw).trim_matches('\0').to_string();
                    interp = Some(s);
                }
            }
            2 => {
                dyn_off = p_offset;
                dyn_sz = p_filesz;
            }
            1 => loads.push((p_vaddr, p_memsz, p_offset)),
            _ => {}
        }
    }
    match &interp {
        Some(s) => out.push_str(&format!("\ninterp={s}")),
        None => out.push_str("\ninterp=(tidak ada PT_INTERP) — ELF dinamis tanpa interpreter gagal dijalankan kernel"),
    }

    let mut needed: Vec<String> = Vec::new();
    let mut strtab_off: Option<usize> = None;
    if dyn_off > 0 && dyn_off + dyn_sz <= data.len() {
        let entsz = if class == 2 { 16usize } else { 8usize };
        let mut off = dyn_off;
        while off + entsz <= dyn_off + dyn_sz && off + entsz <= data.len() {
            let (d_tag, d_val) = if class == 2 {
                (
                    i64::from_le_bytes(data[off..off + 8].try_into().unwrap_or([0u8; 8])),
                    u64::from_le_bytes(data[off + 8..off + 16].try_into().unwrap_or([0u8; 8])),
                )
            } else {
                (
                    i32::from_le_bytes(data[off..off + 4].try_into().unwrap_or([0u8; 4])) as i64,
                    u32::from_le_bytes(data[off + 4..off + 8].try_into().unwrap_or([0u8; 4])) as u64,
                )
            };
            if d_tag == 5 {
                strtab_off = loads
                    .iter()
                    .find(|(va, mem, _)| d_val >= *va && d_val < va.saturating_add(*mem))
                    .map(|(va, _, fo)| fo + (d_val - va) as usize);
            }
            if d_tag == 0 {
                break;
            }
            off += entsz;
        }
        if let Some(st) = strtab_off {
            let mut names: Vec<String> = Vec::new();
            let mut off = dyn_off;
            while off + entsz <= dyn_off + dyn_sz && off + entsz <= data.len() {
                let (d_tag, d_val) = if class == 2 {
                    (
                        i64::from_le_bytes(data[off..off + 8].try_into().unwrap_or([0u8; 8])),
                        u64::from_le_bytes(data[off + 8..off + 16].try_into().unwrap_or([0u8; 8])),
                    )
                } else {
                    (
                        i32::from_le_bytes(data[off..off + 4].try_into().unwrap_or([0u8; 4])) as i64,
                        u32::from_le_bytes(data[off + 4..off + 8].try_into().unwrap_or([0u8; 4])) as u64,
                    )
                };
                if d_tag == 1 && (st + d_val as usize) < data.len() {
                    let start = st + d_val as usize;
                    let end = data[start..]
                        .iter()
                        .position(|b| *b == 0)
                        .map(|r| start + r)
                        .unwrap_or(data.len());
                    names.push(String::from_utf8_lossy(&data[start..end]).into_owned());
                }
                if d_tag == 0 {
                    break;
                }
                off += entsz;
            }
            needed = names;
        }
    }
    if needed.is_empty() {
        out.push_str("\nneeded: (tidak ada NEEDED atau strtab tak terpetakan)");
    } else {
        let parent = std::path::Path::new(path)
            .parent()
            .map(|p| p.to_string_lossy().into_owned())
            .unwrap_or_default();
        let mut dirs: Vec<String> = vec![
            parent.clone(),
            format!("{parent}/bin"),
            format!("{parent}/lib/wine/aarch64-unix"),
            format!("{parent}/aarch64-unix"),
            format!("{parent}/dlls/ntdll"),
            "/system/lib64".to_string(),
            "/vendor/lib64".to_string(),
        ];
        if let Some(ld) = std::env::var_os("LD_LIBRARY_PATH") {
            std::env::split_paths(&ld).for_each(|p| dirs.push(p.to_string_lossy().into_owned()));
        }
        for name in &needed {
            let ok = dirs.iter().any(|d| std::path::Path::new(d).join(name).exists());
            out.push_str(&format!("\nneeded: {name} = {}", if ok { "OK" } else { "MISSING" }));
        }
    }
    out
}


fn jstring_to_string(env: &mut JNIEnv, s: &JString) -> String {
    env.get_string(s)
        .map(|j| j.to_string_lossy().into_owned())
        .unwrap_or_default()
}

#[no_mangle]
pub extern "system" fn Java_com_onisonge_exestart_ExeStartJni_directorySizeBytes(
    mut env: JNIEnv,
    _class: JClass,
    path: JString,
    max_depth: jint,
) -> jlong {
    catch_unwind(AssertUnwindSafe(|| {
        let root = jstring_to_string(&mut env, &path);
        directory_size_bytes(&root, max_depth.max(0) as u32)
    }))
    .unwrap_or(-1)
}

fn directory_size_bytes(root: &str, max_depth: u32) -> i64 {
    let mut total: i64 = 0;
    let mut stack: Vec<(std::path::PathBuf, u32)> = vec![(std::path::PathBuf::from(root), 0)];
    while let Some((dir, depth)) = stack.pop() {
        if depth > max_depth {
            continue;
        }
        let entries = match std::fs::read_dir(dir) {
            Ok(entries) => entries,
            Err(_) => continue,
        };
        for entry in entries.flatten() {
            let file_type = match entry.file_type() {
                Ok(ft) => ft,
                Err(_) => continue,
            };
            if file_type.is_dir() {
                if depth < max_depth {
                    stack.push((entry.path(), depth + 1));
                }
            } else if file_type.is_file() {
                total += entry.metadata().map(|m| m.len() as i64).unwrap_or(0);
            } else if file_type.is_symlink() {
                // BH-99: symlink ke file (alias Wine/Box64) dihitung ukuran target
                // agar disk guard tidak buta terhadap file besar melalui symlink.
                // Symlink direktori tetap dilewati: cegah loop dan double-count.
                if let Ok(meta) = std::fs::metadata(entry.path()) {
                    if meta.is_file() {
                        total += meta.len() as i64;
                    }
                }
            }
        }
    }
    total
}

fn terminate_pid_group(pid: i32, sig: i32) -> i32 {
    if pid <= 0 {
        return -1;
    }
    let rc_grp = unsafe { libc::kill(-pid, sig) };
    if rc_grp == 0 {
        return 0;
    }
    unsafe { libc::kill(pid, sig) }
}

#[no_mangle]
pub extern "system" fn Java_com_onisonge_exestart_ExeStartJni_activePid(
    _env: JNIEnv,
    _class: JClass,
) -> jint {
    ACTIVE_CHILD_PID.load(Ordering::SeqCst)
}

#[no_mangle]
pub extern "system" fn Java_com_onisonge_exestart_ExeStartJni_stopActive(
    _env: JNIEnv,
    _class: JClass,
) -> jint {
    catch_unwind(AssertUnwindSafe(|| {
        let pid = ACTIVE_CHILD_PID.load(Ordering::SeqCst);
        if pid <= 0 {
            return 0;
        }
        let rc = terminate_pid_group(pid, libc::SIGTERM);
        // BH-104: hanya bersihkan slot bila pid di slot masih milik proses ini.
        // Spawn baru yang terjadi bersamaan bisa menggantikan ACTIVE_CHILD_PID;
        // menulis 0 tanpa cek akan menghapus pid proses baru dan membuat tombol
        // Stop berikutnya tidak menemukan group prosesnya.
        let clear_if_current = || {
            ACTIVE_CHILD_PID.compare_exchange(
                pid,
                0,
                Ordering::SeqCst,
                Ordering::SeqCst,
            )
            .ok();
        };
        // Tunggu hingga 1 detik; jika masih hidup kirim SIGKILL ke seluruh process group
        for _ in 0..10 {
            let alive = unsafe { libc::kill(-pid, 0) == 0 || libc::kill(pid, 0) == 0 };
            if !alive {
                clear_if_current();
                return 0;
            }
            std::thread::sleep(std::time::Duration::from_millis(100));
        }
        let killed = terminate_pid_group(pid, libc::SIGKILL);
        clear_if_current();
        if killed == 0 || rc == 0 { 0 } else { -1 }
    }))
    .unwrap_or(-1)
}

#[no_mangle]
pub extern "system" fn Java_com_onisonge_exestart_ExeStartJni_stopPid(
    _env: JNIEnv,
    _class: JClass,
    pid: jint,
) -> jint {
    catch_unwind(AssertUnwindSafe(|| {
        let rc = terminate_pid_group(pid, libc::SIGTERM);
        if rc == 0 { 0 } else { -1 }
    }))
    .unwrap_or(-1)
}

// ---------------- GameControllerBridge (rev B) ----------------

#[no_mangle]
pub extern "system" fn Java_com_onisonge_exestart_controller_GameControllerBridge_gamepadEvent(
    _env: JNIEnv,
    _class: JClass,
    etype: jint,
    code: jint,
    value: jint,
) -> jint {
    catch_unwind(AssertUnwindSafe(|| {
        let mut g = lock_ok(gamepad());
        g.event(etype as u8, code, value) as jint
    }))
    .unwrap_or(0)
}

#[no_mangle]
pub extern "system" fn Java_com_onisonge_exestart_controller_GameControllerBridge_gamepadSnapshot(
    env: JNIEnv,
    _class: JClass,
) -> jintArray {
    // return IntArray (bukan jobjectArray) — signature JNI tetap jintArray
    catch_unwind(AssertUnwindSafe(|| {
        let snap: [i32; 8] = lock_ok(gamepad()).snapshot();
        let arr = match env.new_int_array(8) {
            Ok(a) => a,
            Err(_) => return std::ptr::null_mut(),
        };
        if env.set_int_array_region(&arr, 0, &snap).is_err() {
            return std::ptr::null_mut();
        }
        arr.into_raw()
    }))
    .unwrap_or(std::ptr::null_mut())
}

#[no_mangle]
pub extern "system" fn Java_com_onisonge_exestart_controller_GameControllerBridge_drainGamepadEvents(
    env: JNIEnv,
    _class: JClass,
) -> jintArray {
    catch_unwind(AssertUnwindSafe(|| {
        let drained = lock_ok(gamepad()).drain();
        let n = drained.len() * 3;
        let arr = match env.new_int_array(n as i32) {
            Ok(a) => a,
            Err(_) => return std::ptr::null_mut(),
        };
        let mut buf = Vec::with_capacity(n);
        for (t, c, v) in drained {
            buf.push(t as i32); buf.push(c); buf.push(v);
        }
        if env.set_int_array_region(&arr, 0, &buf).is_err() {
            return std::ptr::null_mut();
        }
        arr.into_raw()
    }))
    .unwrap_or(std::ptr::null_mut())
}

// ---------------- state machine exports (rev B, opsional dari Kotlin) ----------------

#[no_mangle]
pub extern "system" fn Java_com_onisonge_exestart_ExeStartJni_stateTransition(
    _env: JNIEnv,
    _class: JClass,
    event: jint,
    code: jint,
) -> jint {
    catch_unwind(AssertUnwindSafe(|| {
        let ev = match event {
            0 => AppEvent::ImportOk,
            1 => AppEvent::ValidateFail,
            2 => AppEvent::Start,
            3 => AppEvent::ExitCode(code),
            4 => AppEvent::Stop,
            5 => AppEvent::Reset,
            _ => return -1,
        };
        let mut sm = lock_ok(state_machine());
        match sm.transition(ev) {
            Ok(s) => s.code(),
            Err(_) => -1,
        }
    }))
    .unwrap_or(-1)
}

// kontrak dokumentasi: event key 0x01 = gamepad_state::EVENT_KEY (dipakai rev C)

// ---------------- GameTrainerBridge (offline single-player cheat mode) ----------------

#[no_mangle]
pub extern "system" fn Java_com_onisonge_exestart_cheat_GameTrainerBridge_trainerAttach(
    _env: JNIEnv,
    _class: JClass,
    pid: jint,
) -> jboolean {
    catch_unwind(AssertUnwindSafe(|| {
        let ok = lock_ok(trainer()).attach(pid).is_ok();
        ok as jboolean
    }))
    .unwrap_or(0)
}

#[no_mangle]
pub extern "system" fn Java_com_onisonge_exestart_cheat_GameTrainerBridge_trainerScanExactI32(
    _env: JNIEnv,
    _class: JClass,
    value: jint,
) -> jint {
    catch_unwind(AssertUnwindSafe(|| {
        lock_ok(trainer()).scan_exact_i32(value).map(|n| n as jint).unwrap_or(-1)
    }))
    .unwrap_or(-1)
}

#[no_mangle]
pub extern "system" fn Java_com_onisonge_exestart_cheat_GameTrainerBridge_trainerNarrowI32(
    _env: JNIEnv,
    _class: JClass,
    mode: jint,
    value: jint,
) -> jint {
    catch_unwind(AssertUnwindSafe(|| {
        let m = match NarrowMode::from_i32(mode) {
            Some(m) => m,
            None => return -1,
        };
        lock_ok(trainer()).narrow_i32(m, value).map(|n| n as jint).unwrap_or(-1)
    }))
    .unwrap_or(-1)
}

#[no_mangle]
pub extern "system" fn Java_com_onisonge_exestart_cheat_GameTrainerBridge_trainerMatches(
    env: JNIEnv,
    _class: JClass,
    limit: jint,
) -> jlongArray {
    catch_unwind(AssertUnwindSafe(|| {
        let cap = limit.max(0) as usize;
        let addrs: Vec<jlong> = lock_ok(trainer())
            .matches
            .iter()
            .take(cap)
            .map(|m| m.addr as jlong)
            .collect();
        let arr = match env.new_long_array(addrs.len() as i32) {
            Ok(a) => a,
            Err(_) => return std::ptr::null_mut(),
        };
        if !addrs.is_empty() && env.set_long_array_region(&arr, 0, &addrs).is_err() {
            return std::ptr::null_mut();
        }
        arr.into_raw()
    }))
    .unwrap_or(std::ptr::null_mut())
}

#[no_mangle]
pub extern "system" fn Java_com_onisonge_exestart_cheat_GameTrainerBridge_trainerWriteI32(
    _env: JNIEnv,
    _class: JClass,
    addr: jlong,
    value: jint,
) -> jboolean {
    catch_unwind(AssertUnwindSafe(|| {
        let ok = lock_ok(trainer()).write_i32(addr as u64, value).is_ok();
        ok as jboolean
    }))
    .unwrap_or(0)
}

#[no_mangle]
pub extern "system" fn Java_com_onisonge_exestart_cheat_GameTrainerBridge_trainerFreezeSet(
    _env: JNIEnv,
    _class: JClass,
    addr: jlong,
    value: jint,
    enabled: jboolean,
) -> jint {
    catch_unwind(AssertUnwindSafe(|| {
        lock_ok(trainer()).set_freeze(addr as u64, value, enabled != 0) as jint
    }))
    .unwrap_or(0)
}

#[no_mangle]
pub extern "system" fn Java_com_onisonge_exestart_cheat_GameTrainerBridge_trainerFreezeTick(
    _env: JNIEnv,
    _class: JClass,
) -> jint {
    catch_unwind(AssertUnwindSafe(|| {
        lock_ok(trainer()).freeze_tick() as jint
    }))
    .unwrap_or(0)
}

#[no_mangle]
pub extern "system" fn Java_com_onisonge_exestart_cheat_GameTrainerBridge_trainerClear(
    _env: JNIEnv,
    _class: JClass,
) {
    let _ = catch_unwind(AssertUnwindSafe(|| {
        lock_ok(trainer()).clear();
    }));
}

#[cfg(test)]
mod dir_size_tests {
    use super::directory_size_bytes;
    use std::fs;

    #[test]
    fn counts_regular_files_with_depth_limit() {
        let root = std::env::temp_dir().join(format!(
            "exestart-dir-size-{}-{}",
            std::process::id(),
            std::time::SystemTime::now()
                .duration_since(std::time::UNIX_EPOCH)
                .map(|d| d.as_nanos())
                .unwrap_or(0)
        ));
        fs::create_dir_all(root.join("a/b")).unwrap();
        fs::write(root.join("root.bin"), [1u8, 2, 3, 4]).unwrap();
        fs::write(root.join("a/f1.bin"), [1u8, 2, 3]).unwrap();
        fs::write(root.join("a/b/f2.bin"), [1u8, 2]).unwrap();

        assert_eq!(directory_size_bytes(root.to_string_lossy().as_ref(), 0), 4);
        assert_eq!(directory_size_bytes(root.to_string_lossy().as_ref(), 1), 7);
        assert_eq!(directory_size_bytes(root.to_string_lossy().as_ref(), 2), 9);

        let _ = fs::remove_dir_all(&root);
    }

    #[test]
    fn missing_directory_returns_zero() {
        assert_eq!(directory_size_bytes("/exestart/no-such-dir-xyz", 4), 0);
    }
}

#[cfg(test)]
mod compat_env_tests {
    use super::{
        find_compat_file, parse_compat_env, should_inherit_wine_env, upsert_compat_env,
        COMPAT_PROTECTED_KEYS,
    };
    use std::ffi::CString;
    use std::fs;

    #[test]
    fn inherited_wine_environment_is_fully_blocked() {
        assert!(!should_inherit_wine_env("WINEARCH"));
        assert!(!should_inherit_wine_env("WINESERVER"));
        assert!(!should_inherit_wine_env("WINEDLLPATH"));
        assert!(!should_inherit_wine_env("WINEPREFIX"));
        assert!(should_inherit_wine_env("PATH"));
        assert!(should_inherit_wine_env("HOME"));
    }

    #[test]
    fn parse_skips_comments_blank_crlf_and_protected_keys() {
        let text = "# comment\nBOX64_LOG=1\r\n\nWINEPREFIX=/locked\nBOX64_DYNAREC=1\nLD_LIBRARY_PATH=/bad\n";
        let parsed = parse_compat_env(text);
        assert!(parsed
            .iter()
            .any(|(k, v)| k == "BOX64_DYNAREC" && v == "1"));
        assert!(parsed
            .iter()
            .all(|(k, _)| !COMPAT_PROTECTED_KEYS.contains(&k.as_str())));
        assert!(!parsed.iter().any(|(k, _)| k == "WINEPREFIX"));
    }

    #[test]
    fn upsert_replaces_existing_key_and_keeps_others() {
        let mut env = vec![
            CString::new("BOX64_LOG=0").unwrap(),
            CString::new("WINEDEBUG=warn+err").unwrap(),
        ];
        upsert_compat_env(&mut env, &[("BOX64_LOG".to_string(), "1".to_string())]);
        let joined: Vec<String> = env
            .iter()
            .map(|c| c.to_str().unwrap().to_string())
            .collect();
        assert_eq!(
            joined
                .iter()
                .filter(|s| s.starts_with("BOX64_LOG="))
                .count(),
            1
        );
        assert!(joined.contains(&"BOX64_LOG=1".to_string()));
        assert!(joined.iter().any(|s| s.starts_with("WINEDEBUG=")));
    }

    #[test]
    fn find_compat_file_walks_up_to_files_dir() {
        let root = std::env::temp_dir().join(format!(
            "exestart-compat-{}-{}",
            std::process::id(),
            std::time::SystemTime::now()
                .duration_since(std::time::UNIX_EPOCH)
                .map(|d| d.as_nanos())
                .unwrap_or(0)
        ));
        let files_dir = root.join("files");
        let prefix = files_dir.join("wine-prefix");
        fs::create_dir_all(&prefix).unwrap();
        fs::write(files_dir.join("dev-compat.env"), "BOX64_LOG=1\n").unwrap();
        let found = find_compat_file(prefix.to_string_lossy().as_ref());
        assert!(found.is_some());
        let _ = fs::remove_dir_all(&root);
    }
}
